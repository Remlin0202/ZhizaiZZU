package com.zzu.zhizai

import com.zzu.zhizai.data.db.CardTransactionEntity
import com.zzu.zhizai.data.model.Course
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
}
