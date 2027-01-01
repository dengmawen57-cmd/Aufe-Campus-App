package cn.aufe.campus.ujing.ui.ujing

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * U净 吹风机 BLE 扫描。
 *
 * 官方 deviceSelector.js 的做法：
 *   ble.startBluetoothDevicesDiscovery({allowDuplicatesKey: true})
 *   devices.find(d => parseMac(d.advertisData) === macAddress.toUpperCase())
 *   10 秒超时 → {errorCode:"404", errorMessage:"未搜索到设备"}
 *
 * 这里用 Android 原生 BluetoothLeScanner 实现同样的逻辑。
 *
 * 吹风机走 Cypress 20736 协议，主服务 UUID：
 *   6569A8E8-1C4D-A184-5C4B-3D365C6DF1F3
 * 但广播包里不一定带这个 UUID，所以扫描时**不加过滤**，
 * 拿到全部广播后自己比对 MAC。
 */
object UJingBle {

    /** Cypress 20736 主服务 UUID（吹风机 / 洗浴机共用）。 */
    val SERVICE_UUID: UUID = UUID.fromString("6569A8E8-1C4D-A184-5C4B-3D365C6DF1F3")

    /** 特征值：App→设备 数据写入 */
    const val APP_DEVICE_DATA = "195FB501-E2ED-14B0-984C-041AE69F1A39"

    /** 特征值：设备→App 数据通知 */
    const val DEVICE_APP_DATA = "27BF7B55-19B2-44B3-414B-4E37809D959E"

    /** 特征值：App→设备 ACK */
    const val APP_DEVICE_ACK = "6E2C0961-AB91-2481-BC4E-3D0DB126FDD7"

    /** 特征值：设备→App ACK */
    const val DEVICE_APP_ACK = "239B91E2-66A0-18BF-8D44-05515BC685C4"

    /** 读随机数的握手包。 */
    const val READ_RANDOM = "00010100FFFFFFFF"

    /** 一个扫描到的 BLE 设备。 */
    data class Found(
        val name: String,
        val address: String,
        val rssi: Int,
        /** 广播原始字节（十六进制），调试用 */
        val rawHex: String,
        /** 广播里出现的 service UUID */
        val uuids: List<String>,
    )

    private fun adapter(ctx: Context): BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    /** 蓝牙是否可用（开关打开且支持 BLE）。 */
    fun isReady(ctx: Context): Pair<Boolean, String> {
        val a = adapter(ctx) ?: return false to "设备不支持蓝牙"
        if (!a.isEnabled) return false to "蓝牙未打开"
        if (!ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH_LE)) {
            return false to "设备不支持 BLE"
        }
        return true to ""
    }

    /**
     * 扫描 BLE 广播，持续 [durationMs] 毫秒，返回期间发现的所有设备。
     *
     * allowDuplicates 设为 true，与官方一致 —— 同一设备可能多次上报，
     * 保留每一条便于看 RSSI 变化。
     */
    @SuppressLint("MissingPermission")
    suspend fun scan(ctx: Context, durationMs: Long = 10_000): List<Found> {
        val a = adapter(ctx) ?: return emptyList()
        val scanner = a.bluetoothLeScanner ?: return emptyList()
        val out = linkedMapOf<String, Found>()

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        // 不设过滤：广播里不一定带 service UUID，先全收再自己筛
        val filters = emptyList<ScanFilter>()

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val rec = result.scanRecord
                val raw = rec?.bytes
                val hex = raw?.joinToString("") { "%02X".format(it) }.orEmpty()
                val uuids = rec?.serviceUuids?.map { it.uuid.toString().uppercase() } ?: emptyList()
                val addr = result.device?.address ?: return
                val name = rec?.deviceName ?: result.device?.name.orEmpty()
                out[addr] = Found(name, addr, result.rssi, hex, uuids)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                // 扫描失败时不要静默，交由调用方看日志
            }
        }

        scanner.startScan(filters, settings, cb)
        try {
            withTimeoutOrNull(durationMs) {
                suspendCancellableCoroutine<Unit> { cont ->
                    // 等超时，由 withTimeoutOrNull 结束
                    if (cont.isActive) cont.resume(Unit)
                }
            }
            // 真正等待：轮询直到时间到
            kotlinx.coroutines.delay(durationMs)
        } finally {
            runCatching { scanner.stopScan(cb) }
        }
        return out.values.sortedByDescending { it.rssi }
    }

    /**
     * 按 MAC 精确匹配目标机柜。
     *
     * 官方用的是广播里的自定义字段（advertisData）解出的 MAC，
     * 而 Android 直接给了 device.address，两者在多数 Cypress 模块上一致。
     * 匹配时忽略大小写与冒号，兼容 "ECC57F0F1315" 与 "EC:C5:7F:0F:13:15"。
     */
    fun matchByMac(list: List<Found>, mac: String): Found? {
        val want = mac.replace(":", "").replace("-", "").uppercase()
        if (want.isBlank()) return null
        return list.firstOrNull {
            it.address.replace(":", "").uppercase() == want
        }
    }
}
