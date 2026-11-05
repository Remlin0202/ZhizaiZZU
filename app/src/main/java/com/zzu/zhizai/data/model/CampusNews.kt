package com.zzu.zhizai.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "campus_news")
@Serializable
data class CampusNews(
    @PrimaryKey
    val id: String,
    val title: String,
    val sourceDepartment: String, // 来源单位，如 "教务处", "学生处", "科学技术研究院"
    val publishDate: String,      // 发布日期，如 "2026-10-16"
    val url: String,
    val contentSnippet: String = "",
    val matchScore: Int = 0,      // 与学生画像的相关度评分 0-100
    val aiSummary: String = "",   // Agent 提炼的一句话干货摘要
    val isRecommended: Boolean = false,
    val tag: String = "综合"      // 标签：如 "竞赛", "奖助学金", "学术讲座", "推免保研"
)
