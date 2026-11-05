package com.zzu.zhizai.data.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val studentId: String = "",
    val name: String = "",
    val college: String = "计算机与人工智能学院",
    val major: String = "软件工程",
    val grade: String = "2024级",
    val campus: String = "主校区",
    val dormBuilding: String = "松园",
    val dormRoom: String = "",
    val interestTags: List<String> = listOf("学科竞赛", "人工智能", "创新创业", "保研推免"),
    // 智能动态闹钟个性化参数
    val commuteMinutes: Int = 15,     // 宿舍到教学楼通勤缓冲时间 (分钟)
    val morningPrepMinutes: Int = 20  // 起床穿衣洗漱耗时 (分钟)
) {
    fun toPromptDescription(): String {
        return """
            用户基本画像：
            - 学号/姓名：$studentId / $name
            - 学院专业：$college $major ($grade)
            - 校区宿舍：$campus $dormBuilding $dormRoom
            - 关注领域：${interestTags.joinToString(", ")}
            - 通勤作息：起床洗漱 $morningPrepMinutes 分钟，通勤 $commuteMinutes 分钟。
        """.trimIndent()
    }
}
