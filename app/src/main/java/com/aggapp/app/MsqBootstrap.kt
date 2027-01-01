package com.aggapp.app

import android.content.Context
import com.aggapp.app.di.AppGraph

/**
 * 「码上取」模块的进程初始化。
 *
 * 原工程是独立 Application（@HiltAndroidApp）；并入 SchedR 后由 TimetableApp 调
 * [install]。独立成包后由 [ExpressApp.onCreate] 调用，负责日志下沉、依赖容器初始化
 * 与取件码巡检排程。
 */
object MsqBootstrap {

    @Volatile private var done = false

    fun install(context: Context) {
        if (done) return
        done = true

        com.aggapp.platform.api.AppLog.logcatSink = { level, tag, line ->
            when (level) {
                "E" -> android.util.Log.e(tag, line)
                "W" -> android.util.Log.w(tag, line)
                else -> android.util.Log.d(tag, line)
            }
        }
        val logFile = java.io.File(context.filesDir, "aggapp.log")
        val logOld = java.io.File(context.filesDir, "aggapp.log.1")
        val logIo = java.util.concurrent.Executors.newSingleThreadExecutor()
        com.aggapp.platform.api.AppLog.fileSink = { line ->
            logIo.execute {
                try {
                    if (logFile.length() > 2_000_000) {
                        logOld.delete()
                        logFile.renameTo(logOld)
                    }
                    java.io.FileWriter(logFile, true).use { it.append(line).append('\n') }
                } catch (_: java.io.IOException) {
                }
            }
        }
        com.aggapp.platform.api.AppLog.d("AggApp", "app start")

        val isDebug = (context.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        com.aggapp.platform.api.NetDebug.enabled = isDebug
        com.aggapp.platform.api.NetDebug.withBody = isDebug

        AppGraph.init(context)

        // 取件码巡检：60 分钟一次（带抖动、夜间停摆），只有新取件码才通知；
        // 用户可以在「我的 → 快递」里关掉
        // 排程放后台线程：WorkManager 首次获取实例要读数据库，别占冷启动主线程
        if (com.aggapp.app.ExpressSettings.notifyEnabled(context)) {
            Thread({
                runCatching { com.aggapp.app.notify.ExpressNotifyWorker.schedule(context) }
            }, "express-notify-schedule").start()
        }
    }
}
