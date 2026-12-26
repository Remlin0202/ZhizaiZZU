package com.zzu.zhizai.data.dida

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Serializable
data class DidaProject(
    val id: String,
    val name: String,
    val color: String? = null,
    val closed: Boolean = false,
)

@Serializable
data class DidaTask(
    val id: String,
    val projectId: String,
    val title: String,
    val content: String = "",
    val desc: String = "",
    val dueDate: String? = null,
    val timeZone: String? = null,
    val isAllDay: Boolean = false,
    val priority: Int = 0,
    val status: Int = 0,
)

/**
 * 滴答清单 / TickTick Open API v1 客户端（端侧直连，零自建中转服务器）。
 *
 * 支持两种登录方式：
 * 1. 个人 API 口令（Bearer Token）：在网页版 设置 -> 账户与安全 -> API 口令 中生成；
 * 2. 标准 OAuth2 授权码模式：通过开发者应用 Client ID / Secret 与自定义回调 `zhizaizzu://dida/callback` 换取 Token。
 */
class DidaClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    },
) {

    suspend fun exchangeOAuthCode(
        host: String,
        clientId: String,
        clientSecret: String,
        code: String,
        redirectUri: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = normalizeHost(host)
            val cleanId = clientId.trim()
            val cleanSecret = clientSecret.trim()
            val cleanCode = code.trim()
            require(cleanId.isNotEmpty() && cleanSecret.isNotEmpty()) { "请先填写 Client ID 和 Client Secret" }
            require(cleanCode.isNotEmpty()) { "授权码 code 不能为空" }

            val form = FormBody.Builder()
                .add("code", cleanCode)
                .add("grant_type", "authorization_code")
                .add("scope", "tasks:read tasks:write")
                .add("redirect_uri", redirectUri.trim())
                .build()

            val request = Request.Builder()
                .url("https://$cleanHost/oauth/token")
                .header("Authorization", Credentials.basic(cleanId, cleanSecret))
                .post(form)
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("OAuth 换取 Token 失败 (${resp.code})：${body.take(180)}")
                }
                val token = json.parseToJsonElement(body).jsonObject["access_token"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: error("响应中未包含 access_token")
                token
            }
        }
    }

    suspend fun getProjects(
        host: String,
        accessToken: String,
    ): Result<List<DidaProject>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${apiBaseUrl(host)}/project"
            val raw = executeRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .get()
                    .build(),
                "获取清单列表",
            )
            json.decodeFromString<List<DidaProject>>(raw)
        }
    }

    suspend fun getProjectTasks(
        host: String,
        accessToken: String,
        projectId: String,
    ): Result<List<DidaTask>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${apiBaseUrl(host)}/project/${encodeSegment(projectId)}/data"
            val raw = executeRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .get()
                    .build(),
                "拉取清单任务",
            )
            val root = json.parseToJsonElement(raw).jsonObject
            val tasksElement = root["tasks"] as? JsonArray ?: return@runCatching emptyList()
            tasksElement.mapNotNull { elem ->
                runCatching { json.decodeFromString<DidaTask>(elem.toString()) }.getOrNull()
            }
        }
    }

    suspend fun createTask(
        host: String,
        accessToken: String,
        title: String,
        content: String = "",
        projectId: String? = null,
        dueDateIso: String? = null,
        timeZone: String = ZoneId.systemDefault().id,
    ): Result<DidaTask> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("title", title.trim())
                if (content.isNotBlank()) put("content", content.trim())
                if (!projectId.isNullOrBlank()) put("projectId", projectId.trim())
                if (!dueDateIso.isNullOrBlank()) {
                    put("dueDate", dueDateIso)
                    put("timeZone", timeZone)
                }
            }
            val raw = executeRequest(
                Request.Builder()
                    .url("${apiBaseUrl(host)}/task")
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
                "创建滴答任务",
            )
            json.decodeFromString<DidaTask>(raw)
        }
    }

    suspend fun completeTask(
        host: String,
        accessToken: String,
        projectId: String,
        taskId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${apiBaseUrl(host)}/project/${encodeSegment(projectId)}/task/${encodeSegment(taskId)}/complete"
            executeRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .post("".toRequestBody(JSON_MEDIA_TYPE))
                    .build(),
                "完成滴答任务",
            )
            Unit
        }
    }

    suspend fun deleteTask(
        host: String,
        accessToken: String,
        projectId: String,
        taskId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${apiBaseUrl(host)}/project/${encodeSegment(projectId)}/task/${encodeSegment(taskId)}"
            executeRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${accessToken.trim()}")
                    .delete()
                    .build(),
                "删除滴答任务",
            )
            Unit
        }
    }

    private fun executeRequest(request: Request, action: String): String {
        httpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("$action 失败 (${resp.code})：${body.take(180)}")
            }
            return body
        }
    }

    companion object {
        const val HOST_CN = "dida365.com"
        const val HOST_INTL = "ticktick.com"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val DIDA_ISO_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ")
        private val OFFSET_NO_COLON_REGEX = Regex("""([+-]\d{2})(\d{2})$""")

        fun normalizeHost(host: String): String {
            val clean = host.trim().lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
            return if (clean == HOST_INTL) HOST_INTL else HOST_CN
        }

        fun apiBaseUrl(host: String): String = "https://api.${normalizeHost(host)}/open/v1"

        fun developerConsoleUrl(host: String): String = "https://developer.${normalizeHost(host)}/manage"

        fun buildAuthorizeUrl(
            host: String,
            clientId: String,
            redirectUri: String,
            state: String = "zhizaizzu",
        ): String {
            val cleanHost = normalizeHost(host)
            val encodedScope = URLEncoder.encode("tasks:read tasks:write", StandardCharsets.UTF_8.name())
            val encodedRedirect = URLEncoder.encode(redirectUri.trim(), StandardCharsets.UTF_8.name())
            val encodedId = URLEncoder.encode(clientId.trim(), StandardCharsets.UTF_8.name())
            val encodedState = URLEncoder.encode(state, StandardCharsets.UTF_8.name())
            return "https://$cleanHost/oauth/authorize?client_id=$encodedId&scope=$encodedScope&state=$encodedState&redirect_uri=$encodedRedirect&response_type=code"
        }

        /**
         * 支持粘贴完整回调 URL（如 `zhizaizzu://dida/callback?code=xxx&state=yyy`）或直接填入授权码 `code`。
         */
        fun extractCodeFromCallback(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return null
            val queryPart = when {
                '?' in trimmed -> trimmed.substringAfter('?').substringBefore('#')
                "code=" in trimmed -> trimmed.substringBefore('#')
                else -> return trimmed.takeIf { it.none(Char::isWhitespace) }
            }
            return queryPart.split('&')
                .mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) return@mapNotNull null
                    val key = pair.substring(0, idx).trim()
                    val value = pair.substring(idx + 1).trim()
                    if (key == "code") URLDecoder.decode(value, StandardCharsets.UTF_8.name()) else null
                }
                .firstOrNull { it.isNotBlank() }
        }

        /**
         * 解析滴答清单 ISO-8601 到期时间为本地时间戳与中文简短截止文本。
         */
        fun parseDueDateToMillisAndText(
            dueDate: String?,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Pair<Long?, String> {
            val raw = dueDate?.trim().orEmpty()
            if (raw.isEmpty()) return null to ""

            val normalized = raw.replace(OFFSET_NO_COLON_REGEX, "$1:$2")
            val instant = runCatching { OffsetDateTime.parse(normalized).toInstant() }
                .recoverCatching { Instant.parse(normalized) }
                .getOrNull()
                ?: return null to raw.take(16)

            val local = instant.atZone(zone)
            val timePart = if (local.hour == 0 && local.minute == 0) {
                ""
            } else {
                " %02d:%02d".format(local.hour, local.minute)
            }
            val text = "${local.monthValue}月${local.dayOfMonth}日$timePart"
            return instant.toEpochMilli() to text
        }

        /**
         * 将本地待办的截止时间戳或文本描述转为滴答清单 API 接受的 ISO-8601 字符串。
         */
        fun formatDeadlineToDidaIso(
            deadlineMillis: Long?,
            deadlineText: String,
            today: LocalDate = LocalDate.now(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): String? {
            if (deadlineMillis != null && deadlineMillis > 0L) {
                return ZonedDateTime.ofInstant(Instant.ofEpochMilli(deadlineMillis), zone)
                    .format(DIDA_ISO_FMT)
            }
            val raw = deadlineText.trim()
            if (raw.isEmpty()) return null

            val timeMatch = Regex("""(\d{1,2}):(\d{2})""").find(raw)
            val time = if (timeMatch != null) {
                val h = timeMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 23
                val m = timeMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 59
                LocalTime.of(h, m)
            } else {
                LocalTime.of(23, 59)
            }

            val date = when {
                listOf("今天", "今日", "今晚", "本日").any { it in raw } -> today
                listOf("明天", "明日", "明晚").any { it in raw } -> today.plusDays(1)
                "后天" in raw -> today.plusDays(2)
                else -> {
                    val full = Regex("""(\d{4})[-./](\d{1,2})[-./](\d{1,2})""").find(raw)
                    val md = Regex("""(\d{1,2})[月./-](\d{1,2})""").find(raw)
                    when {
                        full != null -> runCatching {
                            LocalDate.of(
                                full.groupValues[1].toInt(),
                                full.groupValues[2].toInt(),
                                full.groupValues[3].toInt(),
                            )
                        }.getOrNull()
                        md != null -> runCatching {
                            val m = md.groupValues[1].toInt()
                            val d = md.groupValues[2].toInt()
                            val year = if (today.monthValue == 12 && m == 1) today.year + 1 else today.year
                            LocalDate.of(year, m, d)
                        }.getOrNull()
                        else -> null
                    }
                }
            } ?: return null

            return ZonedDateTime.of(date, time, zone).format(DIDA_ISO_FMT)
        }

        private fun encodeSegment(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
