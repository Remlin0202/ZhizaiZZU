package com.zzu.zhizai.data.eas

import android.util.Log
import com.zzu.zhizai.core.AppError
import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.WeekAlignment
import com.zzu.zhizai.data.auth.AuthRepository
import com.zzu.zhizai.data.db.CourseSessionDao
import com.zzu.zhizai.data.db.CourseSessionEntity
import com.zzu.zhizai.data.db.PeriodDao
import com.zzu.zhizai.data.db.PeriodEntity
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.EmptyClassroom
import com.zzu.zhizai.data.model.EmptyClassroomResult
import com.zzu.zhizai.data.prefs.AppPrefsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * 郑州大学本科教务课表、节次时刻与空教室仓储（Room 离线缓存 + 在线同步，未登录时提供演示兜底）。
 */
class CourseRepository(
    private val authRepo: AuthRepository,
    private val easClient: EasClient,
    private val sessionDao: CourseSessionDao,
    private val periodDao: PeriodDao,
    private val prefsStore: AppPrefsStore,
) {

    data class SyncResult(
        val semesterName: String,
        val sessionCount: Int,
        val periodCount: Int,
    )

    private val customCourses = mutableListOf<Course>()

    private val sampleCourses = listOf(
        Course(
            id = "s1",
            name = "高等数学 (A)Ⅱ",
            teacher = "张教授",
            location = "核心教学区 2区305",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            startWeek = 1,
            endWeek = 16,
            startTime = "08:00",
            endTime = "09:40",
        ),
        Course(
            id = "s2",
            name = "数据结构与算法",
            teacher = "李副教授",
            location = "北核心教学区 3区201",
            dayOfWeek = 1,
            startSection = 5,
            endSection = 6,
            startWeek = 1,
            endWeek = 16,
            startTime = "14:00",
            endTime = "15:40",
        ),
        Course(
            id = "s3",
            name = "机器学习与智能体导论",
            teacher = "王教授",
            location = "南核心教学区 1区402",
            dayOfWeek = 2,
            startSection = 1,
            endSection = 2,
            startWeek = 1,
            endWeek = 16,
            startTime = "08:00",
            endTime = "09:40",
        ),
        Course(
            id = "s4",
            name = "大学英语Ⅳ",
            teacher = "赵老师",
            location = "东教学区 102",
            dayOfWeek = 2,
            startSection = 7,
            endSection = 8,
            startWeek = 1,
            endWeek = 16,
            startTime = "16:10",
            endTime = "17:50",
        ),
        Course(
            id = "s5",
            name = "Android 原生应用开发",
            teacher = "陈老师",
            location = "信息工程学院实验楼 308",
            dayOfWeek = 3,
            startSection = 3,
            endSection = 4,
            startWeek = 1,
            endWeek = 16,
            startTime = "10:10",
            endTime = "11:50",
        ),
        Course(
            id = "s6",
            name = "计算机网络",
            teacher = "刘教授",
            location = "核心教学区 5区101",
            dayOfWeek = 4,
            startSection = 5,
            endSection = 6,
            startWeek = 1,
            endWeek = 16,
            startTime = "14:00",
            endTime = "15:40",
        ),
        Course(
            id = "s7",
            name = "大学物理 (B)Ⅰ",
            teacher = "周教授",
            location = "物理馆 X101",
            dayOfWeek = 5,
            startSection = 3,
            endSection = 4,
            startWeek = 1,
            endWeek = 16,
            startTime = "10:10",
            endTime = "11:50",
        ),
    )

    suspend fun syncFromEas(): SyncResult {
        val token = authRepo.requireCasToken()

        // 学期列表（eams-door）与当前学期（eams-micro-server）分属两个微服务，后者可能单独失败：
        // 微服务维护、零信任网关拦截、或该账号所在学期未开放。因此不能让「当前学期」一失败就整体中断。
        // 注意 EasClient.getData 失败时是抛异常而不是返回 null，所以下面的 ?: 回退链路
        // 必须靠 runCatching 才真正可达（否则后两级永远是死代码）。
        val semestersAttempt = runCatching { easClient.fetchSemesters(token) }
        val semesters = semestersAttempt.getOrDefault(emptyList())
        val currentAttempt = runCatching { easClient.fetchCurrentSemester(token) }
        // 令牌失效、零信任拦截属于「必须用户处理」的错误，直接上抛，不要吞掉换成模糊文案。
        when (val failure = currentAttempt.exceptionOrNull()) {
            null -> Unit
            is CancellationException -> throw failure
            is AppError.ReLoginRequired -> throw failure
            is AppError.ZeroTrustAuthRequired -> throw failure
            else -> Unit
        }
        val current = currentAttempt.getOrNull()?.takeIf { it.id > 0 }
            ?: semesters.firstOrNull { it.id > 0 && it.countInTerm }
            ?: semesters.firstOrNull { it.id > 0 }
            ?: throw semesterUnavailable(semestersAttempt, currentAttempt)

        val periods = runCatching { easClient.fetchPeriods(token) }.getOrDefault(emptyList())
        if (periods.isNotEmpty()) {
            periodDao.upsertAll(
                periods.map {
                    PeriodEntity(
                        indexNo = it.indexNo,
                        nameZh = it.nameZh,
                        startTime = it.startTime,
                        endTime = it.endTime,
                        dayPart = it.dayPart,
                        segmentIndex = it.segmentIndex,
                    )
                },
            )
        }

        val sessions = easClient.fetchCourseTable(token, current.id)
        val entities = sessions.map { s ->
            CourseSessionEntity(
                semesterId = current.id,
                courseCode = s.courseCode,
                courseName = s.courseName,
                credits = s.credits,
                teacherName = s.teacherName ?: s.teachers.joinToString("、"),
                location = s.roomText ?: s.customPlace ?: "待定教室",
                campusText = s.campusText.orEmpty(),
                dayOfWeek = s.weekday,
                startSection = s.startUnit,
                endSection = s.endUnit,
                weekIndex = s.weekIndex,
                date = s.date,
                startTime = s.startTime,
                endTime = s.endTime,
                experiment = s.experiment,
            )
        }
        sessionDao.replaceSemester(current.id, entities)

        val matchedMeta = semesters.firstOrNull { it.id == current.id } ?: current
        val weekIndices = matchedMeta.weekIndices.ifEmpty {
            entities.mapNotNull { it.weekIndex.takeIf { w -> w > 0 } }.distinct().sorted()
        }
        prefsStore.saveSemesterMeta(
            AppPrefsStore.SemesterMeta(
                id = matchedMeta.id,
                name = matchedMeta.nameZh.ifBlank { matchedMeta.code },
                startDateIso = matchedMeta.startDate?.take(10),
                weekStartOnSunday = matchedMeta.weekStartOnSunday,
                weekIndices = weekIndices,
            ),
        )
        prefsStore.lastScheduleSyncAt = System.currentTimeMillis()
        return SyncResult(
            semesterName = matchedMeta.nameZh.ifBlank { matchedMeta.code },
            sessionCount = entities.size,
            periodCount = periods.size,
        )
    }

    /**
     * 两个学期接口都拿不到可用学期时，把两侧的原始失败原因合进同一条错误里，
     * 避免用户只看到一句「未从教务获取到有效学期信息」而无法判断是哪一环断了。
     */
    private fun semesterUnavailable(
        semesters: Result<List<EasClient.SemesterDto>>,
        current: Result<EasClient.SemesterDto?>,
    ): AppError {
        val currentReason = current.exceptionOrNull()?.message
        val listReason = semesters.exceptionOrNull()?.message
        val detail = buildList {
            if (!currentReason.isNullOrBlank()) add("当前学期：$currentReason")
            if (!listReason.isNullOrBlank()) add("学期列表：$listReason")
            if (isEmpty()) add("两个接口均未返回可用学期（学期列表为空或学期 id 缺失）")
        }.joinToString("；")
        Log.w(TAG, "教务学期解析失败 -> $detail")
        return AppError.Parse("未从教务获取到有效学期信息（$detail）")
    }

    suspend fun clearSyncedData() {
        sessionDao.clearAll()
        periodDao.clearAll()
    }

    fun currentSemesterName(): String? = prefsStore.loadSemesterMeta()?.name?.takeIf { it.isNotBlank() }

    /** 计算指定日期所属教学周；若尚未同步真实学期，返回演示默认周次 5 */
    fun currentTeachingWeek(date: LocalDate = LocalDate.now()): Int {
        val meta = prefsStore.loadSemesterMeta() ?: return 5
        val startDate = meta.startDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val calculated = WeekAlignment.indexOf(
            startDate = startDate,
            weekStartOnSunday = meta.weekStartOnSunday,
            weekIndices = meta.weekIndices,
            date = date,
        )
        return calculated ?: meta.weekIndices.firstOrNull() ?: 1
    }

    suspend fun isUsingSampleData(): Boolean = withContext(Dispatchers.IO) {
        val meta = prefsStore.loadSemesterMeta() ?: return@withContext true
        sessionDao.countBySemester(meta.id) == 0
    }

    suspend fun getCoursesForDate(date: LocalDate): List<Course> {
        val week = currentTeachingWeek(date)
        return getCoursesForDay(week = week, dayOfWeek = date.dayOfWeek.value, explicitDate = date)
    }

    suspend fun getCoursesForDay(
        week: Int,
        dayOfWeek: Int,
        explicitDate: LocalDate? = null,
    ): List<Course> = withContext(Dispatchers.IO) {
        val meta = prefsStore.loadSemesterMeta()
        val periodsByIdx = periodDao.all().associateBy { it.indexNo }

        val dbCourses = if (meta != null) {
            val allSessions = sessionDao.bySemester(meta.id)
            if (allSessions.isNotEmpty()) {
                val startDate = meta.startDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val targetDateStr = (explicitDate
                    ?: ScheduleText.mondayOf(startDate, week)?.plusDays((dayOfWeek - 1).toLong()))
                    ?.toString()

                allSessions.filter { s ->
                    val weekMatch = s.weekIndex == week && s.dayOfWeek == dayOfWeek
                    val dateMatch = targetDateStr != null && s.date == targetDateStr
                    weekMatch || dateMatch
                }.map { s ->
                    val startHm = ScheduleText.timeOfDay(s.startTime)
                        ?: formatPeriodStart(periodsByIdx, s.startSection)
                    val endHm = ScheduleText.timeOfDay(s.endTime)
                        ?: formatPeriodEnd(periodsByIdx, s.endSection)
                    Course(
                        id = "${s.courseCode}_${s.weekIndex}_${s.dayOfWeek}_${s.startSection}_${s.id}",
                        name = if (s.experiment) "${s.courseName} [实验]" else s.courseName,
                        teacher = s.teacherName,
                        location = s.location,
                        dayOfWeek = if (s.dayOfWeek in 1..7) s.dayOfWeek else dayOfWeek,
                        startSection = s.startSection,
                        endSection = s.endSection,
                        startWeek = s.weekIndex,
                        endWeek = s.weekIndex,
                        date = s.date,
                        startTime = startHm,
                        endTime = endHm,
                        experiment = s.experiment,
                        credits = s.credits,
                    )
                }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val usingFallback = meta == null || sessionDao.countBySemester(meta.id) == 0
        val base = if (usingFallback) {
            sampleCourses.filter { it.dayOfWeek == dayOfWeek && week in it.startWeek..it.endWeek }
        } else {
            dbCourses
        }

        val custom = customCourses.filter { it.dayOfWeek == dayOfWeek && week in it.startWeek..it.endWeek }
        (base + custom)
            .distinctBy { Triple(it.name, it.startSection, it.location) }
            .sortedBy { it.startSection }
    }

    suspend fun getAllCourses(): List<Course> = withContext(Dispatchers.IO) {
        val meta = prefsStore.loadSemesterMeta()
        val synced = if (meta != null) {
            val rows = sessionDao.bySemester(meta.id)
            rows.groupBy { it.courseCode to it.courseName }.map { (_, list) ->
                val first = list.first()
                val minW = list.minOfOrNull { it.weekIndex } ?: 1
                val maxW = list.maxOfOrNull { it.weekIndex } ?: 18
                Course(
                    id = first.courseCode,
                    name = first.courseName,
                    teacher = first.teacherName,
                    location = first.location,
                    dayOfWeek = first.dayOfWeek,
                    startSection = first.startSection,
                    endSection = first.endSection,
                    startWeek = minW,
                    endWeek = maxW,
                    credits = first.credits,
                )
            }
        } else {
            emptyList()
        }
        if (synced.isNotEmpty()) synced + customCourses else sampleCourses + customCourses
    }

    fun addCustomCourse(course: Course) {
        customCourses.add(course.copy(id = UUID.randomUUID().toString(), isCustom = true))
    }

    suspend fun getSectionTime(section: Int): Pair<LocalTime, LocalTime> = withContext(Dispatchers.IO) {
        val cached = periodDao.all().firstOrNull { it.indexNo == section }
        if (cached != null && cached.startTime > 0 && cached.endTime > 0) {
            return@withContext hhmmToLocalTime(cached.startTime) to hhmmToLocalTime(cached.endTime)
        }
        defaultSectionTime(section)
    }

    /**
     * 查询教务空教室（复用 `/room/place/campus|building|rooms`）。
     */
    suspend fun queryEmptyClassrooms(
        campusKeyword: String? = null,
        buildingKeyword: String? = null,
        date: LocalDate = LocalDate.now(),
        targetSections: List<Int> = listOf(1, 2),
    ): EmptyClassroomResult {
        val token = authRepo.requireCasToken()
        val profileCampus = prefsStore.loadUserProfile().campus
        val effectiveCampusKw = campusKeyword?.takeIf { it.isNotBlank() } ?: profileCampus

        val campuses = easClient.fetchCampuses(token)
        val matchedCampus = campuses.firstOrNull {
            effectiveCampusKw.contains(it.nameZh) || it.nameZh.contains(effectiveCampusKw)
        } ?: campuses.firstOrNull { it.nameZh.contains("主") } ?: campuses.firstOrNull()
            ?: throw AppError.Server(0, "未查询到可用校区列表")

        val buildings = easClient.fetchBuildings(token, matchedCampus.id)
        val targetBuildings = if (!buildingKeyword.isNullOrBlank()) {
            buildings.filter { it.nameZh.contains(buildingKeyword, ignoreCase = true) }.take(2)
        } else {
            buildings.filter {
                it.nameZh.contains("核心") || it.nameZh.contains("教学") || it.nameZh.contains("楼")
            }.take(2).ifEmpty { buildings.take(2) }
        }
        if (targetBuildings.isEmpty()) {
            throw AppError.Server(0, "在「${matchedCampus.nameZh}」未找到匹配的楼栋（关键词：${buildingKeyword ?: "全部"}）")
        }

        val periods = periodDao.all().ifEmpty {
            runCatching { easClient.fetchPeriods(token) }.getOrDefault(emptyList()).map {
                PeriodEntity(it.indexNo, it.nameZh, it.startTime, it.endTime, it.dayPart, it.segmentIndex)
            }.also { if (it.isNotEmpty()) periodDao.upsertAll(it) }
        }
        val periodWindows = targetSections.associateWith { sec ->
            val p = periods.firstOrNull { it.indexNo == sec }
            if (p != null && p.startTime > 0 && p.endTime > 0) {
                p.startTime to p.endTime
            } else {
                val (st, et) = defaultSectionTime(sec)
                (st.hour * 100 + st.minute) to (et.hour * 100 + et.minute)
            }
        }

        val allClassrooms = mutableListOf<EmptyClassroom>()
        val buildingMap = targetBuildings.associateBy { it.id }

        val page = easClient.fetchRooms(
            userToken = token,
            body = EasClient.RoomQueryBody(
                currentPage = 1,
                pageSize = 60,
                buildingIds = targetBuildings.map { it.id },
                date = date.toString(),
            ),
        )

        for (room in page.data) {
            if (!room.enabled || room.virtual) continue
            val occs = room.roomOccupationInfoVms
            val freeSecs = targetSections.filter { sec ->
                val (secStart, secEnd) = periodWindows[sec] ?: return@filter true
                occs.none { occ -> occ.startTime < secEnd && occ.endTime > secStart }
            }
            if (freeSecs.size == targetSections.size) {
                val bName = buildingMap[room.buildingId]?.nameZh ?: targetBuildings.first().nameZh
                val busySummary = if (occs.isEmpty()) {
                    "全天无占用"
                } else {
                    "今日有${occs.size}段占用，目标时段空闲"
                }
                allClassrooms += EmptyClassroom(
                    id = room.id,
                    name = ScheduleText.tidyPlace(room.nameZh) ?: room.nameZh,
                    buildingName = bName,
                    campusName = room.campusNameZh ?: matchedCampus.nameZh,
                    seats = room.seatsForLesson,
                    freeSections = freeSecs,
                    busySummary = busySummary,
                )
            }
        }

        val sorted = allClassrooms.sortedWith(
            compareByDescending<EmptyClassroom> { it.seats }.thenBy { it.name },
        )
        return EmptyClassroomResult(
            date = date.toString(),
            campusName = matchedCampus.nameZh,
            buildingName = targetBuildings.joinToString("、") { it.nameZh },
            targetSections = targetSections,
            rooms = sorted.take(15),
        )
    }

    private fun formatPeriodStart(map: Map<Int, PeriodEntity>, section: Int): String {
        val p = map[section]
        return if (p != null && p.startTime > 0) ScheduleText.formatHhMm(p.startTime)
        else defaultSectionTime(section).first.let { String.format("%02d:%02d", it.hour, it.minute) }
    }

    private fun formatPeriodEnd(map: Map<Int, PeriodEntity>, section: Int): String {
        val p = map[section]
        return if (p != null && p.endTime > 0) ScheduleText.formatHhMm(p.endTime)
        else defaultSectionTime(section).second.let { String.format("%02d:%02d", it.hour, it.minute) }
    }

    private fun hhmmToLocalTime(hhmm: Int): LocalTime =
        LocalTime.of((hhmm / 100).coerceIn(0, 23), (hhmm % 100).coerceIn(0, 59))

    companion object {
        private const val TAG = "CourseRepo"

        fun defaultSectionTime(section: Int): Pair<LocalTime, LocalTime> = when (section) {
            1 -> LocalTime.of(8, 0) to LocalTime.of(8, 45)
            2 -> LocalTime.of(8, 55) to LocalTime.of(9, 40)
            3 -> LocalTime.of(10, 10) to LocalTime.of(10, 55)
            4 -> LocalTime.of(11, 5) to LocalTime.of(11, 50)
            5 -> LocalTime.of(14, 0) to LocalTime.of(14, 45)
            6 -> LocalTime.of(14, 55) to LocalTime.of(15, 40)
            7 -> LocalTime.of(16, 10) to LocalTime.of(16, 55)
            8 -> LocalTime.of(17, 5) to LocalTime.of(17, 50)
            9 -> LocalTime.of(19, 0) to LocalTime.of(19, 45)
            10 -> LocalTime.of(19, 55) to LocalTime.of(20, 40)
            else -> LocalTime.of(8, 0) to LocalTime.of(8, 45)
        }
    }
}
