package com.zzu.zhizai.core.agent

/**
 * 大模型 API 通讯协议枚举，对齐 Harness 提供商目录与自定义网关模式。
 */
enum class LlmProtocol(val id: String, val displayName: String) {
    OPENAI_CHAT("openai-completions", "OpenAI Chat Completions"),
    ANTHROPIC_MESSAGES("anthropic-messages", "Anthropic Messages"),
    GOOGLE_GEMINI("google-gemini", "Google Gemini");

    companion object {
        fun fromId(id: String?): LlmProtocol =
            entries.firstOrNull { it.id == id } ?: OPENAI_CHAT
    }
}

data class LlmProviderSpec(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val protocol: LlmProtocol,
    val defaultModel: String,
    val recommendedModels: List<String>,
    val keyHint: String,
)

/**
 * 内置第三方模型提供商目录：默认优先 DeepSeek，同步主流最新主力模型，支持后续动态拉取 `/models`。
 */
object LlmProviderCatalog {

    val providers: List<LlmProviderSpec> = listOf(
        LlmProviderSpec(
            id = "deepseek",
            displayName = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "deepseek-chat",
            recommendedModels = listOf("deepseek-chat", "deepseek-reasoner"),
            keyHint = "填入 DeepSeek API Key（sk-...）",
        ),
        LlmProviderSpec(
            id = "qwen",
            displayName = "阿里云百炼 · 通义千问",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "qwen-plus-latest",
            recommendedModels = listOf("qwen-plus-latest", "qwen-max-latest", "qwen-turbo-latest", "qwen-vl-max-latest"),
            keyHint = "填入百炼 DashScope API Key（sk-...）",
        ),
        LlmProviderSpec(
            id = "kimi",
            displayName = "Kimi · Moonshot",
            baseUrl = "https://api.moonshot.cn/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "kimi-k2-turbo-preview",
            recommendedModels = listOf("kimi-k2-turbo-preview", "kimi-k2-0711-preview", "moonshot-v1-auto"),
            keyHint = "填入 Moonshot API Key（sk-...）",
        ),
        LlmProviderSpec(
            id = "zhipu",
            displayName = "智谱 GLM",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "glm-4.5-air",
            recommendedModels = listOf("glm-4.5-air", "glm-4.5", "glm-4v-flash"),
            keyHint = "填入智谱 BigModel API Key",
        ),
        LlmProviderSpec(
            id = "siliconflow",
            displayName = "SiliconFlow 硅基流动",
            baseUrl = "https://api.siliconflow.cn/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "deepseek-ai/DeepSeek-V3",
            recommendedModels = listOf("deepseek-ai/DeepSeek-V3", "deepseek-ai/DeepSeek-R1", "Qwen/Qwen3-32B"),
            keyHint = "填入 SiliconFlow API Key（sk-...）",
        ),
        LlmProviderSpec(
            id = "volcengine",
            displayName = "火山方舟 · 豆包",
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "deepseek-v3-250324",
            recommendedModels = listOf("deepseek-v3-250324"),
            keyHint = "填入方舟 API Key，可用接入点 ID",
        ),
        LlmProviderSpec(
            id = "openai",
            displayName = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "gpt-5-mini",
            recommendedModels = listOf("gpt-5.4", "gpt-5-mini", "gpt-4.1", "gpt-4.1-mini"),
            keyHint = "填入 OpenAI API Key（sk-...）",
        ),
        LlmProviderSpec(
            id = "anthropic",
            displayName = "Anthropic Claude",
            baseUrl = "https://api.anthropic.com/v1",
            protocol = LlmProtocol.ANTHROPIC_MESSAGES,
            defaultModel = "claude-sonnet-4-5",
            recommendedModels = listOf("claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-1"),
            keyHint = "填入 Anthropic API Key（sk-ant-...）",
        ),
        LlmProviderSpec(
            id = "google",
            displayName = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            protocol = LlmProtocol.GOOGLE_GEMINI,
            defaultModel = "gemini-2.5-flash",
            recommendedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite"),
            keyHint = "填入 Google AI Studio Key（AIza...）",
        ),
        LlmProviderSpec(
            id = "openrouter",
            displayName = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            protocol = LlmProtocol.OPENAI_CHAT,
            defaultModel = "deepseek/deepseek-chat-v3-0324",
            recommendedModels = listOf("deepseek/deepseek-chat-v3-0324", "google/gemini-2.5-flash", "anthropic/claude-sonnet-4.5"),
            keyHint = "填入 OpenRouter Key（sk-or-...）",
        ),
    )

    fun defaultProvider(): LlmProviderSpec = providers.first()

    fun findById(id: String?): LlmProviderSpec? =
        providers.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
}
