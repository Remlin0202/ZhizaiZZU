package com.zzu.zhizai.core.agent

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.PluginResult
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface AgentEvent {
    data class StatusUpdate(val statusText: String) : AgentEvent
    data class ToolExecuting(val toolName: String, val toolId: String) : AgentEvent
    data class ToolCompleted(val toolName: String, val result: PluginResult) : AgentEvent
    data class ResponseFinished(val finalMessage: AgentMessage, val lastUiPayload: Any?) : AgentEvent
    data class ErrorOccurred(val errorMessage: String) : AgentEvent
}

/**
 * 智能体端侧核心大脑 (基于 ohmypi 架构思想的调度闭环引擎)
 * 支持最多 3 轮工具串联调用、后台独立运行及浮窗收起后的完成提醒。
 */
class AgentEngine(
    private val llmClient: LlmClient,
    private val pluginRegistry: PluginRegistry,
    private val userProfileProvider: () -> UserProfile,
    private val currentWeekProvider: () -> Int = { 5 },
    private val isLoggedInProvider: () -> Boolean = { false },
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val conversationHistory = mutableListOf<AgentMessage>()
    private val _events = MutableSharedFlow<AgentEvent>()
    val events: Flow<AgentEvent> = _events

    /** 是否正在思考（驱动悬浮小球「智友」的思考与进度环动画） */
    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking

    /** 对话消息实时快照，确保悬浮窗展开收起时对话流连续同步 */
    private val _historyFlow = MutableStateFlow<List<AgentMessage>>(emptyList())
    val historyFlow: StateFlow<List<AgentMessage>> = _historyFlow

    /** 当前执行状态文案 */
    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText

    /** 最近一次插件产出的结构化 UI 载荷 */
    private val _latestUiPayload = MutableStateFlow<Any?>(null)
    val latestUiPayload: StateFlow<Any?> = _latestUiPayload

    /** 任务在后台完成且 3/4 浮窗处于收起态时的未读结果提醒 */
    private val _pendingReminder = MutableStateFlow<String?>(null)
    val pendingReminder: StateFlow<String?> = _pendingReminder

    /** DSH 创造模式开关：开启后提示 AI 优先调用 plugin_creator 现场创造并热加载插件 */
    private val _creativeMode = MutableStateFlow(false)
    val creativeMode: StateFlow<Boolean> = _creativeMode.asStateFlow()

    @Volatile
    private var windowVisible: Boolean = false

    fun setCreativeMode(enabled: Boolean) {
        _creativeMode.value = enabled
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun setWindowVisible(visible: Boolean) {
        windowVisible = visible
        if (visible) {
            _pendingReminder.value = null
        }
    }

    fun consumePendingReminder() {
        _pendingReminder.value = null
    }

    fun clearHistory() {
        conversationHistory.clear()
        _historyFlow.value = emptyList()
        _latestUiPayload.value = null
        _statusText.value = ""
        _pendingReminder.value = null
    }

    fun getHistory(): List<AgentMessage> = conversationHistory.toList()

    private fun publishHistory() {
        _historyFlow.value = conversationHistory.toList()
    }

    private fun friendlyToolStatus(toolName: String): String = when (toolName) {
        "query_schedule" -> "查询课表中…"
        "query_empty_classrooms" -> "查空教室中…"
        "set_adaptive_alarm" -> "计算闹钟中…"
        "manage_todo" -> "整理待办中…"
        "query_dorm_electricity" -> "查电费/校园卡…"
        "campus_radar" -> "扫描官网通知…"
        else -> "调用工具中…"
    }

    /**
     * 在引擎自有协程作用域内异步执行提问：用户中途点击空白处收起浮窗也不会中断后台任务，
     * 完成后若浮窗处于收起状态，会自动在小球旁弹出提醒胶囊。
     */
    fun launchMessage(userInput: String) {
        if (userInput.isBlank() || _isThinking.value) return
        engineScope.launch {
            sendMessage(userInput.trim())
        }
    }

    /**
     * 发送用户消息并推进 Agent 思考与多轮工具调用循环
     */
    suspend fun sendMessage(userInput: String): AgentMessage {
        _isThinking.value = true
        _pendingReminder.value = null
        _statusText.value = "智友思考中…"
        try {
            val resultMsg = runSendMessage(userInput)
            if (!windowVisible) {
                _pendingReminder.value = buildReminderSummary(resultMsg.content)
            }
            return resultMsg
        } finally {
            _isThinking.value = false
            _statusText.value = ""
        }
    }

    private fun buildReminderSummary(content: String): String {
        val clean = content.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.replace(Regex("""^\s*(#{1,6}\s+|>\s*|[-*+•]\s+|\d+[.)]\s+)"""), "")
            ?.replace("**", "")
            ?.replace("__", "")
            ?.replace("`", "")
            ?.trim()
            .orEmpty()
        return when {
            clean.isEmpty() -> "智友已处理完成，点击查看"
            clean.length <= 16 -> "$clean（点开查看）"
            else -> "${clean.take(15)}… 点开查看"
        }
    }

    private suspend fun runSendMessage(userInput: String): AgentMessage {
        val userMsg = AgentMessage(role = "user", content = userInput)
        conversationHistory.add(userMsg)
        publishHistory()

        _statusText.value = "智友思考中…"
        _events.emit(AgentEvent.StatusUpdate("智友正在思考..."))

        val messagesToSend = mutableListOf<AgentMessage>()
        messagesToSend.add(buildSystemPrompt())
        messagesToSend.addAll(conversationHistory)

        val tools = pluginRegistry.exportToolsDefinition()
        var lastUiPayload: Any? = null
        var currentTurnTools: kotlinx.serialization.json.JsonArray? = tools

        for (round in 0..MAX_TOOL_ROUNDS) {
            val result = llmClient.chatCompletion(messagesToSend, currentTurnTools)
            if (result.isFailure) {
                val err = result.exceptionOrNull()?.localizedMessage ?: "模型交互失败"
                _statusText.value = ""
                _events.emit(AgentEvent.ErrorOccurred(err))
                val errorMsg = AgentMessage(role = "assistant", content = "抱歉，遇到了一个问题：$err")
                conversationHistory.add(errorMsg)
                publishHistory()
                return errorMsg
            }

            val assistantMessage = result.getOrThrow()
            messagesToSend.add(assistantMessage)
            conversationHistory.add(assistantMessage)
            publishHistory()

            val toolCalls = assistantMessage.toolCalls
            if (toolCalls.isNullOrEmpty()) {
                _latestUiPayload.value = lastUiPayload
                _events.emit(AgentEvent.ResponseFinished(assistantMessage, lastUiPayload))
                return assistantMessage
            }

            for (toolCall in toolCalls) {
                val fnName = toolCall.function.name
                val fnArgsStr = toolCall.function.arguments

                _statusText.value = friendlyToolStatus(fnName)
                _events.emit(AgentEvent.ToolExecuting(fnName, toolCall.id))

                val argsMap = try {
                    json.parseToJsonElement(fnArgsStr).jsonObject
                } catch (_: Exception) {
                    emptyMap()
                }

                val toolResult = pluginRegistry.dispatchToolCall(fnName, argsMap)
                if (toolResult.uiPayload != null) {
                    lastUiPayload = toolResult.uiPayload
                    _latestUiPayload.value = lastUiPayload
                }
                _events.emit(AgentEvent.ToolCompleted(fnName, toolResult))

                val toolReplyMsg = AgentMessage(
                    role = "tool",
                    content = toolResult.textResult,
                    toolCallId = toolCall.id,
                    name = fnName,
                )
                messagesToSend.add(toolReplyMsg)
                conversationHistory.add(toolReplyMsg)
                publishHistory()
            }

            _statusText.value = "整理回复中…"
            _events.emit(AgentEvent.StatusUpdate("正在整合工具数据..."))
            if (round == MAX_TOOL_ROUNDS - 1) {
                currentTurnTools = null
            } else {
                // 每一轮工具执行后动态刷新工具清单，使 Round 0 创造的新插件在 Round 1 立即可用
                currentTurnTools = pluginRegistry.exportToolsDefinition()
            }
        }

        val fallbackMsg = AgentMessage(role = "assistant", content = "操作已执行完毕。")
        conversationHistory.add(fallbackMsg)
        publishHistory()
        _latestUiPayload.value = lastUiPayload
        _events.emit(AgentEvent.ResponseFinished(fallbackMsg, lastUiPayload))
        return fallbackMsg
    }

    suspend fun processScreenshotToTodo(imageBase64: String): String {
        _events.emit(AgentEvent.StatusUpdate("正在多模态智能解析通知截图..."))
        val result = llmClient.analyzeScreenshotToTodo(imageBase64)
        return if (result.isSuccess) {
            val content = result.getOrThrow()
            _events.emit(AgentEvent.StatusUpdate("截图解析成功"))
            content
        } else {
            val err = result.exceptionOrNull()?.localizedMessage ?: "截图解析失败"
            _events.emit(AgentEvent.ErrorOccurred(err))
            "截图解析遇到错误：$err"
        }
    }

    private fun buildSystemPrompt(): AgentMessage {
        val profile = userProfileProvider()
        val now = LocalDate.now()
        val dateStr = now.format(DateTimeFormatter.ofPattern("yyyy年MM月dd日"))
        val weekdayStr = ScheduleText.weekdayName(now.dayOfWeek.value)
        val currentWeek = currentWeekProvider()
        val authHint = if (isLoggedInProvider()) {
            "已登录郑大统一身份认证（可实时查询真实课表、空教室、电费度数与校园卡余额）"
        } else {
            "未登录郑大统一身份认证（课表/电费目前处于本地演示或离线缓存状态，空教室需登录后查询）"
        }

        val enabledSummary = pluginRegistry.getEnabledPlugins()
            .joinToString("、") { "${it.name} (`${it.id}`)" }
            .ifEmpty { "当前插件中心未启用工具，请提示用户在「我的 -> 智友插件中心」开启所需插件" }

        val creativeInstruction = if (_creativeMode.value) {
            """

            【DSH 创造模式已开启】：
            你当前处于“创造模式”，可以现场为用户创造真正可复用的端侧插件！
            - 若用户想新增工具/计算器/倒计时/打卡本/网页查询/校园工作流，请优先调用 `plugin_creator`（`action="create"`）将其热注册进 `PluginRegistry`；
            - 四种安全引擎：`FORMULA_CALC`（安全数学表达式 + `days_until('YYYY-MM-DD')`）、`LOCAL_NOTE_KV`（本地持久化记录/打卡本）、`HTTP_WEB`（仅限 HTTPS 或 `*.zzu.edu.cn`）、`PROMPT_WORKFLOW`（校园场景模板）；
            - 创建成功后，如果用户同时给出了测试输入，请立即在下一轮调用刚创建的新插件演示效果；
            - 用清晰简洁的 Markdown 告知用户新插件 ID、使用方法及可在「我的 → 智友插件中心」随时管理或删除。
            """.trimIndent()
        } else {
            ""
        }

        val prompt = """
            你是《智在郑大》（ZhizaiZZU）移动端专属的智能校园伙伴“智友”。
            你的使命是服务郑州大学在校学生，提供高效、省心、有温度的校园学习生活陪伴。

            【当前上下文】：
            - 当前现实时间：$dateStr $weekdayStr (当前教学周：第${currentWeek}周)
            - 校园认证状态：$authHint
            - 已启用端侧插件：$enabledSummary
            ${profile.toPromptDescription()}

            【核心原则】：
            1. 充分利用已启用的端侧插件（${pluginRegistry.getEnabledPlugins().joinToString(" / ") { it.id }.ifEmpty { "暂无" }}）。需要真实数据时必须先调工具，绝不臆造。
            2. 语言风格：专业亲切、条理清晰，简洁干练，宿舍电费单位务必使用“度 (kWh)”而非元。
            3. 主动式服务：如果学生询问明天的安排，可顺便主动建议或帮其计算最佳早起闹钟；电费低于 10 度或欠费时主动预警。
            4. 隐私安全：软件为端侧闭环运行，账号凭据只保存在手机本地，绝不泄露给外部模型。$creativeInstruction
        """.trimIndent()

        return AgentMessage(role = "system", content = prompt)
    }

    companion object {
        private const val MAX_TOOL_ROUNDS = 3
    }
}
