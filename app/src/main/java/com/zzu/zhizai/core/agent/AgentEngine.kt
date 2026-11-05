package com.zzu.zhizai.core.agent

import com.zzu.zhizai.core.plugin.PluginRegistry
import com.zzu.zhizai.core.plugin.PluginResult
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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
 * 负责组装提示词上下文、调度 LLM Function Calling、驱动插件执行并整合最终输出
 */
class AgentEngine(
    private val llmClient: LlmClient,
    private val pluginRegistry: PluginRegistry,
    private val userProfileProvider: () -> UserProfile
) {
    private val conversationHistory = mutableListOf<AgentMessage>()
    private val _events = MutableSharedFlow<AgentEvent>()
    val events: Flow<AgentEvent> = _events

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun clearHistory() {
        conversationHistory.clear()
    }

    fun getHistory(): List<AgentMessage> = conversationHistory.toList()

    /**
     * 发送用户消息并推进 Agent 思考与工具调用循环
     */
    suspend fun sendMessage(userInput: String): AgentMessage {
        val userMsg = AgentMessage(role = "user", content = userInput)
        conversationHistory.add(userMsg)

        _events.emit(AgentEvent.StatusUpdate("灵犀管家正在思考..."))

        // 组装完整的 Prompt 对话流（含 System Prompt）
        val messagesToSend = mutableListOf<AgentMessage>()
        messagesToSend.add(buildSystemPrompt())
        messagesToSend.addAll(conversationHistory)

        val tools = pluginRegistry.exportToolsDefinition()

        // 第一次调用模型：由模型决定是直接回复还是调用工具
        val firstResult = llmClient.chatCompletion(messagesToSend, tools)
        if (firstResult.isFailure) {
            val err = firstResult.exceptionOrNull()?.localizedMessage ?: "模型交互失败"
            _events.emit(AgentEvent.ErrorOccurred(err))
            val errorMsg = AgentMessage(role = "assistant", content = "抱歉，遇到了一个问题：$err")
            conversationHistory.add(errorMsg)
            return errorMsg
        }

        val assistantMessage = firstResult.getOrThrow()
        messagesToSend.add(assistantMessage)
        conversationHistory.add(assistantMessage)

        var lastUiPayload: Any? = null

        // 检查模型是否触发了工具调用 (Function Calling / Tools)
        if (!assistantMessage.toolCalls.isNullOrEmpty()) {
            for (toolCall in assistantMessage.toolCalls) {
                val fnName = toolCall.function.name
                val fnArgsStr = toolCall.function.arguments

                _events.emit(AgentEvent.ToolExecuting(fnName, toolCall.id))

                val argsMap = try {
                    json.parseToJsonElement(fnArgsStr).jsonObject
                } catch (e: Exception) {
                    emptyMap()
                }

                // 调度插件中心执行本地能力
                val toolResult = pluginRegistry.dispatchToolCall(fnName, argsMap)
                if (toolResult.uiPayload != null) {
                    lastUiPayload = toolResult.uiPayload
                }
                _events.emit(AgentEvent.ToolCompleted(fnName, toolResult))

                val toolReplyMsg = AgentMessage(
                    role = "tool",
                    content = toolResult.textResult,
                    toolCallId = toolCall.id,
                    name = fnName
                )
                messagesToSend.add(toolReplyMsg)
                conversationHistory.add(toolReplyMsg)
            }

            // 工具执行完成后，让大模型基于工具返回的结果生成最终回答
            _events.emit(AgentEvent.StatusUpdate("正在整合结果..."))
            val secondResult = llmClient.chatCompletion(messagesToSend, tools = null)
            val finalMsg = if (secondResult.isSuccess) {
                secondResult.getOrThrow()
            } else {
                AgentMessage(role = "assistant", content = "工具已执行完毕。")
            }

            conversationHistory.add(finalMsg)
            _events.emit(AgentEvent.ResponseFinished(finalMsg, lastUiPayload))
            return finalMsg
        } else {
            // 没有触发工具，直接完成
            _events.emit(AgentEvent.ResponseFinished(assistantMessage, null))
            return assistantMessage
        }
    }

    /**
     * 处理多模态图片输入（如微信/QQ群聊通知截图一键转待办）
     */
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
        val dayOfWeek = when (now.dayOfWeek.value) {
            1 -> "星期一"; 2 -> "星期二"; 3 -> "星期三"; 4 -> "星期四"
            5 -> "星期五"; 6 -> "星期六"; 7 -> "星期日"; else -> ""
        }

        val prompt = """
            你是《智在郑大》（ZhizaiZZU）移动端专属的智能校园管家“灵犀”。
            你的使命是服务郑州大学在校学生，提供高效、省心、有温度的校园学习生活陪伴。
            
            【当前上下文】：
            - 当前现实时间：$dateStr $dayOfWeek (秋季学期教学周第5周)
            ${profile.toPromptDescription()}
            
            【四大核心原则】：
            1. 充分利用已注册的插件工具：查询课表、自适应闹钟计算、待办管理、宿舍电费、官网资讯画像雷达。需要真实数据时必须主动调用工具，切忌胡编乱造。
            2. 语言风格：专业亲切、条理清晰，善用 emoji 和 Markdown 列表，对学生友善。
            3. 主动式服务：如果用户询问明天的安排，除了回复课表外，主动建议或计算最佳早起动态闹钟。
            4. 隐私安全：软件为纯端侧离线闭环，账号凭据严格保存在手机本地。
        """.trimIndent()

        return AgentMessage(role = "system", content = prompt)
    }
}
