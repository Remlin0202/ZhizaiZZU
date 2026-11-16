package com.zzu.zhizai.data.eas

import android.util.Log
import com.zzu.zhizai.core.AppError
import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.domain.AcademicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * 郑州大学本科教务系统（新版 EAMS / jwxt.zzu.edu.cn）客户端。
 *
 * - 鉴权头 `Authorization: <userToken>`（裸令牌，无 Bearer 前缀）
 * - 自动拦截 302 到零信任网关 (`*.nox.zzu.edu.cn`)
 * - 自动区分研究生账号无权限与令牌失效
 */
class EasClient(
    private val client: OkHttpClient,
    private val json: Json,
) {

    @Serializable
    private data class Envelope<T>(
        val result: Int? = null,
        val code: Int? = null,
        val success: Boolean? = null,
        val msg: String? = null,
        val message: String? = null,
        val data: T? = null,
    ) {
        /**
         * 兼容三种常见的状态字段：`result` / `code` / `success`。
         * 三者都缺失时退回「有没有 data」判定——旧实现把 result 默认成 -1，
         * 一旦接口用 code/success 表示状态就会被误判成失败。
         */
        fun isOk(): Boolean = when {
            result != null -> result == 0
            code != null -> code == 0 || code == 200
            success != null -> success
            else -> data != null
        }

        fun statusCode(): Int = result ?: code ?: if (isOk()) 0 else -1
    }

    @Serializable
    data class SemesterDto(
        val id: Int = 0,
        val code: String = "",
        val nameZh: String = "",
        val nameEn: String? = null,
        val schoolYear: String = "",
        val startDate: String? = null,
        val endDate: String? = null,
        val weekStartOnSunday: Boolean = false,
        val countInTerm: Boolean = false,
        val season: String? = null,
        val weekIndices: List<Int> = emptyList(),
    )

    @Serializable
    data class NamedDto(val nameZh: String? = null, val nameEn: String? = null, val code: String? = null)

    @Serializable
    data class RoomDto(
        val nameZh: String? = null,
        val building: NamedDto? = null,
        val campus: NamedDto? = null,
    )

    @Serializable
    data class CourseDto(
        val id: Int = 0,
        val code: String = "",
        val nameZh: String = "",
        val nameEn: String? = null,
        val credits: Double = 0.0,
    )

    /**
     * 一次排课的原始记录。
     *
     * ⚠️ 注意 [FlexibleInt] / [FlexibleText]：教务几个微服务对同一字段的 JSON 类型并不统一
     * （`startTime` 实测存在数字 `1010` 与字符串 `"1010"` 两种下发；节次/周次也偶尔是字符串）。
     * 只要有一条记录类型对不上，整份课表就会一起反序列化失败（表现为"课表响应无法解析"），
     * 所以这几个字段统一走宽容解码，取到内容后再在本地规整。
     */
    @Serializable
    data class ScheduleDto(
        @Serializable(with = FlexibleInt::class) val weekday: Int = 0,
        @Serializable(with = FlexibleInt::class) val startUnit: Int = 0,
        @Serializable(with = FlexibleInt::class) val endUnit: Int = 0,
        @Serializable(with = FlexibleInt::class) val weekIndex: Int = 0,
        val date: String? = null,
        @Serializable(with = FlexibleText::class) val startTime: String = "",
        @Serializable(with = FlexibleText::class) val endTime: String = "",
        val teacherName: String? = null,
        val room: RoomDto? = null,
        val customPlace: String? = null,
        val startUnitNameZh: String? = null,
        val endUnitNameZh: String? = null,
        val lessonType: String? = null,
        val state: String? = null,
    )

    @Serializable
    data class DatumDto(
        val id: Int = 0,
        val course: CourseDto = CourseDto(),
        val schedules: List<ScheduleDto> = emptyList(),
        val teacherAssignmentList: List<String> = emptyList(),
        val openDepartment: NamedDto? = null,
        val stdCount: Int = 0,
    )

    @Serializable
    data class PeriodDto(
        val indexNo: Int = 0,
        val nameZh: String = "",
        val startTime: Int = 0,
        val endTime: Int = 0,
        val dayPart: String = "",
        val segmentIndex: Int = 0,
    )

    data class Session(
        val courseCode: String,
        val courseName: String,
        val courseId: Int,
        val credits: Double,
        val openDepartment: String?,
        val teachers: List<String>,
        val weekIndex: Int,
        val weekday: Int,
        val startUnit: Int,
        val endUnit: Int,
        val date: String?,
        val startTime: String?,
        val endTime: String?,
        val teacherName: String?,
        val roomText: String?,
        val campusText: String?,
        val customPlace: String?,
        val experiment: Boolean = false,
    )

    // ── 空教室查询 DTO ─────────────────────────────────────────────────

    @Serializable
    data class CampusDto(
        val id: Long = 0,
        val nameZh: String = "",
        val code: String = "",
    )

    @Serializable
    data class BuildingDto(
        val id: Long = 0,
        val nameZh: String = "",
        val code: String = "",
        val campusAssoc: Long = 0,
    )

    @Serializable
    data class OccupancyDto(
        val id: Long = 0,
        val activityId: Long = 0,
        val roomName: String = "",
        val date: String? = null,
        val startTime: Int = 0,
        val endTime: Int = 0,
        val startTimeString: String? = null,
        val endTimeString: String? = null,
        val activityType: String? = null,
        val activityName: String? = null,
        val teacherName: String? = null,
    )

    @Serializable
    data class ClassroomDto(
        val id: Long = 0,
        val nameZh: String = "",
        val code: String = "",
        val buildingId: Long = 0,
        val campusNameZh: String? = null,
        val floor: Int = 0,
        val virtual: Boolean = false,
        val enabled: Boolean = true,
        val seatsForLesson: Int = 0,
        val roomOccupationInfoVms: List<OccupancyDto> = emptyList(),
    )

    @Serializable
    data class PageInfoDto(
        val currentPage: Int = 1,
        val rowsInPage: Int = 0,
        val rowsPerPage: Int = 30,
        val totalRows: Int = 0,
        val totalPages: Int = 1,
    )

    @Serializable
    data class ClassroomPageDto(
        val data: List<ClassroomDto> = emptyList(),
        @SerialName("_page_") val page: PageInfoDto? = null,
    )

    /**
     * 注意：服务端禁止出现 campusAssoc 字段（传则会 500）。
     */
    @Serializable
    data class RoomQueryBody(
        val currentPage: Int,
        val pageSize: Int,
        val buildingIds: List<Long>,
        val roomTypeIds: List<Long> = emptyList(),
        val floors: List<Int> = emptyList(),
        val minSeat: String = "",
        val maxSeat: String = "",
        val date: String,
    )

    // ── API ──────────────────────────────────────────────────────────────

    suspend fun fetchSemesters(userToken: String): List<SemesterDto> =
        getData(ALL_SEMESTERS_URL, userToken, "学期列表")

    suspend fun fetchCurrentSemester(userToken: String): SemesterDto? =
        getData(CURRENT_SEMESTER_URL, userToken, "当前学期")

    suspend fun fetchPeriods(userToken: String): List<PeriodDto> =
        getData(PERIODS_URL, userToken, "节次表")

    suspend fun fetchCourseTable(userToken: String, semesterId: Int): List<Session> {
        val url = "$COURSE_URL/$semesterId?hasExperiment=true"
        val data = getData<List<DatumDto>>(url, userToken, "课表")
        val out = ArrayList<Session>(data.size * 2)
        for (datum in data) {
            val c = datum.course
            for (s in datum.schedules) {
                val date = s.date?.take(10)
                val hasGrid = s.weekIndex > 0 && s.weekday in 1..7 && s.startUnit > 0
                if (!hasGrid && date == null) continue
                val endUnit = if (s.endUnit >= s.startUnit) s.endUnit else s.startUnit
                out += Session(
                    courseCode = c.code.ifBlank { c.nameZh },
                    courseName = c.nameZh,
                    courseId = c.id,
                    credits = c.credits,
                    openDepartment = datum.openDepartment?.nameZh,
                    teachers = datum.teacherAssignmentList.filter { it.isNotBlank() },
                    weekIndex = s.weekIndex,
                    weekday = s.weekday,
                    startUnit = s.startUnit,
                    endUnit = endUnit,
                    date = date,
                    startTime = s.startTime.takeIf { it.isNotBlank() },
                    endTime = s.endTime.takeIf { it.isNotBlank() },
                    teacherName = s.teacherName?.takeIf { it.isNotBlank() },
                    roomText = roomTextOf(s),
                    campusText = s.room?.campus?.nameZh,
                    customPlace = s.customPlace?.takeIf { it.isNotBlank() },
                    experiment = s.lessonType == LESSON_TYPE_EXPERIMENT,
                )
            }
        }
        return out
    }

    suspend fun fetchCampuses(userToken: String): List<CampusDto> =
        getData("$MICRO/room/place/campus", userToken, "校区列表")

    suspend fun fetchBuildings(userToken: String, campusAssoc: Long?): List<BuildingDto> =
        getData("$MICRO/room/place/building?campusAssoc=${campusAssoc ?: ""}", userToken, "楼栋列表")

    suspend fun fetchRooms(
        userToken: String,
        body: RoomQueryBody,
    ): ClassroomPageDto = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(RoomQueryBody.serializer(), body)
        val request = Request.Builder()
            .url("$MICRO/room/place/rooms".toHttpUrl())
            .header("Authorization", userToken)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接教务系统，请检查网络", e)
        }
        response.use {
            val text = it.body?.string().orEmpty()
            authRejectOf(it.code, "教室占用")?.let { err ->
                throw rejectExplained(it.code, "教室占用", userToken, err)
            }
            if (!it.isSuccessful) {
                redirectGuardOf(it.code, it.header("Location"))
                throw AppError.Server(it.code, "教室查询失败（HTTP ${it.code}）：${serverMessageOf(text)}")
            }
            val env = try {
                json.decodeFromString<Envelope<ClassroomPageDto>>(text)
            } catch (e: Exception) {
                val reason = e.message?.replace('\n', ' ')?.take(200) ?: e.javaClass.simpleName
                Log.w(TAG_AUTH, "教室查询解析失败：$reason | ${text.take(240)}")
                throw AppError.Parse("教室查询响应无法解析：$reason（顶层字段：${topKeys(text)}）", e)
            }
            if (!env.isOk()) {
                val reason = env.message ?: env.msg
                throw AppError.Server(
                    env.statusCode(),
                    if (!reason.isNullOrBlank()) {
                        "教室查询失败：$reason"
                    } else {
                        "教室查询失败（顶层字段：${topKeys(text)}）"
                    },
                )
            }
            env.data ?: throw AppError.Parse("教室查询响应缺少 data")
        }
    }

    internal fun roomTextOf(s: ScheduleDto): String? {
        val room = s.room
        val building = room?.building?.nameZh
        val name = room?.nameZh
        val raw = when {
            !building.isNullOrBlank() && !name.isNullOrBlank() -> "$building $name"
            !name.isNullOrBlank() -> name
            !s.customPlace.isNullOrBlank() -> s.customPlace
            else -> null
        }
        return ScheduleText.tidyPlace(raw)
    }

    private fun redirectGuardOf(code: Int, location: String?) {
        if (code in 300..399) {
            val url = location?.let { runCatching { it.toHttpUrl() }.getOrNull() }
            if (url != null && url.host.endsWith("nox.zzu.edu.cn")) {
                throw AppError.ZeroTrustAuthRequired(
                    "校园网零信任安全网关（nox.zzu.edu.cn）要求认证：请用手机浏览器访问 jwxt.zzu.edu.cn 完成一次登录认证后再刷新。",
                )
            }
            Log.w(TAG_AUTH, "教务重定向 HTTP $code -> ${url?.host ?: location?.take(80)}")
        }
    }

    private fun serverMessageOf(text: String): String = try {
        val root = json.parseToJsonElement(text) as? JsonObject
        val message = (root?.get("message") as? JsonPrimitive)?.content
        message?.take(200) ?: text.take(150)
    } catch (_: Exception) {
        text.take(150)
    }

    private fun topKeys(text: String): String = try {
        (json.parseToJsonElement(text) as? JsonObject)?.keys?.joinToString(",") ?: "非对象"
    } catch (_: Exception) {
        "无法解析"
    }

    private suspend fun rejectExplained(
        code: Int,
        what: String,
        userToken: String,
        fallback: AppError,
    ): AppError {
        if (code != 401 && code != 403) return fallback
        val probe = runCatching { UndergradIdentityProbe.probe(userToken, client) }.getOrNull() ?: return fallback
        return when (probe.track) {
            AcademicTrack.NOT_UNDERGRAD -> AppError.Server(
                code,
                "当前账号在本科教务没有课表权限（$what · HTTP $code），可能是研究生账号；一卡通与宿舍电费仍可正常查询。",
            )
            else -> fallback
        }
    }

    private suspend inline fun <reified T> getData(
        url: String,
        userToken: String,
        what: String,
    ): T = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url.toHttpUrl())
            .header("Authorization", userToken)
            .get()
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw AppError.Network("无法连接教务系统，请检查网络", e)
        }

        response.use {
            val text = it.body?.string().orEmpty()
            authRejectOf(it.code, what)?.let { err ->
                throw rejectExplained(it.code, what, userToken, err)
            }
            if (!it.isSuccessful) {
                redirectGuardOf(it.code, it.header("Location"))
                throw AppError.Server(it.code, "教务返回 HTTP ${it.code}（$what）")
            }

            // 零信任网关/门户鉴权失效时不给 401，而是回 200 + 一段 HTML 登录页；
            // 那种响应交给 JSON 解析器只会得到"第 0 个字符不是 {"，必须先识别成人话。
            val head = text.trimStart()
            if (head.isEmpty()) {
                throw AppError.Parse("教务${what}响应为空（HTTP ${it.code}，响应体 0 字节）")
            }
            if (head.startsWith("<")) {
                Log.w(TAG_AUTH, "教务${what}返回网页：${head.take(160)}")
                throw AppError.ZeroTrustAuthRequired(
                    "教务返回的是网页而不是数据（$what），通常是校园网零信任网关要求重新认证：" +
                        "请用手机浏览器打开 jwxt.zzu.edu.cn 完成一次登录，再回 App 重试。",
                )
            }

            val env = try {
                json.decodeFromString<Envelope<T>>(text)
            } catch (e: Exception) {
                // 反序列化异常的消息里带着"哪个字段、什么类型"的精确坐标（kotlinx 会给出 JSON path），
                // 这是不抓包也能定位协议漂移的唯一线索；原因放最前面，避免被 UI 省略号切掉。
                val reason = e.message?.replace('\n', ' ')?.take(200) ?: e.javaClass.simpleName
                Log.w(TAG_AUTH, "教务${what}解析失败：$reason | ${text.take(300)}")
                throw AppError.Parse(
                    "教务${what}响应无法解析：$reason（顶层字段：${topKeys(text)}）",
                    e,
                )
            }
            if (!env.isOk()) {
                // 服务端没给 msg/message 时把状态码与顶层字段名带进错误文案：
                // 若这里恒为 result=缺失/code=缺失，说明该接口用别的字段表示状态，属包结构不匹配。
                val reason = env.msg ?: env.message
                val detail = if (!reason.isNullOrBlank()) {
                    "教务${what}失败：$reason"
                } else {
                    "教务${what}失败（result=${env.result ?: "缺失"}，code=${env.code ?: "缺失"}，" +
                        "success=${env.success ?: "缺失"}，顶层字段：${topKeys(text)}）"
                }
                Log.w(TAG_AUTH, "$detail | ${text.take(180)}")
                throw AppError.Server(env.statusCode(), detail)
            }
            env.data ?: throw AppError.Parse("教务${what}响应缺少 data")
        }
    }

    companion object {
        private const val TAG_AUTH = "EasAuth"
        internal const val LESSON_TYPE_EXPERIMENT = "EXPERIMENT"
        internal const val JWXT = "https://jwxt.zzu.edu.cn"
        private const val MICRO = "$JWXT/eams-micro-server/api/v1"
        private const val ALL_SEMESTERS_URL = "$JWXT/eams-door/api/v1/calendar/get-all-semesters"
        private const val COURSE_URL = "$MICRO/lesson/student/course-table"
        private const val CURRENT_SEMESTER_URL = "$MICRO/semester/current-semester"
        private const val PERIODS_URL = "$MICRO/room/system/course-units"

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        internal fun authRejectOf(code: Int, what: String): AppError? = when (code) {
            401 -> AppError.ReLoginRequired("教务登录态已失效（HTTP 401 · $what），请重新登录统一认证")
            403 -> AppError.Server(403, "教务拒绝访问（HTTP 403 · $what）：账号可能无对应权限")
            else -> null
        }
    }
}

/**
 * 宽容字符串解码：数字 / 字符串 / null 都收，统一取文本内容（null → 空串）。
 *
 * 用于教务把同一字段在不同微服务里用不同 JSON 类型下发的场景（如 `startTime`）。
 */
internal object FlexibleText : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleText", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val input = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = input.decodeJsonElement()) {
            is JsonNull -> ""
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

/**
 * 宽容整数解码：`7` / `"7"` / `7.0` / null 都能读出来（读不出就是 0）。
 *
 * 教务的节次与周次偶尔以字符串下发，严格解码会让整份课表一起失败。
 */
internal object FlexibleInt : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleInt", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        val input = decoder as? JsonDecoder ?: return decoder.decodeInt()
        val raw = when (val element = input.decodeJsonElement()) {
            is JsonNull -> return 0
            is JsonPrimitive -> element.content
            else -> return 0
        }.trim()
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt() ?: 0
    }

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}
