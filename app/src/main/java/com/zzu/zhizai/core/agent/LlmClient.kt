package com.zzu.zhizai.core.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 大模型 API 客户端 (端侧直连云端，零自建中转服务器)
 * 兼容 DeepSeek / OpenAI / 通义千问等所有标准兼容格式 API
 */
class LlmClient(
    private var baseUrl: String = "https://api.deepseek.com/v1",
    private var apiKey: String = "",
    private var model: String = "deepseek-chat"
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun updateConfig(newBaseUrl: String, newApiKey: String, newModel: String) {
        if (newBaseUrl.isNotBlank()) baseUrl = newBaseUrl.trim().trimEnd('/')
        apiKey = newApiKey.trim()
        if (newModel.isNotBlank()) model = newModel.trim()
    }

    fun currentBaseUrl(): String = baseUrl
    fun currentApiKey(): String = apiKey
    fun currentModel(): String = model

    fun isConfigured(): Boolean = apiKey.isNotBlank()

    /**
     * 发起多轮对话或工具调用决策
     */
    suspend fun chatCompletion(
        messages: List<AgentMessage>,
        tools: JsonArray? = null
    ): Result<AgentMessage> = withContext(Dispatchers.IO) {
        try {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("尚未配置大模型 API Key，请在设置中配置（默认支持 DeepSeek）"))
            }

            val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"

            val bodyJson = buildJsonObject {
                put("model", model)
                putJsonArray("messages") {
                    messages.forEach { msg ->
                        addJsonObject {
                            put("role", msg.role)
                            put("content", msg.content)
                            if (msg.toolCallId != null) {
                                put("tool_call_id", msg.toolCallId)
                            }
                            if (msg.name != null) {
                                put("name", msg.name)
                            }
                            if (msg.toolCalls != null) {
                                putJsonArray("tool_calls") {
                                    msg.toolCalls.forEach { tc ->
                                        addJsonObject {
                                            put("id", tc.id)
                                            put("type", tc.type)
                                            putJsonObject("function") {
                                                put("name", tc.function.name)
                                                put("arguments", tc.function.arguments)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (tools != null && tools.isNotEmpty()) {
                    put("tools", tools)
                    put("tool_choice", "auto")
                }
                put("temperature", 0.5)
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val responseStr = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("API 请求失败 (${response.code}): $responseStr"))
                }

                val root = json.parseToJsonElement(responseStr).jsonObject
                val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                val messageObj = choice?.get("message")?.jsonObject
                    ?: return@withContext Result.failure(Exception("无法解析模型返回的消息结构"))

                val role = messageObj["role"]?.jsonPrimitive?.content ?: "assistant"
                val content = messageObj["content"]?.jsonPrimitive?.content ?: ""

                val toolCallsList = messageObj["tool_calls"]?.jsonArray?.map { tcElem ->
                    val tc = tcElem.jsonObject
                    val id = tc["id"]?.jsonPrimitive?.content ?: ""
                    val fn = tc["function"]?.jsonObject
                    val fnName = fn?.get("name")?.jsonPrimitive?.content ?: ""
                    val fnArgs = fn?.get("arguments")?.jsonPrimitive?.content ?: "{}"
                    ToolCall(id = id, function = FunctionCall(name = fnName, arguments = fnArgs))
                }

                Result.success(
                    AgentMessage(
                        role = role,
                        content = content,
                        toolCalls = if (toolCallsList.isNullOrEmpty()) null else toolCallsList
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class ParsedTodoDraft(
        val title: String,
        val deadlineText: String,
        val category: String,
        val content: String,
    )

    /**
     * 多模态视觉解析：微信/QQ群聊截图提取结构化待办事项 (Vision-to-Todo)
     */
    suspend fun analyzeScreenshotToTodoStructured(
        imageBase64: String,
        mimeType: String = "image/jpeg",
    ): Result<ParsedTodoDraft> = withContext(Dispatchers.IO) {
        try {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("尚未配置大模型 API Key，请先在「我的」设置中填入"))
            }

            val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"

            val prompt = """
                你是一个专门服务高校学生的智能秘书。请分析这张来自微信/QQ群聊、班级通知或教务公告的截图。
                请提取截图里最核心、最紧急的一条行动待办，并严格仅返回一个 JSON 对象（不要额外解释）：
                {
                  "title": "简短明确的任务标题（不超过24字）",
                  "deadlineText": "截止时间描述，例如 周五 23:59 或 11月15日 18:00，无明确时间填 近期",
                  "category": "只能从 课程作业 / 考试复习 / 缴费充值 / 竞赛活动 / 日常 中选一个",
                  "content": "核心要求、提交方式、地点或注意事项简述"
                }
            """.trimIndent()

            val bodyJson = buildJsonObject {
                put("model", model)
                putJsonArray("messages") {
                    addJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            addJsonObject {
                                put("type", "text")
                                put("text", prompt)
                            }
                            addJsonObject {
                                put("type", "image_url")
                                putJsonObject("image_url") {
                                    put("url", "data:$mimeType;base64,$imageBase64")
                                }
                            }
                        }
                    }
                }
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val responseStr = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("截图视觉解析失败 (${response.code}): ${responseStr.take(200)}"))
                }

                val root = json.parseToJsonElement(responseStr).jsonObject
                val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject
                    ?.get("content")?.jsonPrimitive?.content ?: ""

                val draft = parseTodoDraftFromResponse(content)
                    ?: return@withContext Result.failure(Exception("模型未返回可识别的待办 JSON：$content"))

                Result.success(draft)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 多模态视觉解析：可读文本摘要格式
     */
    suspend fun analyzeScreenshotToTodo(
        imageBase64: String,
        mimeType: String = "image/jpeg",
    ): Result<String> {
        val res = analyzeScreenshotToTodoStructured(imageBase64, mimeType)
        return res.map { d ->
            "📌 任务：${d.title}\n⏰ 截止：${d.deadlineText}\n🏷️ 分类：${d.category}\n📝 说明：${d.content}"
        }
    }

    /**
     * 基于官网公告正文生成一句话干货 AI 摘要
     */
    suspend fun summarizeCampusNews(
        title: String,
        department: String,
        bodyText: String,
    ): Result<String> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("尚未配置大模型 API Key"))
        }
        val prompt = """
            请帮郑州大学在校生提炼下面这篇官方通知的核心干货，用 1~2 句话输出，重点包含：谁能参加/申请、关键截止日期、提交方式或核心要点（不超过 75 字，不要客套前缀）。

            标题：$title
            来源：$department
            正文：
            ${bodyText.take(1800)}
        """.trimIndent()
        return chatCompletion(listOf(AgentMessage(role = "user", content = prompt)))
            .map { it.content.trim() }
    }

    /**
     * 从官网公告正文提取结构化待办草稿（新闻转待办）
     */
    suspend fun analyzeNewsTextToTodoStructured(
        title: String,
        url: String,
        bodyText: String,
    ): Result<ParsedTodoDraft> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("尚未配置大模型 API Key"))
        }
        val prompt = """
            你是一个服务郑州大学学生的智能助手。请阅读以下官网通知，抽取一条可执行的个人待办，严格仅输出 JSON 对象（不要额外解释）：
            {
              "title": "简短行动标题（不超过24字）",
              "deadlineText": "报名/提交截止时间，无明确截止填 请看通知原文",
              "category": "只能从 课程作业 / 考试复习 / 缴费充值 / 竞赛活动 / 日常 中选一个",
              "content": "申报条件、交材料方式/地点及重点提示"
            }

            标题：$title
            原文：$url
            正文：
            ${bodyText.take(2000)}
        """.trimIndent()

        val result = chatCompletion(listOf(AgentMessage(role = "user", content = prompt)))
        return result.fold(
            onSuccess = { msg ->
                val draft = parseTodoDraftFromResponse(msg.content)
                    ?: return Result.failure(Exception("模型返回待办 JSON 无法解析：${msg.content.take(120)}"))
                Result.success(draft)
            },
            onFailure = { Result.failure(it) },
        )
    }

    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parseTodoDraftFromResponse(raw: String): ParsedTodoDraft? {
            val cleaned = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val candidate = Regex("\\{[\\s\\S]*\\}").find(cleaned)?.value ?: cleaned
            return try {
                val obj = lenientJson.parseToJsonElement(candidate).jsonObject
                val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (title.isEmpty()) return null
                val deadline = obj["deadlineText"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { "近期" }
                val category = obj["category"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { "日常" }
                val content = obj["content"]?.jsonPrimitive?.content?.trim().orEmpty()
                ParsedTodoDraft(title = title, deadlineText = deadline, category = category, content = content)
            } catch (_: Exception) {
                null
            }
        }
    }
}
