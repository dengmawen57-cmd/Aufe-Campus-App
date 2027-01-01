package cn.aufe.campus.ujing.ui.ujing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** 每个连接独立使用；Android GATT 同一时刻只能有一个描述符写入在途。 */
internal class DryerSubscriptions {
    private data class Pending(val id: UUID, val result: CompletableDeferred<Int?>)
    private val pending = AtomicReference<Pending?>()
    @Volatile private var disconnected = false

    fun onWrite(id: UUID, status: Int) {
        pending.get()?.takeIf { it.id == id }?.result?.complete(status)
    }

    fun disconnect() {
        disconnected = true
        pending.get()?.result?.complete(null)
    }

    suspend fun enable(
        channels: List<UUID>,
        timeoutMs: Long = 4000,
        log: (String) -> Unit,
        submit: (UUID) -> Boolean,
    ): Boolean {
        for ((index, id) in channels.withIndex()) {
            val op = Pending(id, CompletableDeferred())
            if (!pending.compareAndSet(null, op)) return false
            val label = "notify " + id.toString().take(8)
            try {
                if (disconnected || !submit(id)) {
                    log("$label 未能提交")
                    return false
                }
                val status = withTimeoutOrNull(timeoutMs) { op.result.await() }
                if (disconnected || status == null) {
                    log("$label " + if (disconnected) "连接已断开" else "等待确认超时")
                    return false
                }
                log("$label status=$status (${index + 1}/${channels.size})")
                if (status != 0) return false
            } finally {
                pending.compareAndSet(op, null)
            }
        }
        return !disconnected && channels.isNotEmpty()
    }
}

/** 只解开查询响应的 data 包装。日志不输出载荷或原始响应。 */
internal data class DryerQuery(val frames: List<String>, val problem: String = "", val emptyData: Boolean = false)

internal fun decodeDryerQuery(data: Any?, frameNumber: () -> Int): DryerQuery {
    fun invalid(reason: String) = DryerQuery(emptyList(), reason)
    fun missing(reason: String) = DryerQuery(emptyList(), reason, emptyData = true)
    var value = data
    var depth = 0
    while (value is JSONObject && !value.has("packagePayload")) {
        if (++depth > 3) return invalid("data 嵌套过深")
        if (!value.has("data")) return invalid("对象缺少 data 和分包字段，共 ${value.length()} 个字段")
        value = value.opt("data")
    }
    val array = when (value) {
        null, JSONObject.NULL -> return missing("data 为空")
        is JSONObject -> JSONArray().put(value)
        is JSONArray -> value
        else -> return invalid("data 类型无法识别（${value.javaClass.simpleName}）")
    }
    val total = array.length()
    if (total == 0) return missing("分包列表为空")
    if (total > 255) return invalid("分包过多")
    fun hex(n: Int) = n.toString(16).padStart(2, '0').uppercase()
    val parts = mutableMapOf<Int, String>()
    for (i in 0 until total) {
        val item = array.optJSONObject(i) ?: return invalid("分包不是对象")
        val payload = item.opt("packagePayload") as? String ?: return invalid("缺少 packagePayload")
        if (payload.length !in 2..510 || !VALID_PAYLOAD.matches(payload)) return invalid("分包载荷格式错误")
        val seq = if (!item.has("packageSerialNum")) i + 1 else item.opt("packageSerialNum").toString().toIntOrNull()
            ?: return invalid("分包序号格式错误")
        val lengthKey = listOf("packagePayLength", "packagePayloadLen", "packageLength").firstOrNull(item::has)
        val length = if (lengthKey == null) payload.length / 2 else item.opt(lengthKey).toString().toIntOrNull()
            ?: return invalid("分包长度格式错误")
        if (seq !in 1..total || seq in parts) return invalid("分包序号重复或超出范围（$seq/$total）")
        if (length !in 0..255) return invalid("分包长度越界")
        parts[seq] = hex(seq) + hex(length) + payload.uppercase()
    }
    val prefix = hex(frameNumber()) + hex(total)
    return DryerQuery((1..total).map { prefix + parts.getValue(it) })
}

private val VALID_PAYLOAD = Regex("(?:[0-9a-fA-F]{2})+")

internal fun dryerQueryFrames(data: Any?, frameNumber: () -> Int) = decodeDryerQuery(data, frameNumber).frames

internal data class DryerSync(val confirmed: Boolean, val message: String) {
    fun readyForOrder(unit: DryerUnit) = confirmed && unit.canStart
}

/** 机柜上报后服务端可能延迟更新。仅重读状态，绝不重试建单。 */
internal suspend fun recheckDryer(
    unit: DryerUnit,
    read: suspend (String) -> DryerUnit,
    wait: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    log: (String) -> Unit,
): DryerUnit {
    var attempt = 0
    while (true) {
        attempt++
        if (attempt > 1) wait(1500)
        val live = read(unit.subDeviceId)
        check(live.subDeviceId == unit.subDeviceId && live.index == unit.index)
        log("第${attempt}次复查：${dryerStatusLabel(live.status)}")
        if (attempt == 3 || (!live.busy && live.status != -1)) return live
    }
}

internal fun List<DryerUnit>.paymentTarget(id: String): DryerUnit? =
    singleOrNull { id.isNotBlank() && it.subDeviceId == id }?.takeIf { it.index in 1..2 }

internal fun dryerOrderBusy(code: Int, message: String): Boolean =
    code == 1213 || message.contains("运行中") || message.contains("占用")

internal fun dryerStatusLabel(status: Int): String = when (status) {
    1 -> "空闲(1)"
    3 -> "占用(3)"
    -1 -> "查询失败"
    else -> "不可用($status)"
}
