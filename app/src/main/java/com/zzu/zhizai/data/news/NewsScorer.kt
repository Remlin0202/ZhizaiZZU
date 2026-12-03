package com.zzu.zhizai.data.news

import com.zzu.zhizai.core.agent.LlmClient
import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.UserProfile
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 资讯雷达列表排序方式 */
enum class NewsSortMode(val label: String) {
    MATCH_SCORE("推荐优先"),
    TIME_DESC("按时间"),
}

/**
 * 校园资讯本地分类、个人画像匹配评分、排序与离线待办提炼兜底器
 */
object NewsScorer {

    fun sortNews(
        newsList: List<CampusNews>,
        mode: NewsSortMode,
    ): List<CampusNews> = when (mode) {
        NewsSortMode.MATCH_SCORE -> newsList.sortedWith(
            compareByDescending<CampusNews> { it.matchScore }
                .thenByDescending { dateSortKey(it.publishDate) }
                .thenBy { it.title },
        )
        NewsSortMode.TIME_DESC -> newsList.sortedWith(
            compareByDescending<CampusNews> { dateSortKey(it.publishDate) }
                .thenByDescending { it.matchScore }
                .thenBy { it.title },
        )
    }

    private fun dateSortKey(publishDate: String): String =
        CampusNewsScraper.normalizeDate(publishDate)

    fun classifyTag(title: String, snippet: String = ""): String {
        val text = "$title $snippet"
        return when {
            containsAny(
                text,
                "大赛", "竞赛", "比赛", "选拔赛", "挑战杯", "四创", "双创", "创新创业",
                "智能体", "设计大赛", "市场调查", "建模", "创新大赛", "历史情景剧", "科普开放日",
            ) -> "竞赛"
            containsAny(
                text,
                "奖学金", "助学金", "国奖", "国家励志", "标兵", "评选", "助学", "评定", "闪亮班集体",
            ) -> "奖助"
            containsAny(
                text,
                "推免", "保研", "免试攻读", "夏令营", "研究生招生", "直博",
            ) -> "保研"
            containsAny(
                text,
                "讲座", "大讲堂", "报告会", "沙龙", "论坛", "公开课", "学术报告", "宣讲会",
            ) -> "讲座"
            else -> "日常"
        }
    }

    fun scoreMatch(
        title: String,
        snippet: String,
        department: String,
        publishDate: String,
        tag: String,
        isStudentChannel: Boolean,
        profile: UserProfile,
        today: LocalDate = LocalDate.now(),
    ): Int {
        var score = 56
        val haystack = "$title $snippet $department $tag".lowercase()

        // 学生工作网（学生处）与学生强相关，权重略高
        if (isStudentChannel) score += 8

        // 学生高价值主题词加分
        when (tag) {
            "竞赛", "奖助", "保研" -> score += 10
            "讲座" -> score += 6
            else -> score += 2
        }

        // 兴趣标签命中（如 AI智能体 / 学科竞赛 / 保研政策 / 大创项目）
        var tagHits = 0
        for (interest in profile.interestTags) {
            val clean = interest.trim().lowercase()
            if (clean.length < 2) continue
            val hit = haystack.contains(clean) ||
                (clean.contains("竞赛") && tag == "竞赛") ||
                (clean.contains("保研") && tag == "保研") ||
                (clean.contains("ai") && haystack.contains("ai")) ||
                (clean.contains("创") && (haystack.contains("四创") || haystack.contains("大创") || haystack.contains("创新")))
            if (hit) tagHits++
        }
        score += (tagHits.coerceAtMost(3) * 10)

        // 学院与专业关键词匹配
        val collegeKey = profile.college.removeSuffix("学院").trim().lowercase()
        val majorKey = profile.major.trim().lowercase()
        if ((collegeKey.length >= 2 && haystack.contains(collegeKey)) ||
            (majorKey.length >= 2 && haystack.contains(majorKey))
        ) {
            score += 12
        }
        if (profile.grade.isNotBlank() && haystack.contains(profile.grade.lowercase())) {
            score += 6
        }

        // 时效性加分
        val pub = runCatching { LocalDate.parse(publishDate) }.getOrNull()
        if (pub != null) {
            val age = ChronoUnit.DAYS.between(pub, today)
            when {
                age <= 7 -> score += 9
                age <= 21 -> score += 5
                age <= 45 -> score += 2
            }
        }

        return score.coerceIn(50, 99)
    }

    /**
     * 未配置大模型时的本地规则待办提取兜底
     */
    fun heuristicTodoDraft(news: CampusNews, fullText: String): LlmClient.ParsedTodoDraft {
        val combined = "$fullText\n${news.contentSnippet}"
        val deadlineRegex = Regex(
            "(?:截止|于|前|报送时间[：:]?)\\s*(\\d{4}年\\d{1,2}月\\d{1,2}日(?:\\s*\\d{1,2}[:：]\\d{2})?|\\d{1,2}月\\d{1,2}日(?:\\s*\\d{1,2}[:：]\\d{2})?)",
        )
        val rawDeadline = deadlineRegex.find(combined)?.groupValues?.get(1)
            ?.replace('：', ':')
            ?: Regex("(\\d{1,2}月\\d{1,2}日(?:\\s*\\d{1,2}:\\d{2})?)").find(combined)?.groupValues?.get(1)
            ?: "请查看通知原文"

        val todoCategory = when (news.tag) {
            "竞赛" -> "竞赛活动"
            "奖助" -> "日常"
            "保研", "讲座" -> "日常"
            else -> "日常"
        }

        val cleanTitle = news.title
            .removePrefix("关于开展")
            .removePrefix("关于举办")
            .removePrefix("郑州大学关于")
            .removePrefix("郑州大学")
            .trim()
            .take(26)
            .ifEmpty { news.title.take(26) }

        val summary = news.aiSummary.ifBlank {
            news.contentSnippet.ifBlank { "来源：${news.sourceDepartment}（${news.publishDate}）\n原文：${news.url}" }
        }

        return LlmClient.ParsedTodoDraft(
            title = cleanTitle,
            deadlineText = rawDeadline,
            category = todoCategory,
            content = summary,
        )
    }

    private fun containsAny(text: String, vararg keys: String): Boolean =
        keys.any { text.contains(it, ignoreCase = true) }
}
