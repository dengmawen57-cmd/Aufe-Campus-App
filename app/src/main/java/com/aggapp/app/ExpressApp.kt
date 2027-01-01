package com.aggapp.app

import android.app.Application

/**
 * 「快递助手」独立版 Application。
 *
 * 原工程（码上取）是 @HiltAndroidApp；并入 SchedR 后改成由 TimetableApp 调
 * [MsqBootstrap.install] 初始化。独立成包后恢复由 Application.onCreate 统一初始化：
 * 日志下沉、依赖容器 AppGraph、取件码巡检 Worker 排程。
 */
class ExpressApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MsqBootstrap.install(this)
    }
}
