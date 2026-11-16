package com.zzu.zhizai.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.zzu.zhizai.R
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.domain.EnergyStats
import java.time.LocalDate
import java.util.Locale

/**
 * 4×2「电量与校园卡」桌面小组件：
 * 左半展示照明/空调剩余度数与预计可用天数（低电量标红预警），右半展示校园卡余额与今日/本周消费，
 * 左右半区独立路由到对应功能页。
 */
class EnergyCardWidget : BaseCampusWidgetProvider() {

    override suspend fun renderWidgets(
        context: Context,
        appGraph: AppGraph,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val today = LocalDate.now()
        val palette = WidgetStyle.palette(context)
        val electricity = appGraph.electricityRepo.getDormElectricity()
        val txs = appGraph.cardTransactionDao.recent(200)
        val spend = WidgetSchedule.summarizeCardSpend(txs, today)

        val latestSync = maxOf(
            appGraph.prefsStore.lastElectricitySyncAt,
            appGraph.prefsStore.cardBalanceAt,
        )
        val roomDesc = listOf(electricity.buildingName, electricity.roomName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "未绑定宿舍" }

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_energy_card)
            WidgetStyle.tintBackground(views, R.id.widget_root, palette.bg)
            views.setInt(R.id.left_divider, "setBackgroundColor", palette.divider)
            views.setInt(R.id.mid_divider, "setBackgroundColor", palette.divider)
            views.setInt(R.id.right_divider, "setBackgroundColor", palette.divider)

            views.setTextColor(R.id.update, palette.textHint)
            views.setTextColor(R.id.left_title, palette.text)
            views.setTextColor(R.id.right_title, palette.text)
            views.setTextColor(R.id.label_1, palette.text)
            views.setTextColor(R.id.label_2, palette.text)
            views.setTextColor(R.id.label_3, palette.text)
            views.setTextColor(R.id.label_4, palette.text)
            views.setTextColor(R.id.unit_1, palette.textDim)
            views.setTextColor(R.id.unit_2, palette.textDim)
            views.setTextColor(R.id.unit_3, palette.textDim)
            views.setTextColor(R.id.unit_4, palette.textDim)

            views.setOnClickPendingIntent(
                R.id.widget_root,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_TODAY, 5000 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.zone_energy,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_ENERGY, 5100 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.zone_card,
                WidgetUpdater.openAppPendingIntent(context, WidgetUpdater.DEST_CARD, 5200 + appWidgetId),
            )

            views.setTextViewText(R.id.update, WidgetSchedule.formatSyncTimeHm(latestSync))
            views.setTextViewText(
                R.id.left_title,
                if (electricity.hasBoundRooms) "宿舍电量 · $roomDesc" else "宿舍电量 · 未绑定",
            )

            // 照明 / 总表
            views.setTextViewText(R.id.label_1, electricity.lightingMeter.meterType)
            when {
                !electricity.hasBoundRooms -> {
                    WidgetStyle.tintBackground(views, R.id.bar_1, palette.textHint)
                    views.setTextViewText(R.id.value_1, "未绑定")
                    views.setTextColor(R.id.value_1, palette.textDim)
                    views.setTextViewText(R.id.unit_1, "")
                    views.setTextViewText(R.id.hint_1, "点此选寝室")
                    views.setTextColor(R.id.hint_1, palette.textHint)
                }
                electricity.isSampleData -> {
                    WidgetStyle.tintBackground(views, R.id.bar_1, palette.accent)
                    views.setTextViewText(R.id.value_1, "待同步")
                    views.setTextColor(R.id.value_1, palette.textDim)
                    views.setTextViewText(R.id.unit_1, "")
                    views.setTextViewText(R.id.hint_1, "点此同步")
                    views.setTextColor(R.id.hint_1, palette.textHint)
                }
                else -> {
                    val lightLow = electricity.lightingMeter.remainingKwh < EnergyStats.LOW_KWH
                    val bar1Color = if (lightLow) palette.error else palette.accent
                    WidgetStyle.tintBackground(views, R.id.bar_1, bar1Color)
                    views.setTextViewText(
                        R.id.value_1,
                        String.format(Locale.US, "%.2f", electricity.lightingMeter.remainingKwh),
                    )
                    views.setTextColor(R.id.value_1, if (lightLow) palette.error else palette.text)
                    views.setTextViewText(R.id.unit_1, "度")
                    val lightHint = if (electricity.lightingMeter.estimatedDays >= 0) {
                        "可用约 ${electricity.lightingMeter.estimatedDays} 天"
                    } else {
                        "采样统计中"
                    }
                    views.setTextViewText(R.id.hint_1, lightHint)
                    views.setTextColor(R.id.hint_1, if (lightLow) palette.error else palette.textHint)
                }
            }

