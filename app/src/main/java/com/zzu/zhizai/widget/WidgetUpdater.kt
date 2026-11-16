package com.zzu.zhizai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zzu.zhizai.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * 桌面小组件统一调度、点击路由与 WorkManager 15 分钟后台刷新器。
 */
internal object WidgetUpdater {

    const val EXTRA_DEST = "com.zzu.zhizai.EXTRA_WIDGET_DEST"
    const val DEST_TODAY = "today"
    const val DEST_TODO = "todo"
    const val DEST_SCHEDULE = "schedule"
    const val DEST_ENERGY = "energy"
    const val DEST_CARD = "card"

    private const val WORK_NAME = "zhizai_widget_periodic_refresh"

    private val PROVIDER_CLASSES: List<Class<out AppWidgetProvider>> = listOf(
        UnifiedTimelineWidget::class.java,
        NextClassWidget::class.java,
        TodayClassesWidget::class.java,
        WeekClassesWidget::class.java,
        EnergyCardWidget::class.java,
    )

    fun openAppPendingIntent(
        context: Context,
        dest: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("zhizai://widget/$dest")
            putExtra(EXTRA_DEST, dest)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun requestUpdateAll(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        PROVIDER_CLASSES.forEach { clazz ->
            val component = ComponentName(appContext, clazz)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(appContext, clazz).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                appContext.sendBroadcast(intent)
            }
        }
    }

    fun hasAnyActiveWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        return PROVIDER_CLASSES.any { clazz ->
            manager.getAppWidgetIds(ComponentName(context.applicationContext, clazz)).isNotEmpty()
        }
    }

    fun ensurePeriodicRefresh(context: Context) {
        val appContext = context.applicationContext
        if (!hasAnyActiveWidgets(appContext)) return
        runCatching {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }.onFailure { err ->
            Log.w("WidgetUpdater", "注册小组件周期刷新任务失败", err)
        }
    }

    fun cancelIfNoWidgets(context: Context) {
        val appContext = context.applicationContext
        if (hasAnyActiveWidgets(appContext)) return
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
        }.onFailure { err ->
            Log.w("WidgetUpdater", "取消小组件周期刷新任务失败", err)
        }
    }
}

class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!WidgetUpdater.hasAnyActiveWidgets(applicationContext)) {
            WidgetUpdater.cancelIfNoWidgets(applicationContext)
            return@withContext Result.success()
        }
        // 本地状态按时间切片推进（下课切换下一节、跨日换天等）无需联网即可即时更新；
        // 具体网络刷新由用户手动同步，避免后台无校园网时触发无效请求与告警。
        WidgetUpdater.requestUpdateAll(applicationContext)
        Result.success()
    }
}
