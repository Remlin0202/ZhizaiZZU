package com.zzu.zhizai.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class EnergySample(val ts: Long, val kwh: Double)

data class DayUsage(
    val light: Double = 0.0,
    val ac: Double = 0.0,
    val estimated: Boolean = false,
) {
    val total: Double get() = light + ac
}

/**
 * 宿舍用电统计引擎：基于本地多次采样差分推算日均用电与预计可用天数（剔除充值上升）。
 */
object EnergyStats {

    const val DENSE_INTERVAL_MS = 6 * 60 * 60 * 1000L
    const val LOW_KWH = 10.0
    const val DAYS_LEFT_WINDOW_DAYS = 7

    fun dayKey(ts: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()

    fun dayStart(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
        day.atStartOfDay(zone).toInstant().toEpochMilli()

    fun usageBetween(previous: EnergySample, current: EnergySample): Double =
        (previous.kwh - current.kwh).coerceAtLeast(0.0)

    fun daily(samples: List<EnergySample>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, Double> {
        if (samples.size < 2) return emptyMap()
        val out = HashMap<LocalDate, Double>()
        val sorted = samples.sortedBy { it.ts }
        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val curr = sorted[i]
            val used = usageBetween(prev, curr)
            if (used <= 0.0) continue
            val day = dayKey(curr.ts, zone)
            out[day] = (out[day] ?: 0.0) + used
        }
        return out
    }

    fun averageDailyKwh(daily: Map<LocalDate, Double>): Double {
        val days = daily.values.filter { it > 0.0 }
        if (days.isEmpty()) return 0.0
        return days.sum() / days.size
    }

    fun daysLeft(balanceKwh: Double, averageDaily: Double): Double? =
        if (averageDaily <= 0.0) null else (balanceKwh / averageDaily).coerceAtLeast(0.0)

    fun recentDailyAverage(
        samples: List<EnergySample>,
        days: Int = DAYS_LEFT_WINDOW_DAYS,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Double {
        if (days <= 0) return 0.0
        val since = dayStart(today.minusDays((days - 1).toLong()), zone)
        return averageDailyKwh(daily(samples.filter { it.ts >= since }, zone))
    }

    fun daysLeftFor(
        balanceKwh: Double,
        samples: List<EnergySample>,
        days: Int = DAYS_LEFT_WINDOW_DAYS,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Double? = daysLeft(balanceKwh, recentDailyAverage(samples, days, today, zone))
}
