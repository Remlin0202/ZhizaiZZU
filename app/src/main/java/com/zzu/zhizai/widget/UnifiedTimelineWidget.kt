package com.zzu.zhizai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.zzu.zhizai.MainActivity
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 课表待办双流合一桌面小组件 (Unified Timeline Widget)
 * 采用原生 RemoteViews 实现，无需启动主进程，0 耗电，抬手即览今日课程与待办
 */
class UnifiedTimelineWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appGraph = AppGraph.get(context)
        CoroutineScope(Dispatchers.IO).launch {
            val today = LocalDate.now()
            val dayOfWeek = today.dayOfWeek.value
            val courses = appGraph.courseRepo.getCoursesForDay(5, dayOfWeek)
            val todos = appGraph.todoDao.getActiveTodos()
            val electricity = appGraph.electricityRepo.getDormElectricity()

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_unified_timeline)

                // 点击小组件打开主界面
                val intent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                // 填充电费预警
                if (electricity.isLowBalance()) {
                    views.setTextViewText(R.id.widget_electricity_badge, "⚠️ 电费不足10元")
                    views.setTextColor(R.id.widget_electricity_badge, 0xFFED6C02.toInt())
                } else {
                    views.setTextViewText(R.id.widget_electricity_badge, "⚡ 照明${electricity.lightingMeter.balanceYuan}元 | 空调${electricity.airConditioningMeter.balanceYuan}元")
                    views.setTextColor(R.id.widget_electricity_badge, 0xFF2E7D32.toInt())
                }

                // 填充下一节课程
                val nextCourse = courses.firstOrNull()
                if (nextCourse != null) {
                    views.setTextViewText(R.id.widget_class_time, "${nextCourse.formatSectionTime()}\n上课")
                    views.setTextViewText(R.id.widget_class_name, nextCourse.name)
                    views.setTextViewText(R.id.widget_class_location, "📍 ${nextCourse.location}")
                } else {
                    views.setTextViewText(R.id.widget_class_time, "无课")
                    views.setTextViewText(R.id.widget_class_name, "今日课程已全部结束")
                    views.setTextViewText(R.id.widget_class_location, "可以自由自习或休息")
                }

                // 填充最紧迫待办
                val nextTodo = todos.firstOrNull()
                if (nextTodo != null) {
                    views.setTextViewText(R.id.widget_todo_title, nextTodo.title)
                    views.setTextViewText(R.id.widget_todo_deadline, "⏰ 截止：${if (nextTodo.deadlineText.isNotBlank()) nextTodo.deadlineText else "今天"}")
                } else {
                    views.setTextViewText(R.id.widget_todo_title, "所有待办已完成")
                    views.setTextViewText(R.id.widget_todo_deadline, "今日轻松无压力")
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
