package com.zzu.zhizai

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.core.WeekAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeekAlignmentAndScheduleTextTest {

    @Test
    fun `week alignment computes Monday-start semester weeks accurately`() {
        val start = LocalDate.of(2026, 9, 7) // Monday
        val weeks = (1..18).toList()

        assertNull(WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2026, 9, 6)))
        assertEquals(1, WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2026, 9, 7)))
        assertEquals(1, WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2026, 9, 13)))
        assertEquals(2, WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2026, 9, 14)))
        assertEquals(10, WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2026, 11, 13)))
        assertNull(WeekAlignment.indexOf(start, false, weeks, LocalDate.of(2027, 2, 1)))
    }

    @Test
    fun `week alignment respects Sunday-start option`() {
        val start = LocalDate.of(2026, 9, 7) // Monday
        val weeks = (1..18).toList()
        // Week 1 begins Sunday Sep 6, so Sunday Sep 13 belongs to Week 2
        assertEquals(2, WeekAlignment.indexOf(start, true, weeks, LocalDate.of(2026, 9, 13)))
    }

    @Test
    fun `schedule text tidies duplicated building prefixes and extracts times`() {
        assertEquals("物理馆 X101", ScheduleText.tidyPlace("物理馆 物理馆X101"))
        assertEquals("核心教学区 2区305", ScheduleText.tidyPlace("核心教学区_核心教学区 2区305"))
        assertEquals("08:00", ScheduleText.timeOfDay("2026-09-22T08:00:00+08:00"))
        assertEquals("14:00", ScheduleText.formatHhMm(1400))
        assertEquals(LocalDate.of(2026, 9, 14), ScheduleText.mondayOf(LocalDate.of(2026, 9, 7), 2))
    }
}
