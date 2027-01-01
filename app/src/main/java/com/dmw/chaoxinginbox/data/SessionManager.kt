package com.dmw.chaoxinginbox.data

import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * 学习通会话与 WebView 统一配置。
 *
 * 关键结论（实测 2026-11-08）：
 * - 收件箱 https://notice.chaoxing.com/pc/notice/myNotice 只依赖 .chaoxing.com 域 Cookie 鉴权，
 *   不需要 space/index 页面里那个带 s= 签名的链接，App 可直接固定该地址。
 * - 页面列表是服务端渲染的 PC 版 DOM，因此必须使用桌面 UA，否则移动版 DOM 结构不同，
 *   li.dataBody_item 等选择器会失效。
 * - 课程列表 https://mooc2-ans.chaoxing.com/visit/interaction 同样只靠 .chaoxing.com 域 Cookie，
 *   无需 space/index 里的 s= 签名参数。
 * - 【重要】课程卡片 .btm-cover 的 "Progress: X/Y" 并不完整（21 门课仅 5 门显示），
 *   真正的「章节任务点完成情况」在章节页
 *   https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse?courseid=…&clazzid=…&cpi=…
 *   （实测无需 stuenc/t 签名），顶部 .xs_head_name = "Tasks Completed: X/Y" 为权威统计；
 *   该页是服务端渲染且与课程列表同域，可在课程列表页用 fetch 批量抓取全部课程。
 */
object SessionManager {

