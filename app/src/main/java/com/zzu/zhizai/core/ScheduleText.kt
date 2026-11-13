package com.zzu.zhizai.core

import java.time.LocalDate
import java.util.Locale

/**
 * 课表展示与地点文本规整工具
 */
object ScheduleText {

    val WEEKDAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun weekdayName(weekday: Int): String =
        WEEKDAY_NAMES.getOrElse(weekday - 1) { "第${weekday}天" }

    /** 把 "2026-09-22T08:00:00+08:00" 提取成 "08:00" */
    fun timeOfDay(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val m = Regex("T(\\d{2}):(\\d{2})").find(raw) ?: return null
        return "${m.groupValues[1]}:${m.groupValues[2]}"
    }

    /** 把 HHmm 整数（如 800, 1400）格式化成 "08:00" */
    fun formatHhMm(hhmm: Int): String {
        val h = hhmm / 100
        val m = hhmm % 100
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    /**
     * 规整上课地点文本：去除教务返回的重复楼栋前缀（如 "物理馆 物理馆X101" -> "物理馆 X101"）
     */
    fun tidyPlace(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return null
        val tokens = t.replace('_', ' ')
            .split(' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val out = mutableListOf<String>()
        tokens.forEachIndexed { idx, token ->
            val last = out.lastOrNull()
            when {
                last == token -> Unit
                last != null && last.length >= 2 && token.length == 1 &&
                    token == last.first().toString() &&
                    tokens.getOrNull(idx + 1)?.all(Char::isDigit) == true -> Unit
                last != null && token.length > last.length && token.startsWith(last) -> {
                    val rest = token.substring(last.length)
                    out += if (rest.first() == '0' && rest.all(Char::isDigit)) token else rest
                }
                last != null && last.length >= 2 && !token.startsWith(last) && token.length > 1 &&
                    token.first() == last.first() &&
                    token.drop(1).all(Char::isDigit) && !token.drop(1).startsWith("0") -> {
                    out += token.drop(1)
                }
                else -> out += token
            }
        }
        return out.joinToString(" ").ifBlank { null }
    }

    fun mondayOf(startDate: LocalDate?, week: Int): LocalDate? {
        if (startDate == null || week < 1) return null
        val anchor = startDate.minusDays((startDate.dayOfWeek.value - 1).toLong())
        return anchor.plusWeeks((week - 1).toLong())
    }
}
