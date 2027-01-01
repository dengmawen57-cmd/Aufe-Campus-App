package cn.aufe.campus.ujing.ui.ujing

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothGattService
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * U净 吹风机 BLE 客户端（Cypress 20736 协议）。
 *
 * 协议从官方 APK 的 deviceSelector.js / bleTest.js 完整解析，全部是应用层逻辑，
 * 没有 native 加密，可以完整复刻。
 *
 * ── 帧格式 ──────────────────────────────────────────────────────────────
 * 数据包（5 字节头 + 负载）：
 *   [0:2] frameNum  帧号      [2:4] total    总包数
 *   [4:6] seq       包序号    [6:8] len      负载长度
 *   [8:]  payload   负载
 *
 * ACK 包（5 字节）：
 *   hex(frameNum) + hex(total) + hex(xorOfSeq) + hex(sumLen) + ("00"收齐 / "01"未收齐)
 *
 * 异或算法 bitOperation(e, t)：t ^= (1 << e)，e 取 1..7
 *
 * ── 握手 ────────────────────────────────────────────────────────────────
 *   写 APP_DEVICE_DATA: "00010100FFFFFFFF"
 *   → 收 DEVICE_APP_DATA 组包 → 写 ACK("...00")
 *   → 状态 Init→RandomListening→RandomOver→DataListening
 *
 * ── 业务流程 ────────────────────────────────────────────────────────────
 * 关键：指令内容不由客户端构造，而是服务端下发
 *   POST controlBox/devices/commandInfoByType {type, macAddress, deviceIndex}
 *   服务端返回帧数组，客户端组包后逐条写入
 *   设备上报也会回传服务端：POST controlBox/devices/dataReport
 */
class UJingBleClient(private val ctx: Context) {

