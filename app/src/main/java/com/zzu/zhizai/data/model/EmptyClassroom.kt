package com.zzu.zhizai.data.model

/**
 * 空教室查询结果条目
 */
data class EmptyClassroom(
    val id: Long,
    val name: String,
    val buildingName: String,
    val campusName: String,
    val seats: Int,
    val freeSections: List<Int>,
    val busySummary: String,
)

/**
 * 空教室查询卡片载荷（用于 Generative UI 渲染）
 */
data class EmptyClassroomResult(
    val date: String,
    val campusName: String,
    val buildingName: String,
    val targetSections: List<Int>,
    val rooms: List<EmptyClassroom>,
)
