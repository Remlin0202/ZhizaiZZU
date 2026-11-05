package com.zzu.zhizai.core.plugin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件中心管理器 (基于 ohmypi 的动态工具注册中心)
 * 管理系统内置工具与第三方开发者通过 Harness 模式注入的自定义插件
 */
class PluginRegistry {

    private val plugins = ConcurrentHashMap<String, CampusPlugin>()

    /**
     * 注册插件
     */
    fun register(plugin: CampusPlugin) {
        plugins[plugin.id] = plugin
    }

    /**
     * 批量注册
     */
    fun registerAll(vararg pluginList: CampusPlugin) {
        pluginList.forEach { register(it) }
    }

    /**
     * 查找插件
     */
    fun getPlugin(id: String): CampusPlugin? = plugins[id]

    /**
     * 获取全部已安装插件
     */
    fun getAllPlugins(): List<CampusPlugin> = plugins.values.toList()

    /**
     * 导出为大模型 Tool Calling 标准格式列表
     */
    fun exportToolsDefinition(): JsonArray {
        return buildJsonArray {
            plugins.values.forEach { plugin ->
                add(plugin.toToolDefinition())
            }
        }
    }

    /**
     * 调度执行指定插件
     */
    suspend fun dispatchToolCall(toolName: String, arguments: Map<String, JsonElement>): PluginResult {
        val plugin = plugins[toolName]
            ?: return PluginResult(
                success = false,
                textResult = "未找到名为 '$toolName' 的插件，请检查工具名称。"
            )

        return try {
            plugin.execute(arguments)
        } catch (e: Exception) {
            PluginResult(
                success = false,
                textResult = "插件 '$toolName' 执行出错：${e.localizedMessage ?: e.message}"
            )
        }
    }
}
