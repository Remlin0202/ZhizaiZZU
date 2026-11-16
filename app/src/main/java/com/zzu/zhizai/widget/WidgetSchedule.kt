package com.zzu.zhizai.widget

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.WeekAlignment
import com.zzu.zhizai.data.db.CardTransactionEntity
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.prefs.AppPrefsStore
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min

/**
 * 桌面小组件通用课表与统计纯函数计算层（无 Android 依赖，便于单元测试验证边界）。
 */
internal object WidgetSchedule {

    private val HM_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    enum class SyncVisualState {
        UNSYNCED,
        VACATION,
        ACTIVE,
    }

    data class NextClassPlan(
        val visualState: SyncVisualState,
        val headerText: String,
        val remainingCount: Int,
        val focusedCourse: Course?,
        val focusedRange: String,
        val focusedPlace: String,
        val previewLine: String?,
        val statusTitle: String?,
        val statusMessage: String?,
    )

    data class WeekSlotCell(
        val startSlot: Int, // 0..4 对应第1-2, 3-4, 5-6, 7-8, 9-10节
        val slotSpan: Int,
        val course: Course?,
        val timeRange: String,
        val place: String,
    )

    data class CardSpendSummary(
        val todaySpendYuan: Double,
        val weekSpendYuan: Double,
        val weekCount: Int,
    )

    fun resolveScheduleState(
        isScheduleSynced: Boolean,
        semesterMeta: AppPrefsStore.SemesterMeta?,
        date: LocalDate,
    ): SyncVisualState {
        if (!isScheduleSynced) return SyncVisualState.UNSYNCED
        val startDate = semesterMeta?.startDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (semesterMeta != null && startDate != null) {
            val week = WeekAlignment.indexOf(
                startDate = startDate,
                weekStartOnSunday = semesterMeta.weekStartOnSunday,
                weekIndices = semesterMeta.weekIndices,
                date = date,
            )
            if (week == null) return SyncVisualState.VACATION
        }
        return SyncVisualState.ACTIVE
    }

    fun resolveTimePair(
        course: Course,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): Pair<LocalTime, LocalTime> {
        val defaultStart = sectionTimeProvider(course.startSection).first
        val defaultEnd = sectionTimeProvider(course.endSection).second
        val parsedStart = course.startTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val parsedEnd = course.endTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        return (parsedStart ?: defaultStart) to (parsedEnd ?: defaultEnd)
    }

    fun formatRange(
        course: Course,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): String {
        val (s, e) = resolveTimePair(course, sectionTimeProvider)
        return "${s.format(HM_FMT)}-${e.format(HM_FMT)}"
    }

    fun formatPlace(raw: String?): String =
        ScheduleText.tidyPlace(raw) ?: "待定教室"

    /**
     * 过滤某天从 [nowTime] 起尚未下课的课程（按节次升序）。
     */
    fun filterRemainingToday(
        todayCourses: List<Course>,
        nowTime: LocalTime,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): List<Course> {
        return todayCourses
            .sortedBy { it.startSection }
            .filter { course ->
                val (_, end) = resolveTimePair(course, sectionTimeProvider)
                !end.isBefore(nowTime)
            }
    }

    /**
     * 计算 2×2「下一节课」组件的显示方案。
     */
    fun nextClassPlan(
        visualState: SyncVisualState,
        currentWeek: Int,
        todayCourses: List<Course>,
        tomorrowCourses: List<Course>,
        nowTime: LocalTime,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): NextClassPlan {
        if (visualState == SyncVisualState.UNSYNCED) {
            return NextClassPlan(
                visualState = SyncVisualState.UNSYNCED,
                headerText = "智在郑大",
                remainingCount = 0,
                focusedCourse = null,
                focusedRange = "",
                focusedPlace = "",
                previewLine = null,
                statusTitle = "尚未同步课表",
                statusMessage = "点此登录教务同步",
            )
        }
        if (visualState == SyncVisualState.VACATION) {
            return NextClassPlan(
                visualState = SyncVisualState.VACATION,
                headerText = "假期中",
                remainingCount = 0,
                focusedCourse = null,
                focusedRange = "",
                focusedPlace = "",
                previewLine = null,
                statusTitle = "假期中",
                statusMessage = "期待新学期",
            )
        }

        val remainingToday = filterRemainingToday(todayCourses, nowTime, sectionTimeProvider)
        val sortedTomorrow = tomorrowCourses.sortedBy { it.startSection }

        return when {
            remainingToday.isNotEmpty() -> {
                val first = remainingToday.first()
                val second = remainingToday.getOrNull(1)
                val preview = second?.let { c ->
                    val (st, _) = resolveTimePair(c, sectionTimeProvider)
                    "→ ${st.format(HM_FMT)} ${c.name}"
                }
                NextClassPlan(
                    visualState = SyncVisualState.ACTIVE,
                    headerText = "今天 · 第 $currentWeek 周",
                    remainingCount = remainingToday.size,
                    focusedCourse = first,
                    focusedRange = formatRange(first, sectionTimeProvider),
                    focusedPlace = formatPlace(first.location),
                    previewLine = preview,
                    statusTitle = null,
                    statusMessage = null,
                )
            }
            sortedTomorrow.isNotEmpty() -> {
                val first = sortedTomorrow.first()
                val second = sortedTomorrow.getOrNull(1)
                val preview = second?.let { c ->
                    val (st, _) = resolveTimePair(c, sectionTimeProvider)
                    "→ ${st.format(HM_FMT)} ${c.name}"
                }
                NextClassPlan(
                    visualState = SyncVisualState.ACTIVE,
                    headerText = "明日预告 · 第 $currentWeek 周",
                    remainingCount = sortedTomorrow.size,
                    focusedCourse = first,
                    focusedRange = formatRange(first, sectionTimeProvider),
                    focusedPlace = formatPlace(first.location),
                    previewLine = preview,
                    statusTitle = null,
                    statusMessage = null,
                )
            }
            else -> {
                val header = if (todayCourses.isNotEmpty()) "今日已结课 · 第 $currentWeek 周" else "今天 · 第 $currentWeek 周"
                NextClassPlan(
                    visualState = SyncVisualState.ACTIVE,
                    headerText = header,
                    remainingCount = 0,
                    focusedCourse = null,
                    focusedRange = "",
                    focusedPlace = "",
                    previewLine = null,
                    statusTitle = "无课程",
                    statusMessage = if (todayCourses.isNotEmpty()) "今日课程已全部结束" else "今明暂无课程安排",
                )
            }
        }
    }

