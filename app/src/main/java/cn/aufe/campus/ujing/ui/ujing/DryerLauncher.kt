package cn.aufe.campus.ujing.ui.ujing

import android.content.Context
import cn.aufe.campus.ujing.data.ujing.UJingApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 吹风机启动编排器。
 *
 * 完整链路（按官方 orderDetail.js 的顺序）：
 *
 *   ① 扫码 → hubDeviceId + macAddress
 *   ② 建单 controlBox/orders/create → orderId
 *   ③ 付款 payment/arguments → orderInfo → 支付宝
 *   ④ **BLE 连接 + 握手**（关键：设备要在服务端看来“在线”）
 *   ⑤ POST controlBox/devices/startWash {macAddress, deviceIndex, orderId}
 *        → 服务端下发 orderCommand / washCommand 两个指令帧
 *   ⑥ 把帧写入 APP_DEVICE_DATA，等设备 ACK
 *   ⑦ 保持连接若干秒，等机器真正转起来
 *
 * ★ 为什么必须第 ④ 步在 ⑤ 之前：
 *   实测密码：只调 startWash 不连 BLE，返回
 *   {"code":0,"data":{"orderCommand":{"data":null},"washCommand":{"data":null}}}
 *   —— 接口成功但指令为空，因为服务端通过 MQTT 看不到设备在线。
 *   只有蓝牙真连上、握手完成后，服务端才肯生成指令。
 */
