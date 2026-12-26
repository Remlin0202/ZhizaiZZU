package com.zzu.zhizai.core.plugin

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件中心管理器 (基于 ohmypi 的动态工具注册中心)
 * 管理系统内置工具与第三方开发者通过 Harness 模式注入的自定义插件，
 * 并支持在「智友插件中心」按用户开关实时热插拔工具暴露与调用。
 */
class PluginRegistry(
    private val isDisabledPredicate: (String) -> Boolean = { false },
) {

    private val plugins = ConcurrentHashMap<String, CampusPlugin>()
    private val orderedIds = Collections.synchronizedList(mutableListOf<String>())
    private val _pluginsFlow = MutableStateFlow<List<CampusPlugin>>(emptyList())
    val pluginsFlow: StateFlow<List<CampusPlugin>> = _pluginsFlow.asStateFlow()

    /**
     * 注册插件（保持确定顺序以便插件中心稳定展示）
     */
    fun register(plugin: CampusPlugin) {
        val existed = plugins.put(plugin.id, plugin) != null
        if (!existed) {
            orderedIds.add(plugin.id)
        }
        publishPlugins()
    }

    /**
     * 卸载/热移除指定插件
     */
    fun unregister(id: String): Boolean {
        val removed = plugins.remove(id) != null
        synchronized(orderedIds) {
            orderedIds.remove(id)
        }
        if (removed) publishPlugins()
        return removed
    }

    private fun publishPlugins() {
        _pluginsFlow.value = getAllPlugins()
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
    fun getAllPlugins(): List<CampusPlugin> {
        val snapshotIds = synchronized(orderedIds) { orderedIds.toList() }
        return snapshotIds.mapNotNull { plugins[it] }
    }

    fun isPluginEnabled(id: String): Boolean = plugins.containsKey(id) && !isDisabledPredicate(id)

    fun getEnabledPlugins(): List<CampusPlugin> = getAllPlugins().filter { !isDisabledPredicate(it.id) }

    /**
     * 导出当前已启用插件为大模型 Tool Calling 标准格式列表
     */
    fun exportToolsDefinition(): JsonArray {
        return buildJsonArray {
            getEnabledPlugins().forEach { plugin ->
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

        if (isDisabledPredicate(toolName)) {
            return PluginResult(
                success = false,
                textResult = "插件「${plugin.name}」已在智友插件中心关闭，如需使用请先重新开启。"
            )
        }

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
