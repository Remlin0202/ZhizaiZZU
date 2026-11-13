package com.zzu.zhizai.data.model

/**
 * 课程领域模型（兼容教务同步课表与用户自定义课程）
 */
data class Course(
    val id: String = "",
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,      // 1 = 周一 ... 7 = 周日
    val startSection: Int,   // 第几节开始
    val endSection: Int,     // 第几节结束
    val startWeek: Int = 1,
    val endWeek: Int = 18,
    val isCustom: Boolean = false,
    val date: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val experiment: Boolean = false,
    val credits: Double = 0.0,
) {
    fun getSectionText(): String {
        val base = "第${startSection}-${endSection}节"
        return if (!startTime.isNullOrBlank() && !endTime.isNullOrBlank()) {
            "$base ($startTime-$endTime)"
        } else {
            base
        }
    }
}