    /**
     * 按实时控件高度估算「今明课表」单列最多展示课程行数。
     */
    fun maxCourseRowsForHeightDp(heightDp: Int): Int = when {
        heightDp <= 0 -> 2
        heightDp < 155 -> 1
        heightDp < 225 -> 2
        heightDp < 290 -> 3
        else -> 4
    }

    /**
     * 将单天课程列表映射为对齐的 5 大节网格槽位（支持 3~4 节跨两大节连堂占多槽高）。
     */
    fun buildDayWeekCells(
        dayCourses: List<Course>,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): List<WeekSlotCell> {
        val sorted = dayCourses.sortedBy { it.startSection }
        val result = mutableListOf<WeekSlotCell>()
        var slot = 0
        while (slot < 5) {
            val secMin = slot * 2 + 1
            val secMax = slot * 2 + 2
            val match = sorted.firstOrNull { c ->
                val cs = c.startSection.coerceIn(1, 10)
                val ce = max(cs, c.endSection.coerceIn(1, 10))
                val cStartSlot = (cs - 1) / 2
                cStartSlot == slot && cs <= secMax && ce >= secMin
            }
            if (match != null) {
                val cs = match.startSection.coerceIn(1, 10)
                val ce = max(cs, match.endSection.coerceIn(1, 10))
                val endSlot = min(4, (ce - 1) / 2)
                val span = (endSlot - slot + 1).coerceAtLeast(1)
                result += WeekSlotCell(
                    startSlot = slot,
                    slotSpan = span,
                    course = match,
                    timeRange = formatRange(match, sectionTimeProvider),
                    place = formatPlace(match.location),
                )
                slot += span
            } else {
                result += WeekSlotCell(
                    startSlot = slot,
                    slotSpan = 1,
                    course = null,
                    timeRange = "",
                    place = "",
                )
                slot += 1
            }
        }
        return result
    }

    /**
     * 统计今日消费与本周（周一 00:00 起）非退款消费汇总。
     */
    fun summarizeCardSpend(
        transactions: List<CardTransactionEntity>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): CardSpendSummary {
        val monday = today.minusDays((today.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
        val weekStartMs = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val todayStartMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrowStartMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        var todaySum = 0.0
        var weekSum = 0.0
        var weekCount = 0

        transactions.forEach { tx ->
            if (tx.isRefund || tx.amount <= 0.0) return@forEach
            val ts = tx.ts.takeIf { it > 0L } ?: parseFallbackDateMs(tx.dateText, zone) ?: return@forEach
            if (ts in weekStartMs until tomorrowStartMs) {
                weekSum += tx.amount
                weekCount += 1
            }
            if (ts in todayStartMs until tomorrowStartMs) {
                todaySum += tx.amount
            }
        }
        return CardSpendSummary(
            todaySpendYuan = todaySum,
            weekSpendYuan = weekSum,
            weekCount = weekCount,
        )
    }

    private fun parseFallbackDateMs(raw: String, zone: ZoneId): Long? {
        val datePart = raw.trim().take(10)
        return runCatching {
            LocalDate.parse(datePart).atStartOfDay(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun shortDate(date: LocalDate): String = "${date.monthValue}.${date.dayOfMonth}"

    fun shortWeekdayChar(dayOfWeek: Int): String = when (dayOfWeek) {
        1 -> "一"
        2 -> "二"
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        7 -> "日"
        else -> ""
    }

    fun formatSyncTimeHm(tsMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (tsMillis <= 0L) return "尚未同步"
        val hm = Instant.ofEpochMilli(tsMillis).atZone(zone).toLocalTime().format(HM_FMT)
        return "$hm 更新"
    }
}
