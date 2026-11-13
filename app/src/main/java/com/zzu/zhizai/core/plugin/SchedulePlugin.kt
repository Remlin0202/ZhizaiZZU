package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.data.model.Course
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 课表查询插件 (SchedulePlugin)
 * 支持查询今天、明天、后天、指定星期几及指定教学周的课表，自动使用真实当前教学周。
 */
class SchedulePlugin(
    private val currentWeekProvider: () -> Int,
    private val courseProvider: suspend (week: Int, dayOfWeek: Int) -> List<Course>,
) : CampusPlugin {

    override val id: String = "query_schedule"
    override val name: String = "课表查询助手"
    override val description: String =
        "查询郑州大学学生的课程表。支持查询今天、明天、后天或指定星期几的课程名称、节次、上课时间、教室和任课教师。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("targetDay") {
                put("type", "string")
                put("description", "目标日期，支持 'today', 'tomorrow', 'day_after_tomorrow', 'monday'..'sunday' 或中文 '今天','明天','周一'..'周日'")
            }
            putJsonObject("weekNumber") {
                put("type", "integer")
                put("description", "指定教学周（1-25周），不填则使用当前教学周")
            }
        }
        put("required", buildJsonArray { add(JsonPrimitive("targetDay")) })
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val rawTarget = arguments["targetDay"]?.jsonPrimitive?.content?.trim().orEmpty().ifEmpty { "today" }
        val explicitWeek = arguments["weekNumber"]?.jsonPrimitive?.content?.toIntOrNull()

        val today = LocalDate.now()
        val (targetDate, dayLabel) = resolveTargetDate(today, rawTarget)
        val week = explicitWeek ?: currentWeekProvider()
        val dayOfWeek = targetDate.dayOfWeek.value

        val courses = courseProvider(week, dayOfWeek)
        val weekdayStr = ScheduleText.weekdayName(dayOfWeek)

        if (courses.isEmpty()) {
            return PluginResult(
                success = true,
                textResult = "$dayLabel（第${week}周 $weekdayStr）没有课程安排，可以自由安排自习或休息。",
                uiPayload = emptyList<Course>(),
            )
        }

        val builder = StringBuilder()
        builder.append("$dayLabel（第${week}周 $weekdayStr）共 ${courses.size} 门课程：\n")
        courses.sortedBy { it.startSection }.forEach { c ->
            val teacherStr = if (c.teacher.isNotBlank()) " | 教师：${c.teacher}" else ""
            builder.append("• ${c.getSectionText()} | ${c.name} | 地点：${c.location}$teacherStr\n")
        }

        return PluginResult(
            success = true,
            textResult = builder.toString().trimEnd(),
            uiPayload = courses,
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

    companion object {
        fun resolveTargetDate(today: LocalDate, raw: String): Pair<LocalDate, String> {
            val normalized = raw.trim().lowercase()
            return when {
                normalized in setOf("today", "今天", "今日") -> today to "今天"
                normalized in setOf("tomorrow", "明天", "明日") -> today.plusDays(1) to "明天"
                normalized in setOf("day_after_tomorrow", "后天") -> today.plusDays(2) to "后天"
                normalized.contains("mon") || normalized.contains("一") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)) to "周一"
                normalized.contains("tue") || normalized.contains("二") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.TUESDAY)) to "周二"
                normalized.contains("wed") || normalized.contains("三") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY)) to "周三"
                normalized.contains("thu") || normalized.contains("四") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY)) to "周四"
                normalized.contains("fri") || normalized.contains("五") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)) to "周五"
                normalized.contains("sat") || normalized.contains("六") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)) to "周六"
                normalized.contains("sun") || normalized.contains("日") || normalized.contains("天") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)) to "周日"
                else -> today to "今天"
            }
        }
    }
}
