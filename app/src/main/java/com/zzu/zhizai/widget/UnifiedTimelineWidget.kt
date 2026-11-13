package com.zzu.zhizai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.zzu.zhizai.MainActivity
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.domain.EnergyStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * 桌面双流合一「今日全景时间轴」小组件
 * 实时读取真实教学周课表、最近一堂待上课程、宿舍电表剩余度数（度 / kWh）及高优待办。
 */
class UnifiedTimelineWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appGraph = AppGraph.get(context)
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val today = LocalDate.now()
                val nowTime = LocalTime.now()
                val courses = appGraph.courseRepo.getCoursesForDate(today)
                val todos = appGraph.todoDao.getActiveTodos()
                val electricity = appGraph.electricityRepo.getDormElectricity()

                // 寻找当前或下一节尚未下课的课程
                val upcomingCourse = courses.sortedBy { it.startSection }.firstOrNull { c ->
                    val endTime = c.endTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
                        ?: appGraph.courseRepo.getSectionTime(c.endSection).second
                    !endTime.isBefore(nowTime)
                }

                for (appWidgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_unified_timeline)

                    val intent = Intent(context, MainActivity::class.java)
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        0,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                    val lightKwh = String.format(Locale.US, "%.1f", electricity.lightingMeter.remainingKwh)
                    val badgeText = if (electricity.isSingleMeter) {
                        "⚡ 余电 ${lightKwh}度"
                    } else {
                        val acKwh = String.format(Locale.US, "%.1f", electricity.airConditioningMeter.remainingKwh)
                        val warn = if (electricity.isLowBalance(EnergyStats.LOW_KWH)) " ⚠️" else ""
                        "⚡ 照明${lightKwh}度 | 空调${acKwh}度$warn"
                    }
                    views.setTextViewText(R.id.widget_electricity_badge, badgeText)

                    if (upcomingCourse != null) {
                        val startStr = upcomingCourse.startTime ?: "第${upcomingCourse.startSection}节"
                        views.setTextViewText(R.id.widget_class_time, startStr)
                        views.setTextViewText(R.id.widget_class_name, upcomingCourse.name)
                        views.setTextViewText(R.id.widget_class_location, "📍 ${upcomingCourse.location}")
                    } else if (courses.isNotEmpty()) {
                        views.setTextViewText(R.id.widget_class_time, "✓")
                        views.setTextViewText(R.id.widget_class_name, "今日课程已全部结束")
                        views.setTextViewText(R.id.widget_class_location, "共完成 ${courses.size} 门课程安排")
                    } else {
                        views.setTextViewText(R.id.widget_class_time, "全天")
                        views.setTextViewText(R.id.widget_class_name, "今日无课，自由规划")
                        views.setTextViewText(R.id.widget_class_location, "☕ 第${appGraph.courseRepo.currentTeachingWeek(today)}周")
                    }

                    val topTodo = todos.firstOrNull()
                    if (topTodo != null) {
                        views.setTextViewText(R.id.widget_todo_title, topTodo.title)
                        val dl = if (topTodo.deadlineText.isNotBlank()) "⏰ ${topTodo.deadlineText}" else "[${topTodo.category}]"
                        views.setTextViewText(R.id.widget_todo_deadline, dl)
                    } else {
                        views.setTextViewText(R.id.widget_todo_title, "暂无待办事项")
                        views.setTextViewText(R.id.widget_todo_deadline, "🎉")
                    }

                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, UnifiedTimelineWidget::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(context, UnifiedTimelineWidget::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
