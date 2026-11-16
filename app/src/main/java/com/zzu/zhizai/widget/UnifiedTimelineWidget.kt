package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.domain.EnergyStats
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * 桌面双流合一「今日全景时间轴」小组件：
 * 实时读取真实教学周课表、最近一堂待上课程、宿舍电表剩余度数（度 / kWh）及高优待办，
 * 区分未同步与无课状态，并支持分区域点击直达课表、待办与电费页。
 */
class UnifiedTimelineWidget : BaseCampusWidgetProvider() {

    override suspend fun renderWidgets(
        context: Context,
        appGraph: AppGraph,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val today = LocalDate.now()
        val nowTime = LocalTime.now()
        val palette = WidgetStyle.palette(context)

        val meta = appGraph.prefsStore.loadSemesterMeta()
        val scheduleSynced = appGraph.prefsStore.lastScheduleSyncAt > 0L ||
            !appGraph.courseRepo.isUsingSampleData()
        val syncState = WidgetSchedule.resolveScheduleState(scheduleSynced, meta, today)
        val currentWeek = appGraph.courseRepo.currentTeachingWeek(today)

        val courses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            appGraph.courseRepo.getCoursesForDate(today)
        } else {
            emptyList()
        }
        val sectionTime = loadSectionTimes(appGraph)
        val upcoming = WidgetSchedule.filterRemainingToday(courses, nowTime, sectionTime).firstOrNull()

        val todos = appGraph.todoDao.getActiveTodos()
        val electricity = appGraph.electricityRepo.getDormElectricity()

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_unified_timeline)

            WidgetStyle.tintBackground(views, R.id.widget_root, palette.bg)
            views.setInt(R.id.widget_divider_top, "setBackgroundColor", palette.divider)
            views.setInt(R.id.widget_divider_mid, "setBackgroundColor", palette.divider)
            views.setTextColor(R.id.widget_title, palette.accent)
            views.setTextColor(R.id.widget_class_time, palette.accent)
            views.setTextColor(R.id.widget_class_name, palette.text)
            views.setTextColor(R.id.widget_class_location, palette.textDim)
            views.setTextColor(R.id.widget_todo_title, palette.text)

            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_TODAY, 1000 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_class_section,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_SCHEDULE, 1100 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_todo_section,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_TODO, 1200 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_electricity_badge,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_ENERGY, 1300 + appWidgetId),
            )

            val titleSuffix = when (syncState) {
                WidgetSchedule.SyncVisualState.ACTIVE -> "第 $currentWeek 周"
                WidgetSchedule.SyncVisualState.VACATION -> "假期中"
                WidgetSchedule.SyncVisualState.UNSYNCED -> "待同步"
            }
            views.setTextViewText(R.id.widget_title, "智在郑大 · $titleSuffix")

            val (badgeText, badgeColor) = when {
                !electricity.hasBoundRooms -> "⚡ 未绑定宿舍" to palette.textDim
                electricity.isSampleData -> "⚡ 电量待同步" to palette.textDim
                electricity.isSingleMeter -> {
                    val kwh = String.format(Locale.US, "%.1f", electricity.lightingMeter.remainingKwh)
                    val warn = electricity.isLowBalance(EnergyStats.LOW_KWH)
                    (if (warn) "⚡ 余电 ${kwh}度 ⚠️" else "⚡ 余电 ${kwh}度") to
                        if (warn) palette.error else palette.accent
                }
                else -> {
                    val light = String.format(Locale.US, "%.1f", electricity.lightingMeter.remainingKwh)
                    val ac = String.format(Locale.US, "%.1f", electricity.airConditioningMeter.remainingKwh)
                    val warn = electricity.isLowBalance(EnergyStats.LOW_KWH)
                    (if (warn) "⚡ 照明${light} | 空调${ac} ⚠️" else "⚡ 照明${light} | 空调${ac}") to
                        if (warn) palette.error else palette.accent
                }
            }
            views.setTextViewText(R.id.widget_electricity_badge, badgeText)
            views.setTextColor(R.id.widget_electricity_badge, badgeColor)

            when {
                syncState == WidgetSchedule.SyncVisualState.UNSYNCED -> {
                    views.setTextViewText(R.id.widget_class_time, "未同步")
                    views.setTextViewText(R.id.widget_class_name, "尚未同步课表，点此登录")
                    views.setTextViewText(R.id.widget_class_location, "登录后自动显示今日课程与教室")
                }
                syncState == WidgetSchedule.SyncVisualState.VACATION -> {
                    views.setTextViewText(R.id.widget_class_time, "假期")
                    views.setTextViewText(R.id.widget_class_name, "假期中，期待新学期")
                    views.setTextViewText(R.id.widget_class_location, "点此查看全部学期课表")
                }
                upcoming != null -> {
                    val range = WidgetSchedule.formatRange(upcoming, sectionTime)
                    views.setTextViewText(
                        R.id.widget_class_time,
                        "${range.substringBefore("-")}\n${upcoming.startSection}-${upcoming.endSection}节",
                    )
                    views.setTextViewText(R.id.widget_class_name, upcoming.name)
                    views.setTextViewText(
                        R.id.widget_class_location,
                        "📍 ${WidgetSchedule.formatPlace(upcoming.location)}",
                    )
                }
                courses.isNotEmpty() -> {
                    views.setTextViewText(R.id.widget_class_time, "✓")
                    views.setTextViewText(R.id.widget_class_name, "今日课程已全部结束")
                    views.setTextViewText(R.id.widget_class_location, "共完成 ${courses.size} 门课程安排")
                }
                else -> {
                    views.setTextViewText(R.id.widget_class_time, "全天")
                    views.setTextViewText(R.id.widget_class_name, "今日无课，自由规划")
                    views.setTextViewText(R.id.widget_class_location, "☕ 第 $currentWeek 周")
                }
            }

            val topTodo = todos.firstOrNull()
            if (topTodo != null) {
                views.setTextViewText(R.id.widget_todo_title, topTodo.title)
                val dl = if (topTodo.deadlineText.isNotBlank()) "⏰ ${topTodo.deadlineText}" else "[${topTodo.category}]"
                views.setTextViewText(R.id.widget_todo_deadline, dl)
            } else {
                views.setTextViewText(R.id.widget_todo_title, "暂无待办事项")
                views.setTextViewText(R.id.widget_todo_deadline, "🎉 轻松一下")
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            WidgetUpdater.requestUpdateAll(context)
        }
    }
}
