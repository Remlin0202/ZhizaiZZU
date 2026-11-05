package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.CampusNews
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 校园资讯画像雷达插件 (CampusRadarPlugin)
 * 核心创新点之一：依据学生的学院/专业/年级/意向标签，自动检索并推荐最新竞赛、学术活动与保研通知
 */
class CampusRadarPlugin(
    private val newsProvider: suspend (tag: String?) -> List<CampusNews>,
    private val userProfileProvider: () -> UserProfile
) : CampusPlugin {

    override val id: String = "campus_radar"
    override val name: String = "官网资讯画像雷达"
    override val description: String = "根据学生个性化专业画像和兴趣标签，智能检索郑州大学官网、教务处、学工部发布的学科竞赛、学术讲座与政策通知，并计算匹配度排序推荐。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("category") {
                put("type", "string")
                put("description", "筛选类别，可选：'竞赛', '讲座', '保研', '奖助', '全部'")
            }
            putJsonObject("minScore") {
                put("type", "integer")
                put("description", "最低匹配度阈值（0-100），默认 70")
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val category = arguments["category"]?.jsonPrimitive?.content
        val minScore = arguments["minScore"]?.jsonPrimitive?.content?.toIntOrNull() ?: 70

        val profile = userProfileProvider()
        val allNews = newsProvider(if (category == "全部") null else category)

        // 依据学生画像标签过滤并按匹配度降序排序
        val matched = allNews
            .filter { it.matchScore >= minScore }
            .sortedByDescending { it.matchScore }

        if (matched.isEmpty()) {
            return PluginResult(
                success = true,
                textResult = "近期官网未发现匹配度高于 $minScore 分的新通知。已将最新公告保持后台静默雷达监听。",
                uiPayload = emptyList<CampusNews>()
            )
        }

        val sb = StringBuilder()
        sb.append("🎯 依据你的专业画像（${profile.college} ${profile.major} | 关注：${profile.interestTags.joinToString("/")}），为你精准筛选出 ${matched.size} 条高价值通知：\n\n")

        matched.take(5).forEachIndexed { index, news ->
            sb.append("${index + 1}. 【${news.tag} | 匹配度 ${news.matchScore}%】${news.title}\n")
            sb.append("   • 发布单位：${news.sourceDepartment} (${news.publishDate})\n")
            if (news.aiSummary.isNotBlank()) {
                sb.append("   • 要点速览：${news.aiSummary}\n")
            }
            sb.append("   • 链接：${news.url}\n\n")
        }

        return PluginResult(
            success = true,
            textResult = sb.toString().trimEnd(),
            uiPayload = matched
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
