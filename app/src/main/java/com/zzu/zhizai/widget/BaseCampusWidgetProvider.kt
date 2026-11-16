package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import android.util.Log
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.data.eas.CourseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * 桌面小组件公共生命周期基类：
 * 统一托管 goAsync() IO 渲染、尺寸变更重绘与 WorkManager 15 分钟周期任务启停。
 */
abstract class BaseCampusWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdater.ensurePeriodicRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetUpdater.cancelIfNoWidgets(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appGraph = AppGraph.get(context)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                renderWidgets(context, appGraph, appWidgetManager, appWidgetIds)
            } catch (e: Throwable) {
                Log.w(TAG, "${this@BaseCampusWidgetProvider::class.java.simpleName} 渲染异常", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    protected suspend fun loadSectionTimes(appGraph: AppGraph): (Int) -> Pair<LocalTime, LocalTime> {
        val map = (1..12).associateWith { sec -> appGraph.courseRepo.getSectionTime(sec) }
        return { sec -> map[sec] ?: CourseRepository.defaultSectionTime(sec) }
    }

    protected abstract suspend fun renderWidgets(
        context: Context,
        appGraph: AppGraph,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    )

    companion object {
        private const val TAG = "CampusWidget"
    }
}
