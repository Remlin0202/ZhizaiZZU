package com.zzu.zhizai

import com.zzu.zhizai.core.plugin.AlarmPlugin
import com.zzu.zhizai.core.plugin.SchedulePlugin
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ScheduleAndAlarmPluginTest {

    @Test
    fun `schedule plugin resolves chinese and english day keywords`() {
        val friday = LocalDate.of(2026, 11, 13)
        assertEquals(friday, SchedulePlugin.resolveTargetDate(friday, "today").first)
        assertEquals(friday.plusDays(1), SchedulePlugin.resolveTargetDate(friday, "明天").first)
        assertEquals(LocalDate.of(2026, 11, 16), SchedulePlugin.resolveTargetDate(friday, "周一").first)
        assertEquals(LocalDate.of(2026, 11, 15), SchedulePlugin.resolveTargetDate(friday, "sunday").first)
    }

    @Test
    fun `alarm plugin calculates wake time using real week and section times`() = runBlocking {
        var setHour = -1
        var setMinute = -1
        var recordedSummary = ""

        val plugin = AlarmPlugin(
            currentWeekProvider = { 10 },
            courseProvider = { week, _ ->
                if (week == 10) {
                    listOf(
                        Course(
                            name = "软件工程导论",
                            location = "核心教学区 2区101",
                            dayOfWeek = 1,
                            startSection = 3,
                            endSection = 4,
                            startTime = "10:10",
                            endTime = "11:50",
                        ),
                    )
                } else {
                    emptyList()
                }
            },
            sectionTimeProvider = { LocalTime.of(10, 10) to LocalTime.of(10, 55) },
            userProfileProvider = { UserProfile(morningPrepMinutes = 20, commuteMinutes = 15) },
            systemAlarmSetter = { h, m, _ ->
                setHour = h
                setMinute = m
                true
            },
            alarmRecorder = { summary, _ -> recordedSummary = summary },
        )

        val result = plugin.execute(emptyMap())
        assertTrue(result.success)
        assertEquals(9, setHour)
        assertEquals(35, setMinute)
        assertTrue(recordedSummary.contains("09:35"))
        assertTrue(result.textResult.contains("第10周"))
    }
}
