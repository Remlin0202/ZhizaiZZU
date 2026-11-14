package com.zzu.zhizai.core.agent

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.PluginResult
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
 * 支持最多 3 轮工具串联调用、真实当前教学周与学号认证状态上下文。
 */
class AgentEngine(
    private val llmClient: LlmClient,
    private val pluginRegistry: PluginRegistry,
    private val userProfileProvider: () -> UserProfile,
    private val currentWeekProvider: () -> Int = { 5 },
    private val isLoggedInProvider: () -> Boolean = { false },
) {
    private val conversationHistory = mutableListOf<AgentMessage>()
    private val _events = MutableSharedFlow<AgentEvent>()
    val events: Flow<AgentEvent> = _events

    /** 是否正在思考（驱动悬浮小球「灵犀」的思考动画） */
    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun clearHistory() {
        conversationHistory.clear()
    }

    fun getHistory(): List<AgentMessage> = conversationHistory.toList()

    /**
     * 发送用户消息并推进 Agent 思考与多轮工具调用循环
     */
    suspend fun sendMessage(userInput: String): AgentMessage {
        _isThinking.value = true
        try {
            return runSendMessage(userInput)
        } finally {
            _isThinking.value = false
        }
    }

    private suspend fun runSendMessage(userInput: String): AgentMessage {
        val userMsg = AgentMessage(role = "user", content = userInput)
        conversationHistory.add(userMsg)

        _events.emit(AgentEvent.StatusUpdate("灵犀管家正在思考..."))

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
                _events.emit(AgentEvent.ErrorOccurred(err))
                val errorMsg = AgentMessage(role = "assistant", content = "抱歉，遇到了一个问题：$err")
                conversationHistory.add(errorMsg)
                return errorMsg
            }

            val assistantMessage = result.getOrThrow()
            messagesToSend.add(assistantMessage)
            conversationHistory.add(assistantMessage)

            val toolCalls = assistantMessage.toolCalls
            if (toolCalls.isNullOrEmpty()) {
                _events.emit(AgentEvent.ResponseFinished(assistantMessage, lastUiPayload))
                return assistantMessage
            }

            for (toolCall in toolCalls) {
                val fnName = toolCall.function.name
                val fnArgsStr = toolCall.function.arguments

                _events.emit(AgentEvent.ToolExecuting(fnName, toolCall.id))

                val argsMap = try {
                    json.parseToJsonElement(fnArgsStr).jsonObject
                } catch (_: Exception) {
                    emptyMap()
                }

                val toolResult = pluginRegistry.dispatchToolCall(fnName, argsMap)
                if (toolResult.uiPayload != null) {
                    lastUiPayload = toolResult.uiPayload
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
            }

            _events.emit(AgentEvent.StatusUpdate("正在整合工具数据..."))
            if (round == MAX_TOOL_ROUNDS - 1) {
                currentTurnTools = null
            }
        }

        val fallbackMsg = AgentMessage(role = "assistant", content = "操作已执行完毕。")
        conversationHistory.add(fallbackMsg)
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

        val prompt = """
            你是《智在郑大》（ZhizaiZZU）移动端专属的智能校园管家“灵犀”。
            你的使命是服务郑州大学在校学生，提供高效、省心、有温度的校园学习生活陪伴。

            【当前上下文】：
            - 当前现实时间：$dateStr $weekdayStr (当前教学周：第${currentWeek}周)
            - 校园认证状态：$authHint
            ${profile.toPromptDescription()}

            【核心原则】：
            1. 充分利用已注册插件：查课表 (`query_schedule`)、查空教室 (`query_empty_classrooms`)、自适应闹钟 (`set_adaptive_alarm`)、待办管理 (`manage_todos`)、宿舍电费与校园卡 (`query_dorm_electricity`)、官网资讯画像雷达 (`query_campus_radar`)。需要真实数据时必须先调工具，绝不臆造。
            2. 语言风格：专业亲切、条理清晰，善用 emoji 和列表，宿舍电费单位务必使用“度 (kWh)”而非元。
            3. 主动式服务：如果学生询问明天的安排，可顺便主动建议或帮其计算最佳早起闹钟；电费低于 10 度或欠费时主动预警。
            4. 隐私安全：软件为端侧闭环运行，账号凭据只保存在手机本地，绝不泄露给外部模型。
        """.trimIndent()

        return AgentMessage(role = "system", content = prompt)
    }

    companion object {
        private const val MAX_TOOL_ROUNDS = 3
    }
}