    companion object {
        /** Cypress 20736 主服务 */
        val SERVICE: UUID = UUID.fromString("6569A8E8-1C4D-A184-5C4B-3D365C6DF1F3")

        /** 设备→App 数据（notify） */
        val DEVICE_APP_DATA: UUID = UUID.fromString("27BF7B55-19B2-44B3-414B-4E37809D959E")

        /** App→设备 数据（write） */
        val APP_DEVICE_DATA: UUID = UUID.fromString("195FB501-E2ED-14B0-984C-041AE69F1A39")

        /** 设备→App ACK（notify） */
        val DEVICE_APP_ACK: UUID = UUID.fromString("239B91E2-66A0-18BF-8D44-05515BC685C4")

        /** App→设备 ACK（write） */
        val APP_DEVICE_ACK: UUID = UUID.fromString("6E2C0961-AB91-2481-BC4E-3D0DB126FDD7")

        /** 读随机数握手包 */
        const val READ_RANDOM = "00010100FFFFFFFF"

        /** 客户端配置描述符（开启 notify 用） */
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private fun hex2(v: Int): String = "%02X".format(v and 0xFF)

        /**
         * 把服务端给的 MAC 规范成带冒号的 Android 格式。
         *
         * 接口里的 macAddress 是 "ECC57F0F1315"（12 位无分隔），
         * 而 getRemoteDevice() 只认 "EC:C5:7F:0F:13:15"，
         * 不转换会抛 "is not a valid Bluetooth address"。
         */
        fun normalizeMac(mac: String): String {
            val clean = mac.replace(":", "").replace("-", "").uppercase()
            if (clean.length != 12) return mac.uppercase()
            return (0 until 6).joinToString(":") { i ->
                clean.substring(i * 2, i * 2 + 2)
            }
        }

        /** 官方 bitOperation：(e, t) → t ^= (1 << e)，e 取 1..7 */
        fun bitOp(e: Int, t: Int): Int = when (e) {
            1 -> t xor 2
            2 -> t xor 4
            3 -> t xor 8
            4 -> t xor 16
            5 -> t xor 32
            6 -> t xor 64
            7 -> t xor 128
            else -> t
        }

        /**
         * 组装 ACK 帧（对应官方 createAckFrame）。
         *
         * @param packages 已收到的分包，每项 (frameNum, total, seq, len)
         */
        fun buildAck(packages: List<Pkg>): String {
            var frameNum = 0
            var total = 0
            var xorSeq = 0
            var sumLen = 0
            packages.forEach { p ->
                frameNum = p.frameNum
                total = p.total
                xorSeq = bitOp(p.seq, xorSeq)
                sumLen += p.len
            }
            // ★ 官方语义：没收齐 → "01"，收齐 → "00"
            //
            //   createAckFrame 原文：
            //     var s = "00";
            //     e.length < n && (s = "01");     // n = packageTotal
            //     return ... + s
            //
            //   原来写反了（`size < total → "00"`）。
            //   因为当前只在收齐后才调 buildAck，碰巧输出都是 "01" 没暴露，
            //   但语义错着，一旦将来做「部分收齐也回 ACK」就会给设备错误信号。
            val finish = if (packages.size < total) "01" else "00"
            return hex2(frameNum) + hex2(total) + hex2(xorSeq) + hex2(sumLen) + finish
        }

        /** 解析一条原始通知数据。头部不完整时返回 null。 */
        fun parse(raw: ByteArray): Pkg? {
            if (raw.size < 8) return null
            val frameNum = raw[0].toInt() and 0xFF
            val total = raw[1].toInt() and 0xFF
            val seq = raw[2].toInt() and 0xFF
            // 官方 H5 直接取包头第 4 字节作为 packageLength（握手包就是 0），
            // 上报 dataReport 的 packagePayloadLen 与 ACK 的 sumLen 都用这个值。
            // 以前把 0 改成 payload 实际长度，和官方不符（抓包实测官方握手包上报 len=0）。
            val len = raw[3].toInt() and 0xFF
            val payload = raw.copyOfRange(4, raw.size)
            return Pkg(frameNum, total, seq, len, payload)
        }

        /** 一条分包。 */
        data class Pkg(
            val frameNum: Int,
            val total: Int,
            val seq: Int,
            val len: Int,
            val payload: ByteArray,
        ) {
            val payloadHex: String get() = payload.joinToString("") { "%02X".format(it) }
            override fun equals(other: Any?) = other is Pkg &&
                frameNum == other.frameNum && total == other.total &&
                seq == other.seq && len == other.len
            override fun hashCode() = (frameNum * 31 + total) * 31 + seq
        }
    }

    /** 连接状态回调给上层。 */
    enum class State { IDLE, SCANNING, CONNECTING, CONNECTED, HANDSHAKING, READY, FAILED }

    var onState: ((State, String) -> Unit)? = null
    var onPackets: ((List<Pkg>) -> Unit)? = null
    var onRawLog: ((String) -> Unit)? = null

    /**
     * 收到完整一组分包时的回调（在回 ACK **之前**触发）。
     *
     * ★ 顺序很重要：官方是先 dataReport 上报服务端，再回 ACK。
     *   这里用 suspend 回调让调用方能等上报完成再继续，
     *   避免 ACK 先到、服务端还在等 dataReport 的竞态。
     */
    var onPacketsBeforeAck: (suspend (List<Pkg>) -> Unit)? = null

    private var adapter: BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    @Volatile private var gatt: BluetoothGatt? = null

    /** 收到的分包缓冲（按 seq 排序后判断是否收齐）。 */
    private val packets = ConcurrentLinkedQueue<Pkg>()

    /** 等 ACK 用：每次组包结束后完成一次。 */
    @Volatile private var ackWaiter: CompletableDeferred<List<Pkg>>? = null

    /** 等设备 ACK 用：DEVICE_APP_ACK 特征值收到通知时完成（官方状态机就是这么推进的）。 */
    @Volatile private var deviceAckWaiter: CompletableDeferred<Unit>? = null

