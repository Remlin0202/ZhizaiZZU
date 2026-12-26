package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.model.Course
import com.zzu.zhizai.data.model.TodoItem
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * 桌面 4×2「课表待办融合」小组件：
 * 左列展示今日剩余课表（今日课上完或无课时自动切换为明日课表），
 * 右列展示今日待办（今日待办完成后自动切换为明日待办），支持分列直达课表与待办页面。
 */
class UnifiedTimelineWidget : BaseCampusWidgetProvider() {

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
        val schedulePlan = WidgetSchedule.fusedScheduleColumnPlan(
            visualState = syncState,
            today = today,
            todayCourses = todayCourses,
            tomorrowCourses = tomorrowCourses,
            nowTime = nowTime,
            sectionTimeProvider = sectionTime,
        )

        val allTodos = appGraph.todoDao.getAllTodos()
        val todoPlan = WidgetSchedule.todoPlanForWidget(allTodos, today = today)

        val weekBadge = when (syncState) {
            WidgetSchedule.SyncVisualState.ACTIVE -> "第 ${if (schedulePlan.showingTomorrow) tomorrowWeek else currentWeek} 周"
            WidgetSchedule.SyncVisualState.VACATION -> "假期中"
            WidgetSchedule.SyncVisualState.UNSYNCED -> "未同步"
        }

        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 165)
            val maxRows = WidgetSchedule.maxCourseRowsForHeightDp(heightDp)

            val views = RemoteViews(context.packageName, R.layout.widget_unified_timeline)
            WidgetStyle.tintBackground(views, R.id.card, palette.bg)
            views.setInt(R.id.col_divider, "setBackgroundColor", palette.divider)

            views.setTextColor(R.id.widget_title, palette.accent)
            views.setTextColor(R.id.week, palette.textDim)
            views.setTextColor(R.id.schedule_header, palette.text)
            views.setTextColor(R.id.schedule_footer, palette.textHint)
            views.setTextColor(R.id.schedule_empty, palette.textHint)
            views.setTextColor(R.id.todo_header, palette.text)
            views.setTextColor(R.id.todo_footer, palette.textHint)
            views.setTextColor(R.id.todo_empty, palette.textHint)

            views.setTextViewText(R.id.widget_title, "课表 · 待办")
            views.setTextViewText(R.id.week, weekBadge)
            views.setTextViewText(R.id.schedule_header, schedulePlan.headerText)
            views.setTextViewText(R.id.schedule_footer, schedulePlan.footerText)
            views.setTextViewText(R.id.todo_header, todoPlan.headerText)
            views.setTextViewText(R.id.todo_footer, todoPlan.footerText)

            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_TODAY, 1000 + appWidgetId),
            )
            val scheduleDest = if (syncState == WidgetSchedule.SyncVisualState.UNSYNCED) {
                WidgetUpdater.DEST_TODAY
            } else {
                WidgetUpdater.DEST_SCHEDULE
            }
            views.setOnClickPendingIntent(
                R.id.widget_class_section,
                WidgetUpdater.openAppPendingIntent(context, scheduleDest, 1100 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_todo_section,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_TODO, 1200 + appWidgetId),
            )

            views.removeAllViews(R.id.schedule_rows)
            views.removeAllViews(R.id.todo_rows)

            val availPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                (heightDp - 78).coerceAtLeast(80).toFloat(),
                context.resources.displayMetrics,
            )
            val rowMinHeightPx = (availPx / maxRows.toFloat()).roundToInt().coerceAtLeast(1)

            bindScheduleColumn(
                context = context,
                parentViews = views,
                plan = schedulePlan,
                maxRows = maxRows,
                palette = palette,
                sectionTime = sectionTime,
                rowMinHeightPx = rowMinHeightPx,
            )
            bindTodoColumn(
                context = context,
                parentViews = views,
                plan = todoPlan,
                maxRows = maxRows,
                palette = palette,
                rowMinHeightPx = rowMinHeightPx,
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun bindScheduleColumn(
        context: Context,
        parentViews: RemoteViews,
        plan: WidgetSchedule.FusedScheduleColumnPlan,
        maxRows: Int,
        palette: WidgetPalette,
        sectionTime: (Int) -> Pair<LocalTime, LocalTime>,
        rowMinHeightPx: Int,
    ) {
        val visibleCourses: List<Course> = plan.courses.take(maxRows)
        if (visibleCourses.isEmpty()) {
            parentViews.setViewVisibility(R.id.schedule_empty, View.VISIBLE)
            parentViews.setViewVisibility(R.id.schedule_rows, View.GONE)
            parentViews.setTextViewText(R.id.schedule_empty, plan.emptyMessage ?: "无课程")
            return
        }
        parentViews.setViewVisibility(R.id.schedule_empty, View.GONE)
        parentViews.setViewVisibility(R.id.schedule_rows, View.VISIBLE)

        visibleCourses.forEachIndexed { index, course ->
            if (index > 0) {
                val divider = RemoteViews(context.packageName, R.layout.widget_row_divider)
                divider.setInt(R.id.row_divider, "setBackgroundColor", palette.divider)
                parentViews.addView(R.id.schedule_rows, divider)
            }
            val row = RemoteViews(context.packageName, R.layout.widget_course_row)
            val range = WidgetSchedule.formatRange(course, sectionTime)
            val barColor = if (plan.showingTomorrow) {
                palette.textDim
            } else {
                WidgetStyle.courseColor(course.name, palette)
            }
            WidgetStyle.tintBackground(row, R.id.row_bar, barColor)
            row.setTextColor(R.id.row_name, palette.text)
            row.setTextColor(R.id.row_place, palette.textHint)
            row.setTextColor(R.id.row_time, palette.textDim)
            row.setTextViewText(R.id.row_name, course.name)
            row.setTextViewText(R.id.row_place, WidgetSchedule.formatPlace(course.location))
            row.setTextViewText(R.id.row_time, range)
            row.setInt(R.id.row_root, "setMinimumHeight", rowMinHeightPx)
            parentViews.addView(R.id.schedule_rows, row)
        }
    }

    private fun bindTodoColumn(
        context: Context,
        parentViews: RemoteViews,
        plan: WidgetSchedule.TodoWidgetPlan,
        maxRows: Int,
        palette: WidgetPalette,
        rowMinHeightPx: Int,
    ) {
        val visibleTodos: List<TodoItem> = plan.items.take(maxRows)
        if (visibleTodos.isEmpty()) {
            parentViews.setViewVisibility(R.id.todo_empty, View.VISIBLE)
            parentViews.setViewVisibility(R.id.todo_rows, View.GONE)
            parentViews.setTextViewText(R.id.todo_empty, plan.emptyMessage ?: "暂无待办")
            return
        }
        parentViews.setViewVisibility(R.id.todo_empty, View.GONE)
        parentViews.setViewVisibility(R.id.todo_rows, View.VISIBLE)

        visibleTodos.forEachIndexed { index, todo ->
            if (index > 0) {
                val divider = RemoteViews(context.packageName, R.layout.widget_row_divider)
                divider.setInt(R.id.row_divider, "setBackgroundColor", palette.divider)
                parentViews.addView(R.id.todo_rows, divider)
            }
            val row = RemoteViews(context.packageName, R.layout.widget_todo_row)
            val barColor = if (plan.showingTomorrow) {
                palette.textDim
            } else {
                palette.accent
            }
            WidgetStyle.tintBackground(row, R.id.todo_row_bar, barColor)
            row.setTextColor(R.id.todo_row_title, palette.text)
            row.setTextColor(R.id.todo_row_category, palette.textHint)
            row.setTextColor(R.id.todo_row_deadline, palette.textDim)
            row.setTextViewText(R.id.todo_row_title, todo.title)
            row.setTextViewText(R.id.todo_row_category, todo.category.ifBlank { "待办" })
            row.setTextViewText(
                R.id.todo_row_deadline,
                todo.deadlineText.ifBlank { "近期" },
            )
            row.setInt(R.id.todo_row_root, "setMinimumHeight", rowMinHeightPx)
            parentViews.addView(R.id.todo_rows, row)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            WidgetUpdater.requestUpdateAll(context)
        }
    }
}
