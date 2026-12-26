package com.zzu.zhizai.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class TodoSource {
    MANUAL,      // 用户手动添加
    SCREENSHOT,  // 微信/QQ群聊截图多模态解析
    AGENT,       // Agent 智能规划生成
    NEWS_RADAR,  // 校园官网资讯雷达转待办
    DIDA365      // 滴答清单双向同步
}

@Entity(tableName = "todos")
@Serializable
data class TodoItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val content: String = "",
    val deadlineMillis: Long? = null, // 截止时间戳
    val deadlineText: String = "",    // 人类可读截止时间, 如 "周五 23:59"
    val isCompleted: Boolean = false,
    val source: TodoSource = TodoSource.MANUAL,
    val category: String = "日常",    // 如 "课程作业", "考试准备", "缴费提醒", "竞赛报名"
    val createdAt: Long = System.currentTimeMillis(),
    val externalId: String? = null,   // 外部平台任务 ID（如滴答清单 taskId）
    val externalProjectId: String? = null // 外部平台清单 ID（如滴答清单 projectId）
)
