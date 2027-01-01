package cn.aufe.campus.data.net

import cn.aufe.campus.util.AppLog
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * v1.14.8：带「自动重试 + 缓存兜底」的 DNS 解析器。
 *
 * ## 为什么需要它
 *
 * 2026-11-16 的日志：同一分钟内既有 `SocketTimeoutException` 又有
 * `UnknownHostException: Unable to resolve host "uaap-aufe-edu-cn.vpn2.aufe.edu.cn"`，
 * 而同一时刻一卡通、VPN 门户、换票请求全部正常 —— 典型的**手机侧间歇性 DNS 故障**
 * （运营商 DNS 抽风 / 私有 DNS 不稳 / 双卡切网）。学校侧域名解析正常、CAS 页面结构未变。
 *
 * 之前这种瞬时故障会直接把英文异常甩到界面上，且一次失败就毁掉整条换票链路。
 * 现在三层防御：
 *
 * 1. **失败自动重试**：第一次解析失败后停 300ms 再试 —— 运营商 DNS 瞬时故障
 *    绝大多数重试即恢复；
 * 2. **缓存兜底**：成功解析过的主机记下 IP，DNS 再挂时用「最后已知 IP」直连。
 *    vpn2 各子域同为 211.86.241.161 且极少变更，HTTP(:8118) 请求按 Host 头路由，
 *    IP 直连不影响网关分发；
 * 3. **全程留痕**：每次重试 / 兜底都写日志，超过 30 分钟的旧缓存兜底时特别提醒，
 *    避免学校真改了 IP 后被旧缓存误导。
 */
object ResilientDns : Dns {

    private data class Entry(val addresses: List<InetAddress>, val at: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    /** 兜底缓存视为「陈旧」的阈值：超过后仍可兜底，但日志会提醒 */
    private const val STALE_MS = 30 * 60 * 1000L

    override fun lookup(hostname: String): List<InetAddress> {
        val first = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrNull()
        if (!first.isNullOrEmpty()) {
            cache[hostname] = Entry(first, System.currentTimeMillis())
            return first
        }

        // 第 1 次失败：短暂等待后重试（瞬时 DNS 故障大多能恢复）
        AppLog.w("Net", "DNS 解析失败（第1次）：$hostname，300ms 后重试")
        Thread.sleep(300)
        val second = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrNull()
        if (!second.isNullOrEmpty()) {
            cache[hostname] = Entry(second, System.currentTimeMillis())
            AppLog.i(
                "Net",
                "DNS 重试成功：$hostname → ${second.joinToString { it.hostAddress ?: "?" }}"
            )
            return second
        }

        // 仍失败：用最后已知 IP 兜底（HTTP 请求按 Host 头路由，IP 直连不影响网关分发）
        cache[hostname]?.let { e ->
            val stale = System.currentTimeMillis() - e.at > STALE_MS
            AppLog.w(
                "Net",
                "DNS 仍失败，用缓存 IP 兜底：$hostname → " +
                    e.addresses.joinToString { it.hostAddress ?: "?" } +
                    (if (stale) "（缓存已超 30 分钟，若持续失败请反馈）" else "")
            )
            return e.addresses
        }

        throw UnknownHostException(
            "Unable to resolve host \"$hostname\": DNS 解析失败且无缓存可用（网络不可用？）"
        )
    }
}
