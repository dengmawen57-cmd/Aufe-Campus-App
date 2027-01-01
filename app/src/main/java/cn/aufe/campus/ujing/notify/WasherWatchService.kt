package cn.aufe.campus.ujing.notify

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import cn.aufe.campus.ujing.data.ujing.UJingApi
import cn.aufe.campus.ujing.data.ujing.UJingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 洗衣监控前台服务。
 *
 * ORDER 模式：15 秒拉一次 home/order/lastRunning，洗完（remainTime 归零 / 订单消失）发通知；
 * IDLE  模式：75 秒拉一次 devices/reserve，空出机器就通知；最长 2 小时后自停。
 */
class WasherWatchService : Service() {

    companion object {
        private const val FG_ID = 7301
        private const val ORDER_INTERVAL = 15_000L
        private const val IDLE_INTERVAL = 75_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val api = UJingApi()

    private var mode = ""
    private var storeId = ""
    private var deviceTypeId = 1
    /** 是否见到过「正在跑」的状态：没见到过就不算「洗完了」 */
    private var sawRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WasherWatch.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            WasherWatch.ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            WasherWatch.ACTION_START_ORDER -> {
                mode = "order"
            }
            WasherWatch.ACTION_START_IDLE -> {
                mode = "idle"
                storeId = intent.getStringExtra(WasherWatch.EXTRA_STORE_ID).orEmpty()
                deviceTypeId = intent.getIntExtra(WasherWatch.EXTRA_DEVICE_TYPE, 1)
            }
            else -> {
                // 服务被系统重建：回到上次的模式
                mode = WasherWatch.mode(this)
                storeId = WasherWatch.idleStoreId(this)
                deviceTypeId = WasherWatch.deviceTypeId(this)
            }
        }
        if (mode.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val first = if (mode == "idle") "盯 ${WasherWatch.storeName(this)} 的空位" else "盯当前订单"
        startForegroundCompat(WasherWatch.foreground(this, "$first · 正在检查…"))

        if (job == null) job = scope.launch { loop() }
        return START_STICKY
    }

    private fun startForegroundCompat(n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(FG_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(FG_ID, n)
        }
    }

    private suspend fun loop() {
        val store = UJingStore(applicationContext)
        val token = runCatching { store.current().token }.getOrNull().orEmpty()
        if (token.isBlank()) {
            WasherWatch.alert(this, "洗衣监控停用", "U净未登录，请先登录再开启监控")
            stopSelf()
            return
        }

        while (scope.isActive && currentModeAlive()) {
            when (mode) {
                "order" -> if (checkOrder(token)) return
                "idle" -> if (checkIdle(token)) return
            }
            delay(if (mode == "order") ORDER_INTERVAL else IDLE_INTERVAL)
        }
        // 超时或模式被清掉
        stopSelf()
    }

    /** idle 模式最长 2 小时；order 模式不限时（洗完自然停） */
    private fun currentModeAlive(): Boolean {
        if (mode != "idle") return true
        val until = WasherWatch.until(this)
        return until == 0L || System.currentTimeMillis() < until
    }

    /** @return true 表示该收工了 */
    private suspend fun checkOrder(token: String): Boolean {
        val d = runCatching {
            withContext(Dispatchers.IO) { api.washerLastRunning(token) }
        }.getOrNull()?.data as? JSONObject

        val oid = d?.optLong("orderId", 0L) ?: 0L
        val remain = d?.optInt("remainTime", 0) ?: 0
        val payFlag = d?.optInt("payFlag", 0) ?: 0
        val status = d?.optString("status").orEmpty()
        val remark = d?.optString("statusRemark").orEmpty()
        val model = d?.optString("workModel").orEmpty()
        val deviceNo = d?.optString("deviceNo").orEmpty()

        // 状态码可能是两位且被中文 remark 掩盖；运行中优先看 remain，其次 remark / status
        val runningNow = remain > 0 || remark.contains("运行") || status == "1"
        if (oid > 0 && runningNow) {
            sawRunning = true
            val text = if (remain > 0) {
                "${model.ifBlank { "洗衣" }} · 剩余 %d:%02d".format(remain / 60, remain % 60)
            } else {
                "${model.ifBlank { "洗衣" }} · 进行中"
            }
            startForegroundCompat(WasherWatch.foreground(this, text))
            return false
        }

        // 之前确实在跑，现在没了 / 归零 → 洗完
        if (sawRunning && payFlag == 1 && oid == 0L || (sawRunning && remain <= 0 && oid > 0)) {
            WasherWatch.alert(
                this,
                "洗衣完成",
                (listOfNotNull(model.ifBlank { null }, deviceNo.ifBlank { null }).joinToString(" · ")
                    .ifBlank { "洗衣机" }) + " 洗完了，记得取衣服",
            )
            WasherWatch.stop(this)
            return true
        }
        startForegroundCompat(WasherWatch.foreground(this, "等待订单开始…"))
        return false
    }

    /** @return true 表示该收工了 */
    private suspend fun checkIdle(token: String): Boolean {
        if (storeId.isBlank()) return true
        val d = runCatching {
            withContext(Dispatchers.IO) { api.washerReserve(token, storeId, deviceTypeId) }
        }.getOrNull()?.data as? JSONObject

        val dev = d?.optJSONArray("devices")?.optJSONObject(0)
        val free = dev?.optJSONObject("device")?.optInt("free", 0) ?: 0
        val total = dev?.optJSONObject("device")?.optInt("total", 0) ?: 0
        val wait = dev?.optJSONObject("device")?.optInt("waitTime", 0) ?: 0

        if (free > 0) {
            WasherWatch.alert(
                this,
                "空出机器了",
                "${WasherWatch.storeName(this)} 空出 $free 台（共 $total），可以下单了",
            )
            WasherWatch.stop(this)
            return true
        }
        startForegroundCompat(
            WasherWatch.foreground(
                this,
                if (wait > 0) "暂无空机 · 约 $wait 分钟" else "暂无空机 · 监控中",
            ),
        )
        return false
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
