package com.zzu.zhizai.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 教学周计算引擎：根据学期起始日对齐周首推算任意日期所属的教学周
 */
object WeekAlignment {

    fun currentWeek(currentWeek: Int?, firstWeek: Int?): Int = currentWeek ?: firstWeek ?: 1

    /**
     * 计算指定日期 [date] 属于该学期的第几教学周；若在学期外（假期/未开学）返回 null。
     */
    fun indexOf(
        startDate: LocalDate?,
        weekStartOnSunday: Boolean,
        weekIndices: List<Int>,
        date: LocalDate,
    ): Int? {
        if (startDate == null) return null
        val days = ChronoUnit.DAYS.between(
            alignToWeekStart(startDate, weekStartOnSunday),
            alignToWeekStart(date, weekStartOnSunday),
        )
        if (days < 0) return null
        val idx = (days / 7).toInt() + 1
        return if (weekIndices.isEmpty()) {
            if (idx in 1..25) idx else null
        } else {
            if (idx in weekIndices) idx else null
        }
    }

    private fun alignToWeekStart(date: LocalDate, sundayStart: Boolean): LocalDate {
        val target = if (sundayStart) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
        val diff = ((date.dayOfWeek.value - target.value) + 7) % 7
        return date.minusDays(diff.toLong())
    }
}
