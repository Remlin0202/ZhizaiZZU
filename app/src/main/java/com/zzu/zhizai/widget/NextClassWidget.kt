package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import java.time.LocalDate
import java.time.LocalTime

/**
 * 2×2「下一节课」桌面小组件：
 * 按三态结构切换（聚焦下一节 + 剩余节数气泡 + 预告行 / 无课程状态 / 未同步或假期覆盖层）。
 */
class NextClassWidget : BaseCampusWidgetProvider() {

    override suspend fun renderWidgets(
        context: Context,
        appGraph: AppGraph,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val nowTime = LocalTime.now()
        val palette = WidgetStyle.palette(context)

        val meta = appGraph.prefsStore.loadSemesterMeta()
        val scheduleSynced = appGraph.prefsStore.lastScheduleSyncAt > 0L ||
            !appGraph.courseRepo.isUsingSampleData()
        val syncState = WidgetSchedule.resolveScheduleState(scheduleSynced, meta, today)
        val currentWeek = appGraph.courseRepo.currentTeachingWeek(today)
        val tomorrowWeek = appGraph.courseRepo.currentTeachingWeek(tomorrow)

        val todayCourses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            appGraph.courseRepo.getCoursesForDate(today)
        } else {
            emptyList()
        }
        val tomorrowCourses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            appGraph.courseRepo.getCoursesForDate(tomorrow)
        } else {
            emptyList()
        }

        val sectionTime = loadSectionTimes(appGraph)
        val plan = WidgetSchedule.nextClassPlan(
            visualState = syncState,
            currentWeek = currentWeek,
            todayCourses = todayCourses,
            tomorrowCourses = tomorrowCourses,
            nowTime = nowTime,
            sectionTimeProvider = sectionTime,
            tomorrowWeek = tomorrowWeek,
        )

        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 165)

            val views = RemoteViews(context.packageName, R.layout.widget_next_class)
            WidgetStyle.tintBackground(views, R.id.card, palette.bg)
            WidgetStyle.tintBackground(views, R.id.container_overlay, palette.bg)

            views.setTextColor(R.id.header, palette.text)
            views.setTextColor(R.id.tv_course_name, palette.text)
            views.setTextColor(R.id.tv_course_time, palette.textDim)
            views.setTextColor(R.id.tv_course_place, palette.textHint)
            views.setTextColor(R.id.preview, palette.textHint)
            views.setTextColor(R.id.status_title, palette.text)
            views.setTextColor(R.id.status_message, palette.textDim)
            views.setTextColor(R.id.overlay_title, palette.text)
            views.setTextColor(R.id.overlay_message, palette.textDim)

            val clickDest = if (plan.visualState == WidgetSchedule.SyncVisualState.UNSYNCED) {
                WidgetUpdater.DEST_TODAY
            } else {
                WidgetUpdater.DEST_SCHEDULE
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, clickDest, 2000 + appWidgetId),
            )

            when (plan.visualState) {
                WidgetSchedule.SyncVisualState.UNSYNCED,
                WidgetSchedule.SyncVisualState.VACATION -> {
                    views.setViewVisibility(R.id.container_overlay, View.VISIBLE)
                    views.setViewVisibility(R.id.container_info, View.GONE)
                    views.setViewVisibility(R.id.container_status, View.GONE)
                    views.setViewVisibility(R.id.bubble, View.GONE)
                    views.setViewVisibility(R.id.preview, View.GONE)
                    views.setViewVisibility(R.id.status_message, View.GONE)
                    views.setTextViewText(R.id.overlay_title, plan.statusTitle.orEmpty())
                    views.setTextViewText(R.id.overlay_message, plan.statusMessage.orEmpty())
                }

                WidgetSchedule.SyncVisualState.ACTIVE -> {
                    views.setViewVisibility(R.id.container_overlay, View.GONE)
                    views.setTextViewText(R.id.header, plan.headerText)

                    val focused = plan.focusedCourse
                    if (focused != null) {
                        val barColor = WidgetStyle.courseColor(focused.name, palette)
                        views.setViewVisibility(R.id.container_info, View.VISIBLE)
                        views.setViewVisibility(R.id.container_status, View.GONE)
                        views.setViewVisibility(R.id.status_message, View.GONE)
                        views.setViewVisibility(R.id.bubble, View.VISIBLE)

                        WidgetStyle.tintBackground(views, R.id.bubble, barColor)
                        views.setTextColor(R.id.bubble, palette.textOn(barColor))
                        views.setTextViewText(R.id.bubble, plan.remainingCount.toString())

                        WidgetStyle.tintBackground(views, R.id.bar, barColor)
                        views.setTextViewText(R.id.tv_course_name, focused.name)
                        views.setTextViewText(R.id.tv_course_time, plan.focusedRange)
                        views.setTextViewText(R.id.tv_course_place, plan.focusedPlace)

                        val showPreview = !plan.previewLine.isNullOrBlank() && minHeightDp >= 145
                        if (showPreview) {
                            views.setViewVisibility(R.id.preview, View.VISIBLE)
                            views.setTextViewText(R.id.preview, plan.previewLine)
                        } else {
                            views.setViewVisibility(R.id.preview, View.GONE)
                        }
                    } else {
                        views.setViewVisibility(R.id.container_info, View.GONE)
                        views.setViewVisibility(R.id.bubble, View.GONE)
                        views.setViewVisibility(R.id.preview, View.GONE)
                        views.setViewVisibility(R.id.container_status, View.VISIBLE)
                        views.setTextViewText(R.id.status_title, plan.statusTitle ?: "无课程")
                        val msg = plan.statusMessage
                        if (!msg.isNullOrBlank()) {
                            views.setViewVisibility(R.id.status_message, View.VISIBLE)
                            views.setTextViewText(R.id.status_message, msg)
                        } else {
                            views.setViewVisibility(R.id.status_message, View.GONE)
                        }
                    }
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
