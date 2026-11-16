package com.zzu.zhizai.data.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val studentId: String = "",
    val name: String = "",
    // 学院 / 专业 / 年级不再给"软件工程""计算机与人工智能学院"这类假默认值：
    // 那会让每个用户（例如电气学院的学生）在「我的」页看到别人的专业，
    // 属于凭空编造事实。留空 → 由教务自动补全，或用户在「个人资料」里自填。
    val college: String = "",
    val major: String = "",
    val grade: String = "",
    val campus: String = "主校区",
    val dormBuilding: String = "松园",
    val dormRoom: String = "",
    val interestTags: List<String> = listOf("学科竞赛", "人工智能", "创新创业", "保研推免"),
    // 智能动态闹钟个性化参数
    val commuteMinutes: Int = 15,     // 宿舍到教学楼通勤缓冲时间 (分钟)
    val morningPrepMinutes: Int = 20  // 起床穿衣洗漱耗时 (分钟)
) {
    fun toPromptDescription(): String {
        val education = listOf(college, major, grade)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "未填写" }
        return """
            用户基本画像：
            - 学号/姓名：${studentId.ifBlank { "未填写" }} / ${name.ifBlank { "未填写" }}
            - 学院专业：$education
            - 校区宿舍：$campus $dormBuilding $dormRoom
            - 关注领域：${interestTags.joinToString(", ")}
            - 通勤作息：起床洗漱 $morningPrepMinutes 分钟，通勤 $commuteMinutes 分钟。
        """.trimIndent()
    }
}
