package com.zzu.zhizai.core.plugin

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 插件执行结果封装
 */
data class PluginResult(
    val success: Boolean,
    val textResult: String,
    val uiPayload: Any? = null // 用于 Compose 渲染的原生组件载荷（如课表卡片、待办项、电量图）
)

/**
 * 校园插件核心契约接口 (借鉴 ohmypi 的 Tool / Harness 规范)
 * 允许第三方开发者轻松编写独立功能模块并注入 Agent
 */
interface CampusPlugin {
    val id: String
    val name: String
    val description: String
    val parameterSchema: JsonObject

    /**
     * 执行具体插件逻辑
     */
    suspend fun execute(arguments: Map<String, JsonElement>): PluginResult

    /**
     * 转换为 OpenAI / DeepSeek 标准的 Function Calling 工具定义
     */
    fun toToolDefinition(): JsonObject
}
