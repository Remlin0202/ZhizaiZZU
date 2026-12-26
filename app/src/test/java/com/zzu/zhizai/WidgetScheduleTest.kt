package com.zzu.zhizai

import com.zzu.zhizai.data.db.CardTransactionEntity
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.TodoItem
import com.zzu.zhizai.data.prefs.AppPrefsStore
import com.zzu.zhizai.widget.WidgetSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class WidgetScheduleTest {

    private fun sectionTimes(sec: Int): Pair<LocalTime, LocalTime> = when (sec) {
        1 -> LocalTime.of(8, 0) to LocalTime.of(8, 45)
        2 -> LocalTime.of(8, 55) to LocalTime.of(9, 40)
        3 -> LocalTime.of(10, 10) to LocalTime.of(10, 55)
        4 -> LocalTime.of(11, 5) to LocalTime.of(11, 50)
        5 -> LocalTime.of(14, 0) to LocalTime.of(14, 45)
        6 -> LocalTime.of(14, 55) to LocalTime.of(15, 40)
        7 -> LocalTime.of(16, 10) to LocalTime.of(16, 55)
        8 -> LocalTime.of(17, 5) to LocalTime.of(17, 50)
        else -> LocalTime.of(19, 0) to LocalTime.of(20, 40)
    }

    @Test
    fun `resolveScheduleState distinguishes unsynced, vacation, and active states`() {
        assertEquals(
            WidgetSchedule.SyncVisualState.UNSYNCED,
            WidgetSchedule.resolveScheduleState(
                isScheduleSynced = false,
                semesterMeta = null,
                date = LocalDate.of(2026, 9, 29),
            ),
        )

        val meta = AppPrefsStore.SemesterMeta(
            id = 1,
            name = "2026秋",
            startDateIso = "2026-09-07",
            weekStartOnSunday = false,
            weekIndices = (1..18).toList(),
        )
        assertEquals(
            WidgetSchedule.SyncVisualState.ACTIVE,
            WidgetSchedule.resolveScheduleState(true, meta, LocalDate.of(2026, 9, 29)),
        )
        assertEquals(
            WidgetSchedule.SyncVisualState.VACATION,
            WidgetSchedule.resolveScheduleState(true, meta, LocalDate.of(2027, 2, 1)),
        )
    }

    @Test
    fun `nextClassPlan selects today remaining, falls back to tomorrow, and handles empty`() {
        val c1 = Course(name = "高等数学", location = "南3 101", dayOfWeek = 2, startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40")
        val c2 = Course(name = "程序设计", location = "中2414", dayOfWeek = 2, startSection = 5, endSection = 6, startTime = "14:00", endTime = "15:40")
        val cTomorrow = Course(name = "大学物理", location = "物理馆 101", dayOfWeek = 3, startSection = 3, endSection = 4, startTime = "10:10", endTime = "11:50")

        val morning = WidgetSchedule.nextClassPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            currentWeek = 5,
            todayCourses = listOf(c1, c2),
            tomorrowCourses = listOf(cTomorrow),
            nowTime = LocalTime.of(8, 30),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals("今天 · 第 5 周", morning.headerText)
        assertEquals(2, morning.remainingCount)
        assertEquals("高等数学", morning.focusedCourse?.name)
        assertEquals("→ 14:00 程序设计", morning.previewLine)

        val night = WidgetSchedule.nextClassPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            currentWeek = 5,
            todayCourses = listOf(c1, c2),
            tomorrowCourses = listOf(cTomorrow),
            nowTime = LocalTime.of(20, 0),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals("明日预告 · 第 5 周", night.headerText)
        assertEquals(1, night.remainingCount)
        assertEquals("大学物理", night.focusedCourse?.name)
        assertNull(night.previewLine)

        val emptyBoth = WidgetSchedule.nextClassPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            currentWeek = 5,
            todayCourses = emptyList(),
            tomorrowCourses = emptyList(),
            nowTime = LocalTime.of(9, 0),
            sectionTimeProvider = ::sectionTimes,
        )
        assertNull(emptyBoth.focusedCourse)
        assertEquals("无课程", emptyBoth.statusTitle)
    }

    @Test
    fun `buildDayWeekCells merges 1-4 section block into span 2 and preserves alignment`() {
        val block = Course(name = "物理实验", location = "实验楼 201", dayOfWeek = 1, startSection = 1, endSection = 4)
        val evening = Course(name = "选修课", location = "核心 102", dayOfWeek = 1, startSection = 9, endSection = 10)
        val cells = WidgetSchedule.buildDayWeekCells(listOf(block, evening), ::sectionTimes)

        assertEquals(4, cells.size) // slot(0+1 merged len=2), slot(2 empty), slot(3 empty), slot(4 evening)
        assertEquals(2, cells[0].slotSpan)
        assertEquals("物理实验", cells[0].course?.name)
        assertNull(cells[1].course)
        assertNull(cells[2].course)
        assertEquals("选修课", cells[3].course?.name)
        assertEquals(5, cells.sumOf { it.slotSpan })
    }

    @Test
    fun `summarizeCardSpend calculates today and weekly totals excluding refunds`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val wed = LocalDate.of(2026, 11, 18)
        val mon = LocalDate.of(2026, 11, 16)
        val prevSun = LocalDate.of(2026, 11, 15)

        val txs = listOf(
            CardTransactionEntity("1", "午餐", "一食堂", "2026-11-18 12:00:00", wed.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), 14.5, false, 0L),
            CardTransactionEntity("2", "早餐", "二食堂", "2026-11-16 08:00:00", mon.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(), 6.0, false, 0L),
            CardTransactionEntity("3", "退款", "二食堂", "2026-11-18 13:00:00", wed.atTime(13, 0).atZone(zone).toInstant().toEpochMilli(), 5.0, true, 0L),
            CardTransactionEntity("4", "上周", "超市", "2026-11-15 18:00:00", prevSun.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(), 20.0, false, 0L),
        )
        val summary = WidgetSchedule.summarizeCardSpend(txs, today = wed, zone = zone)
        assertEquals(14.5, summary.todaySpendYuan, 0.001)
        assertEquals(20.5, summary.weekSpendYuan, 0.001)
        assertEquals(2, summary.weekCount)
        assertTrue(WidgetSchedule.maxCourseRowsForHeightDp(165) == 2)
    }

    @Test
    fun `fusedScheduleColumnPlan shows today first and flips to tomorrow once today classes finish`() {
        val today = LocalDate.of(2026, 11, 17)
        val c1 = Course(name = "数据结构", location = "中2414", dayOfWeek = 2, startSection = 1, endSection = 2)
        val cTomorrow = Course(name = "编译原理", location = "南3 101", dayOfWeek = 3, startSection = 3, endSection = 4)

        val duringToday = WidgetSchedule.fusedScheduleColumnPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            today = today,
            todayCourses = listOf(c1),
            tomorrowCourses = listOf(cTomorrow),
            nowTime = LocalTime.of(8, 30),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals(false, duringToday.showingTomorrow)
        assertTrue(duringToday.headerText.startsWith("今日课表"))
        assertEquals("数据结构", duringToday.courses.single().name)

        val afterTodayDone = WidgetSchedule.fusedScheduleColumnPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            today = today,
            todayCourses = listOf(c1),
            tomorrowCourses = listOf(cTomorrow),
            nowTime = LocalTime.of(19, 30),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals(true, afterTodayDone.showingTomorrow)
        assertTrue(afterTodayDone.headerText.startsWith("明日课表"))
        assertTrue(afterTodayDone.footerText.contains("今日已完"))
        assertEquals("编译原理", afterTodayDone.courses.single().name)
    }

    @Test
    fun `todoPlanForWidget shows today todos first and flips to tomorrow when today items complete`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 11, 17)
        val todayMs = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val activeToday = TodoItem(
            id = 1,
            title = "提交操作系统实验",
            deadlineText = "今天 23:00",
            isCompleted = false,
            category = "课程作业",
            createdAt = todayMs,
        )
        val tomorrowTodo = TodoItem(
            id = 2,
            title = "准备英语演讲 PPT",
            deadlineText = "明天 14:00",
            isCompleted = false,
            category = "日常",
            createdAt = todayMs,
        )

        val initialPlan = WidgetSchedule.todoPlanForWidget(listOf(activeToday, tomorrowTodo), today = today, zone = zone)
        assertEquals(false, initialPlan.showingTomorrow)
        assertTrue(initialPlan.headerText.startsWith("今日待办"))
        assertEquals(listOf("提交操作系统实验"), initialPlan.items.map { it.title })

        val finishedTodayPlan = WidgetSchedule.todoPlanForWidget(
            listOf(activeToday.copy(isCompleted = true), tomorrowTodo),
            today = today,
            zone = zone,
        )
        assertEquals(true, finishedTodayPlan.showingTomorrow)
        assertTrue(finishedTodayPlan.headerText.startsWith("明日待办"))
        assertTrue(finishedTodayPlan.footerText.contains("今日已清"))
        assertEquals(listOf("准备英语演讲 PPT"), finishedTodayPlan.items.map { it.title })

        val allClearPlan = WidgetSchedule.todoPlanForWidget(
            listOf(activeToday.copy(isCompleted = true), tomorrowTodo.copy(isCompleted = true)),
            today = today,
            zone = zone,
        )
        assertEquals(true, allClearPlan.showingTomorrow)
        assertTrue(allClearPlan.items.isEmpty())
        assertTrue(allClearPlan.emptyMessage?.contains("今日待办已清零") == true)
    }

    @Test
    fun `todayClassesPlan rolls to tomorrow and dayAfterTomorrow when today finishes or has no classes`() {
        val sunday = LocalDate.of(2026, 11, 22)
        val monday = sunday.plusDays(1)
        val tuesday = sunday.plusDays(2)

        val sunCourse = Course(name = "体育", location = "操场", dayOfWeek = 7, startSection = 1, endSection = 2)
        val monCourse = Course(name = "高数", location = "南3 101", dayOfWeek = 1, startSection = 1, endSection = 2)
        val tueCourse = Course(name = "离散数学", location = "中2414", dayOfWeek = 2, startSection = 3, endSection = 4)

        val active = WidgetSchedule.todayClassesPlan(
            today = sunday,
            todayCourses = listOf(sunCourse),
            tomorrowCourses = listOf(monCourse),
            dayAfterTomorrowCourses = listOf(tueCourse),
            nowTime = LocalTime.of(8, 30),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals(false, active.rolledToTomorrow)
        assertEquals(sunday, active.leftDate)
        assertEquals(monday, active.rightDate)
        assertTrue(active.leftHeader.startsWith("今天"))
        assertEquals("体育", active.leftCourses.single().name)
        assertEquals("高数", active.rightCourses.single().name)

        val finished = WidgetSchedule.todayClassesPlan(
            today = sunday,
            todayCourses = listOf(sunCourse),
            tomorrowCourses = listOf(monCourse),
            dayAfterTomorrowCourses = listOf(tueCourse),
            nowTime = LocalTime.of(21, 0),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals(true, finished.rolledToTomorrow)
        assertEquals(monday, finished.leftDate)
        assertEquals(tuesday, finished.rightDate)
        assertTrue(finished.leftHeader.startsWith("明天"))
        assertTrue(finished.leftFooter.contains("今日已完"))
        assertEquals("高数", finished.leftCourses.single().name)
        assertTrue(finished.rightHeader.startsWith("后天"))
        assertEquals("离散数学", finished.rightCourses.single().name)

        val noClassToday = WidgetSchedule.todayClassesPlan(
            today = sunday,
            todayCourses = emptyList(),
            tomorrowCourses = listOf(monCourse),
            dayAfterTomorrowCourses = emptyList(),
            nowTime = LocalTime.of(10, 0),
            sectionTimeProvider = ::sectionTimes,
        )
        assertEquals(true, noClassToday.rolledToTomorrow)
        assertEquals("共有 1 节", noClassToday.leftFooter)
        assertEquals("无课", noClassToday.rightFooter)

        val nextPlan = WidgetSchedule.nextClassPlan(
            visualState = WidgetSchedule.SyncVisualState.ACTIVE,
            currentWeek = 11,
            todayCourses = listOf(sunCourse),
            tomorrowCourses = listOf(monCourse),
            nowTime = LocalTime.of(21, 0),
            sectionTimeProvider = ::sectionTimes,
            tomorrowWeek = 12,
        )
        assertEquals("明日预告 · 第 12 周", nextPlan.headerText)
    }
}
