package cn.aufe.campus.util

import android.content.Context
import cn.aufe.campus.data.local.AppearancePrefs
import cn.aufe.campus.service.KeepAliveManager
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * 运行事件日志（内存环形缓冲，按业务板块归类）。
 *
 * ## v1.14.7：从「只有几个关键节点」升级为「各板块都有详细日志」
 *
 * 旧版全项目只有 45 个打点，且集中在登录与外观，导出的日志里往往只剩
 * 6 条桌面卡片记录——一卡通余额解析失败这种问题，**日志里一条线索都没有**。
 * 现在做三件事：
 *
 * 1. [Section] 板块体系：每条日志、每个网络请求都归属一个板块，导出时分区展示；
 * 2. [net] 网络请求明细：由 `AufeClient.execute` 统一打点，所有 13 个数据 API
 *    的请求（URL / 状态码 / 耗时 / 响应大小 / 异常）自动留痕，无需逐个方法埋点；
 * 3. [result] 板块结果快照：关键操作记「成功/失败 + 耗时 + 概要」，导出时
 *    汇总成一张「板块状态总览」表，一眼看出哪个板块出问题。
 *
 * 仍然**不写文件**：内存环形缓冲，点「导出日志」时一次性拼成文本。
 * 崩溃堆栈由 [CrashLogger] 单独落盘，两者互补。
 *
 * 兼容：保留旧的 `i/w/e(tag, msg)` 签名，老代码 45 处调用零改动，
 * 内部用 [Section.ofTag] 自动归到对应板块。
 */
object AppLog {

    /** 业务板块定义：日志按此归类，导出时按 ORDER 顺序分区 */
    object Section {
        const val AUTH = "登录认证"
        const val NET = "网络请求"
        const val YKT = "一卡通"
        const val SCORE = "第二课堂"
        const val JW = "教务成绩"
        const val SCHEDULE = "课表选课"
        const val EXAM = "考试安排"
        const val EVALUATION = "教学评价"
        const val ELECTRIC = "电费充值"
        const val COMPETITION = "学科竞赛"
        const val REPAIR = "零星维修"
        const val PORTAL = "校园门户"
        const val CHAOXING = "学习通"
        const val WIDGET = "桌面组件"
        const val UI = "界面外观"
        const val OTHER = "其它"

        /** 导出顺序（也是总览表行序） */
        val ORDER: List<String> = listOf(
            AUTH, NET, YKT, SCORE, JW, SCHEDULE, EXAM, EVALUATION,
            ELECTRIC, COMPETITION, REPAIR, PORTAL, CHAOXING, WIDGET, UI, OTHER
        )

        /** 把老代码里的 tag 归到板块，保证旧调用也能正确分区 */
        fun ofTag(tag: String): String = when {
            tag.contains("Auth", true) || tag == "Vpn" -> AUTH
            tag.contains("Net", true) -> NET
            tag.contains("Ykt", true) -> YKT
            tag.contains("Dekt", true) -> SCORE
            tag.contains("Score", true) -> SCORE
            tag.contains("Schedule", true) -> SCHEDULE
            tag.contains("Widget", true) -> WIDGET
            tag.contains("Appearance", true) || tag.contains("Icon", true) || tag == "UI" -> UI
            tag.contains("Chx", true) -> CHAOXING
            tag.contains("Competition", true) -> COMPETITION
            tag.contains("Electric", true) || tag.contains("Isim", true) -> ELECTRIC
            tag.contains("Exam", true) -> EXAM
            tag.contains("Eval", true) -> EVALUATION
            tag.contains("Repair", true) || tag.contains("Wxqd", true) -> REPAIR
            else -> OTHER
        }

