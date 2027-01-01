package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.CardBalance
import cn.aufe.campus.data.model.TransactionRecord
import cn.aufe.campus.data.net.AufeClient
import cn.aufe.campus.data.net.Endpoints
import cn.aufe.campus.util.AppLog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 一卡通系统：余额查询、消费记录（对齐 LoveACE 的 YKTService）。
 *
 * ## 一卡通为什么要单独换 SSO
 *
 * 一卡通挂在学校 WebVPN 后面，但它自己还有一层 CAS 单点登录：
 *
 * ```
 * GET /casLogin.jsp            → 302 到 uaap…/cas/login?service=…/casLogin.jsp
 *                              → CAS 认得 CASTGC 就直接带 ticket 回跳
 *                              → 一卡通建立自己的 JSESSIONID
 * GET /queryUserBalances.action → 这时才认得出"你是谁"
 * ```
 *
 * 少了这一步，余额页返回的是一卡通自己的登录页，正文里连"余额"两个字都没有。
 *
 * ## v1.14.6：为什么"一直刷新不了"
 *
 * 旧实现有两个问题：
 *
 * 1. `sessionReady` 一旦置 true 就长期沿用。可一卡通的 JSESSIONID 是学校服务端
 *    单独维护的，一段时间不用就没了；而 VPN 那边重新登录并不会顺手把一卡通也换好。
 *    于是状态卡在"就绪"，之后每次查询都拿到登录页。
 * 2. `initSession` 只用 `resp.isSuccessful` 判断成功。可 CAS 登录页返回的也是
 *    **200** —— 也就是说它把"被踢到登录页"当成了"换票成功"。
 *
 * 现在对齐 LoveACE：**每次查询都重新换一次 SSO**（`casLogin.jsp` 只是一次轻量 GET，
 * 换来的是永远不沿用可能已死的旧会话），并且用「最终地址 + 页面内容」双重判定
 * 到底是真换到了还是被踢到登录页；被踢到 CAS 时主动补一次统一身份认证登录。
 */
class YktApi(private val client: AufeClient) {

    /**
     * CAS 票据缺失时的补救通道，由 `AuthManager` 装配（等价于"重登一次"）。
     * 返回 true 表示补登录成功、可以重新换 SSO。
     */
    @Volatile
    var casLoginRefresher: (() -> Boolean)? = null

    /** 上一次成功换到 SSO 的时间；0 表示当前没有可用的 SSO 会话 */
    @Volatile
    private var ssoReadyAt = 0L

    /** 最近一次失败原因（写进诊断日志用） */
    @Volatile
    private var lastError: String = ""

    /** 主动作废 SSO 标记：登录态换了（重登/切号）必须调用 */
    fun invalidateSession() {
        ssoReadyAt = 0L
    }

    /**
     * 初始化一卡通会话：VPN 会话 → 一卡通 SSO Cookie。
     *
     * @param force 忽略本地"刚换过"的缓存，一定重新走一次（默认就是每次都走）
     * @return 是否真的拿到了可用的 SSO 会话
     */
    fun initSession(force: Boolean = true): Boolean {
        val now = System.currentTimeMillis()
        if (!force && ssoReadyAt > 0 && now - ssoReadyAt < SSO_KEEP_MS) return true
        // 连点刷新时的保护：3 秒内已经换过一次就别再打网关（换来的是同一张票）
        if (force && ssoReadyAt > 0 && now - ssoReadyAt < SSO_MIN_GAP_MS) return true

        if (openSso()) {
            ssoReadyAt = now
            return true
        }

        // SSO 换不到，且原因是 CAS 票据过期 → 补一次统一身份认证登录再换
        val refreshed = runCatching { casLoginRefresher?.invoke() == true }.getOrDefault(false)
        AppLog.i("Ykt", "SSO 换取失败，补 CAS 登录：$refreshed")
        if (refreshed && openSso()) {
            ssoReadyAt = System.currentTimeMillis()
            return true
        }
        ssoReadyAt = 0L
        return false
    }

