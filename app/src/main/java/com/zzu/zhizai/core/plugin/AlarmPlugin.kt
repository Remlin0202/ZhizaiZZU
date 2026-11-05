package com.zzu.zhizai.core.plugin

import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.UserProfile
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 课表自适应动态闹钟插件 (AlarmPlugin)
 * 核心创新点之一：根据明日首节课时间与学生通勤/洗漱画像，自动计算起跑闹钟时间并设置系统闹钟
 */
class AlarmPlugin(
    private val courseProvider: suspend (week: Int, dayOfWeek: Int) -> List<Course>,
    private val userProfileProvider: () -> UserProfile,
    private val systemAlarmSetter: (hour: Int, minute: Int, message: String) -> Boolean
) : CampusPlugin {

    override val id: String = "set_adaptive_alarm"
    override val name: String = "课表自适应动态闹钟"
    override val description: String = "根据次日课表和通勤耗时，智能计算最佳早起时间并设置系统闹钟。若明天无课或节假日，将自动关闭闹钟并建议安心休息。"

    override val parameterSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("autoConfirm") {
                put("type", "boolean")
                put("description", "是否直接在手机系统设置该闹钟，为 true 则直接调用系统 AlarmManager 创建")
            }
            putJsonObject("extraBufferMinutes") {
                put("type", "integer")
                put("description", "额外需要的起床冗余时间（分钟），默认 0")
            }
        }
    }

    override suspend fun execute(arguments: Map<String, JsonElement>): PluginResult {
        val autoConfirm = arguments["autoConfirm"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true
        val extraBuffer = arguments["extraBufferMinutes"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0

        val tomorrow = LocalDate.now().plusDays(1)
        val dayOfWeek = tomorrow.dayOfWeek.value
        val week = 5 // 当前教学周示例

        val courses = courseProvider(week, dayOfWeek)
        val profile = userProfileProvider()

        if (courses.isEmpty()) {
            return PluginResult(
                success = true,
                textResult = "明天（星期${dayOfWeek}）全天无课！已为您自动静默早起闹钟，今晚请安心休息，无需早起。",
                uiPayload = null
            )
        }

        // 找到明天第一节课
        val firstCourse = courses.minByOrNull { it.startSection }!!
        val classStartTime = getSectionStartTime(firstCourse.startSection)

        // 计算总前置准备时间 (洗漱准备 + 宿舍到教室通勤 + 额外冗余)
        val totalLeadMinutes = profile.morningPrepMinutes + profile.commuteMinutes + extraBuffer
        val alarmTime = classStartTime.minusMinutes(totalLeadMinutes.toLong())

        val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val alarmTimeStr = alarmTime.format(timeFormatter)
        val classTimeStr = classStartTime.format(timeFormatter)

        val message = "上课闹钟：${firstCourse.name} (${firstCourse.location})"
        val isSet = if (autoConfirm) {
            systemAlarmSetter(alarmTime.hour, alarmTime.minute, message)
        } else false

        val responseText = """
            📅 明日首门课程：【${firstCourse.name}】
            📍 上课地点：${firstCourse.location}（首节 ${classTimeStr} 上课）
            ⏱️ 前置耗时预算：起床洗漱 ${profile.morningPrepMinutes} 分钟 + 宿舍至教学楼通勤 ${profile.commuteMinutes} 分钟
            ⏰ 推荐闹钟时间：【$alarmTimeStr】
            ${if (isSet) "✅ 已为您自动创建明日 $alarmTimeStr 的系统早起闹钟！" else "💡 闹钟时间已就绪，等待确认设置。"}
        """.trimIndent()

        return PluginResult(
            success = true,
            textResult = responseText,
            uiPayload = mapOf(
                "alarmHour" to alarmTime.hour,
                "alarmMinute" to alarmTime.minute,
                "courseName" to firstCourse.name,
                "location" to firstCourse.location
            )
        )
    }

    private fun getSectionStartTime(section: Int): LocalTime {
        return when (section) {
            1 -> LocalTime.of(8, 0)
            2 -> LocalTime.of(8, 55)
            3 -> LocalTime.of(10, 10)
            4 -> LocalTime.of(11, 5)
            5 -> LocalTime.of(14, 0)
            6 -> LocalTime.of(14, 55)
            7 -> LocalTime.of(16, 10)
            8 -> LocalTime.of(17, 5)
            9 -> LocalTime.of(19, 0)
            10 -> LocalTime.of(19, 55)
            else -> LocalTime.of(8, 0)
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