    const val LOGIN_URL =
        "https://passport2.chaoxing.com/login?fid=&newversion=true&refer=https%3A%2F%2Fi.mooc.chaoxing.com"
    const val SPACE_URL = "https://i.mooc.chaoxing.com/space/index"
    const val INBOX_URL = "https://notice.chaoxing.com/pc/notice/myNotice"
    const val NOTICE_HOST = "https://notice.chaoxing.com"
    const val COURSES_URL = "https://mooc2-ans.chaoxing.com/visit/interaction"
    const val CHAPTER_URL = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse"

    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    fun configure(webView: WebView) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = DESKTOP_UA
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        // 允许跨 chaoxing.com 子域携带 Cookie（notice / i.mooc / passport2 之间互通信登录态）
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }

    fun isLoggedIn(): Boolean {
        val a = CookieManager.getInstance().getCookie("https://i.mooc.chaoxing.com").orEmpty()
        val b = CookieManager.getInstance().getCookie("https://chaoxing.com").orEmpty()
        val all = "$a;$b"
        return all.contains("_uid=") && all.contains("UID=")
    }

    /**
     * 课表域 `kb.chaoxing.com` 的 cookie 长度（v1.16.0，仅用于诊断）。
     *
     * 学习通各子站的票据是**分开下发**的：`i.mooc` / `notice` 有 cookie，不代表
     * `kb` 也有。课表接口被 302 到登录页而账号明明登录着时，看这个数就能判断
     * 是"课表子站缺票据"还是"账号真的掉了"。
     */
    fun kbCookieLength(): Int =
        runCatching {
            CookieManager.getInstance().getCookie("https://kb.chaoxing.com").orEmpty().length
        }.getOrDefault(0)

    /** `kb.chaoxing.com` 实际能读到的 Cookie 名（诊断用，只列名字不列值） */
    fun kbCookieNames(): String =
        runCatching {
            CookieManager.getInstance().getCookie("https://kb.chaoxing.com").orEmpty()
                .split(";")
                .map { it.substringBefore("=").trim() }
                .filter { it.isNotEmpty() }
                .joinToString(",")
        }.getOrDefault("")

    /** 超星的机构号（`fid`）。登录后 `fid` 一定在 `.chaoxing.com` 域里 */
    fun chaoxingFid(): String =
        runCatching {
            CookieManager.getInstance().getCookie("https://chaoxing.com").orEmpty()
                .split(";")
                .firstOrNull { it.substringBefore("=").trim() == "fid" }
                ?.substringAfter("=")
                ?.trim()
                .orEmpty()
        }.getOrDefault("")

    fun flush() = CookieManager.getInstance().flush()

    /**
     * 退出学习通账号。
     *
     * ⚠️ 这里**不能**用 `removeAllCookies`（原项目是这么写的）。
     * 校园通与学习通共用同一个 CookieManager：前者靠 `*.vpn2.aufe.edu.cn`
     * 的 TWFID 票据自动登录学科竞赛、一卡通等网页版，一旦整仓清空，
     * 用户点一下"退出学习通"就会顺手把学校统一认证也退掉，
     * 表现为"用着用着所有功能都要重新登录"。
     *
     * 所以按域名逐条把 Cookie 置为过期（Max-Age=0），只动超星自己的。
     */
    fun logout() {
        val cm = CookieManager.getInstance()
        CHX_HOSTS.forEach { host ->
            val base = "https://$host"
            val raw = runCatching { cm.getCookie(base) }.getOrNull().orEmpty()
            if (raw.isBlank()) return@forEach
            raw.split(";").forEach { pair ->
                val name = pair.substringBefore("=").trim()
                if (name.isNotEmpty()) {
                    // 同域同名 Path 未知，主路径与常见子路径各清一次
                    cm.setCookie(base, "$name=; Max-Age=0; Path=/")
                    cm.setCookie(base, "$name=; Max-Age=0; Path=/; Domain=.chaoxing.com")
                }
            }
        }
        cm.flush()
    }

    /** 学习通涉及的全部域名（退出登录时逐域清理） */
    private val CHX_HOSTS = listOf(
        "chaoxing.com",
        "i.chaoxing.com",
        "i.mooc.chaoxing.com",
        "mooc1.chaoxing.com",
        "mooc2-ans.chaoxing.com",
        "notice.chaoxing.com",
        "kb.chaoxing.com",
        "passport2.chaoxing.com"
    )

    /**
     * 学习通 Cookie 快照（v1.13.0）。
     *
     * 校园通自己的会话在"清仓重灌"时用的是 `removeAllCookies`（为了铲掉学校
     * 网关的死票据），而 CookieManager 是**整个 App 共用**的 —— 那一下会把学习通
     * 的 `_uid` / `UID` 一起铲掉。表现就是"学校会话一过期，学习通又要重新登录"。
     *
     * 所以清仓前后各调一次：清之前 [snapshot]，清之后 [restore]。
     */
    fun snapshot(): List<Pair<String, String>> =
        CHX_HOSTS.mapNotNull { host ->
            val raw = runCatching {
                CookieManager.getInstance().getCookie("https://$host")
            }.getOrNull()
            if (raw.isNullOrBlank()) null else host to raw
        }

    /** 把 [snapshot] 的结果写回 CookieManager（逐条 setCookie，避免 Domain 只对最后一条生效） */
    fun restore(backup: List<Pair<String, String>>) {
        if (backup.isEmpty()) return
        val cm = CookieManager.getInstance()
        backup.forEach { (host, header) ->
            val base = "https://$host"
            // 显式标签：外层还有一个 forEach，裸 return@forEach 会有歧义
            header.split(";").forEach kv@{ pair ->
                val item = pair.trim()
                val name = item.substringBefore("=").trim()
                if (name.isEmpty() || item.length <= name.length + 1) return@kv
                // ⚠️ v1.16.1 修的坑：通用凭证必须带 `Domain=.chaoxing.com` 写回。
                //
                // 不带 Domain 时 CookieManager 会把它降级成「当前 host 独占」。
                // 于是 `_uid` 变成 `kb.chaoxing.com` 或 `chaoxing.com` 的 hostOnly，
                // `i.mooc` / `notice` / `kb` 三个子站互相读不到 ——
                // 而 [isLoggedIn] 是「把 i.mooc 与 chaoxing.com 的 cookie 拼起来再匹配」，
                // 拼完仍然包含 `_uid=` 与 `UID=`，于是返回 true：
                // 界面显示"账号是登录的"，实际每个子站都提示未登录。
                // 这正是用户看到的那个现象。
                val payload = if (name in CHX_SHARED_COOKIES) {
                    "$item; Domain=.chaoxing.com; Path=/"
                } else {
                    item
                }
                runCatching { cm.setCookie(base, payload) }
            }
        }
        cm.flush()
    }

    /**
     * 超星在各子站之间共享的凭证名（domain = `.chaoxing.com`）。
     *
     * 只列这些：各子站自己的 `JSESSIONID` **不能**提升到父域，
     * 同名会互相覆盖（`notice` 的会话把 `kb` 的冲掉，课表就 302 到登录页）。
     */
    private val CHX_SHARED_COOKIES = setOf(
        "_uid", "_d", "UID", "vc3", "fid", "uf", "fname", "_tid", "_uid2"
    )

    /** 登录成功后 passport 会跳转到个人空间 / base 页面 */
    fun isLoginSuccessUrl(url: String?): Boolean {
        if (url == null) return false
        return !url.contains("passport2") &&
            (url.contains("i.mooc.chaoxing.com/space/index") ||
                url.contains("i.chaoxing.com/base") ||
                url.contains("i.chaoxing.com/base?"))
    }

    fun isLoginPage(url: String?): Boolean = url?.contains("passport2.chaoxing.com/login") == true
}