    /**
     * 走一次 `casLogin.jsp`，判定是否真的建立了会话。
     *
     * 判定不能用 HTTP 状态：CAS 登录页也是 200。这里看最终地址与正文：
     * - 最终地址落在 `/cas/login` → 还在统一认证，没进来
     * - 正文出现密码框 / "一卡通登录" → 是一卡通自己的登录页
     */
    private fun openSso(): Boolean = runCatching {
        client.get(Endpoints.YKT_SSO_LOGIN).use { resp ->
            val finalUrl = resp.request.url.toString()
            val body = runCatching { resp.peekBody(6_000).string() }.getOrDefault("")
            val onCas = finalUrl.contains("/cas/login", true)
            val loginPage = body.contains("userPassword") ||
                body.contains("一卡通登录") ||
                body.contains("name=\"lt\"") || body.contains("name='lt'")
            val ok = resp.isSuccessful && !onCas && !loginPage
            if (!ok) {
                lastError = if (onCas) "CAS 登录页" else if (loginPage) "一卡通登录页" else "HTTP ${resp.code}"
            }
            AppLog.i(
                "Ykt",
                "换 SSO：HTTP ${resp.code} final=${finalUrl.take(64)} len=${body.length} " +
                    "cas=$onCas login=$loginPage → ${if (ok) "OK" else "失败"}"
            )
            ok
        }
    }.getOrElse {
        lastError = it.message ?: it::class.java.simpleName
        AppLog.w("Ykt", "换 SSO 异常：$lastError")
        false
    }

    /** 余额 */
    fun getBalance(): CardBalance {
        // 仿 LoveACE：查询前无条件重新换一次 SSO，绝不沿用上一轮的会话
        val ssoOk = initSession(force = true)
        var html = runCatching { client.getText(Endpoints.YKT_BALANCE) }.getOrElse { e ->
            if (!ssoOk) throw java.io.IOException(ssoFailMessage())
            throw e
        }
        var value = parseBalance(html)

        // 拿到的是登录页 / 解析不出 → 强制重建一次 SSO 再查（不依赖上面的 ssoOk，
        // 因为"换票看似成功、查询时又过期"这种情况真的会发生）
        if (value == null) {
            AppLog.w("Ykt", "余额页解析不到（len=${html.length}），强制重建 SSO 后重试")
            if (initSession(force = true)) {
                html = client.getText(Endpoints.YKT_BALANCE)
                value = parseBalance(html)
            }
        }

        val amount = value?.toDoubleOrNull()
        if (amount == null) {
            lastError = "页面里找不到余额（len=${html.length}）"
            AppLog.w("Ykt", "余额解析失败：$lastError，正文开头=${html.take(120).replace("\n", " ")}")
            throw java.io.IOException(
                if (!ssoOk) ssoFailMessage()
                else "一卡通余额解析失败（页面可能改版，已记录日志）"
            )
        }
        AppLog.i("Ykt", "余额 ¥$amount（SSO=$ssoOk）")
        return CardBalance(amount, "%.2f".format(amount) + "元")
    }

    private fun ssoFailMessage(): String = when (lastError) {
        "CAS 登录页" -> "一卡通没有换到登录票据：学校统一认证会话已过期，请退出后重新登录"
        "一卡通登录页" -> "一卡通要求单独登录（单点登录未生效）"
        else -> "一卡通会话建立失败：${lastError.ifBlank { "网络异常" }}"
    }