            // 空调表（单表宿舍隐藏空调块与分隔线）
            if (electricity.isSingleMeter) {
                views.setViewVisibility(R.id.left_divider, View.GONE)
                views.setViewVisibility(R.id.block_l2, View.GONE)
            } else {
                views.setViewVisibility(R.id.left_divider, View.VISIBLE)
                views.setViewVisibility(R.id.block_l2, View.VISIBLE)
                views.setTextViewText(R.id.label_2, electricity.airConditioningMeter.meterType)
                when {
                    !electricity.hasBoundRooms -> {
                        WidgetStyle.tintBackground(views, R.id.bar_2, palette.textHint)
                        views.setTextViewText(R.id.value_2, "—")
                        views.setTextColor(R.id.value_2, palette.textDim)
                        views.setTextViewText(R.id.unit_2, "")
                        views.setTextViewText(R.id.hint_2, "")
                    }
                    electricity.isSampleData -> {
                        WidgetStyle.tintBackground(views, R.id.bar_2, palette.accent)
                        views.setTextViewText(R.id.value_2, "待同步")
                        views.setTextColor(R.id.value_2, palette.textDim)
                        views.setTextViewText(R.id.unit_2, "")
                        views.setTextViewText(R.id.hint_2, "点此同步")
                        views.setTextColor(R.id.hint_2, palette.textHint)
                    }
                    else -> {
                        val acLow = electricity.airConditioningMeter.remainingKwh < EnergyStats.LOW_KWH
                        val bar2Color = if (acLow) palette.error else palette.accent
                        WidgetStyle.tintBackground(views, R.id.bar_2, bar2Color)
                        views.setTextViewText(
                            R.id.value_2,
                            String.format(Locale.US, "%.2f", electricity.airConditioningMeter.remainingKwh),
                        )
                        views.setTextColor(R.id.value_2, if (acLow) palette.error else palette.text)
                        views.setTextViewText(R.id.unit_2, "度")
                        val acHint = if (electricity.airConditioningMeter.estimatedDays >= 0) {
                            "可用约 ${electricity.airConditioningMeter.estimatedDays} 天"
                        } else {
                            "采样统计中"
                        }
                        views.setTextViewText(R.id.hint_2, acHint)
                        views.setTextColor(R.id.hint_2, if (acLow) palette.error else palette.textHint)
                    }
                }
            }

            // 校园卡余额 & 本周流水
            val cardBalance = electricity.cardBalanceYuan
            if (cardBalance != null) {
                WidgetStyle.tintBackground(views, R.id.bar_3, palette.accent)
                views.setTextViewText(R.id.value_3, String.format(Locale.US, "%.2f", cardBalance))
                views.setTextColor(R.id.value_3, palette.text)
                views.setTextViewText(R.id.unit_3, "元")
                views.setTextViewText(
                    R.id.hint_3,
                    "今日 ${String.format(Locale.US, "%.2f", spend.todaySpendYuan)}",
                )
                views.setTextColor(R.id.hint_3, palette.textHint)
            } else {
                WidgetStyle.tintBackground(views, R.id.bar_3, palette.textHint)
                views.setTextViewText(R.id.value_3, "待同步")
                views.setTextColor(R.id.value_3, palette.textDim)
                views.setTextViewText(R.id.unit_3, "")
                views.setTextViewText(R.id.hint_3, "点此登录同步")
                views.setTextColor(R.id.hint_3, palette.textHint)
            }

            WidgetStyle.tintBackground(views, R.id.bar_4, palette.accent)
            views.setTextViewText(R.id.value_4, String.format(Locale.US, "%.2f", spend.weekSpendYuan))
            views.setTextColor(R.id.value_4, palette.text)
            views.setTextViewText(R.id.unit_4, "元")
            views.setTextViewText(R.id.hint_4, "${spend.weekCount} 笔")
            views.setTextColor(R.id.hint_4, palette.textHint)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
