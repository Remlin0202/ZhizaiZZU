package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 4×5「一周课表」桌面小组件：
 * 周一至周五按 5 大节网格等高对齐（支持 3~4 节连堂跨格占高），底部周末条显示周六/周日课程摘要。
 */
class WeekClassesWidget : BaseCampusWidgetProvider() {

    override suspend fun renderWidgets(
        context: Context,
        appGraph: AppGraph,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val today = LocalDate.now()
        val palette = WidgetStyle.palette(context)

        val meta = appGraph.prefsStore.loadSemesterMeta()
        val scheduleSynced = appGraph.prefsStore.lastScheduleSyncAt > 0L ||
            !appGraph.courseRepo.isUsingSampleData()
        val syncState = WidgetSchedule.resolveScheduleState(scheduleSynced, meta, today)
        val currentWeek = appGraph.courseRepo.currentTeachingWeek(today)

        val sectionTime = loadSectionTimes(appGraph)
        val monday = today.minusDays((today.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
        val weekCourses = if (syncState == WidgetSchedule.SyncVisualState.ACTIVE) {
            (1..7).associateWith { day ->
                appGraph.courseRepo.getCoursesForDay(currentWeek, day, monday.plusDays((day - 1).toLong()))
            }
        } else {
            emptyMap()
        }

        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 440)
            val rowHeightDp = ((heightDp - 116) / 5f).coerceIn(44f, 88f)
            val compactCell = rowHeightDp < 54f

            val views = RemoteViews(context.packageName, R.layout.widget_week_classes)
            WidgetStyle.tintBackground(views, R.id.card, palette.bg)
            WidgetStyle.tintBackground(views, R.id.container_overlay, palette.bg)
            views.setTextColor(R.id.week, palette.textDim)
            views.setTextColor(R.id.overlay_title, palette.text)
            views.setTextColor(R.id.overlay_message, palette.textDim)

            views.removeAllViews(R.id.week_columns)
            views.removeAllViews(R.id.weekend_strip)

            val clickDest = if (syncState == WidgetSchedule.SyncVisualState.UNSYNCED) {
                WidgetUpdater.DEST_TODAY
            } else {
                WidgetUpdater.DEST_SCHEDULE
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, clickDest, 4000 + appWidgetId),
            )

            when (syncState) {
                WidgetSchedule.SyncVisualState.UNSYNCED -> {
                    views.setViewVisibility(R.id.container_overlay, View.VISIBLE)
                    views.setTextViewText(R.id.overlay_title, "尚未同步课表")
                    views.setTextViewText(R.id.overlay_message, "点此登录教务后自动生成周课表")
                }

                WidgetSchedule.SyncVisualState.VACATION -> {
                    views.setViewVisibility(R.id.container_overlay, View.VISIBLE)
                    views.setTextViewText(R.id.overlay_title, "假期中")
                    views.setTextViewText(R.id.overlay_message, "期待新学期")
                }

                WidgetSchedule.SyncVisualState.ACTIVE -> {
                    views.setViewVisibility(R.id.container_overlay, View.GONE)
                    views.setTextViewText(R.id.week, "第 $currentWeek 周")

                    for (day in 1..5) {
                        val dayDate = monday.plusDays((day - 1).toLong())
                        val isToday = dayDate == today
                        val col = RemoteViews(context.packageName, R.layout.widget_week_column)
                        col.setTextViewText(
                            R.id.week_day_char,
                            if (isToday) "今" else WidgetSchedule.shortWeekdayChar(day),
                        )
                        col.setTextColor(R.id.week_day_char, if (isToday) palette.accent else palette.text)
                        col.setTextViewText(R.id.week_day_date, WidgetSchedule.shortDate(dayDate))
                        col.setTextColor(R.id.week_day_date, if (isToday) palette.accent else palette.textDim)

                        val cells = WidgetSchedule.buildDayWeekCells(weekCourses[day].orEmpty(), sectionTime)
                        for (cellSpec in cells) {
                            val cell = RemoteViews(context.packageName, R.layout.widget_week_cell)
                            cell.setViewLayoutHeight(
                                R.id.week_cell_root,
                                rowHeightDp * cellSpec.slotSpan,
                                TypedValue.COMPLEX_UNIT_DIP,
                            )
                            val course = cellSpec.course
                            if (course != null) {
                                val barColor = WidgetStyle.courseColor(course.name, palette)
                                cell.setViewVisibility(R.id.week_cell_bar, View.VISIBLE)
                                WidgetStyle.tintBackground(cell, R.id.week_cell_bar, barColor)

                                cell.setTextViewText(R.id.week_cell_name, course.name)
                                cell.setTextColor(R.id.week_cell_name, palette.text)
                                cell.setViewVisibility(R.id.week_cell_name, View.VISIBLE)

                                if (compactCell) {
                                    cell.setViewVisibility(R.id.week_cell_place, View.GONE)
                                } else {
                                    cell.setViewVisibility(R.id.week_cell_place, View.VISIBLE)
                                    cell.setTextViewText(R.id.week_cell_place, cellSpec.place)
                                    cell.setTextColor(R.id.week_cell_place, palette.textHint)
                                }

                                cell.setViewVisibility(R.id.week_cell_time, View.VISIBLE)
                                cell.setTextViewText(R.id.week_cell_time, cellSpec.timeRange)
                                cell.setTextColor(R.id.week_cell_time, palette.textDim)
                            } else {
                                cell.setViewVisibility(R.id.week_cell_bar, View.INVISIBLE)
                                cell.setViewVisibility(R.id.week_cell_name, View.INVISIBLE)
                                cell.setViewVisibility(R.id.week_cell_place, View.GONE)
                                cell.setViewVisibility(R.id.week_cell_time, View.INVISIBLE)
                            }
                            col.addView(R.id.week_cells, cell)
                        }
                        views.addView(R.id.week_columns, col)
                    }

                    val satCourses = weekCourses[6].orEmpty().sortedBy { it.startSection }
                    val sunCourses = weekCourses[7].orEmpty().sortedBy { it.startSection }
                    val satDate = monday.plusDays(5)
                    val sunDate = monday.plusDays(6)

                    if (satCourses.isEmpty() && sunCourses.isEmpty()) {
                        val line = RemoteViews(context.packageName, R.layout.widget_week_line)
                        val weekendToday = today == satDate || today == sunDate
                        line.setTextViewText(
                            R.id.week_line,
                            "六 ${WidgetSchedule.shortDate(satDate)} · 日 ${WidgetSchedule.shortDate(sunDate)}  无课",
                        )
                        line.setTextColor(R.id.week_line, if (weekendToday) palette.accent else palette.textHint)
                        views.addView(R.id.weekend_strip, line)
                    } else {
                        listOf(
                            Triple("六", satDate, satCourses),
                            Triple("日", sunDate, sunCourses),
                        ).forEach { (charName, date, list) ->
                            val line = RemoteViews(context.packageName, R.layout.widget_week_line)
                            val isToday = date == today
                            val prefix = if (isToday) "今" else charName
                            val text = if (list.isEmpty()) {
                                "$prefix ${WidgetSchedule.shortDate(date)}  无课"
                            } else {
                                val summary = list.take(2).joinToString(" / ") { c ->
                                    val (st, _) = WidgetSchedule.resolveTimePair(c, sectionTime)
                                    "${st.hour}:${"%02d".format(st.minute)} ${c.name}"
                                }
                                val extra = if (list.size > 2) " 等${list.size}节" else ""
                                "$prefix ${WidgetSchedule.shortDate(date)}  $summary$extra"
                            }
                            line.setTextViewText(R.id.week_line, text)
                            line.setTextColor(
                                R.id.week_line,
                                when {
                                    isToday -> palette.accent
                                    list.isNotEmpty() -> palette.textDim
                                    else -> palette.textHint
                                },
                            )
                            views.addView(R.id.weekend_strip, line)
                        }
                    }
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
