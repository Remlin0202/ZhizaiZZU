package com.zzu.zhizai.core.plugin

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.util.Locale

/**
 * AI 创造模式插件与笔记持久化仓库。
 * 接收任意存储目录 `File`，既可用于 Android `filesDir`，也便于纯 JVM 单元测试。
 */
class DynamicPluginRepository(
    storageDir: File,
    private val httpClient: OkHttpClient? = null,
    private val contextProvider: () -> Map<String, String> = { emptyMap() },
) : DynamicNoteStore {

    private val pluginsFile = File(storageDir, "custom_plugins.json")
    private val notesFile = File(storageDir, "custom_plugin_notes.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val specs = mutableListOf<CustomPluginSpec>()
    private val notesMap = mutableMapOf<String, MutableList<String>>()

    private val _specsFlow = MutableStateFlow<List<CustomPluginSpec>>(emptyList())
    val specsFlow: StateFlow<List<CustomPluginSpec>> = _specsFlow.asStateFlow()

    init {
        storageDir.mkdirs()
        loadFromDisk()
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            specs.clear()
            if (pluginsFile.exists()) {
                runCatching {
                    val loaded = json.decodeFromString<List<CustomPluginSpec>>(pluginsFile.readText())
                    specs.addAll(loaded)
                }
            }
            _specsFlow.value = specs.toList()

            notesMap.clear()
            if (notesFile.exists()) {
                runCatching {
                    val loadedNotes = json.decodeFromString<Map<String, List<String>>>(notesFile.readText())
                    loadedNotes.forEach { (k, v) -> notesMap[k] = v.toMutableList() }
                }
            }
        }
    }

    private fun persistSpecsLocked() {
        pluginsFile.parentFile?.mkdirs()
        pluginsFile.writeText(json.encodeToString(specs.toList()))
        _specsFlow.value = specs.toList()
    }

    private fun persistNotesLocked() {
        notesFile.parentFile?.mkdirs()
        notesFile.writeText(json.encodeToString(notesMap.mapValues { it.value.toList() }))
    }

    fun getAllSpecs(): List<CustomPluginSpec> = synchronized(lock) { specs.toList() }

    fun isCustomPlugin(id: String): Boolean = synchronized(lock) { specs.any { it.id == id } }

    fun getSpec(id: String): CustomPluginSpec? = synchronized(lock) { specs.firstOrNull { it.id == id } }

    fun validateAndNormalize(raw: CustomPluginSpec): Result<CustomPluginSpec> = runCatching {
        val rawSlug = raw.id.trim().lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9_]+"""), "_")
            .trim('_')
        require(rawSlug.isNotEmpty()) { "插件 ID 不能为空" }
        val normalizedId = if (rawSlug.startsWith("custom_")) rawSlug else "custom_$rawSlug"
        val cleanName = raw.name.trim()
        val cleanDesc = raw.description.trim()
        require(cleanName.isNotEmpty()) { "插件名称不能为空" }
        require(cleanDesc.isNotEmpty()) { "插件描述不能为空" }

        val existingCount = synchronized(lock) { specs.count { it.id != normalizedId } }
        require(existingCount < MAX_CUSTOM_PLUGINS) { "自定义插件数量已达上限（$MAX_CUSTOM_PLUGINS 个）" }

        val cleanParams = raw.parameters.mapNotNull { p ->
            val pName = p.name.trim().replace(Regex("""[^a-zA-Z0-9_]+"""), "_")
            if (pName.isEmpty()) null else p.copy(name = pName, description = p.description.trim())
        }

        when (raw.kind) {
            DynamicPluginKind.FORMULA_CALC -> {
                require(raw.formulaExpression.isNotBlank()) { "FORMULA_CALC 插件必须提供 formulaExpression" }
            }
            DynamicPluginKind.HTTP_WEB -> {
                require(raw.httpUrlTemplate.isNotBlank()) { "HTTP_WEB 插件必须提供 httpUrlTemplate" }
                require(isSafeExternalUrl(raw.httpUrlTemplate)) {
                    "HTTP_WEB 目标地址不安全（仅允许 HTTPS 或 *.zzu.edu.cn 官方域名）"
                }
            }
            DynamicPluginKind.LOCAL_NOTE_KV -> Unit
            DynamicPluginKind.PROMPT_WORKFLOW -> {
                require(raw.workflowTemplate.isNotBlank()) { "PROMPT_WORKFLOW 插件必须提供 workflowTemplate" }
            }
        }

        raw.copy(
            id = normalizedId,
            name = cleanName,
            description = cleanDesc,
            parameters = cleanParams,
        )
    }

    fun buildRuntimePlugin(spec: CustomPluginSpec): DynamicCampusPlugin =
        if (httpClient != null) {
            DynamicCampusPlugin(spec, this, httpClient, contextProvider)
        } else {
            DynamicCampusPlugin(spec, this, contextProvider = contextProvider)
        }

    fun loadAllIntoRegistry(registry: PluginRegistry) {
        getAllSpecs().forEach { spec ->
            registry.register(buildRuntimePlugin(spec))
        }
    }

    fun saveAndRegister(raw: CustomPluginSpec, registry: PluginRegistry): Result<CustomPluginSpec> {
        val normalized = validateAndNormalize(raw).getOrElse { return Result.failure(it) }
        synchronized(lock) {
            val idx = specs.indexOfFirst { it.id == normalized.id }
            if (idx >= 0) {
                specs[idx] = normalized
            } else {
                specs.add(normalized)
            }
            persistSpecsLocked()
        }
        registry.register(buildRuntimePlugin(normalized))
        return Result.success(normalized)
    }

    fun deleteAndUnregister(id: String, registry: PluginRegistry): Boolean {
        val removed = synchronized(lock) {
            val didRemove = specs.removeAll { it.id == id }
            if (didRemove) {
                notesMap.remove(id)
                persistSpecsLocked()
                persistNotesLocked()
            }
            didRemove
        }
        registry.unregister(id)
        return removed
    }

    override fun addEntry(pluginId: String, content: String): Int = synchronized(lock) {
        val list = notesMap.getOrPut(pluginId) { mutableListOf() }
        list.add(content)
        persistNotesLocked()
        list.size
    }

    override fun listEntries(pluginId: String): List<String> = synchronized(lock) {
        notesMap[pluginId]?.toList().orEmpty()
    }

    override fun deleteEntry(pluginId: String, oneBasedIndex: Int): Boolean = synchronized(lock) {
        val list = notesMap[pluginId] ?: return false
        val zeroIdx = oneBasedIndex - 1
        if (zeroIdx !in list.indices) return false
        list.removeAt(zeroIdx)
        persistNotesLocked()
        true
    }

    override fun clearEntries(pluginId: String): Int = synchronized(lock) {
        val list = notesMap[pluginId] ?: return 0
        val count = list.size
        list.clear()
        persistNotesLocked()
        count
    }

    companion object {
        const val MAX_CUSTOM_PLUGINS = 20
    }
}
