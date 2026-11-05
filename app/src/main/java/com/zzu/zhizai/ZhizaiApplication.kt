package com.zzu.zhizai

import android.app.Application
import com.zzu.zhizai.core.AppGraph

class ZhizaiApplication : Application() {

    lateinit var appGraph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        appGraph = AppGraph.get(this)
    }
}
