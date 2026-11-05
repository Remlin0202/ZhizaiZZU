package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.Course
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

/**
 * 课表查询插件 (SchedulePlugin)
 * 供 Agent 意图识别后调用，获取学生当天、明日或指定日期的排课与教室信息
 */
class SchedulePlugin(
    private val courseProvider: suspend (week: Int, dayOfWeek: Int) -> List<Course>
) : CampusPlugin {

    override val id: String = "query_schedule"
    override val name: String = "课表查询助手"
    override val description: String = "查询郑州大学学生的课程表。支持查询'今天'、'明天'或指定星期几的课程名称、上课节次、上课教室和任课教师。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("targetDay") {
                put("type", "string")
                put("description", "要查询的目标日期，可选值：'today' (今天), 'tomorrow' (明天), 'monday'...'sunday'")
            }
            putJsonObject("weekNumber") {
                put("type", "integer")
                put("description", "指定教学周（1-20周），可选；若不提供则默认当前教学周")
            }
        }
        put("required", kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive("targetDay"))
        })
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val targetDay = arguments["targetDay"]?.jsonPrimitive?.content?.lowercase() ?: "today"
        val week = arguments["weekNumber"]?.jsonPrimitive?.content?.toIntOrNull() ?: 5 // 默认第5周示例

        val today = LocalDate.now()
        val targetDate = when (targetDay) {
            "tomorrow" -> today.plusDays(1)
            "today" -> today
            else -> today
        }
        val dayOfWeek = targetDate.dayOfWeek.value // 1 (Mon) .. 7 (Sun)

        val courses = courseProvider(week, dayOfWeek)

        if (courses.isEmpty()) {
            val dateLabel = if (targetDay == "tomorrow") "明天" else "今天"
            return PluginResult(
                success = true,
                textResult = "$dateLabel (第${week}周 星期${dayOfWeek}) 没有任何课程安排，可以自由规划自习或休息！",
                uiPayload = emptyList<Course>()
            )
        }

        val builder = StringBuilder()
        val dateLabel = if (targetDay == "tomorrow") "明天" else "今天"
        builder.append("$dateLabel (第${week}周 星期${dayOfWeek}) 共计 ${courses.size} 节课程：\n")
        courses.sortedBy { it.startSection }.forEach { c ->
            builder.append("• ${c.formatSectionTime()} | ${c.name} | 地点：${c.location} | 教师：${c.teacher}\n")
        }

        return PluginResult(
            success = true,
            textResult = builder.toString().trimEnd(),
            uiPayload = courses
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
