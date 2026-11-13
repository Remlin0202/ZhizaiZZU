package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.eas.CourseRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

/**
 * 空教室查询插件 (EmptyRoomPlugin)
 * 对接教务系统 /room/place/{campus,building,rooms} 接口查询当日实时空教室。
 */
class EmptyRoomPlugin(
    private val courseRepo: CourseRepository,
) : CampusPlugin {

    override val id: String = "query_empty_classrooms"
    override val name: String = "空教室查询"
    override val description: String =
        "查询郑州大学各校区指定教学楼在今日（或指定日期）某几节课的空闲自习教室与座位数。需要已登录校园统一身份认证。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("campus") {
                put("type", "string")
                put("description", "校区关键词，如 主校区、南校区、北校区、东校区，不填默认使用个人画像校区")
            }
            putJsonObject("building") {
                put("type", "string")
                put("description", "教学楼关键词，如 核心教学区、理学楼、信息楼、1号楼等")
            }
            putJsonObject("date") {
                put("type", "string")
                put("description", "查询日期 YYYY-MM-DD，或 today / tomorrow，默认今天")
            }
            putJsonObject("sections") {
                put("type", "array")
                put("description", "节次数字列表（1-10），例如 [1, 2] 或 [5, 6]")
                putJsonObject("items") { put("type", "integer") }
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val campus = arguments["campus"]?.jsonPrimitive?.content
        val building = arguments["building"]?.jsonPrimitive?.content
        val rawDate = arguments["date"]?.jsonPrimitive?.content?.trim().orEmpty()
        val date = when (rawDate.lowercase()) {
            "", "today", "今天" -> LocalDate.now()
            "tomorrow", "明天" -> LocalDate.now().plusDays(1)
            else -> runCatching { LocalDate.parse(rawDate) }.getOrDefault(LocalDate.now())
        }

        val sections = (arguments["sections"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.intOrNull }
            ?.filter { it in 1..12 }
            ?.ifEmpty { null }
            ?: defaultTargetSections()

        return try {
            val result = courseRepo.queryEmptyClassrooms(
                campusKeyword = campus,
                buildingKeyword = building,
                date = date,
                targetSections = sections,
            )
            if (result.rooms.isEmpty()) {
                PluginResult(
                    success = true,
                    textResult = "🏫 ${result.date} ${result.campusName}「${result.buildingName}」第 ${sections.joinToString(",")} 节暂未查到空闲教室，可换一栋楼或时段试试。",
                    uiPayload = result,
                )
            } else {
                val lines = result.rooms.take(10).joinToString("\n") { r ->
                    "• ${r.name}（${r.buildingName} · ${r.seats}座 · ${r.busySummary}）"
                }
                PluginResult(
                    success = true,
                    textResult = "🏫 已查询 ${result.date} ${result.campusName}「${result.buildingName}」第 ${sections.joinToString(",")} 节空教室（共匹配 ${result.rooms.size} 间）：\n$lines",
                    uiPayload = result,
                )
            }
        } catch (e: Exception) {
            PluginResult(
                success = false,
                textResult = "查询空教室失败：${e.localizedMessage ?: "请先登录统一认证后重试"}",
                uiPayload = null,
            )
        }
    }

    private fun defaultTargetSections(): List<Int> {
        val hour = java.time.LocalTime.now().hour
        return when {
            hour < 10 -> listOf(1, 2)
            hour < 12 -> listOf(3, 4)
            hour < 16 -> listOf(5, 6)
            hour < 18 -> listOf(7, 8)
            else -> listOf(9, 10)
        }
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