        /**
         * 根据请求 URL 判断板块。网络层统一埋点用，一次覆盖所有业务板块。
         * 注意顺序：先判特殊子路径，再落到域名兜底。
         */
        fun ofUrl(url: String): String = when {
            url.contains("/por/login_") || url.contains("uaap-") ||
                (url.contains("cas/login") && !url.contains("jwcxk2")) -> AUTH
            // 一卡通系统下的电费充值接口，归电费板块而不是一卡通
            url.contains("ykt-") && (url.contains("utility") || url.contains("PowerPay")) -> ELECTRIC
            url.contains("ykt-") -> YKT
            url.contains("hqkd-") -> ELECTRIC
            url.contains("api-dekt") || url.contains("dekt-ac") -> SCORE
            url.contains("jwcxk2") && url.contains("examinationManagement") -> EXAM
            url.contains("jwcxk2") && url.contains("teachingEvaluation") -> EVALUATION
            url.contains("jwcxk2") && (url.contains("courseSelect") ||
                url.contains("Curriculum") || url.contains("freeCourse")) -> SCHEDULE
            url.contains("jwcxk2") -> JW
            url.contains("wxqd-") -> REPAIR
            url.contains("211-86-241-245") || url.contains("xsXm") -> COMPETITION
            url.contains("all-aufe") || url.contains("/wui/") -> PORTAL
            url.contains("vpn2.aufe.edu.cn") -> AUTH
            else -> OTHER
        }
    }

    private const val MAX_EVENTS = 2000
    private const val MAX_NET = 500

    private data class Event(val section: String, val line: String)
    private data class NetRecord(
        val section: String, val line: String, val ok: Boolean, val ms: Long
    )
    private data class Result(
        val section: String, val name: String, val line: String, val ok: Boolean, val at: Long
    )

    private val events = ArrayDeque<Event>()
    private val netRecords = ArrayDeque<NetRecord>()
    /** key = "板块|操作名"，同名只保留最近一次结果 */
    private val results = LinkedHashMap<String, Result>()