class DryerLauncher(
    private val ctx: Context,
    private val api: UJingApi,
    private val token: String,
) {

    /** 进度回调，UI 直接展示。 */
    var onProgress: ((String) -> Unit)? = null

    private var client: UJingBleClient? = null

    /**
     * 帧序号计数器。
     *
     * 官方 bleTest.js 里是 `v`：每发一轮帧 ++v，到 255 归零。
     * 设备按这个序号判断是不是新帧，固定值会被当重复帧丢弃。
     */
    private var frameNum = 1  // 握手使用 0

    /** 取下一个帧号并自增。 */
    private fun nextFrameNum(): Int {
        val v = frameNum
        frameNum = (frameNum + 1) and 0xFF   // 255 之后归零
        return v
    }

    /**
     * 执行启动。
     *
     * @param mac 机柜蓝牙 MAC（/info 的 macAddress，如 ECC57F0F1315）
     * @param deviceIndex 1=左机 2=右机
     * @param orderId 已支付的订单号
     * @return 成功与否 + 说明
     */
    suspend fun launch(mac: String, deviceIndex: Int, orderId: String): Pair<Boolean, String> {
        val log = { msg: String -> onProgress?.invoke(msg) }

        // ④ 连接 + 握手
        log("正在连接机柜蓝牙…")
        val ble = UJingBleClient(ctx).also { client = it }
        ble.onRawLog = { line -> log("  $line") }
        ble.onPackets = { pkgs -> log("  ↳ 收到 ${pkgs.size} 包") }

        // ★ 核心修复：把收到的包上报服务端（对应官方 hairdryerBleReport）。
        //
        //   官方顺序是 dataReport → createAckFrame → 写 ACK。
        //   服务端要先收到 dataReport，才认为「设备真的应答了」，
        //   startWash 才会返回非空的 orderCommand / washCommand。
        //
        //   之前 Tgu 只回 ACK 不上报，服务端一直以为设备没响应，
        //   startWash 返回 data:null，于是「付了钱、连上了、机器不动」。
        ble.onPacketsBeforeAck = { pkgs ->
            // 这个回调在 BLE 线程里同步等结果：必须阻塞到上报完成，
            // 否则 ACK 会先发出去、服务端还在等 dataReport，形成竞态。
            runCatching {
                val reportData = org.json.JSONArray()
                pkgs.forEach { p ->
                    reportData.put(
                        org.json.JSONObject()
                            .put("packagePayload", p.payloadHex)
                            .put("packagePayloadLen", p.len)
                            .put("packageSerialNum", p.seq)
                    )
                }
                val list = (0 until reportData.length()).map { reportData.getJSONObject(it) }
                val r = kotlinx.coroutines.runBlocking {
                    withContext(Dispatchers.IO) { api.dryerDataReport(token, mac, list) }
                }
                log("  上报 ${pkgs.size} 包 → ${if (r.ok) "成功" else "失败(${r.code})"}")
            }.onFailure {
                log("  上报失败：${it.javaClass.simpleName}")
            }
        }

        val found = ble.scanFor(mac, 10_000)
            ?: return false to "扫不到机柜 $mac，请靠近设备后重试"
        log("已扫到 RSSI=${found.rssi}dBm")

        val handshaked = ble.connectAndHandshake(mac)
        if (!handshaked) return false to "蓝牙握手失败"
        log("握手完成")

        // ⑤★ 关键：官方在握手后会先同步「订单状态」和「设备状态」，
        //      设备收到这两条指令并回 ACK 后，服务端才认为设备真正在线。
        //      只握手不查询的话，startWash 会一直返回 {data: null}。
        //
        //      官方 bleTest.js 的完整顺序（从混淆代码还原）：
        //        BLE_RANDOM_OVER       → q("queryOrder")
        //        BLE_ORDER_STATUS_ACK  → q("queryDevice")
        //        BLE_DEVICE_STATUS_ACK → delay(2s) → getSubDeviceStatus
        //                              → startWash({orderId})
        //
        //      我们按同样顺序走，但不依赖事件回调，改为「发指令→等 ACK」同步推进。
        syncByType(ble, mac, deviceIndex, "queryOrderStatus")
        syncByType(ble, mac, deviceIndex, "queryDeviceStatus")

        // 官方 H5：设备状态 ACK 之后 delay 1s 再取启动指令（tt → ct()）
        delay(1000)

        // ⑥ 取启动指令
        log("正在获取启动指令…")
        var frames = fetchStartFrames(mac, deviceIndex, orderId)
        // 服务端有时第一次仍是空帧（MQTT 状态还没同步到），重试几次
        var retry = 0
        // ★ 1223 = 服务端已受理过这一单，不再下发；这时不需要「等空帧重试」
        while (!frames.alreadyStarted && frames.first.isEmpty() && frames.second.isEmpty() && retry < 3) {
            retry++
            log("指令为空，${retry * 2} 秒后重试（$retry/3）…")
            delay(2000)
            // 重试前再同步一次状态，帮助服务端刷新在线标记
            syncByType(ble, mac, deviceIndex, "queryDeviceStatus")
            frames = fetchStartFrames(mac, deviceIndex, orderId)
        }

        // 服务端已经受理过这一单：官方 HAR 实测，第一次 startWash 正常返回
        // orderCommand + washCommand，8 秒后再调就返回 1223「订单已启动，无法下发启动指令」，
        // 紧接着 detail 的 status 变成 25（启动中）。
        // 原来把 1223 当成「拿不到帧」，会空帧重试 3 次、最后报
        // 「设备可能未在服务端上线」——而机器其实已经在转了。
        if (frames.alreadyStarted) {
            log("服务端返回 1223：订单已启动，不再重复下发")
            delay(1500)
            ble.close()
            return true to "订单已在启动中（服务端已受理），无需重复下发指令"
        }

        if (frames.first.isEmpty() && frames.second.isEmpty()) {
            ble.close()
            return false to "服务端未下发指令（设备可能未在服务端上线）"
        }

        // ⑦ 先写 orderCommand（订单号），再写 washCommand（启动）
        //
        // ★ 原来这里是 okCount > 0 就算成功：只要两组帧里任一组 ACK 过，
        //   就对外报「已启动」，会出现 orderCommand 空、只有 washCommand 过
        //   也算成功的情况 —— 而服务端仍记着设备在跑（订单没绑定上），
        //   用户切到官方 App 就撞「设备已占用」。
        //   两组帧（orderCommand / washCommand）必须都 ACK 成功才算启动成功。
        val orderFrameOk = if (frames.first.isNotEmpty()) {
            log("写入订单指令 ${frames.first.size} 帧…")
            ble.sendFrames(frames.first, 6000)
        } else {
            log("服务端未下发订单指令帧")
            false
        }
        // 官方：写 orderCommand → 等设备 ACK → delay 500ms → 写 washCommand → 直接成功
        if (frames.second.isNotEmpty()) delay(500)
        val washFrameOk = if (frames.second.isNotEmpty()) {
            log("写入启动指令 ${frames.second.size} 帧…")
            // 官方写 washCommand 后立即报成功，不等设备 ACK
            ble.sendFrames(frames.second, 6000, requireDeviceAck = false)
        } else {
            log("服务端未下发启动指令帧")
            false
        }

        if (!orderFrameOk || !washFrameOk) {
            ble.close()
            return false to "指令下发不完整（order=$orderFrameOk wash=$washFrameOk），" +
                "设备可能没有启动；可在吹风页「未完成订单」里取消后重试"
        }

        // ⑧ 保持连接，等机器启动
        log("已下发启动指令，保持连接…")
        delay(3000)
        ble.close()
        return true to "已启动，吹风机会在几秒内运行"
    }

    /** 只读同步；手动探测和建单前共用，不在这里下单或支付。 */
    internal suspend fun probe(mac: String, deviceIndex: Int): DryerSync {
        val reportsOk = java.util.concurrent.atomic.AtomicBoolean(true)
        val log: (String) -> Unit = { onProgress?.invoke(it) }
        val ble = UJingBleClient(ctx).also { client = it }
        ble.onRawLog = log
        ble.onPacketsBeforeAck = { pkgs ->
            val list = pkgs.map { p ->
                JSONObject().put("packagePayload", p.payloadHex)
                    .put("packagePayloadLen", p.len).put("packageSerialNum", p.seq)
            }
            val result = runCatching { withContext(Dispatchers.IO) { api.dryerDataReport(token, mac, list) } }.getOrNull()
            if (result?.ok != true) reportsOk.set(false)
            log(if (result?.ok == true) "上报成功" else "上报失败（code=${result?.code}）")
        }
        return try {
            val found = ble.scanFor(mac, 10_000) ?: return DryerSync(false, "未扫到机柜，请靠近后重试")
            log("已扫到 RSSI=${found.rssi}dBm")
            if (!ble.connectAndHandshake(mac)) return DryerSync(false, "蓝牙连接或握手失败")
            log("握手完成，查询机位 $deviceIndex")
            syncByType(ble, mac, deviceIndex, "queryOrderStatus")
            val received = syncByType(ble, mac, deviceIndex, "queryDeviceStatus")
            delay(2000)
            when {
                !reportsOk.get() -> DryerSync(false, "机柜数据上报失败")
                received -> DryerSync(true, "已收到并上报设备查询数据")
                else -> DryerSync(false, "仅确认机柜在线，未收到机位查询数据")
            }
        } finally {
            ble.close()
            client = null
        }
    }

    private suspend fun syncByType(
        ble: UJingBleClient,
        mac: String,
        deviceIndex: Int,
        type: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val label = if (type == "queryDeviceStatus") "设备查询" else "订单查询"
        fun failed(reason: String): Boolean {
            onProgress?.invoke("$label：$reason")
            return false
        }
        suspend fun fetch(): DryerQuery {
            val r = try {
                api.dryerCommandFrames(token, type, mac, deviceIndex)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return DryerQuery(emptyList(), "取指令异常 ${e.javaClass.simpleName}")
            }
            if (!r.ok) return DryerQuery(emptyList(), "取指令失败 code=${r.code}")
            return decodeDryerQuery(r.data, ::nextFrameNum)
        }
        var result = fetch()
        if (result.emptyData) {
            onProgress?.invoke("$label：${result.problem}，稍后重查一次")
            delay(1000)
            result = fetch()
        }
        val frames = result.frames
        if (frames.isEmpty()) return@withContext failed("${result.problem}，未发送")
        onProgress?.invoke("$label：取到 ${frames.size} 帧")
        val received = ble.sendFrames(frames, 6000)
        onProgress?.invoke("$label：" + if (received) "收到数据" else "写入失败或未收到数据")
        received
    }

    /**
     * startWash 的取帧结果。
     *
     * [first] / [second] 沿用原来的命名，免得上层到处改：
     *   first  = orderCommand（订单号帧）
     *   second = washCommand（启动帧）
     */
    private class StartFrames(
        val order: List<String>,
        val wash: List<String>,
        /** 服务端 code=1223：订单已启动、拒绝重复下发 —— 这是「成功」，不是失败 */
        val alreadyStarted: Boolean = false,
    ) {
        val first: List<String> get() = order
        val second: List<String> get() = wash
    }

    /** 解析 startWash 返回的两个指令帧数组。 */
    private suspend fun fetchStartFrames(
        mac: String,
        deviceIndex: Int,
        orderId: String,
    ): StartFrames = withContext(Dispatchers.IO) {
        val r = runCatching {
            api.dryerStartWash(token, mac, deviceIndex, orderId)
        }.getOrNull() ?: return@withContext StartFrames(emptyList(), emptyList())

        // ★ 1223「订单已启动，无法下发启动指令」：服务端已受理，不是失败。
        //   见官方 HAR：startWash(343055055) 首调返回双帧，8 秒后再调即 1223。
        if (r.code == CODE_ORDER_ALREADY_STARTED || r.message.contains("已启动")) {
            return@withContext StartFrames(emptyList(), emptyList(), alreadyStarted = true)
        }

        if (!r.ok) return@withContext StartFrames(emptyList(), emptyList())

        val data = r.obj ?: return@withContext StartFrames(emptyList(), emptyList())
        val orderCmd = parseFrameList(data.optJSONObject("orderCommand"))
        val washCmd = parseFrameList(data.optJSONObject("washCommand"))
        StartFrames(orderCmd, washCmd)
    }

    /**
     * 从 {"data": [...]} 或 {"data": {"data":[...]}} 里抽帧。
     * 服务端结构不统一，两种都兜。
     */
    private fun parseFrameList(o: JSONObject?): List<String> {
        if (o == null) return emptyList()
        val arr: JSONArray = o.optJSONArray("data")
            ?: o.optJSONObject("data")?.optJSONArray("data")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            when (val v = arr.opt(i)) {
                is String -> v
                is JSONObject -> v.optString("packagePayload").ifBlank {
                    v.optString("frame").ifBlank { v.optString("value") }
                }
                else -> null
            }?.takeIf { it.isNotBlank() }
        }
    }

    fun cancel() {
        runCatching { client?.close() }
        client = null
    }

    private companion object {
        /** startWash 的「订单已启动，无法下发启动指令」业务码（官方 HAR 实测） */
        const val CODE_ORDER_ALREADY_STARTED = 1223
    }
}
