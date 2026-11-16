package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.Course
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * 4×2「今明课表」桌面小组件：
 * 左列展示今天尚未下课的安排（最多 N 节，按高度自适应），右列展示明天全天安排，
 * 空列显示「无课程」，未同步或假期时展示整块提示覆盖层。
 */
class TodayClassesWidget : BaseCampusWidgetProvider() {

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

        val todayCourses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            appGraph.courseRepo.getCoursesForDate(today)
        } else {
            emptyList()
        }
        val tomorrowCourses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            appGraph.courseRepo.getCoursesForDate(tomorrow).sortedBy { it.startSection }
        } else {
            emptyList()
        }

        val sectionTime = loadSectionTimes(appGraph)
        val remainingToday = WidgetSchedule.filterRemainingToday(todayCourses, nowTime, sectionTime)

        val todayHeaderText = "今天 ${WidgetSchedule.shortDate(today)} 周${WidgetSchedule.shortWeekdayChar(today.dayOfWeek.value)}"
        val tomorrowHeaderText = "明天 ${WidgetSchedule.shortDate(tomorrow)} 周${WidgetSchedule.shortWeekdayChar(tomorrow.dayOfWeek.value)}"

        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 165)
            val maxRows = WidgetSchedule.maxCourseRowsForHeightDp(heightDp)

            val views = RemoteViews(context.packageName, R.layout.widget_today_classes)
            WidgetStyle.tintBackground(views, R.id.card, palette.bg)
            WidgetStyle.tintBackground(views, R.id.container_overlay, palette.bg)
            views.setInt(R.id.col_divider, "setBackgroundColor", palette.divider)

            views.setTextColor(R.id.week, palette.textDim)
            views.setTextColor(R.id.today_header, palette.text)
            views.setTextColor(R.id.today_footer, palette.textHint)
            views.setTextColor(R.id.today_empty, palette.textHint)
            views.setTextColor(R.id.tomorrow_header, palette.text)
            views.setTextColor(R.id.tomorrow_footer, palette.textHint)
            views.setTextColor(R.id.tomorrow_empty, palette.textHint)
            views.setTextColor(R.id.overlay_title, palette.text)
            views.setTextColor(R.id.overlay_message, palette.textDim)

            views.removeAllViews(R.id.today_rows)
            views.removeAllViews(R.id.tomorrow_rows)

            val clickDest = if (syncState == WidgetSchedule.SyncVisualState.UNSYNCED) {
                WidgetUpdater.DEST_TODAY
            } else {
                WidgetUpdater.DEST_SCHEDULE
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, clickDest, 3000 + appWidgetId),
            )

            when (syncState) {
                WidgetSchedule.SyncVisualState.UNSYNCED -> {
                    views.setViewVisibility(R.id.container_overlay, View.VISIBLE)
                    views.setTextViewText(R.id.overlay_title, "尚未同步课表")
                    views.setTextViewText(R.id.overlay_message, "点此登录教务后自动显示今明课表")
                    views.setViewVisibility(R.id.today_empty, View.GONE)
                    views.setViewVisibility(R.id.tomorrow_empty, View.GONE)
                }

                WidgetSchedule.SyncVisualState.VACATION -> {
                    views.setViewVisibility(R.id.container_overlay, View.VISIBLE)
                    views.setTextViewText(R.id.overlay_title, "假期中")
                    views.setTextViewText(R.id.overlay_message, "期待新学期")
                    views.setViewVisibility(R.id.today_empty, View.GONE)
                    views.setViewVisibility(R.id.tomorrow_empty, View.GONE)
                }

                WidgetSchedule.SyncVisualState.ACTIVE -> {
                    views.setViewVisibility(R.id.container_overlay, View.GONE)
                    views.setTextViewText(R.id.week, "第 $currentWeek 周")
                    views.setTextViewText(R.id.today_header, todayHeaderText)
                    views.setTextViewText(
                        R.id.today_footer,
                        if (remainingToday.isNotEmpty()) "剩余 ${remainingToday.size} 节" else "已结课",
                    )
                    views.setTextViewText(R.id.tomorrow_header, tomorrowHeaderText)
                    views.setTextViewText(
                        R.id.tomorrow_footer,
                        if (tomorrowCourses.isNotEmpty()) "共有 ${tomorrowCourses.size} 节" else "无课",
                    )

                    val availPx = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        (heightDp - 78).coerceAtLeast(80).toFloat(),
                        context.resources.displayMetrics,
                    )
                    val rowMinHeightPx = (availPx / maxRows.toFloat()).roundToInt().coerceAtLeast(1)

                    bindColumnRows(
                        context = context,
                        parentViews = views,
                        containerId = R.id.today_rows,
                        emptyId = R.id.today_empty,
                        courses = remainingToday.take(maxRows),
                        palette = palette,
                        sectionTime = sectionTime,
                        rowMinHeightPx = rowMinHeightPx,
                    )
                    bindColumnRows(
                        context = context,
                        parentViews = views,
                        containerId = R.id.tomorrow_rows,
                        emptyId = R.id.tomorrow_empty,
                        courses = tomorrowCourses.take(maxRows),
                        palette = palette,
                        sectionTime = sectionTime,
                        rowMinHeightPx = rowMinHeightPx,
                    )
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun bindColumnRows(
        context: Context,
        parentViews: RemoteViews,
        containerId: Int,
        emptyId: Int,
        courses: List<Course>,
        palette: WidgetPalette,
        sectionTime: (Int) -> Pair<LocalTime, LocalTime>,
        rowMinHeightPx: Int,
    ) {
        if (courses.isEmpty()) {
            parentViews.setViewVisibility(emptyId, View.VISIBLE)
            parentViews.setViewVisibility(containerId, View.GONE)
            return
        }
        parentViews.setViewVisibility(emptyId, View.GONE)
        parentViews.setViewVisibility(containerId, View.VISIBLE)

        courses.forEachIndexed { index, course ->
            if (index > 0) {
                val divider = RemoteViews(context.packageName, R.layout.widget_row_divider)
                divider.setInt(R.id.row_divider, "setBackgroundColor", palette.divider)
                parentViews.addView(containerId, divider)
            }
            val row = RemoteViews(context.packageName, R.layout.widget_course_row)
            val range = WidgetSchedule.formatRange(course, sectionTime)
            val barColor = WidgetStyle.courseColor(course.name, palette)
            WidgetStyle.tintBackground(row, R.id.row_bar, barColor)
            row.setTextColor(R.id.row_name, palette.text)
            row.setTextColor(R.id.row_place, palette.textHint)
            row.setTextColor(R.id.row_time, palette.textDim)
            row.setTextViewText(R.id.row_name, course.name)
            row.setTextViewText(R.id.row_place, WidgetSchedule.formatPlace(course.location))
            row.setTextViewText(R.id.row_time, range)
            row.setInt(R.id.row_root, "setMinimumHeight", rowMinHeightPx)
            parentViews.addView(containerId, row)
        }
    }
}
