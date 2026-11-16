package com.zzu.zhizai

import android.app.Application
import android.util.Log
import app.rive.runtime.kotlin.core.Rive
import com.zzu.zhizai.core.AppGraph
import com.zzu.zhizai.ui.assistant.RiveRuntime
import com.zzu.zhizai.widget.WidgetUpdater

class ZhizaiApplication : Application() {

    lateinit var appGraph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // 初始化 Rive 原生运行时（悬浮小球动画），必须早于任何 Rive 组件的创建。
        // 加载失败时降级处理，避免整个 App 启动即崩溃。
        // 注意：2026-11-14 与上游 1.1.0-beta 合并时这段被上游版本（无此初始化）覆盖过一次，
        // 表现就是“小球整个不显示、只剩一块透明可点区域”，改这里前先看清楚。
        RiveRuntime.ready = runCatching { Rive.init(this) }
            .onFailure { Log.e("ZhizaiApplication", "Rive 原生库加载失败，悬浮球将降级为占位", it) }
            .isSuccess
        appGraph = AppGraph.get(this)
        if (WidgetUpdater.hasAnyActiveWidgets(this)) {
            WidgetUpdater.ensurePeriodicRefresh(this)
            WidgetUpdater.requestUpdateAll(this)
        }
    }
}