    private val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.CHINA)

    /** 详细日志开关（默认开）：关闭后不记 D 级与请求明细，只留 I/W/E 关键事件 */
    @Volatile
    var verbose: Boolean = true
        private set

    private const val PREFS = "diagnostics"
    private const val KEY_VERBOSE = "verbose_log"

    /** Application 启动时调用，恢复用户上次的开关状态 */
    fun init(context: Context) {
        verbose = isVerbose(context)
    }

    fun isVerbose(context: Context): Boolean = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_VERBOSE, true)
    }.getOrDefault(true)

    fun setVerbose(context: Context, enabled: Boolean) {
        verbose = enabled
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_VERBOSE, enabled).apply()
        }
    }

    // ---------- 兼容旧签名（现有 45 处调用无需改动） ----------

    fun i(tag: String, msg: String) = add("I", Section.ofTag(tag), tag, msg)

    fun w(tag: String, msg: String) = add("W", Section.ofTag(tag), tag, msg)

    fun e(tag: String, msg: String, error: Throwable? = null) {
        val detail = error?.let { "${it::class.java.simpleName}: ${it.message}" }
        add("E", Section.ofTag(tag), tag, if (detail != null) "$msg | $detail" else msg)
    }

    // ---------- 新增：分板块详细日志 ----------

    /** 详细事件（D 级）。[section] 用 [Section] 里的常量；关闭详细日志时不记录 */
    fun d(section: String, tag: String, msg: String) {
        if (!verbose) return
        add("D", section, tag, msg)
    }

    /** 记录某板块关键操作的最终结果，导出时汇总成「板块状态总览」 */
    fun result(section: String, name: String, ok: Boolean, detail: String, ms: Long = 0L) {
        val cost = if (ms > 0) " ${ms}ms" else ""
        val line = "${if (ok) "成功" else "失败"}$cost · $detail"
        synchronized(this) {
            results["$section|$name"] = Result(section, name, line, ok, System.currentTimeMillis())
        }
    }

    /**
     * 网络请求明细。由 `AufeClient.execute` 统一调用，覆盖所有板块。
     * code <= 0 表示请求本身抛异常（未拿到响应）。
     */
    fun net(method: String, url: String, code: Int, ms: Long, bytes: Long, note: String = "") {
        if (!verbose) return
        val section = Section.ofUrl(url)
        val ok = code in 200..299
        val line = "${timeFmt.format(Date())} $method ${if (code > 0) code else "ERR"} " +
            "${ms}ms ${bytes}B ${sanitizeUrl(url)}" +
            if (note.isBlank()) "" else " | $note"
        synchronized(this) {
            if (netRecords.size >= MAX_NET) netRecords.removeFirst()
            netRecords.addLast(NetRecord(section, line, ok, ms))
        }
    }

    private fun add(level: String, section: String, tag: String, msg: String) {
        if (level == "D" && !verbose) return
        synchronized(this) {
            if (events.size >= MAX_EVENTS) events.removeFirst()
            events.addLast(Event(section, "${timeFmt.format(Date())} $level/$tag: $msg"))
        }
    }

    /** URL 脱敏：保留域名 + 路径（排查必需），把票据/令牌类查询值打码 */
    fun sanitizeUrl(url: String): String {
        val base = url.substringBefore("?")
        val q = url.substringAfter("?", "")
        if (q.isBlank()) return base
        val safe = q.split("&").joinToString("&") { kv ->
            val k = kv.substringBefore("=")
            if (k.contains("token", true) || k.contains("ticket", true) || k == "t" ||
                k.contains("password", true) || k.contains("pwd", true) ||
                k.contains("CASTGC", true)
            ) "$k=***" else kv
        }
        return "$base?$safe"
    }

    /** HTML 片段脱敏：压缩空白、截断、把长数字串（学号等）打码，供解析失败时留证 */
    fun snippet(html: String, limit: Int = 600): String {
        val flat = html.replace(Regex("\\s+"), " ").trim()
        val cut = if (flat.length > limit) flat.substring(0, limit) + "…" else flat
        return cut.replace(Regex("\\d{8,}"), "***")
    }

    fun clear() = synchronized(this) {
        events.clear()
        netRecords.clear()
        results.clear()
    }

    /** 导出：环境 / 登录 / 板块总览 / 请求明细 / 分区事件 / 崩溃 */
    fun buildReport(context: Context): String {
        // 先取快照，避免边遍历边写入
        val (ev, nets, res) = synchronized(this) {
            Triple(events.toList(), netRecords.toList(), results.values.toList())
        }

        val sb = StringBuilder()
        sb.appendLine("安财校园通 · 诊断日志")
        sb.appendLine("导出时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())}")
        sb.appendLine()
        sb.appendLine("========== 环境 ==========")
        sb.appendLine("应用版本：${appVersion(context)}")
        sb.appendLine("Android：${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        sb.appendLine("机型：${android.os.Build.BRAND} ${android.os.Build.MODEL}")
        sb.appendLine("ABI：${android.os.Build.SUPPORTED_ABIS.joinToString()}")
        sb.appendLine()
        sb.appendLine("========== 外观与设置 ==========")
        sb.appendLine("主题色：${AppearancePrefs.themeId(context)}")
        sb.appendLine("背景图：${AppearancePrefs.bgUri(context) ?: "未设置"}")
        sb.appendLine("虚化：${AppearancePrefs.bgBlur(context)} / 压暗：${AppearancePrefs.bgDim(context)}%")
        sb.appendLine("应用图标：${AppearancePrefs.iconId(context)}")
        sb.appendLine()
        sb.appendLine("========== 登录状态 ==========")
        // 只写状态，不写账号密码（见 AuthManager.statusSummary 的注释）
        sb.appendLine(
            runCatching {
                (context.applicationContext as? cn.aufe.campus.CampusApp)
                    ?.authManager?.statusSummary()
            }.getOrNull().orEmpty().ifBlank { "(读取失败)" }
        )
        sb.appendLine()
        sb.appendLine("========== 后台常驻 ==========")
        sb.appendLine("开关：${if (KeepAliveManager.isEnabled(context)) "开" else "关"}")
        sb.appendLine("已熔断：${if (KeepAliveManager.isCircuitBroken(context)) "是（连续启动失败已自动关闭）" else "否"}")
        sb.appendLine("电池优化白名单：${if (KeepAliveManager.isIgnoringBatteryOptimizations(context)) "已加入" else "未加入"}")
        sb.appendLine()
        sb.appendLine("========== 日志设置 ==========")
        sb.appendLine("详细日志：${if (verbose) "开（记录各板块请求明细与解析过程）" else "关（仅关键事件）"}")
        sb.appendLine("缓冲占用：事件 ${ev.size}/$MAX_EVENTS · 请求 ${nets.size}/$MAX_NET · 板块结果 ${res.size}")
        sb.appendLine("可在「关于 → 诊断日志」里切换详细程度")
        sb.appendLine()

        // ---------- 板块状态总览 ----------
        sb.appendLine("========== 板块状态总览 ==========")
        sb.appendLine("说明：请求数来自网络层统一打点；最近结果为业务层显式上报")
        for (sec in Section.ORDER) {
            val recs = nets.filter { it.section == sec }
            val fails = recs.count { !it.ok }
            val avg = if (recs.isEmpty()) 0L else recs.map { it.ms }.average().toLong()
            val secResults = res.filter { it.section == sec }
            val latest = secResults.maxByOrNull { it.at }
            val brief = latest?.let { "${it.name}：${it.line}" } ?: "—"
            sb.appendLine(
                "${pad(sec, 8)} 请求${pad(recs.size.toString(), 4)} " +
                    "成功${pad((recs.size - fails).toString(), 4)} " +
                    "失败${pad(fails.toString(), 4)} " +
                    "均耗${pad(avg.toString() + "ms", 8)} $brief"
            )
        }
        sb.appendLine()

        // ---------- 网络请求明细（按板块） ----------
        sb.appendLine("========== 网络请求明细（最近 ${nets.size} 条 · 按板块）==========")
        if (nets.isEmpty()) {
            sb.appendLine("(无请求记录。若已关闭详细日志，可在「关于 → 诊断日志」重新打开)")
        } else {
            for (sec in Section.ORDER) {
                val list = nets.filter { it.section == sec }
                if (list.isEmpty()) continue
                sb.appendLine("--- $sec（${list.size} 条）---")
                list.forEach { sb.appendLine(it.line) }
            }
        }
        sb.appendLine()

        // ---------- 运行事件（按板块） ----------
        sb.appendLine("========== 运行事件（最近 ${ev.size} 条 · 按板块）==========")
        if (ev.isEmpty()) {
            sb.appendLine("(无记录)")
        } else {
            for (sec in Section.ORDER) {
                val list = ev.filter { it.section == sec }
                if (list.isEmpty()) continue
                sb.appendLine("--- $sec（${list.size} 条）---")
                list.forEach { sb.appendLine(it.line) }
            }
        }
        sb.appendLine()
        sb.appendLine("========== 最近一次崩溃 ==========")
        val crash = CrashLogger.lastCrash(context)
        sb.appendLine(crash.ifBlank { "(无崩溃记录)" })
        return sb.toString()
    }

    /** 等宽补白，让总览表在等宽/非等宽字体下都尽量对齐 */
    private fun pad(s: String, width: Int): String {
        // 中文按 2 列宽估算（用 fold 显式得到 Int，避开 sumOf 的 Int/Long 重载歧义）
        val cells: Int = s.fold(0) { acc, c -> acc + if (c.code > 0x2E80) 2 else 1 }
        return s + " ".repeat((width - cells).coerceAtLeast(1))
    }

    private fun appVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        "${info.versionName}($code)"
    }.getOrDefault("unknown")
}
