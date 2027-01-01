package cn.aufe.campus.ujing.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import cn.aufe.campus.R

/**
 * 洗衣监控：常驻前台服务 + 到点通知。
 *
 * 两种模式：
 *   ORDER —— 盯自己这单：每 15 秒拉 home/order/lastRunning，洗完发通知；
 *   IDLE  —— 盯某家店：每 75 秒拉 devices/reserve，空出机器就发通知。
 *
 * 为什么用前台服务而不是 WorkManager：WorkManager 最小周期 15 分钟，
 * 对洗衣这种 30–45 分钟的流程等于没用。
 */
object WasherWatch {

    const val CHANNEL_FG = "washer_watch_fg"
    const val CHANNEL_ALERT = "washer_watch_alert"

    const val ACTION_START_ORDER = "cn.aufe.campus.ujing.WASHER_WATCH_ORDER"
    const val ACTION_START_IDLE = "cn.aufe.campus.ujing.WASHER_WATCH_IDLE"
    const val ACTION_STOP = "cn.aufe.campus.ujing.WASHER_WATCH_STOP"

    const val EXTRA_STORE_ID = "store_id"
    const val EXTRA_STORE_NAME = "store_name"
    const val EXTRA_DEVICE_TYPE = "device_type"

    private const val PREFS = "washer_watch"
    private const val KEY_MODE = "mode"
    private const val KEY_STORE = "store_id"
    private const val KEY_STORE_NAME = "store_name"
    private const val KEY_DEVICE_TYPE = "device_type"
    private const val KEY_UNTIL = "until"

    // ── 状态 ────────────────────────────────────────────────────────────

    fun mode(ctx: Context): String = prefs(ctx).getString(KEY_MODE, "").orEmpty()

    fun isOrderWatching(ctx: Context): Boolean = mode(ctx) == "order"

    fun idleStoreId(ctx: Context): String =
        if (mode(ctx) == "idle") prefs(ctx).getString(KEY_STORE, "").orEmpty() else ""

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun save(
        ctx: Context,
        mode: String,
        storeId: String = "",
        storeName: String = "",
        deviceTypeId: Int = 0,
        until: Long = 0L,
    ) {
        prefs(ctx).edit()
            .putString(KEY_MODE, mode)
            .putString(KEY_STORE, storeId)
            .putString(KEY_STORE_NAME, storeName)
            .putInt(KEY_DEVICE_TYPE, deviceTypeId)
            .putLong(KEY_UNTIL, until)
            .apply()
    }

    fun storeName(ctx: Context) = prefs(ctx).getString(KEY_STORE_NAME, "").orEmpty()

    fun deviceTypeId(ctx: Context) = prefs(ctx).getInt(KEY_DEVICE_TYPE, 1)

    fun until(ctx: Context) = prefs(ctx).getLong(KEY_UNTIL, 0L)

    // ── 启停 ────────────────────────────────────────────────────────────

    fun startOrderWatch(ctx: Context) {
        save(ctx, "order")
        ctx.startService(Intent(ctx, WasherWatchService::class.java).setAction(ACTION_START_ORDER))
    }

    fun startIdleWatch(ctx: Context, storeId: String, storeName: String, deviceTypeId: Int) {
        // 单次最多盯 2 小时，避免一直挂前台服务
        save(ctx, "idle", storeId, storeName, deviceTypeId, System.currentTimeMillis() + 2 * 60 * 60 * 1000L)
        ctx.startService(
            Intent(ctx, WasherWatchService::class.java)
                .setAction(ACTION_START_IDLE)
                .putExtra(EXTRA_STORE_ID, storeId)
                .putExtra(EXTRA_STORE_NAME, storeName)
                .putExtra(EXTRA_DEVICE_TYPE, deviceTypeId),
        )
    }

    fun stop(ctx: Context) {
        save(ctx, "")
        ctx.startService(Intent(ctx, WasherWatchService::class.java).setAction(ACTION_STOP))
    }

    // ── 通知 ────────────────────────────────────────────────────────────

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_FG) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_FG, "洗衣监控（常驻）", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "监控洗衣进度或空机，只显示状态，不打扰"
                    setShowBadge(false)
                },
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALERT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, "洗衣提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "洗完了 / 空出机器"
                },
            )
        }
    }

    fun foreground(ctx: Context, text: String): android.app.Notification {
        ensureChannels(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, Class.forName("cn.aufe.campus.ujing.MainActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(ctx, CHANNEL_FG)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("洗衣监控中")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    fun alert(ctx: Context, title: String, text: String) {
        ensureChannels(ctx)
        val open = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, Class.forName("cn.aufe.campus.ujing.MainActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(ctx, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open)
        // 夜间静音：23:00–07:00 只弹不响
        val hour = java.time.LocalTime.now().hour
        if (hour >= 23 || hour < 7) builder.setSilent(true)
        ctx.getSystemService(NotificationManager::class.java)
            ?.notify((System.currentTimeMillis() % 100000).toInt(), builder.build())
    }
}
