package com.zzu.zhizai.data.eas

import com.zzu.zhizai.domain.AcademicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 通过本科教务 user-info 接口区分"令牌过期"与"研究生等非本科身份被拒"，
 * 顺带把该接口里能读到的真实身份信息（姓名/学院/专业/年级）解析出来，
 * 用于给本地画像补全——这样「我的」页不会再显示凭空编造的专业。
 */
object UndergradIdentityProbe {

    private const val URL = "https://jwxt.zzu.edu.cn/eams-door/api/v1/portal/home/user-info"
    private val json = Json { ignoreUnknownKeys = true }

    data class Result(
        val status: Int,
        val track: AcademicTrack,
        val identity: String?,
        val account: String?,
        val name: String? = null,
        val college: String? = null,
        val major: String? = null,
        val grade: String? = null,
        /** 原始响应体（只截断到合理长度），用来在抓不到字段时留下一份可反馈的证据。 */
        val raw: String = "",
    )

    /** 从任意 JSON（教务响应体或 JWT payload）里抽出来的身份字段。 */
    data class Fields(
        val name: String? = null,
        val college: String? = null,
        val major: String? = null,
        val grade: String? = null,
    ) {
        fun isEmpty(): Boolean = name == null && college == null && major == null && grade == null
    }

    /** 各字段在教务响应里可能使用的键名（不同微服务版本命名不统一，按优先级取第一个命中）。 */
    private val NAME_KEYS = listOf("name", "nameZh", "realName", "studentName", "userName")
    private val COLLEGE_KEYS = listOf(
        "collegeName", "college", "collegeNameZh", "departmentName", "department", "deptName",
        "deptNameZh", "dept", "departmentNameZh", "facultyName", "faculty", "academyName",
        "academy", "schoolName", "schoolNameZh", "orgName", "orgNameZh", "organizationName",
        "unitName",
    )
    private val MAJOR_KEYS = listOf(
        "majorName", "major", "majorNameZh", "specialityName", "speciality", "specialtyName",
        "specialty", "professionName", "profession", "subjectName", "disciplineName",
    )
    private val GRADE_KEYS = listOf("gradeName", "grade", "enrollmentYear", "enterYear", "gradeYear", "enrollYear")

    /**
     * 把一段 JSON 正文按候选键名抽出身份字段，教务响应和 JWT 声明共用同一套规则。
     */
    fun parseFields(body: String): Fields {
        if (body.isBlank()) return Fields()
        return Fields(
            name = sanitize(extract(body, NAME_KEYS), allowDigitsOnly = false),
            college = sanitize(extract(body, COLLEGE_KEYS), allowDigitsOnly = false),
            major = sanitize(extract(body, MAJOR_KEYS), allowDigitsOnly = false),
            grade = sanitize(extract(body, GRADE_KEYS), allowDigitsOnly = true),
        )
    }

    suspend fun probe(token: String, client: OkHttpClient): Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(URL)
            .header("Authorization", token)
            .get()
            .build()
        val (status, body) = try {
            client.newCall(request).execute().use { r -> r.code to r.body?.string().orEmpty() }
        } catch (_: Throwable) {
            0 to ""
        }
        val identity = extract(body, listOf("identity", "defaultIdentity"))
        val account = extract(body, listOf("account"))
        val fields = parseFields(body)
        Result(
            status = status,
            track = AcademicTrack.fromUndergradProbe(status, identity, account),
            identity = identity,
            account = account,
            // account 本身是学号，不能当姓名用，所以 name 单独按 key 取。
            name = fields.name,
            college = fields.college,
            major = fields.major,
            grade = fields.grade,
            raw = body,
        )
    }

    /**
     * 过滤掉明显不是学院/专业的噪声（接口里的菜单名、URL、纯数字 id 等），
     * 宁可留空让用户手填，也不要把猜错的值写进画像。
     */
    private fun sanitize(raw: String?, allowDigitsOnly: Boolean): String? {
        val value = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        if (value.length !in 2..30) return null
        if (value.startsWith("http", ignoreCase = true)) return null
        if (value.any { it == '/' || it == '\\' || it == '<' || it == '{' }) return null
        if (!allowDigitsOnly && value.all { it.isDigit() }) return null
        return value
    }

    private fun extract(body: String, keys: List<String>): String? = runCatching {
        val root = json.parseToJsonElement(body)
        var found: String? = null
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> e.forEach { (k, v) ->
                    if (found == null && k in keys) {
                        when (v) {
                            is JsonPrimitive -> if (v.isString || v.content.isNotBlank()) {
                                if (!v.content.equals("null", ignoreCase = true)) found = v.content
                            }
                            // 有的接口把学院写成 {"nameZh": "..."} 对象
                            is JsonObject -> {
                                listOf("nameZh", "name", "label", "value").forEach { inner ->
                                    val iv = v[inner]
                                    if (found == null && iv is JsonPrimitive &&
                                        !iv.content.equals("null", ignoreCase = true) &&
                                        iv.content.isNotBlank()
                                    ) {
                                        found = iv.content
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                    walk(v)
                }
                is JsonArray -> e.forEach { walk(it) }
                else -> Unit
            }
        }
        walk(root)
        found
    }.getOrNull()

    /**
     * 学籍接口候选清单。
     *
     * user-info 是学校移动端「我的」页唯一的数据源，实测只有身份/学号/头像，
     * 拿不到学院专业；教务微服务里可能另有学籍接口，但路径无从查证
     * （未带令牌时 `/eams-*` 前缀下任何路径都返回 401，网关在路由前就鉴权，
     * 所以没法用状态码探测）。这里按常见命名逐个试一次，命中即用，全部失败也无副作用。
     */
    private const val JWXT = "https://jwxt.zzu.edu.cn"
    private val CANDIDATES = listOf(
        "$JWXT/eams-micro-server/api/v1/student/info",
        "$JWXT/eams-micro-server/api/v1/student/detail",
        "$JWXT/eams-micro-server/api/v1/student/base-info",
        "$JWXT/eams-micro-server/api/v1/student/student-info",
        "$JWXT/eams-micro-server/api/v1/student/status",
        "$JWXT/eams-micro-server/api/v1/portal/home/student-info",
        "$JWXT/eams-door/api/v1/portal/home/student-info",
    )

    data class CandidateHit(val url: String, val status: Int, val fields: Fields, val snippet: String)

    /**
     * 依次试探候选学籍接口，返回每个请求的状态码与能解析出的字段（用于诊断）。
     */
    suspend fun probeCandidates(token: String, client: OkHttpClient): List<CandidateHit> =
        withContext(Dispatchers.IO) {
            CANDIDATES.map { url ->
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", token)
                    .get()
                    .build()
                val (status, body) = try {
                    client.newCall(request).execute().use { r -> r.code to r.body?.string().orEmpty() }
                } catch (_: Throwable) {
                    0 to ""
                }
                val fields = if (status == 200) parseFields(body) else Fields()
                CandidateHit(
                    url = url.substringAfter("/api/v1/"),
                    status = status,
                    fields = fields,
                    snippet = body.replace(Regex("\\s+"), " ").take(120),
                )
            }
        }
}
