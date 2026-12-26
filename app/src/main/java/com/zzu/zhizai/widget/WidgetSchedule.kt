package com.zzu.zhizai.widget

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.WeekAlignment
import com.zzu.zhizai.data.db.CardTransactionEntity
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.TodoItem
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

    enum class TodoDayBucket {
        TODAY_OR_OVERDUE,
        TOMORROW,
        LATER_OR_GENERAL,
    }

    data class FusedScheduleColumnPlan(
        val showingTomorrow: Boolean,
        val headerText: String,
        val footerText: String,
        val courses: List<Course>,
        val emptyMessage: String?,
    )

    data class TodayClassesPlan(
        val rolledToTomorrow: Boolean,
        val leftDate: LocalDate,
        val rightDate: LocalDate,
        val leftHeader: String,
        val leftFooter: String,
        val leftCourses: List<Course>,
        val rightHeader: String,
        val rightFooter: String,
        val rightCourses: List<Course>,
    )

    data class TodoWidgetPlan(
        val showingTomorrow: Boolean,
        val headerText: String,
        val footerText: String,
        val items: List<TodoItem>,
        val emptyMessage: String?,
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
        tomorrowWeek: Int = currentWeek,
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
                    headerText = "明日预告 · 第 $tomorrowWeek 周",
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

    /**
     * 计算 4×2「今明课表」双列展示方案：
     * 今日仍有未下课课程时展示「今天 | 明天」；今日全部结课或无课时自动顺延展示「明天 | 后天」。
     */
    fun todayClassesPlan(
        today: LocalDate,
        todayCourses: List<Course>,
        tomorrowCourses: List<Course>,
        dayAfterTomorrowCourses: List<Course>,
        nowTime: LocalTime,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): TodayClassesPlan {
        val tomorrow = today.plusDays(1)
        val dayAfterTomorrow = today.plusDays(2)
        val remainingToday = filterRemainingToday(todayCourses, nowTime, sectionTimeProvider)
        val sortedTomorrow = tomorrowCourses.sortedBy { it.startSection }
        val sortedDayAfter = dayAfterTomorrowCourses.sortedBy { it.startSection }

        return if (remainingToday.isNotEmpty()) {
            TodayClassesPlan(
                rolledToTomorrow = false,
                leftDate = today,
                rightDate = tomorrow,
                leftHeader = "今天 ${shortDate(today)} 周${shortWeekdayChar(today.dayOfWeek.value)}",
                leftFooter = "剩余 ${remainingToday.size} 节",
                leftCourses = remainingToday,
                rightHeader = "明天 ${shortDate(tomorrow)} 周${shortWeekdayChar(tomorrow.dayOfWeek.value)}",
                rightFooter = if (sortedTomorrow.isNotEmpty()) "共有 ${sortedTomorrow.size} 节" else "无课",
                rightCourses = sortedTomorrow,
            )
        } else {
            val todayFinished = todayCourses.isNotEmpty()
            val leftFooter = when {
                todayFinished && sortedTomorrow.isNotEmpty() -> "今日已完 · 共${sortedTomorrow.size}节"
                todayFinished -> "今日已完 · 无课"
                sortedTomorrow.isNotEmpty() -> "共有 ${sortedTomorrow.size} 节"
                else -> "无课"
            }
            TodayClassesPlan(
                rolledToTomorrow = true,
                leftDate = tomorrow,
                rightDate = dayAfterTomorrow,
                leftHeader = "明天 ${shortDate(tomorrow)} 周${shortWeekdayChar(tomorrow.dayOfWeek.value)}",
                leftFooter = leftFooter,
                leftCourses = sortedTomorrow,
                rightHeader = "后天 ${shortDate(dayAfterTomorrow)} 周${shortWeekdayChar(dayAfterTomorrow.dayOfWeek.value)}",
                rightFooter = if (sortedDayAfter.isNotEmpty()) "共有 ${sortedDayAfter.size} 节" else "无课",
                rightCourses = sortedDayAfter,
            )
        }
    }

    /**
     * 计算「课表待办融合 4×2」左侧课表栏：优先展示今日尚未下课的安排，
     * 今日课全部结束或无课时自动切换为明日课表。
     */
    fun fusedScheduleColumnPlan(
        visualState: SyncVisualState,
        today: LocalDate,
        todayCourses: List<Course>,
        tomorrowCourses: List<Course>,
        nowTime: LocalTime,
        sectionTimeProvider: (Int) -> Pair<LocalTime, LocalTime>,
    ): FusedScheduleColumnPlan {
        if (visualState == SyncVisualState.UNSYNCED) {
            return FusedScheduleColumnPlan(
                showingTomorrow = false,
                headerText = "今日课表",
                footerText = "待同步",
                courses = emptyList(),
                emptyMessage = "尚未同步课表\n点此登录教务",
            )
        }
        if (visualState == SyncVisualState.VACATION) {
            return FusedScheduleColumnPlan(
                showingTomorrow = false,
                headerText = "今日课表",
                footerText = "假期中",
                courses = emptyList(),
                emptyMessage = "假期中\n期待新学期",
            )
        }
        val tomorrow = today.plusDays(1)
        val remainingToday = filterRemainingToday(todayCourses, nowTime, sectionTimeProvider)
        if (remainingToday.isNotEmpty()) {
            return FusedScheduleColumnPlan(
                showingTomorrow = false,
                headerText = "今日课表 · ${shortDate(today)}",
                footerText = "剩 ${remainingToday.size} 节",
                courses = remainingToday,
                emptyMessage = null,
            )
        }
        val sortedTomorrow = tomorrowCourses.sortedBy { it.startSection }
        val todayFinished = todayCourses.isNotEmpty()
        if (sortedTomorrow.isNotEmpty()) {
            val footer = if (todayFinished) {
                "今日已完 · 明日${sortedTomorrow.size}节"
            } else {
                "明日 · 共${sortedTomorrow.size}节"
            }
            return FusedScheduleColumnPlan(
                showingTomorrow = true,
                headerText = "明日课表 · ${shortDate(tomorrow)}",
                footerText = footer,
                courses = sortedTomorrow,
                emptyMessage = null,
            )
        }
        return FusedScheduleColumnPlan(
            showingTomorrow = todayFinished,
            headerText = if (todayFinished) "明日课表 · ${shortDate(tomorrow)}" else "今日课表 · ${shortDate(today)}",
            footerText = if (todayFinished) "今日已完" else "无课",
            courses = emptyList(),
            emptyMessage = if (todayFinished) "今日课已上完\n明日无课程" else "今日无课\n明日也无课程",
        )
    }

    /**
     * 判别单条待办归属于今天/逾期、明天，还是泛化/远期。
     */
    fun classifyTodoDay(
        item: TodoItem,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): TodoDayBucket {
        val tomorrow = today.plusDays(1)
        val deadlineMs = item.deadlineMillis
        if (deadlineMs != null && deadlineMs > 0L) {
            val dueDate = Instant.ofEpochMilli(deadlineMs).atZone(zone).toLocalDate()
            return when {
                !dueDate.isAfter(today) -> TodoDayBucket.TODAY_OR_OVERDUE
                dueDate == tomorrow -> TodoDayBucket.TOMORROW
                else -> TodoDayBucket.LATER_OR_GENERAL
            }
        }
        val raw = item.deadlineText.trim()
        if (raw.isEmpty()) return TodoDayBucket.LATER_OR_GENERAL

        val isNextWeek = "下周" in raw || "下个周" in raw || "下星期" in raw
        val todayChar = shortWeekdayChar(today.dayOfWeek.value)
        val tomorrowChar = shortWeekdayChar(tomorrow.dayOfWeek.value)

        val matchesTodayKeyword = listOf("今天", "今日", "今晚", "今早", "本日", "马上", "尽快").any { it in raw } ||
            (!isNextWeek && ("周$todayChar" in raw || "星期$todayChar" in raw))
        if (matchesTodayKeyword) return TodoDayBucket.TODAY_OR_OVERDUE

        val matchesTomorrowKeyword = listOf("明天", "明日", "明晚", "明早").any { it in raw } ||
            (!isNextWeek && ("周$tomorrowChar" in raw || "星期$tomorrowChar" in raw))
        if (matchesTomorrowKeyword) return TodoDayBucket.TOMORROW

        val parsedDate = parseDeadlineDate(raw, today)
        if (parsedDate != null) {
            return when {
                !parsedDate.isAfter(today) -> TodoDayBucket.TODAY_OR_OVERDUE
                parsedDate == tomorrow -> TodoDayBucket.TOMORROW
                else -> TodoDayBucket.LATER_OR_GENERAL
            }
        }
        return TodoDayBucket.LATER_OR_GENERAL
    }

    /**
     * 计算「课表待办融合 4×2」右侧待办栏：
     * 优先展示今日未完成待办（含未标注日期的通用待办）；当今日待办全部完成后自动切至明日待办。
     */
    fun todoPlanForWidget(
        allTodos: List<TodoItem>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): TodoWidgetPlan {
        val tomorrow = today.plusDays(1)
        val activeTodos = allTodos.filter { !it.isCompleted }
        val completedToday = allTodos.filter { item ->
            if (!item.isCompleted) return@filter false
            val bucket = classifyTodoDay(item, today, zone)
            val createdToday = item.createdAt > 0L &&
                Instant.ofEpochMilli(item.createdAt).atZone(zone).toLocalDate() == today
            bucket == TodoDayBucket.TODAY_OR_OVERDUE ||
                (bucket == TodoDayBucket.LATER_OR_GENERAL && createdToday)
        }

        val activeToday = activeTodos.filter { classifyTodoDay(it, today, zone) == TodoDayBucket.TODAY_OR_OVERDUE }
        val activeTomorrow = activeTodos.filter { classifyTodoDay(it, today, zone) == TodoDayBucket.TOMORROW }
        val activeOther = activeTodos.filter { classifyTodoDay(it, today, zone) == TodoDayBucket.LATER_OR_GENERAL }
        val todayCombined = activeToday + activeOther

        return when {
            activeToday.isNotEmpty() -> TodoWidgetPlan(
                showingTomorrow = false,
                headerText = "今日待办 · ${shortDate(today)}",
                footerText = "剩 ${todayCombined.size} 项",
                items = todayCombined,
                emptyMessage = null,
            )
            activeOther.isNotEmpty() && !(completedToday.isNotEmpty() && activeTomorrow.isNotEmpty()) -> TodoWidgetPlan(
                showingTomorrow = false,
                headerText = "今日待办 · ${shortDate(today)}",
                footerText = "共 ${activeOther.size} 项",
                items = activeOther,
                emptyMessage = null,
            )
            activeTomorrow.isNotEmpty() -> TodoWidgetPlan(
                showingTomorrow = true,
                headerText = "明日待办 · ${shortDate(tomorrow)}",
                footerText = if (completedToday.isNotEmpty()) {
                    "今日已清 · 明日${activeTomorrow.size}项"
                } else {
                    "明日 · ${activeTomorrow.size} 项"
                },
                items = activeTomorrow,
                emptyMessage = null,
            )
            completedToday.isNotEmpty() -> TodoWidgetPlan(
                showingTomorrow = true,
                headerText = "明日待办 · ${shortDate(tomorrow)}",
                footerText = "今日已清",
                items = emptyList(),
                emptyMessage = "今日待办已清零\n明日暂无待办",
            )
            else -> TodoWidgetPlan(
                showingTomorrow = false,
                headerText = "今日待办 · ${shortDate(today)}",
                footerText = "无待办",
                items = emptyList(),
                emptyMessage = "暂无待办事项\n点击添加或截图导入",
            )
        }
    }

    private fun parseDeadlineDate(raw: String, today: LocalDate): LocalDate? {
        val fullMatch = Regex("(\\d{4})[-./](\\d{1,2})[-./](\\d{1,2})").find(raw)
        if (fullMatch != null) {
            val y = fullMatch.groupValues[1].toIntOrNull()
            val m = fullMatch.groupValues[2].toIntOrNull()
            val d = fullMatch.groupValues[3].toIntOrNull()
            if (y != null && m != null && d != null) {
                return runCatching { LocalDate.of(y, m, d) }.getOrNull()
            }
        }
        val mdMatch = Regex("(\\d{1,2})[月./-](\\d{1,2})").find(raw) ?: return null
        val m = mdMatch.groupValues[1].toIntOrNull() ?: return null
        val d = mdMatch.groupValues[2].toIntOrNull() ?: return null
        val candidateYear = if (today.monthValue == 12 && m == 1) today.year + 1 else today.year
        return runCatching { LocalDate.of(candidateYear, m, d) }.getOrNull()
    }
}