    fun isReady(): Pair<Boolean, String> {
        val a = adapter ?: return false to "设备不支持蓝牙"
        if (!a.isEnabled) return false to "蓝牙未打开"
        return true to ""
    }

    // ── 扫描 ──────────────────────────────────────────────────────────────

    private var scanCb: ScanCallback? = null

    /** 扫描并返回按 MAC 匹配到的设备；10 秒超时，与官方一致。 */
    @SuppressLint("MissingPermission")
    suspend fun scanFor(mac: String, timeoutMs: Long = 10_000): ScanResult? {
        val a = adapter ?: return null
        val scanner = a.bluetoothLeScanner ?: return null
        // 服务端给 12 位无分隔，Android 给带冒号，统一去掉分隔符再比
        val want = mac.replace(":", "").replace("-", "").uppercase()
        onState?.invoke(State.SCANNING, "正在搜索 $want")

        var hit: ScanResult? = null
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val r = result ?: return
                val addr = r.device?.address?.replace(":", "")?.uppercase() ?: return
                if (hit == null && addr == want) hit = r
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>?) {
                results?.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }
        }
        scanCb = cb
        return try {
            scanner.startScan(emptyList<ScanFilter>(), ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline && hit == null) delay(120)
            hit
        } finally {
            runCatching { scanner.stopScan(cb) }
            scanCb = null
        }
    }

    // ── 连接 ──────────────────────────────────────────────────────────────

    /** 连接并完成握手。成功后状态为 READY。 */
    @SuppressLint("MissingPermission")
    suspend fun connectAndHandshake(mac: String, timeoutMs: Long = 20_000): Boolean {
        val a = adapter ?: run { fail("无蓝牙适配器"); return false }
        // getRemoteDevice 只认带冒号的格式，服务端给的是 12 位无分隔
        val prettyMac = normalizeMac(mac)
        val target = runCatching { a.getRemoteDevice(prettyMac) }.getOrElse {
            fail("MAC 格式无效：$mac → $prettyMac"); return false
        }
        val discovered = CompletableDeferred<BluetoothGattService?>()
        val subscriptions = DryerSubscriptions()
        onState?.invoke(State.CONNECTING, "正在连接 $prettyMac")

        val cb = object : BluetoothGattCallback() {
            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                    onRawLog?.invoke("连接断开 status=$status")
                    subscriptions.disconnect()
                    discovered.complete(null)
                } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                    onRawLog?.invoke("已连接，发现服务…")
                    if (!g.discoverServices()) discovered.complete(null)
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                discovered.complete(if (status == BluetoothGatt.GATT_SUCCESS) g.getService(SERVICE) else null)
            }

            override fun onDescriptorWrite(
                g: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int,
            ) {
                if (g === gatt && descriptor.uuid == CCCD) {
                    subscriptions.onWrite(descriptor.characteristic.uuid, status)
                }
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                ch: BluetoothGattCharacteristic,
            ) {
                if (g === gatt) handleNotify(ch.uuid, ch.value ?: return)
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                ch: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                if (g === gatt) handleNotify(ch.uuid, value)
            }
        }

        gatt = if (Build.VERSION.SDK_INT >= 23) {
            target.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
        } else {
            target.connectGatt(ctx, false, cb)
        }
        val connection = gatt ?: run { fail("connectGatt 返回空"); return false }
        val svc = withTimeoutOrNull(timeoutMs) { discovered.await() }
        val appData = svc?.getCharacteristic(APP_DEVICE_DATA)
        if (svc == null || appData == null || svc.getCharacteristic(APP_DEVICE_ACK) == null) {
            fail("连接失败或缺少蓝牙服务、写入通道"); return false
        }
        val notifyOk = subscriptions.enable(listOf(DEVICE_APP_DATA, DEVICE_APP_ACK),
            log = { onRawLog?.invoke(it) }) { id ->
            val ch = svc.getCharacteristic(id) ?: return@enable false
            val d = ch.getDescriptor(CCCD) ?: return@enable false
            if (!connection.setCharacteristicNotification(ch, true)) return@enable false
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= 33) {
                val result = connection.writeDescriptor(d, value)
                if (result != BluetoothStatusCodes.SUCCESS) onRawLog?.invoke("订阅提交失败 code=$result")
                result == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                d.value = value
                @Suppress("DEPRECATION")
                connection.writeDescriptor(d)
            }
        }
        if (!notifyOk) {
            fail("蓝牙通知未就绪，未发送握手"); return false
        }
        onRawLog?.invoke("DATA / ACK 通知均已就绪")
        delay(200)

        onState?.invoke(State.HANDSHAKING, "正在握手…")

        // 握手最多试 3 次，每次等 2.5 秒 —— 设备偶尔漏第一个包
        var handshakeOk = false
        var attempt = 0
        while (!handshakeOk && attempt < 3) {
            attempt++
            handshakeOk = expectReply(2500) {
                check(write(appData, hexToBytes(READ_RANDOM)))
                onRawLog?.invoke("发送握手包（第 $attempt 次）")
            }
            if (!handshakeOk) onRawLog?.invoke("  2.5 秒无响应")
        }

        if (!handshakeOk) {
            fail("握手无响应"); return false
        }
        onState?.invoke(State.READY, "已就绪")
        return true
    }

    /**
     * 先挂好等待器，再执行发送，然后等这一批分包收齐。
     *
     * ★ 顺序不能反。原实现是「write → delay(120) → waitPackets()」，
     *   而 waitPackets() 里才创建 CompletableDeferred —— 设备如果 30ms
     *   就把回包吐回来了，那时等待器还不存在，包被 handleNotify 丢掉，
     *   接着 8 秒超时判「无响应」。日志里明明有回包、程序却说没回，就是它。
     *
     * 并发时返回 false 而不是抛异常：上层 sendFrames 只 catch 超时，
     * 抛出去的 IllegalStateException 会直接冒到协程外面把 App 带崩。
     */
    private suspend fun expectReply(
        timeoutMs: Long,
        send: suspend () -> Unit,
    ): Boolean {
        if (ackWaiter != null) return false          // 已有请求在等，不做并发
        val d = CompletableDeferred<List<Pkg>>()
        ackWaiter = d
        return try {
            send()
            withTimeout(timeoutMs) { d.await() }
            true
        } catch (e: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            ackWaiter = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleNotify(uuid: UUID?, value: ByteArray) {
        if (uuid != DEVICE_APP_ACK && uuid != DEVICE_APP_DATA) return
        onRawLog?.invoke("${if (uuid == DEVICE_APP_ACK) "ACK" else "DATA"} 收到 ${value.size} 字节")

        if (uuid == DEVICE_APP_ACK) {
            // 设备对我们写回的 ACK 的确认：官方 H5 靠它推进状态机
            // （queryOrderStatus → ACK → queryDeviceStatus → ACK → startWash）。
            val w = deviceAckWaiter
            if (w != null && !w.isCompleted) w.complete(Unit)
            return
        }

        val pkg = parse(value) ?: run {
            onRawLog?.invoke("头部不完整，忽略")
            return
        }
        packets.add(pkg)

        // 收齐判断：同 frameNum 下数量达到 total
        val group = packets.filter { it.frameNum == pkg.frameNum }.sortedBy { it.seq }
        if (group.size >= pkg.total && pkg.total > 0) {
            packets.removeAll { it.frameNum == pkg.frameNum }

            // ★ 先上报服务端，再回 ACK —— 顺序不能反。
            //
            //   官方 bleTest.js：
            //     K(O)              → POST dataReport
            //     createAckFrame(O) → 组 ACK
            //     C(device, ack)    → 写回设备
            //
            //   服务端要先收到 dataReport，才认为设备应答过；
            //   否则 startWash 永远返回 data:null（付了钱但不启动）。
            val report = onPacketsBeforeAck
            if (report != null) {
                runCatching {
                    kotlinx.coroutines.runBlocking { report(group) }
                }.onFailure {
                    onRawLog?.invoke("dataReport 失败：${it.javaClass.simpleName}")
                }
            }

            // 回 ACK
            val ackHex = buildAck(group)
            runCatching {
                gatt?.getService(SERVICE)?.getCharacteristic(APP_DEVICE_ACK)?.let { ch ->
                    if (write(ch, hexToBytes(ackHex))) onRawLog?.invoke("ACK 已提交")
                }
            }
            onPackets?.invoke(group)
            ackWaiter?.let { if (!it.isCompleted) it.complete(group) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun write(ch: BluetoothGattCharacteristic, data: ByteArray): Boolean {
        val g = gatt ?: return false
        val accepted = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.value = data
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
        if (!accepted) onRawLog?.invoke("蓝牙写入未被系统接受")
        return accepted
    }

    /**
     * 按服务端下发的帧数组逐条写入。
     *
     * 官方 H5 的顺序：
     *   写帧 → 设备 DATA 组包（我们在 handleNotify 里上报 dataReport + 回 ACK）
     *        → 设备在 DEVICE_APP_ACK 特征值上回 ACK → 才认为这条指令完成、走下一步。
     * 握手包例外：拉完随机数就发 queryOrderStatus，不等设备 ACK。
     *
     * @param requireDeviceAck true 时等到设备 ACK（在 DEVICE_APP_ACK 通知）才算成功；
     *                         false 时写完即成功（官方写 washCommand 后就是直接报成功）。
     */
    @SuppressLint("MissingPermission")
    suspend fun sendFrames(
        frames: List<String>,
        timeoutMs: Long = 8000,
        requireDeviceAck: Boolean = true,
    ): Boolean {
        val ch = gatt?.getService(SERVICE)?.getCharacteristic(APP_DEVICE_DATA) ?: return false
        if (frames.isEmpty()) return false
        if (!requireDeviceAck) {
            return try {
                frames.forEach { hex ->
                    check(write(ch, hexToBytes(hex)))
                    onRawLog?.invoke("DATA 已提交 ${hex.length / 2} 字节")
                    delay(120)
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onRawLog?.invoke("写帧失败：${e.javaClass.simpleName}")
                false
            }
        }
        if (deviceAckWaiter != null) return false
        val d = CompletableDeferred<Unit>()
        deviceAckWaiter = d
        return try {
            frames.forEach { hex ->
                check(write(ch, hexToBytes(hex)))
                onRawLog?.invoke("DATA 已提交 ${hex.length / 2} 字节")
                delay(120)
            }
            withTimeout(timeoutMs) { d.await() }
            onRawLog?.invoke("设备 ACK 已确认")
            true
        } catch (e: TimeoutCancellationException) {
            onRawLog?.invoke("等设备 ACK 超时")
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onRawLog?.invoke("写帧失败：${e.javaClass.simpleName}")
            false
        } finally {
            if (deviceAckWaiter === d) deviceAckWaiter = null
        }
    }

    @SuppressLint("MissingPermission")
    fun close() {
        val connection = gatt
        gatt = null
        runCatching { connection?.disconnect() }
        runCatching { connection?.close() }
        packets.clear()
        ackWaiter = null
        deviceAckWaiter = null
        onState?.invoke(State.IDLE, "已断开")
    }

    private fun fail(msg: String) {
        onRawLog?.invoke(msg)
        onState?.invoke(State.FAILED, msg)
        close()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        return ByteArray(clean.length / 2) {
            ((Character.digit(clean[it * 2], 16) shl 4) +
                Character.digit(clean[it * 2 + 1], 16)).toByte()
        }
    }
}
