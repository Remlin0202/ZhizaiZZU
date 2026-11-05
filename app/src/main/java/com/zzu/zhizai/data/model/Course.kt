package com.zzu.zhizai.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Course(
    val id: String = "",
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int, // 1 = 周一, ..., 7 = 周日
    val startSection: Int, // 第几节开始, 如 1, 3, 5, 7, 9
    val endSection: Int,   // 第几节结束, 如 2, 4, 6, 8, 10
    val startWeek: Int = 1,
    val endWeek: Int = 18,
    val isCustom: Boolean = false
) {
    fun formatSectionTime(): String {
        return "第${startSection}-${endSection}节"
    }

    fun isToday(currentDayOfWeek: Int, currentWeek: Int): Boolean {
        return dayOfWeek == currentDayOfWeek && currentWeek in startWeek..endWeek
    }
}
