package com.aggapp.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aggapp.app.di.AppGraph
import cn.aufe.campus.R
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 取件码巡检。
 *
 * 口径（与主人确认过）：
 *   · **只有出现新取件码才通知**，同一个码不重复响；数量变化不通知；
 *   · 间隔 60 分钟，带 ±8 分钟随机抖动 —— 固定整点打点是最容易被风控记住的特征；
 *   · 00:00–07:00 不跑，直接顺延到早上（这个时段不会去取件，白撞风控）；
 *   · 每个平台只拉第 1 页（待取件本来就在最前），请求量砍一半；
 *   · 连续 3 轮一个平台都没成功 → 退避 6 小时，并提示一次「登录态失效」。
 *
 * 调度改成「一次跑完自己排下一次」的 OneTime 链，才能做出抖动与退避；
 * 周期任务（PeriodicWork）间隔写死，做不到这些。
 */
class ExpressNotifyWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        // 「我的」页把提醒关掉后就不再自排，也不再请求
        if (!com.aggapp.app.ExpressSettings.notifyEnabled(ctx)) return Result.success()

        // ── 1. 夜间不跑，顺延到 07:05 附近 ──
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour in NIGHT_FROM until NIGHT_TO) {
            val nowMinutes = hour * 60 + Calendar.getInstance().get(Calendar.MINUTE)
            val untilMorning = (NIGHT_TO * 60 + 5 - nowMinutes).coerceAtLeast(15).toLong()
            schedule(ctx, untilMorning)
            return Result.success()
        }

        if (!AppGraph.ready) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }

        val creds = AppGraph.sessionRepo.credentials.value
            .filterValues { it.token.isNotBlank() }
        if (creds.isEmpty()) {
            schedule(ctx, NORMAL_INTERVAL)
            return Result.success()
        }

        val seen = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty().toMutableSet()
        if (seen.size > 600) seen.clear()

        var okPlatforms = 0
        var failedPlatforms = 0
        val fresh = ArrayList<String>()   // "平台：取件码"

        for ((platform, cred) in creds) {
            val adapter = AppGraph.registry.adapters[platform] ?: continue
            // 只拉第 1 页
            val list = runCatching { adapter.fetchExpressList(cred, 1) }.getOrNull()
            if (list == null) {
                failedPlatforms++
                continue
            }
            okPlatforms++
            for (item in list) {
                val code = item.pickupCode?.takeIf { it.isNotBlank() } ?: continue
                val key = platform.name + "|" + item.id + "|" + code
                if (seen.add(key)) fresh += platform.label + "：" + code
            }
        }

        // ── 2. 失败退避：连续 3 轮全失败就停 6 小时，并提示一次 ──
        val failRounds = if (okPlatforms == 0 && failedPlatforms > 0) {
            prefs.getInt(KEY_FAIL_ROUNDS, 0) + 1
        } else {
            0
        }
        prefs.edit().putInt(KEY_FAIL_ROUNDS, failRounds).apply()

        if (failRounds >= FAIL_LIMIT) {
            prefs.edit().putInt(KEY_FAIL_ROUNDS, 0).apply()
            notifySessionExpired(ctx)
            schedule(ctx, BACKOFF_INTERVAL)
            return Result.success()
        }

        if (fresh.isNotEmpty()) {
            notifyNewCodes(ctx, fresh)
            prefs.edit().putStringSet(KEY_SEEN, seen).apply()
        }

        schedule(ctx, NORMAL_INTERVAL)
        return Result.success()
    }

    // ── 通知 ────────────────────────────────────────────────

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "快递取件码",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "有新包裹取件码、或登录态失效时提醒"
            setShowBadge(true)
        }
        manager.createNotificationChannel(ch)
    }

    private fun tapIntent(ctx: Context, tag: String): PendingIntent {
        val intent = Intent(ctx, com.aggapp.app.ui.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_express", true)
            data = Uri.parse("msqexpress://express/" + tag)
        }
        return PendingIntent.getActivity(
            ctx,
            7,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyNewCodes(ctx: Context, codes: List<String>) {
        ensureChannel(ctx)
        val shown = codes.take(3).joinToString("\n")
        val more = if (codes.size > 3) "\n…共 ${codes.size} 个新取件码" else ""
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("有 ${codes.size} 个新取件码")
            .setContentText(codes.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(shown + more))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(tapIntent(ctx, System.currentTimeMillis().toString()))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFY_NEW, n) }
    }

    private fun notifySessionExpired(ctx: Context) {
        ensureChannel(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("快递登录态可能失效了")
            .setContentText("连续几轮都没拉到包裹，点开重新登录一下")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(tapIntent(ctx, "expired"))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFY_EXPIRED, n) }
    }

    companion object {
        private const val CHANNEL_ID = "express_pickup_code"
        private const val NOTIFY_NEW = 0x5C01
        private const val NOTIFY_EXPIRED = 0x5C02
        private const val PREFS = "agg_express_notify"
        private const val KEY_SEEN = "seen_codes"
        private const val KEY_FAIL_ROUNDS = "fail_rounds"
        private const val WORK_NAME = "express-pickup-code-check"

        /** 正常轮询间隔（分钟） */
        private const val NORMAL_INTERVAL = 60L
        /** 全失败后的退避（分钟） */
        private const val BACKOFF_INTERVAL = 360L
        /** 连续几轮全失败才算登录态失效 */
        private const val FAIL_LIMIT = 3
        /** 夜间不跑：00:00 – 07:00 */
        private const val NIGHT_FROM = 0
        private const val NIGHT_TO = 7
        /** 抖动幅度（分钟） */
        private const val JITTER = 8L

        /**
         * 排下一次巡检。
         *
         * 用 OneTime + 自我重排而不是 PeriodicWork：周期任务的间隔是写死的，
         * 做不出抖动、夜间顺延和失败退避。
         */
        fun schedule(context: Context, delayMinutes: Long = NORMAL_INTERVAL) {
            val jitter = Random.nextLong(-JITTER, JITTER + 1)
            val delay = (delayMinutes + jitter).coerceAtLeast(15L)
            val req = OneTimeWorkRequestBuilder<ExpressNotifyWorker>()
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req,
                )
            }
        }
    }
}
