package com.zzu.zhizai.core.plugin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

/**
 * 智友创造工坊元插件（DSH 创造模式核心）：
 * 允许 AI 根据用户自然语言描述，动态设计、校验、持久化并热注册新的 CampusPlugin。
 */
class PluginCreatorPlugin(
    private val repository: DynamicPluginRepository,
    private val registry: PluginRegistry,
) : CampusPlugin {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override val id: String = ID
    override val name: String = "智友创造工坊"
    override val description: String =
        "DSH 创造模式元插件：根据用户需求现场创建、列出或删除可热插拔的自定义校园插件（支持公式/倒计时计算 FORMULA_CALC、本地记录打卡本 LOCAL_NOTE_KV、公开网页/API查询 HTTP_WEB、校园场景工作流 PROMPT_WORKFLOW）。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("action") {
                put("type", "string")
                put("description", "操作动作：'create'（创建并热注册新插件）, 'list'（列出已创造插件）, 'delete'（删除指定自定义插件）")
            }
            putJsonObject("id") {
                put("type", "string")
                put("description", "插件唯一英文 ID，建议 custom_ 开头的小写字母数字下划线，如 custom_gpa_calc")
            }
            putJsonObject("name") {
                put("type", "string")
                put("description", "插件中文名称，如 '郑大绩点计算器'")
            }
            putJsonObject("description") {
                put("type", "string")
                put("description", "给模型看的功能描述，说明何时调用该插件")
            }
            putJsonObject("kind") {
                put("type", "string")
                put("description", "插件引擎类型：'FORMULA_CALC', 'LOCAL_NOTE_KV', 'HTTP_WEB', 'PROMPT_WORKFLOW'")
            }
            putJsonObject("parametersJson") {
                put("type", "string")
                put("description", "JSON 数组字符串，定义插件入参：[{\"name\":\"score\",\"type\":\"number\",\"description\":\"百分制成绩\",\"required\":true}]")
            }
            putJsonObject("samplePrompt") {
                put("type", "string")
                put("description", "供用户在插件中心一键试用的示例提问")
            }
            putJsonObject("formulaExpression") {
                put("type", "string")
                put("description", "FORMULA_CALC 专用：支持 + - * / ^ 括号、参数变量、sqrt/abs/round/floor/ceil/min/max、days_until('YYYY-MM-DD')")
            }
            putJsonObject("resultTemplate") {
                put("type", "string")
                put("description", "结果模板，可使用 {{result}} 及参数占位符 {{param}}")
            }
            putJsonObject("httpUrlTemplate") {
                put("type", "string")
                put("description", "HTTP_WEB 专用：仅允许 HTTPS 或 *.zzu.edu.cn，可用 {{param}} 占位")
            }
            putJsonObject("jsonExtractPath") {
                put("type", "string")
                put("description", "HTTP_WEB 专用（可选）：JSON 提取路径，如 data.items[0].title")
            }
            putJsonObject("cssSelector") {
                put("type", "string")
                put("description", "HTTP_WEB 专用（可选）：HTML CSS 选择器")
            }
            putJsonObject("workflowTemplate") {
                put("type", "string")
                put("description", "PROMPT_WORKFLOW 专用：支持 {{today}} {{weekday}} {{week}} {{campus}} {{major}} {{grade}} 及自定义参数")
            }
        }
        put("required", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("action"))
        })
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val action = arguments["action"]?.jsonPrimitive?.contentOrNull?.lowercase(Locale.ROOT) ?: "list"
        return when (action) {
            "create" -> handleCreate(arguments)
            "list" -> handleList()
            "delete" -> handleDelete(arguments)
            else -> PluginResult(success = false, textResult = "未知操作：$action（仅支持 create / list / delete）")
        }
    }

    private fun handleCreate(arguments: Map<String, JsonElement>): PluginResult {
        val idRaw = arguments["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val name = arguments["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val desc = arguments["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val kindRaw = arguments["kind"]?.jsonPrimitive?.contentOrNull?.uppercase(Locale.ROOT) ?: "FORMULA_CALC"
        val kind = runCatching { DynamicPluginKind.valueOf(kindRaw) }.getOrNull()
            ?: return PluginResult(
                success = false,
                textResult = "不支持的插件类型 '$kindRaw'，请选择 FORMULA_CALC / LOCAL_NOTE_KV / HTTP_WEB / PROMPT_WORKFLOW。",
            )

        val paramsRaw = arguments["parametersJson"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val params = parseParams(paramsRaw)

        val spec = CustomPluginSpec(
            id = idRaw,
            name = name,
            description = desc,
            kind = kind,
            parameters = params,
            samplePrompt = arguments["samplePrompt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            formulaExpression = arguments["formulaExpression"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            resultTemplate = arguments["resultTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            httpUrlTemplate = arguments["httpUrlTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            jsonExtractPath = arguments["jsonExtractPath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            cssSelector = arguments["cssSelector"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            workflowTemplate = arguments["workflowTemplate"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        )

        val saved = repository.saveAndRegister(spec, registry)
        return saved.fold(
            onSuccess = { created ->
                PluginResult(
                    success = true,
                    textResult = "✨ 已创造并热加载插件「${created.name}」（`${created.id}`）！类型：${created.kind.label}。现在可直接调用它或前往「我的 → 智友插件中心」管理。",
                    uiPayload = created,
                )
            },
            onFailure = { err ->
                PluginResult(success = false, textResult = "创建插件失败：${err.localizedMessage ?: err.message}")
            },
        )
    }

    private fun handleList(): PluginResult {
        val list = repository.getAllSpecs()
        if (list.isEmpty()) {
            return PluginResult(success = true, textResult = "当前还没有 AI 创造的自定义插件。")
        }
        val text = buildString {
            append("已创造 ${list.size} 个自定义插件：\n")
            list.forEachIndexed { idx, spec ->
                append("${idx + 1}. ${spec.name} (`${spec.id}`) · ${spec.kind.label} — ${spec.description}\n")
            }
        }.trimEnd()
        return PluginResult(success = true, textResult = text, uiPayload = list)
    }

    private fun handleDelete(arguments: Map<String, JsonElement>): PluginResult {
        val id = arguments["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (id.isEmpty()) {
            return PluginResult(success = false, textResult = "请提供要删除的自定义插件 ID。")
        }
        val ok = repository.deleteAndUnregister(id, registry)
        return if (ok) {
            PluginResult(success = true, textResult = "已删除并卸载自定义插件 `$id`。")
        } else {
            PluginResult(success = false, textResult = "未找到自定义插件 `$id`。")
        }
    }

    private fun parseParams(raw: String): List<DynamicParamSpec> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = json.parseToJsonElement(raw).jsonArray
            arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val pName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (pName.isEmpty()) null
                else DynamicParamSpec(
                    name = pName,
                    type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "string",
                    description = obj["description"]?.jsonPrimitive?.contentOrNull ?: "",
                    required = obj["required"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
            }
        }.getOrDefault(emptyList())
    }

    override fun toToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", id)
            put("description", description)
            put("parameters", parameterSchema)
        }
    }

    companion object {
        const val ID = "plugin_creator"
    }
}