    /**
     * 从页面里抠出余额数字；抠不到返回 null。
     *
     * 一卡通登录页里也带"元"字（比如"卡余额"说明文字），所以先整体排除登录页。
     */
    private fun parseBalance(html: String): String? {
        if (html.contains("userPassword") || html.contains("一卡通登录") ||
            (html.contains("name=\"lt\"") && html.contains("cas"))
        ) return null
        // v1.14.8：去掉千分位逗号再校验数字，否则 "1,234.56" 会被 takeIf 丢弃
        return BALANCE_PATTERNS.firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1) }
            ?.replace(",", "")
            ?.takeIf { it.toDoubleOrNull() != null }
    }

    /** 消费记录，日期格式 yyyy-MM-dd（服务端较慢，走 slow 客户端） */
    fun getTransactions(startDate: String, endDate: String): List<TransactionRecord> {
        initSession(force = true)
        val html = client.postFormText(
            Endpoints.YKT_COST_LIST,
            mapOf("startDate" to startDate, "endDate" to endDate),
            slow = true
        )
        return parseTransactions(html)
    }

    /** 默认统计范围：本月 1 号 ~ 今天 */
    fun defaultMonthRange(): Pair<String, String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        val cal = Calendar.getInstance()
        val end = fmt.format(cal.time)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val start = fmt.format(cal.time)
        return start to end
    }

    private fun parseTransactions(html: String): List<TransactionRecord> {
        val records = mutableListOf<TransactionRecord>()
        val rows = Regex("<tr[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE).findAll(html)
        for (row in rows) {
            val cells = Regex("<t[dh][^>]*>([\\s\\S]*?)</t[dh]>", RegexOption.IGNORE_CASE)
                .findAll(row.groupValues[1])
                .map { clean(it.groupValues[1]) }
                .toList()
            if (cells.size < 8) continue
            // 跳过表头行
            if (cells[0].contains("记账") || cells[0].contains("时间") && cells[2].contains("支出")) continue

            val expense = cells[2].replace(Regex("[^\\d.\\-]"), "").let {
                if (it.isBlank() || it == "-") null else it.toDoubleOrNull()
            }
            val income = cells[3].replace(Regex("[^\\d.\\-]"), "").let {
                if (it.isBlank() || it == "-") null else it.toDoubleOrNull()
            }
            val balance = cells[5].replace(Regex("[^\\d.\\-]"), "").toDoubleOrNull() ?: 0.0
            if (expense == null && income == null && balance == 0.0) continue

            records.add(
                TransactionRecord(
                    accountingTime = cells[0],
                    transactionTime = cells[1],
                    expense = expense,
                    income = income,
                    operationType = cells[4],
                    balance = balance,
                    area = cells[6],
                    terminalId = cells[7]
                )
            )
        }
        return records
    }

    private fun clean(s: String): String =
        s.replace(Regex("<[^>]*>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .trim()

    companion object {
        /**
         * 本地认为 SSO 还新鲜的时长。
         *
         * 只在 `initSession(force = false)` 时生效（例如连续翻页查流水）；
         * 余额查询本身一律 force，见 [getBalance]。
         */
        private const val SSO_KEEP_MS = 90_000L

        /** 连点刷新时两次换票之间的最小间隔 */
        private const val SSO_MIN_GAP_MS = 3_000L

        /** 余额解析候选（页面结构可能微调，逐个尝试；v1.14.8 补 JSON / 千分位） */
        private val BALANCE_PATTERNS = listOf(
            Regex("余额[：:]?\\s*</label>\\s*<label>\\s*([\\d.]+)\\s*元", RegexOption.IGNORE_CASE),
            Regex("余额[：:]?\\s*([\\d.]+)\\s*元", RegexOption.IGNORE_CASE),
            Regex("id=[\"']?balance[\"']?[^>]*>\\s*([\\d.]+)", RegexOption.IGNORE_CASE),
            Regex("balance[\"']?\\s*[:=]\\s*[\"']?([\\d.]+)", RegexOption.IGNORE_CASE),
            // v1.14.8：JSON 返回 / 带千分位金额 / 带币种符号
            Regex("\"(?:balance|ye|money|amount|accountBalance)\"\\s*:\\s*\"?([\\d,.]+)\"?", RegexOption.IGNORE_CASE),
            Regex(
                "(?:账户|卡内|卡|可用|当前|校园卡)?余额[：:]?\\s*(?:<[^>]+>\\s*)*[¥￥]?\\s*([\\d,]+\\.\\d{1,2})",
                RegexOption.IGNORE_CASE
            ),
            Regex("([\\d,]+\\.\\d{2})\\s*元"),
            Regex("([\\d.]+)\\s*元")
        )
    }
}
