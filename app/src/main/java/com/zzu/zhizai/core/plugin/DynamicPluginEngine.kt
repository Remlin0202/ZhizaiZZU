package com.zzu.zhizai.core.plugin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

@Serializable
enum class DynamicPluginKind(val label: String, val summary: String) {
    FORMULA_CALC("公式/倒计时计算", "本地安全表达式计算与日期倒计时"),
    LOCAL_NOTE_KV("本地记录/打卡本", "端侧持久化记录、列表查看、删除与统计"),
    HTTP_WEB("公开网页/接口查询", "按安全域名白名单拉取 JSON 或网页摘要"),
    PROMPT_WORKFLOW("校园场景工作流", "结合学业画像与教学周生成结构化指导"),
}

@Serializable
data class DynamicParamSpec(
    val name: String,
    val type: String = "string",
    val description: String,
    val required: Boolean = false,
)

@Serializable
data class CustomPluginSpec(
    val id: String,
    val name: String,
    val description: String,
    val kind: DynamicPluginKind,
    val parameters: List<DynamicParamSpec> = emptyList(),
    val samplePrompt: String = "",
    val formulaExpression: String = "",
    val resultTemplate: String = "",
    val httpUrlTemplate: String = "",
    val httpMethod: String = "GET",
    val httpHeaders: Map<String, String> = emptyMap(),
    val jsonExtractPath: String = "",
    val cssSelector: String = "",
    val workflowTemplate: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

interface DynamicNoteStore {
    fun addEntry(pluginId: String, content: String): Int
    fun listEntries(pluginId: String): List<String>
    fun deleteEntry(pluginId: String, oneBasedIndex: Int): Boolean
    fun clearEntries(pluginId: String): Int
}

/**
 * 纯 Kotlin 安全递归下降表达式求值器（无反射、无脚本引擎执行风险）。
 *
 * 支持：数字、变量、`+ - * / ^`、括号、一元负号、
 * 函数 `sqrt` / `abs` / `round` / `floor` / `ceil` / `min` / `max`，
 * 以及日期函数 `days_until(YYYY-MM-DD)`（返回距今自然日差，支持传入字符串变量）。
 */
internal object SafeFormulaEvaluator {

    fun evaluate(
        expression: String,
        numericVars: Map<String, Double> = emptyMap(),
        stringVars: Map<String, String> = emptyMap(),
        today: LocalDate = LocalDate.now(),
    ): Double {
        val parser = Parser(expression, numericVars, stringVars, today)
        val value = parser.parseExpression()
        parser.skipSpaces()
        require(parser.pos == parser.input.length) {
            "表达式在位置 ${parser.pos} 存在多余字符：'${parser.input.substring(parser.pos)}'"
        }
        require(!value.isNaN() && !value.isInfinite()) { "计算结果无效（可能存在除以 0 或开方负数）" }
        return value
    }

    private class Parser(
        val input: String,
        private val numericVars: Map<String, Double>,
        private val stringVars: Map<String, String>,
        private val today: LocalDate,
    ) {
        var pos = 0

        fun skipSpaces() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun consume(ch: Char): Boolean {
            skipSpaces()
            if (pos < input.length && input[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                left = when {
                    consume('+') -> left + parseTerm()
                    consume('-') -> left - parseTerm()
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parsePower()
            while (true) {
                left = when {
                    consume('*') -> left * parsePower()
                    consume('/') -> {
                        val right = parsePower()
                        require(right != 0.0) { "除数不能为 0" }
                        left / right
                    }
                    else -> return left
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (consume('^')) base.pow(parsePower()) else base
        }

        private fun parseUnary(): Double {
            skipSpaces()
            return when {
                consume('+') -> parseUnary()
                consume('-') -> -parseUnary()
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            require(pos < input.length) { "表达式意外结束" }

            if (consume('(')) {
                val value = parseExpression()
                require(consume(')')) { "缺少右括号 ')'" }
                return value
            }

            val ch = input[pos]
            if (ch.isDigit() || ch == '.') {
                return parseNumber()
            }

            if (ch.isLetter() || ch == '_') {
                val ident = parseIdentifier()
                skipSpaces()
                if (pos < input.length && input[pos] == '(') {
                    return parseFunctionCall(ident)
                }
                return numericVars[ident]
                    ?: numericVars[ident.lowercase(Locale.ROOT)]
                    ?: error("缺少参数或变量：$ident")
            }

            error("无法识别的符号：'$ch'（位置 $pos）")
        }

        private fun parseNumber(): Double {
            val start = pos
            var dotSeen = false
            while (pos < input.length) {
                val c = input[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            val token = input.substring(start, pos)
            return token.toDoubleOrNull() ?: error("无效数字：$token")
        }

        private fun parseIdentifier(): String {
            val start = pos
            while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_')) {
                pos++
            }
            return input.substring(start, pos)
        }

        private fun parseFunctionCall(name: String): Double {
            require(consume('(')) { "缺少左括号 '('" }
            val fn = name.lowercase(Locale.ROOT)
            if (fn == "days_until") {
                skipSpaces()
                val rawArg = if (pos < input.length && (input[pos] == '"' || input[pos] == '\'')) {
                    parseQuotedString()
                } else {
                    val tokenStart = pos
                    while (pos < input.length && input[pos] != ')') pos++
                    val token = input.substring(tokenStart, pos).trim()
                    stringVars[token] ?: stringVars[token.lowercase(Locale.ROOT)] ?: token
                }
                require(consume(')')) { "days_until 缺少右括号 ')'" }
                val targetDate = runCatching { LocalDate.parse(rawArg.trim()) }.getOrNull()
                    ?: error("days_until 需要 YYYY-MM-DD 日期格式，收到：$rawArg")
                return ChronoUnit.DAYS.between(today, targetDate).toDouble()
            }

            val args = mutableListOf<Double>()
            skipSpaces()
            if (pos < input.length && input[pos] != ')') {
                args += parseExpression()
                while (consume(',')) {
                    args += parseExpression()
                }
            }
            require(consume(')')) { "函数 $name 缺少右括号 ')'" }

            return when (fn) {
                "sqrt" -> {
                    require(args.size == 1 && args[0] >= 0.0) { "sqrt 参数无效" }
                    sqrt(args[0])
                }
                "abs" -> {
                    require(args.size == 1) { "abs 需要 1 个参数" }
                    abs(args[0])
                }
                "round" -> {
                    require(args.size == 1 || args.size == 2) { "round 需要 1 或 2 个参数" }
                    if (args.size == 1) {
                        round(args[0])
                    } else {
                        val factor = 10.0.pow(args[1].toInt().coerceIn(0, 6))
                        round(args[0] * factor) / factor
                    }
                }
                "floor" -> {
                    require(args.size == 1) { "floor 需要 1 个参数" }
                    floor(args[0])
                }
                "ceil" -> {
                    require(args.size == 1) { "ceil 需要 1 个参数" }
                    ceil(args[0])
                }
                "min" -> {
                    require(args.isNotEmpty()) { "min 至少需要 1 个参数" }
                    args.min()
                }
                "max" -> {
                    require(args.isNotEmpty()) { "max 至少需要 1 个参数" }
                    args.max()
                }
                else -> error("不支持的函数：$name")
            }
        }

        private fun parseQuotedString(): String {
            val quote = input[pos++]
            val sb = StringBuilder()
            while (pos < input.length && input[pos] != quote) {
                sb.append(input[pos++])
            }
            require(pos < input.length && input[pos] == quote) { "字符串缺少闭合引号" }
            pos++
            return sb.toString()
        }
    }
}

/**
 * 校验外部 HTTP/HTTPS 模板地址，阻断内网/本机/非安全协议 SSRF 风险。
 */
internal fun isSafeExternalUrl(url: String): Boolean {
    val sanitized = url.trim().replace(Regex("""\{\{[a-zA-Z0-9_]+}}"""), "sample")
    val uri = runCatching { URI(sanitized) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (host.isEmpty()) return false

    if (scheme == "http") {
        // 仅允许郑州大学官方域名的明文 HTTP，其余强制 HTTPS
        if (host != "zzu.edu.cn" && !host.endsWith(".zzu.edu.cn")) return false
    } else if (scheme != "https") {
        return false
    }

    if (host == "localhost" || host.endsWith(".local") || host == "0.0.0.0" || host == "::1" || host == "[::1]") {
        return false
    }

    val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
    if (ipv4Match != null) {
        val parts = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return false }
        if (parts.any { it !in 0..255 }) return false
        val a = parts[0]
        val b = parts[1]
        if (a == 0 || a == 10 || a == 127) return false
        if (a == 169 && b == 254) return false
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 168) return false
    }

    return true
}

/**
 * 简易 JSON Path 提取器，支持点路径和数组下标（如 `data.items[0].title`）。
 */
internal fun extractJsonPath(root: JsonElement, path: String): String {
    val clean = path.trim().removePrefix("$").removePrefix(".")
    if (clean.isEmpty()) return root.toString().take(800)

    var current: JsonElement = root
    val segments = clean.split('.')
    val segmentRegex = Regex("""^([a-zA-Z0-9_-]+)?(?:\[(\d+)])*$""")

    for (seg in segments) {
        if (seg.isEmpty()) continue
        if (!segmentRegex.matches(seg)) return ""
        val key = seg.substringBefore('[')
        if (key.isNotEmpty()) {
            val obj = current as? JsonObject ?: return ""
            current = obj[key] ?: return ""
        }
        val indexMatches = Regex("""\[(\d+)]""").findAll(seg)
        for (idxMatch in indexMatches) {
            val idx = idxMatch.groupValues[1].toIntOrNull() ?: return ""
            val arr = current as? JsonArray ?: return ""
            current = arr.getOrNull(idx) ?: return ""
        }
    }

    return when (current) {
        is JsonPrimitive -> current.contentOrNull ?: current.toString()
        else -> current.toString().take(800)
    }
}

/**
 * 由 AI 创造模式生成的声明式端侧动态插件。
 */
class DynamicCampusPlugin(
    val spec: CustomPluginSpec,
    private val noteStore: DynamicNoteStore,
    private val httpClient: OkHttpClient = defaultHttpClient,
    private val contextProvider: () -> Map<String, String> = { emptyMap() },
) : CampusPlugin {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override val id: String = spec.id
    override val name: String = spec.name
    override val description: String = spec.description

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            if (spec.kind == DynamicPluginKind.LOCAL_NOTE_KV) {
                putJsonObject("action") {
                    put("type", "string")
                    put("description", "操作类型：'add'（添加记录）, 'list'（查看全部）, 'delete'（按序号删除）, 'clear'（清空）, 'stats'（统计数量）")
                }
                putJsonObject("content") {
                    put("type", "string")
                    put("description", "当 action='add' 时写入的内容文本")
                }
                putJsonObject("index") {
                    put("type", "integer")
                    put("description", "当 action='delete' 时要删除的记录序号（从 1 开始）")
                }
            }
            spec.parameters.forEach { param ->
                if (spec.kind == DynamicPluginKind.LOCAL_NOTE_KV &&
                    param.name in setOf("action", "content", "index")
                ) {
                    return@forEach
                }
                putJsonObject(param.name) {
                    put("type", param.type.ifBlank { "string" })
                    put("description", param.description)
                }
            }
        }
        val requiredFields = buildList {
            if (spec.kind == DynamicPluginKind.LOCAL_NOTE_KV) {
                add("action")
            }
            spec.parameters.filter { it.required }.forEach { p ->
                if (p.name !in this) add(p.name)
            }
        }
        if (requiredFields.isNotEmpty()) {
            put("required", buildJsonArray { requiredFields.forEach { add(it) } })
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        return when (spec.kind) {
            DynamicPluginKind.FORMULA_CALC -> executeFormula(arguments)
            DynamicPluginKind.LOCAL_NOTE_KV -> executeNoteKv(arguments)
            DynamicPluginKind.HTTP_WEB -> executeHttpWeb(arguments)
            DynamicPluginKind.PROMPT_WORKFLOW -> executeWorkflow(arguments)
        }
    }

    private fun executeFormula(arguments: Map<String, JsonElement>): PluginResult {
        val numericVars = mutableMapOf<String, Double>()
        val stringVars = mutableMapOf<String, String>()
        arguments.forEach { (k, v) ->
            val prim = runCatching { v.jsonPrimitive }.getOrNull()
            val text = prim?.contentOrNull ?: v.toString().trim('"')
            stringVars[k] = text
            val d = prim?.doubleOrNull ?: text.toDoubleOrNull()
            if (d != null) numericVars[k] = d
        }
        val value = SafeFormulaEvaluator.evaluate(
            expression = spec.formulaExpression,
            numericVars = numericVars,
            stringVars = stringVars,
        )
        val formattedNumber = if (abs(value - round(value)) < 1e-9) {
            round(value).toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
        val template = spec.resultTemplate.ifBlank { "${spec.name} 计算结果：{{result}}" }
        val rendered = interpolateTemplate(template, stringVars + mapOf("result" to formattedNumber))
        return PluginResult(success = true, textResult = rendered, uiPayload = spec)
    }

    private fun executeNoteKv(arguments: Map<String, JsonElement>): PluginResult {
        val action = arguments["action"]?.jsonPrimitive?.contentOrNull?.lowercase(Locale.ROOT) ?: "list"
        return when (action) {
            "add" -> {
                val content = arguments["content"]?.jsonPrimitive?.contentOrNull
                    ?: arguments.entries.firstOrNull { it.key != "action" && it.key != "index" }
                        ?.value?.jsonPrimitive?.contentOrNull
                    ?: ""
                if (content.isBlank()) {
                    return PluginResult(success = false, textResult = "请提供要记录的 content 内容。")
                }
                val total = noteStore.addEntry(spec.id, content.trim())
                PluginResult(
                    success = true,
                    textResult = "已记录到「${spec.name}」：$content\n当前累计 $total 条记录。",
                    uiPayload = spec,
                )
            }
            "list" -> {
                val list = noteStore.listEntries(spec.id)
                if (list.isEmpty()) {
                    PluginResult(success = true, textResult = "「${spec.name}」目前还没有任何记录。", uiPayload = spec)
                } else {
                    val text = buildString {
                        append("「${spec.name}」共 ${list.size} 条记录：\n")
                        list.forEachIndexed { idx, entry ->
                            append("${idx + 1}. $entry\n")
                        }
                    }.trimEnd()
                    PluginResult(success = true, textResult = text, uiPayload = spec)
                }
            }
            "delete" -> {
                val idx = arguments["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: return PluginResult(success = false, textResult = "请提供要删除的记录序号 index（从 1 开始）。")
                val ok = noteStore.deleteEntry(spec.id, idx)
                if (ok) {
                    PluginResult(success = true, textResult = "已删除「${spec.name}」第 $idx 条记录。", uiPayload = spec)
                } else {
                    PluginResult(success = false, textResult = "未找到第 $idx 条记录。")
                }
            }
            "clear" -> {
                val count = noteStore.clearEntries(spec.id)
                PluginResult(success = true, textResult = "已清空「${spec.name}」（共移除 $count 条记录）。", uiPayload = spec)
            }
            "stats" -> {
                val list = noteStore.listEntries(spec.id)
                PluginResult(success = true, textResult = "「${spec.name}」当前共有 ${list.size} 条记录。", uiPayload = spec)
            }
            else -> PluginResult(success = false, textResult = "未知操作：$action（支持 add / list / delete / clear / stats）")
        }
    }

    private suspend fun executeHttpWeb(arguments: Map<String, JsonElement>): PluginResult = withContext(Dispatchers.IO) {
        val rawArgs = arguments.mapValues { (_, v) ->
            runCatching { v.jsonPrimitive.contentOrNull }.getOrNull() ?: v.toString().trim('"')
        }
        val encodedArgs = rawArgs.mapValues { (_, v) ->
            URLEncoder.encode(v, StandardCharsets.UTF_8.name())
        }
        val resolvedUrl = interpolateTemplate(spec.httpUrlTemplate, encodedArgs)
        if (!isSafeExternalUrl(resolvedUrl)) {
            return@withContext PluginResult(
                success = false,
                textResult = "出于端侧安全策略，已拦截不安全的目标地址：$resolvedUrl（仅允许 HTTPS 或 *.zzu.edu.cn 官方域名）。",
            )
        }
        runCatching {
            val host = URI(resolvedUrl).host
            if (!host.isNullOrBlank()) {
                val addr = InetAddress.getByName(host)
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
                    return@withContext PluginResult(success = false, textResult = "已拦截内网或本机解析地址。")
                }
            }
            val builder = Request.Builder().url(resolvedUrl).get()
            spec.httpHeaders.forEach { (k, v) -> builder.header(k, v) }
            httpClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext PluginResult(success = false, textResult = "请求失败 (${resp.code})：${body.take(180)}")
                }
                val extracted = when {
                    spec.jsonExtractPath.isNotBlank() -> {
                        val root = json.parseToJsonElement(body)
                        extractJsonPath(root, spec.jsonExtractPath)
                    }
                    spec.cssSelector.isNotBlank() -> {
                        val doc = Jsoup.parse(body, resolvedUrl)
                        doc.select(spec.cssSelector).take(12).joinToString("\n") { it.text().trim() }
                    }
                    else -> body.take(900)
                }.ifBlank { "未提取到匹配内容" }
                val template = spec.resultTemplate.ifBlank { "${spec.name} 查询结果：\n{{result}}" }
                PluginResult(
                    success = true,
                    textResult = interpolateTemplate(template, rawArgs + mapOf("result" to extracted)),
                    uiPayload = spec,
                )
            }
        }.getOrElse { err ->
            PluginResult(success = false, textResult = "网络插件执行失败：${err.localizedMessage ?: err.message}")
        }
    }

    private fun executeWorkflow(arguments: Map<String, JsonElement>): PluginResult {
        val stringArgs = arguments.mapValues { (_, v) ->
            runCatching { v.jsonPrimitive.contentOrNull }.getOrNull() ?: v.toString().trim('"')
        }
        val vars = contextProvider() + stringArgs
        val template = spec.workflowTemplate.ifBlank { spec.description }
        val rendered = interpolateTemplate(template, vars)
        return PluginResult(success = true, textResult = rendered, uiPayload = spec)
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
        private val defaultHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        internal fun interpolateTemplate(template: String, values: Map<String, String>): String {
            var out = template
            values.forEach { (key, value) ->
                out = out.replace("{{$key}}", value)
            }
            return out
        }
    }
}
