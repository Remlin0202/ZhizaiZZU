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
        if (newBaseUrl.isNotBlank()) baseUrl = newBaseUrl.trimEnd('/')
        if (newApiKey.isNotBlank()) apiKey = newApiKey
        if (newModel.isNotBlank()) model = newModel
    }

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

    /**
     * 多模态视觉解析：微信/QQ群聊截图提取待办事项 (Vision-to-Todo)
     */
    suspend fun analyzeScreenshotToTodo(
        imageBase64: String,
        mimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("尚未配置大模型 API Key"))
            }

            val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"

            val prompt = """
                你是一个专门服务高校学生的智能秘书。请分析这张来自微信/QQ群聊、班级通知或教务公告的截图。
                请从图片文字中提取所有需要执行的作业、打卡、报名、缴费或考试任务。
                
                对于每个任务，提取以下字段：
                1. 任务名称 (title)
                2. 截止时间 (deadlineText, 如'周五23:59'或具体年月日时间)
                3. 分类 (category: 课程作业/考试复习/缴费充值/竞赛活动/日常)
                4. 核心要求简述 (content)
                
                请用易读的列表形式总结输出，并建议用户是否一键存入待办清单。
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
                    return@withContext Result.failure(Exception("截图视觉解析失败 (${response.code}): $responseStr"))
                }

                val root = json.parseToJsonElement(responseStr).jsonObject
                val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject
                    ?.get("content")?.jsonPrimitive?.content ?: ""

                Result.success(content)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
