package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 校园资讯画像雷达插件 (CampusRadarPlugin)
 * 支持首次或手动触发实时抓取学生工作网 + 郑大官网通知，并基于专业画像排序推荐。
 */
class CampusRadarPlugin(
    private val newsProvider: suspend (tag: String?) -> List<CampusNews>,
    private val newsSyncTrigger: suspend (force: Boolean) -> Unit,
    private val userProfileProvider: () -> UserProfile,
) : CampusPlugin {

    override val id: String = "campus_radar"
    override val name: String = "官网资讯画像雷达"
    override val description: String =
        "实时抓取并检索郑州大学官网与学生工作网最新竞赛、学术讲座、奖助学金、保研政策和校内日常通知，并依据学生专业画像评分推荐。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("category") {
                put("type", "string")
                put("description", "筛选类别，可选：'竞赛', '讲座', '保研', '奖助', '日常', '全部'")
            }
            putJsonObject("minScore") {
                put("type", "integer")
                put("description", "最低匹配度阈值（0-100），默认 65")
            }
            putJsonObject("refresh") {
                put("type", "boolean")
                put("description", "是否立即联网拉取官网最新公告，默认 false（未同步过时会自动拉取）")
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val category = arguments["category"]?.jsonPrimitive?.content
        val minScore = arguments["minScore"]?.jsonPrimitive?.intOrNull ?: 65
        val refresh = arguments["refresh"]?.jsonPrimitive?.booleanOrNull ?: false

        runCatching { newsSyncTrigger(refresh) }

        val profile = userProfileProvider()
        val allNews = newsProvider(if (category == "全部") null else category)

        val matched = allNews
            .filter { it.matchScore >= minScore }
            .sortedWith(compareByDescending<CampusNews> { it.publishDate }.thenByDescending { it.matchScore })

        val displayList = matched.ifEmpty { allNews }.take(6)

        if (displayList.isEmpty()) {
            return PluginResult(
                success = true,
                textResult = "官网与学生工作网暂未拉取到公告数据，请稍后刷新。",
                uiPayload = emptyList<CampusNews>(),
            )
        }

        val sb = StringBuilder()
        sb.append("🎯 依据你的画像（${profile.college} ${profile.major} | 关注：${profile.interestTags.joinToString("/")}），从学校官网与学生工作网筛选出 ${displayList.size} 条最新通知：\n\n")

        displayList.forEachIndexed { index, news ->
            sb.append("${index + 1}. 【${news.tag} | 匹配度 ${news.matchScore}%】${news.title}\n")
            sb.append("   • 发布单位：${news.sourceDepartment} (${news.publishDate})\n")
            val summary = news.aiSummary.ifBlank { news.contentSnippet.take(100) }
            if (summary.isNotBlank()) {
                sb.append("   • 要点：${summary}\n")
            }
            sb.append("   • 原文：${news.url}\n\n")
        }

        return PluginResult(
            success = true,
            textResult = sb.toString().trimEnd(),
            uiPayload = displayList,
        )
    }

    override fun toToolDefinition(): JsonObject = buildJsonObject {
        put("type", "function")
        putJsonObject("function") {
            put("name", id)
            put("description", description)
            put("parameters", parameterSchema)
        }
    }
}
