package com.zzu.zhizai.core.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
 * 大模型 API 客户端（端侧直连云端，零自建中转服务器）。
 * 统一兼容 OpenAI Chat Completions（DeepSeek / 通义千问 / Kimi / GLM / 硅基流动 / OpenAI 等）、
 * Anthropic Messages 以及 Google Gemini 三种主流协议与模型目录拉取。
 */
class LlmClient(
    private var baseUrl: String = "https://api.deepseek.com/v1",
    private var apiKey: String = "",
    private var model: String = "deepseek-chat",
    private var protocol: LlmProtocol = LlmProtocol.OPENAI_CHAT,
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

    private val _isConfiguredFlow = MutableStateFlow(apiKey.isNotBlank())
    val isConfiguredFlow: StateFlow<Boolean> = _isConfiguredFlow.asStateFlow()

    fun updateConfig(
        newBaseUrl: String,
        newApiKey: String,
        newModel: String,
        newProtocol: LlmProtocol = protocol,
    ) {
        if (newBaseUrl.isNotBlank()) baseUrl = newBaseUrl.trim().trimEnd('/')
        apiKey = newApiKey.trim()
        if (newModel.isNotBlank()) model = newModel.trim()
        protocol = newProtocol
        _isConfiguredFlow.value = apiKey.isNotBlank()
    }

    fun currentBaseUrl(): String = baseUrl
    fun currentApiKey(): String = apiKey
    fun currentModel(): String = model
    fun currentProtocol(): LlmProtocol = protocol

    fun isConfigured(): Boolean = apiKey.isNotBlank()

    /**
     * 发起多轮对话或工具调用决策
     */
    suspend fun chatCompletion(
        messages: List<AgentMessage>,
        tools: JsonArray? = null,
    ): Result<AgentMessage> = withContext(Dispatchers.IO) {
        try {
            if (!isConfigured()) {
                return@withContext Result.failure(
                    IllegalStateException("尚未配置大模型 API Key，请在「我的 -> 大模型 API 引擎」中配置（默认推荐 DeepSeek）"),
                )
            }

            when (protocol) {
                LlmProtocol.OPENAI_CHAT -> callOpenAiChat(messages, tools)
                LlmProtocol.ANTHROPIC_MESSAGES -> callAnthropicMessages(messages, tools)
                LlmProtocol.GOOGLE_GEMINI -> callGeminiGenerateContent(messages, tools)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun callOpenAiChat(
        messages: List<AgentMessage>,
        tools: JsonArray?,
    ): Result<AgentMessage> {
        val url = resolveChatUrl(baseUrl, LlmProtocol.OPENAI_CHAT, model)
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
                        if (!msg.toolCalls.isNullOrEmpty()) {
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
            if (supportsTemperature(model)) {
                put("temperature", 0.5)
            }
        }

        val responseStr = executeJsonPost(
            url = url,
            headers = authHeaders(LlmProtocol.OPENAI_CHAT, apiKey),
            bodyJson = bodyJson,
        ).getOrElse { return Result.failure(it) }

        val root = json.parseToJsonElement(responseStr).jsonObject
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
        val messageObj = choice?.get("message")?.jsonObject
            ?: return Result.failure(Exception("无法解析模型返回的消息结构"))

        val role = messageObj["role"]?.jsonPrimitive?.contentOrNull ?: "assistant"
        val contentElem = messageObj["content"]
        val content = if (contentElem == null || contentElem is JsonNull) {
            ""
        } else {
            contentElem.jsonPrimitive.contentOrNull ?: ""
        }

        val toolCallsList = messageObj["tool_calls"]?.jsonArray?.mapNotNull { tcElem ->
            val tc = tcElem.jsonObject
            val fn = tc["function"]?.jsonObject ?: return@mapNotNull null
            val fnName = fn["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val fnArgs = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
            val id = tc["id"]?.jsonPrimitive?.contentOrNull ?: "call_${fnName}_${System.nanoTime()}"
            ToolCall(id = id, function = FunctionCall(name = fnName, arguments = fnArgs))
        }

        return Result.success(
            AgentMessage(
                role = role,
                content = content,
                toolCalls = toolCallsList?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    private fun callAnthropicMessages(
        messages: List<AgentMessage>,
        tools: JsonArray?,
    ): Result<AgentMessage> {
        val url = resolveChatUrl(baseUrl, LlmProtocol.ANTHROPIC_MESSAGES, model)
        val systemText = messages
            .filter { it.role == "system" }
            .joinToString("\n\n") { it.content.trim() }
            .trim()

        val convertedMessages = buildAnthropicMessages(messages)
        val convertedTools = convertToolsToAnthropic(tools)

        val bodyJson = buildJsonObject {
            put("model", model)
            put("max_tokens", 2048)
            if (systemText.isNotBlank()) {
                put("system", systemText)
            }
            put("messages", convertedMessages)
            if (convertedTools.isNotEmpty()) {
                put("tools", convertedTools)
            }
        }

        val responseStr = executeJsonPost(
            url = url,
            headers = authHeaders(LlmProtocol.ANTHROPIC_MESSAGES, apiKey),
            bodyJson = bodyJson,
        ).getOrElse { return Result.failure(it) }

        val root = json.parseToJsonElement(responseStr).jsonObject
        val contentArr = root["content"]?.jsonArray
            ?: return Result.failure(Exception("无法解析 Anthropic 返回的内容结构"))

        val textParts = mutableListOf<String>()
        val toolCalls = mutableListOf<ToolCall>()
        contentArr.forEachIndexed { index, elem ->
            val block = elem.jsonObject
            when (block["type"]?.jsonPrimitive?.contentOrNull) {
                "text" -> {
                    val t = block["text"]?.jsonPrimitive?.contentOrNull
                    if (!t.isNullOrEmpty()) textParts += t
                }
                "tool_use" -> {
                    val id = block["id"]?.jsonPrimitive?.contentOrNull ?: "toolu_$index"
                    val name = block["name"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
                    val inputObj = block["input"]?.toString() ?: "{}"
                    toolCalls += ToolCall(
                        id = id,
                        function = FunctionCall(name = name, arguments = inputObj),
                    )
                }
            }
        }

        return Result.success(
            AgentMessage(
                role = "assistant",
                content = textParts.joinToString(""),
                toolCalls = toolCalls.takeIf { it.isNotEmpty() },
            ),
        )
    }

    private fun callGeminiGenerateContent(
        messages: List<AgentMessage>,
        tools: JsonArray?,
    ): Result<AgentMessage> {
        val url = resolveChatUrl(baseUrl, LlmProtocol.GOOGLE_GEMINI, model)
        val systemText = messages
            .filter { it.role == "system" }
            .joinToString("\n\n") { it.content.trim() }
            .trim()

        val contents = buildGeminiContents(messages)
        val declarations = convertToolsToGemini(tools)

        val bodyJson = buildJsonObject {
            if (systemText.isNotBlank()) {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        addJsonObject { put("text", systemText) }
                    }
                }
            }
            put("contents", contents)
            if (declarations.isNotEmpty()) {
                putJsonArray("tools") {
                    addJsonObject {
                        put("functionDeclarations", declarations)
                    }
                }
            }
        }

        val responseStr = executeJsonPost(
            url = url,
            headers = authHeaders(LlmProtocol.GOOGLE_GEMINI, apiKey),
            bodyJson = bodyJson,
        ).getOrElse { return Result.failure(it) }

        val root = json.parseToJsonElement(responseStr).jsonObject
        val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?: return Result.failure(Exception("无法解析 Gemini 返回的候选内容"))

        val textParts = mutableListOf<String>()
        val toolCalls = mutableListOf<ToolCall>()
        parts.forEachIndexed { idx, elem ->
            val part = elem.jsonObject
            part["text"]?.jsonPrimitive?.contentOrNull?.let { t ->
                if (t.isNotEmpty()) textParts += t
            }
            part["functionCall"]?.jsonObject?.let { fc ->
                val name = fc["name"]?.jsonPrimitive?.contentOrNull ?: return@let
                val argsJson = fc["args"]?.toString() ?: "{}"
                toolCalls += ToolCall(
                    id = "gemini_${idx}_$name",
                    function = FunctionCall(name = name, arguments = argsJson),
                )
            }
        }

        return Result.success(
            AgentMessage(
                role = "assistant",
                content = textParts.joinToString(""),
                toolCalls = toolCalls.takeIf { it.isNotEmpty() },
            ),
        )
    }

    /**
     * 拉取当前或草稿提供商的 `/models` 可用模型目录（对应 Harness「获取可用模型」）。
     */
    suspend fun fetchAvailableModels(
        targetBaseUrl: String = baseUrl,
        targetApiKey: String = apiKey,
        targetProtocol: LlmProtocol = protocol,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = targetBaseUrl.trim().trimEnd('/')
            val cleanKey = targetApiKey.trim()
            if (cleanBase.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("请先填写 API 地址"))
            }
            if (cleanKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("请先填写 API 密钥"))
            }

            val url = resolveModelsUrl(cleanBase, targetProtocol)
            val raw = executeJsonGet(
                url = url,
                headers = authHeaders(targetProtocol, cleanKey),
            ).getOrElse { return@withContext Result.failure(it) }

            val models = parseModelsResponse(raw, targetProtocol)
            if (models.isEmpty()) {
                Result.failure(Exception("接口未返回可用模型列表，可手动点击「+ 添加模型」"))
            } else {
                Result.success(models)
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

            val url = resolveChatUrl(baseUrl, protocol, model)
            val bodyJson = buildVisionBody(protocol, model, prompt, imageBase64, mimeType)

            val responseStr = executeJsonPost(
                url = url,
                headers = authHeaders(protocol, apiKey),
                bodyJson = bodyJson,
            ).getOrElse {
                val msg = it.message ?: "请检查网络或视觉模型支持"
                return@withContext Result.failure(Exception("截图视觉解析失败：${msg.take(200)}"))
            }

            val content = extractTextFromResponse(responseStr, protocol)
            val draft = parseTodoDraftFromResponse(content)
                ?: return@withContext Result.failure(Exception("模型未返回可识别的待办 JSON：${content.take(120)}"))

            Result.success(draft)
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

    private fun executeJsonPost(
        url: String,
        headers: Map<String, String>,
        bodyJson: JsonObject,
    ): Result<String> {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        val request = builder
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val responseStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return Result.failure(Exception("API 请求失败 (${response.code}): ${responseStr.take(240)}"))
            }
            return Result.success(responseStr)
        }
    }

    private fun executeJsonGet(
        url: String,
        headers: Map<String, String>,
    ): Result<String> {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        val request = builder.build()

        client.newCall(request).execute().use { response ->
            val responseStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return Result.failure(Exception("拉取模型目录失败 (${response.code}): ${responseStr.take(200)}"))
            }
            return Result.success(responseStr)
        }
    }

    private fun authHeaders(protocol: LlmProtocol, key: String): Map<String, String> = when (protocol) {
        LlmProtocol.OPENAI_CHAT -> mapOf("Authorization" to "Bearer $key")
        LlmProtocol.ANTHROPIC_MESSAGES -> mapOf(
            "x-api-key" to key,
            "anthropic-version" to "2023-06-01",
        )
        LlmProtocol.GOOGLE_GEMINI -> mapOf("x-goog-api-key" to key)
    }

    private fun buildAnthropicMessages(messages: List<AgentMessage>): JsonArray {
        val nonSystem = messages.filterNot { it.role == "system" }
        return buildJsonArray {
            var idx = 0
            while (idx < nonSystem.size) {
                val msg = nonSystem[idx]
                when (msg.role) {
                    "assistant" -> {
                        addJsonObject {
                            put("role", "assistant")
                            if (msg.toolCalls.isNullOrEmpty()) {
                                put("content", msg.content)
                            } else {
                                putJsonArray("content") {
                                    if (msg.content.isNotBlank()) {
                                        addJsonObject {
                                            put("type", "text")
                                            put("text", msg.content)
                                        }
                                    }
                                    msg.toolCalls.forEach { tc ->
                                        addJsonObject {
                                            put("type", "tool_use")
                                            put("id", tc.id)
                                            put("name", tc.function.name)
                                            put("input", parseJsonObjectOrEmpty(tc.function.arguments))
                                        }
                                    }
                                }
                            }
                        }
                        idx++
                    }

                    "tool" -> {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("content") {
                                while (idx < nonSystem.size && nonSystem[idx].role == "tool") {
                                    val tMsg = nonSystem[idx]
                                    addJsonObject {
                                        put("type", "tool_result")
                                        put("tool_use_id", tMsg.toolCallId ?: "")
                                        put("content", tMsg.content)
                                    }
                                    idx++
                                }
                            }
                        }
                    }

                    else -> {
                        addJsonObject {
                            put("role", "user")
                            put("content", msg.content)
                        }
                        idx++
                    }
                }
            }
        }
    }

    private fun convertToolsToAnthropic(tools: JsonArray?): JsonArray {
        if (tools == null || tools.isEmpty()) return buildJsonArray {}
        return buildJsonArray {
            tools.forEach { elem ->
                val obj = elem.jsonObject
                val fn = obj["function"]?.jsonObject ?: obj
                val name = fn["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val desc = fn["description"]?.jsonPrimitive?.contentOrNull ?: ""
                val schema = fn["parameters"] ?: buildJsonObject { put("type", "object") }
                addJsonObject {
                    put("name", name)
                    put("description", desc)
                    put("input_schema", schema)
                }
            }
        }
    }

    private fun buildGeminiContents(messages: List<AgentMessage>): JsonArray {
        val nonSystem = messages.filterNot { it.role == "system" }
        return buildJsonArray {
            var idx = 0
            while (idx < nonSystem.size) {
                val msg = nonSystem[idx]
                when (msg.role) {
                    "assistant" -> {
                        addJsonObject {
                            put("role", "model")
                            putJsonArray("parts") {
                                if (msg.content.isNotBlank()) {
                                    addJsonObject { put("text", msg.content) }
                                }
                                msg.toolCalls?.forEach { tc ->
                                    addJsonObject {
                                        putJsonObject("functionCall") {
                                            put("name", tc.function.name)
                                            put("args", parseJsonObjectOrEmpty(tc.function.arguments))
                                        }
                                    }
                                }
                            }
                        }
                        idx++
                    }

                    "tool" -> {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("parts") {
                                while (idx < nonSystem.size && nonSystem[idx].role == "tool") {
                                    val tMsg = nonSystem[idx]
                                    addJsonObject {
                                        putJsonObject("functionResponse") {
                                            put("name", tMsg.name ?: "campus_tool")
                                            putJsonObject("response") {
                                                put("result", tMsg.content)
                                            }
                                        }
                                    }
                                    idx++
                                }
                            }
                        }
                    }

                    else -> {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("parts") {
                                addJsonObject { put("text", msg.content) }
                            }
                        }
                        idx++
                    }
                }
            }
        }
    }

    private fun convertToolsToGemini(tools: JsonArray?): JsonArray {
        if (tools == null || tools.isEmpty()) return buildJsonArray {}
        return buildJsonArray {
            tools.forEach { elem ->
                val obj = elem.jsonObject
                val fn = obj["function"]?.jsonObject ?: obj
                val name = fn["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val desc = fn["description"]?.jsonPrimitive?.contentOrNull ?: ""
                val params = fn["parameters"]
                addJsonObject {
                    put("name", name)
                    put("description", desc)
                    if (params != null) {
                        put("parameters", params)
                    }
                }
            }
        }
    }

    private fun buildVisionBody(
        protocol: LlmProtocol,
        model: String,
        prompt: String,
        imageBase64: String,
        mimeType: String,
    ): JsonObject = when (protocol) {
        LlmProtocol.OPENAI_CHAT -> buildJsonObject {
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

        LlmProtocol.ANTHROPIC_MESSAGES -> buildJsonObject {
            put("model", model)
            put("max_tokens", 1024)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "image")
                            putJsonObject("source") {
                                put("type", "base64")
                                put("media_type", mimeType)
                                put("data", imageBase64)
                            }
                        }
                        addJsonObject {
                            put("type", "text")
                            put("text", prompt)
                        }
                    }
                }
            }
        }

        LlmProtocol.GOOGLE_GEMINI -> buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        addJsonObject { put("text", prompt) }
                        addJsonObject {
                            putJsonObject("inlineData") {
                                put("mimeType", mimeType)
                                put("data", imageBase64)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun extractTextFromResponse(responseStr: String, protocol: LlmProtocol): String {
        val root = json.parseToJsonElement(responseStr).jsonObject
        return when (protocol) {
            LlmProtocol.OPENAI_CHAT -> root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()

            LlmProtocol.ANTHROPIC_MESSAGES -> root["content"]?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
                .orEmpty()

            LlmProtocol.GOOGLE_GEMINI -> root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
                .orEmpty()
        }
    }

    private fun parseJsonObjectOrEmpty(rawArgs: String): JsonObject = try {
        lenientJson.parseToJsonElement(rawArgs.ifBlank { "{}" }).jsonObject
    } catch (_: Exception) {
        buildJsonObject {}
    }

    private fun supportsTemperature(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return !lower.startsWith("o1") &&
            !lower.startsWith("o3") &&
            !lower.startsWith("o4") &&
            !lower.startsWith("gpt-5") &&
            !lower.contains("reasoner")
    }

    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        internal fun resolveChatUrl(baseUrl: String, protocol: LlmProtocol, model: String): String {
            val clean = baseUrl.trim().trimEnd('/')
            return when (protocol) {
                LlmProtocol.OPENAI_CHAT ->
                    if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
                LlmProtocol.ANTHROPIC_MESSAGES ->
                    if (clean.endsWith("/messages")) clean else "$clean/messages"
                LlmProtocol.GOOGLE_GEMINI ->
                    if (clean.contains(":generateContent")) clean else "$clean/models/$model:generateContent"
            }
        }

        internal fun resolveModelsUrl(baseUrl: String, protocol: LlmProtocol): String {
            val clean = baseUrl.trim().trimEnd('/')
            return when (protocol) {
                LlmProtocol.OPENAI_CHAT ->
                    if (clean.endsWith("/chat/completions")) {
                        clean.removeSuffix("/chat/completions") + "/models"
                    } else {
                        "$clean/models"
                    }
                LlmProtocol.ANTHROPIC_MESSAGES ->
                    if (clean.endsWith("/messages")) {
                        clean.removeSuffix("/messages") + "/models"
                    } else {
                        "$clean/models"
                    }
                LlmProtocol.GOOGLE_GEMINI -> "$clean/models"
            }
        }

        fun parseModelsResponse(raw: String, protocol: LlmProtocol): List<String> = try {
            val root = lenientJson.parseToJsonElement(raw).jsonObject
            when (protocol) {
                LlmProtocol.OPENAI_CHAT, LlmProtocol.ANTHROPIC_MESSAGES -> {
                    val data = root["data"]?.jsonArray ?: return emptyList()
                    data.mapNotNull { elem ->
                        elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    }.distinct()
                }
                LlmProtocol.GOOGLE_GEMINI -> {
                    val models = root["models"]?.jsonArray ?: return emptyList()
                    models.mapNotNull { elem ->
                        val obj = elem.jsonObject
                        val methods = obj["supportedGenerationMethods"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        if (methods != null && "generateContent" !in methods) return@mapNotNull null
                        obj["name"]?.jsonPrimitive?.contentOrNull
                            ?.removePrefix("models/")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    }.distinct()
                }
            }
        } catch (_: Exception) {
            emptyList()
        }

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
