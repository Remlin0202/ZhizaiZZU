package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.core.ScheduleText
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 课表自适应动态闹钟插件 (AlarmPlugin)
 * 依据真实教学周、教务节次时刻表和学生作息通勤耗时计算并设置系统闹钟。
 */
class AlarmPlugin(
    private val currentWeekProvider: (LocalDate) -> Int,
    private val courseProvider: suspend (week: Int, dayOfWeek: Int) -> List<Course>,
    private val sectionTimeProvider: suspend (section: Int) -> Pair<LocalTime, LocalTime>,
    private val userProfileProvider: () -> UserProfile,
    private val systemAlarmSetter: (hour: Int, minute: Int, message: String) -> Boolean,
    private val alarmRecorder: (summary: String, triggerAtMillis: Long) -> Unit = { _, _ -> },
) : CampusPlugin {

    override val id: String = "set_adaptive_alarm"
    override val name: String = "课表自适应动态闹钟"
    override val description: String =
        "根据次日（或指定日期）首节课与个人通勤/洗漱耗时，智能计算最佳早起时间并设置系统闹钟。若次日无课，则建议关闭闹钟安心休息。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("autoConfirm") {
                put("type", "boolean")
                put("description", "是否直接调用系统闹钟创建，默认 true")
            }
            putJsonObject("extraBufferMinutes") {
                put("type", "integer")
                put("description", "额外起床缓冲分钟数，默认 0")
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val autoConfirm = arguments["autoConfirm"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true
        val extraBuffer = arguments["extraBufferMinutes"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0

        val tomorrow = LocalDate.now().plusDays(1)
        val dayOfWeek = tomorrow.dayOfWeek.value
        val week = currentWeekProvider(tomorrow)

        val courses = courseProvider(week, dayOfWeek)
        val profile = userProfileProvider()

        if (courses.isEmpty()) {
            val summary = "明天 (${ScheduleText.weekdayName(dayOfWeek)}) 无课，建议安心休息"
            alarmRecorder(summary, 0L)
            return PluginResult(
                success = true,
                textResult = "明天（第${week}周 ${ScheduleText.weekdayName(dayOfWeek)}）全天无课！已为您静默早起闹钟，今晚请安心休息。",
                uiPayload = null,
            )
        }

        val firstCourse = courses.minByOrNull { it.startSection }!!
        val classStartTime = firstCourse.startTime?.let {
            runCatching { LocalTime.parse(it) }.getOrNull()
        } ?: sectionTimeProvider(firstCourse.startSection).first

        val totalLeadMinutes = (profile.morningPrepMinutes + profile.commuteMinutes + extraBuffer).coerceAtLeast(0)
        val alarmTime = classStartTime.minusMinutes(totalLeadMinutes.toLong())

        val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val alarmTimeStr = alarmTime.format(timeFormatter)
        val classTimeStr = classStartTime.format(timeFormatter)

        val message = "上课闹钟：${firstCourse.name} (${firstCourse.location})"
        val isSet = if (autoConfirm) {
            systemAlarmSetter(alarmTime.hour, alarmTime.minute, message)
        } else {
            false
        }

        val triggerAt = LocalDateTime.of(tomorrow, alarmTime)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val statusSummary = "明日 $alarmTimeStr 闹钟（对应 $classTimeStr ${firstCourse.name}）"
        alarmRecorder(statusSummary, triggerAt)

        val responseText = """
            📅 明日首门课程：【${firstCourse.name}】（第${week}周 ${ScheduleText.weekdayName(dayOfWeek)}）
            📍 上课地点：${firstCourse.location}（${classTimeStr} 上课）
            ⏱️ 前置耗时预算：洗漱准备 ${profile.morningPrepMinutes} 分钟 + 宿舍通勤 ${profile.commuteMinutes} 分钟${if (extraBuffer != 0) " + 缓冲 ${extraBuffer} 分钟" else ""}
            ⏰ 推荐起床闹钟：【$alarmTimeStr】
            ${if (isSet) "✅ 已为您自动创建明日 $alarmTimeStr 的系统闹钟！" else "💡 闹钟建议已就绪（请确认或打开系统时钟查看）。"}
        """.trimIndent()

        return PluginResult(
            success = true,
            textResult = responseText,
            uiPayload = mapOf(
                "alarmHour" to alarmTime.hour,
                "alarmMinute" to alarmTime.minute,
                "alarmTimeStr" to alarmTimeStr,
                "classTimeStr" to classTimeStr,
                "courseName" to firstCourse.name,
                "location" to firstCourse.location,
                "isSet" to isSet,
            ),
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
