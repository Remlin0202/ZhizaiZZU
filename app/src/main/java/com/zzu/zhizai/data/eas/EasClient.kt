package com.zzu.zhizai.data.eas

import android.util.Log
import com.zzu.zhizai.core.AppError
import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.domain.AcademicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
        val result: Int = -1,
        val msg: String? = null,
        val message: String? = null,
        val data: T? = null,
    )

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

    @Serializable
    data class ScheduleDto(
        val weekday: Int = 0,
        val startUnit: Int = 0,
        val endUnit: Int = 0,
        val weekIndex: Int = 0,
        val date: String? = null,
        val startTime: String? = null,
        val endTime: String? = null,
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
                    startTime = s.startTime,
                    endTime = s.endTime,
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
                throw AppError.Parse("教室查询响应无法解析（顶层字段：${topKeys(text)}）", e)
            }
            if (env.result != 0) {
                throw AppError.Server(env.result, "教室查询失败：${env.message ?: env.msg ?: "未知原因"}")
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

            val env = try {
                json.decodeFromString<Envelope<T>>(text)
            } catch (e: Exception) {
                throw AppError.Parse("教务${what}响应无法解析（顶层字段：${topKeys(text)}）", e)
            }
            if (env.result != 0) {
                throw AppError.Server(env.result, "教务${what}失败：${env.msg ?: env.message ?: "未知原因"}")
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
