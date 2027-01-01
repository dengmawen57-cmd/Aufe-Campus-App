package com.aggapp.app

import android.content.Context

/**
 * 快递模块的两个开关。
 *
 * · [notifyEnabled]：取件码提醒（60 分钟巡检 + 新码通知），默认开 —— 这是已有行为；
 * · [smsEnabled]：从短信里读取件码，默认关 —— 需要 READ_SMS 授权，交给用户主动打开。
 */
object ExpressSettings {

    private const val PREFS = "agg_express_settings"
    private const val KEY_NOTIFY = "notify_enabled"
    private const val KEY_SMS = "sms_enabled"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun notifyEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_NOTIFY, true)

    fun setNotifyEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_NOTIFY, enabled).apply()
        if (enabled) {
            com.aggapp.app.notify.ExpressNotifyWorker.schedule(ctx)
        } else {
            runCatching {
                androidx.work.WorkManager.getInstance(ctx.applicationContext)
                    .cancelUniqueWork("express-pickup-code-check")
            }
        }
    }

    fun smsEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SMS, false)

    fun setSmsEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SMS, enabled).apply()
    }
}
