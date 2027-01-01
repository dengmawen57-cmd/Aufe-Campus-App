package cn.aufe.campus.chxtt

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.util.AppLog
import cn.aufe.campus.widget.ScheduleWidgetSync
import cn.aufe.campus.widget.WidgetDataStore
import com.dmw.chaoxinginbox.data.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 学习通课表抓取中枢（v1.14.0，v1.14.5 加固）。
 *
 * ## 为什么要一个隐藏 WebView
 *
 * `getMyLessons` 虽然是 JSON 接口，但它靠 `.chaoxing.com` 的 Cookie 鉴权，而且
 * 服务端会校验同源 Referer 之外的会话状态。用 OkHttp 直连拿不到课表（会返回登录页），
 * 所以必须在 `kb.chaoxing.com` 这个域里发请求 —— 也就是把课表页装进 WebView，
 * 再注入 fetch 调接口，把 JSON 回传给原生层解析。这是原项目的做法，也是唯一稳的做法。
 *
 * ## v1.14.5：为什么加了三层降级
 *
 * v1.14.4 有用户报「课表接口请求失败 TypeError: Failed to fetch」而其它两个抓取器
 * （任务点 / 通知）都正常。`Failed to fetch` 是浏览器把**所有**网络层失败都折叠成的
 * 一句话 —— 302 到 passport2 被跨域拦截、CSP 拦 connect-src、连接被重置，报出来
 * 一模一样，光看界面无从下手。所以这一版：
 *
 * 1. **通道内降级**：fetch → XHR（能读出 status）→ 直接导航到接口地址读正文
 *    （`loadUrl` 是导航不是脚本请求，CORS / CSP 都管不着，十拿九稳）；
 * 2. **跨通道降级**：WebView 全挂之后用 OkHttp + CookieManager 的 Cookie 直连一次，
 *    这条能给出真正的原因（超时 / HTTP 状态 / 跳转登录）；
 * 3. **一定留痕**：每一步失败都写 [AppLog]，导出诊断日志就能看到是哪一层、为什么。
 *
 * 另外，失败不再清空已有课表，界面上仍显示上次抓到的课程，只是顶部提示失败。
 */
object ChxTimetableStore {

    private const val SCHEDULE_URL = "https://kb.chaoxing.com/res/pc/curriculum/schedule.html"

    /**
     * 课表接口。它同时也是「课表子站（kb）有没有会话」的**唯一可信探针**。
     *
     * 未登录时它 302 到 `passport2.chaoxing.com/login?refer=<本接口>`；
     * 有会话时直接返回 JSON。两种结果泾渭分明，不需要任何猜测。
     */
    const val KB_API = "https://kb.chaoxing.com/pc/curriculum/getMyLessons"

    /**
     * 探测接口的等待上限。
     *
     * 正常情况一次 302 或一次 JSON 就到了，几百毫秒；给 6 秒是留给弱网。
     * 超时就直接退到「加载课表页 + 注入 fetch」的老通道，不会比原来更差。
     */
    private const val PROBE_WAIT_MS = 6_000L


    /**
     * 三条通道串行跑，总预算必须比原来（只有 fetch 时 30s）宽，
     * 但仍要短到用户愿意等 —— 45s 后无论走到哪一步都收口报错。
     */
    private const val TIMEOUT_MS = 45_000L

    /** 距上次成功抓取超过这个时间才重抓（课表页每次回到前台都会触发） */
    private const val STALE_MS = 30 * 60_000L

    /** 页面加载完成到注入 fetch 之间的等待（等页面自己的前端路由跳完） */
    private const val INJECT_DELAY_MS = 1_200L

    data class State(
        val inited: Boolean = false,
        val loading: Boolean = false,
        /** 学习通登录态是否有效 */
        val loggedIn: Boolean = false,
        val courses: List<SelectedCourse> = emptyList(),
        val currentWeek: Int = 0,
        val totalWeeks: Int = 0,
        val termText: String = "",
        val userName: String = "",
        val error: String = "",
        val updatedAt: Long = 0L
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var container: FrameLayout? = null
    private var webView: WebView? = null
    private var appContext: Context? = null
    private val handler = Handler(Looper.getMainLooper())
    private var timeout: Runnable? = null

    /** 本次抓取是否已有最终结论（成功 / 最终失败）；只由 [handleResult] / [finalFail] 置位 */
    private var resultReceived = false

    /** 是否已降级为「直接导航到接口地址读正文」模式 */
    private var navMode = false

    /** OkHttp 兜底通道是否已经试过（避免两条通道来回打转） */
    private var httpTried = false

    /** 本次抓取走到哪一步了。v1.16.1 把「passport2 SSO 预热」换成了「直接探接口」 */
    private enum class Stage { PROBE, FETCH }

    private var stage = Stage.PROBE

    private var probeFallback: Runnable? = null

    // ---------------------------------------------------------------- 宿主

    /**
     * 隐藏宿主，整个 App 只应存在一个（挂在 MainActivity 的 NavHost 之外）。
     * 放在路由里会在切页时被销毁，WebView 一销毁课表就再也抓不到。
     */
    @Composable
    fun ChxTimetableHost() {
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                FrameLayout(ctx).also { container = it }
            },
            onRelease = {
                if (container?.parent == null) container = null
            }
        )
    }

    fun hostReady(): Boolean = container != null

    // ---------------------------------------------------------------- 抓取

    /**
     * 课表接口带缓存的完整地址。
     *
     * `fid`（机构号）能读到就带上：kb 在生成 302 时本来也会从 Cookie 里
     * 把它透传到 `passport2/login?fid=…`，主动给一份等于替它把这步做掉，
     * 少一次"空 fid → 不知道是哪个单位 → 又要登录"的来回。
     * 读不到就不加，服务端对多余参数是宽容的。
     */
    fun probeUrl(): String {
        val sb = StringBuilder(KB_API)
        sb.append("?curTime=").append(System.currentTimeMillis())
        val fid = SessionManager.chaoxingFid()
        if (fid.isNotBlank()) sb.append("&fid=").append(fid)
        return sb.toString()
    }

    /** 主线程调用；[force] 为 true 时忽略节流 */
    fun refresh(force: Boolean = false) {
        val cur = _state.value
        if (cur.loading) return
        if (!force && cur.updatedAt > 0 && System.currentTimeMillis() - cur.updatedAt < STALE_MS) return

        if (!SessionManager.isLoggedIn()) {
            _state.value = cur.copy(inited = true, loading = false, loggedIn = false, error = "")
            return
        }
        val c = container
        if (c == null) {
            // 宿主还没挂上（冷启动时比 MainActivity 先组合），等挂好页面会再触发一次。
            // 用户手点重试还落在这里的话，必须给个反馈，否则按了没反应。
            _state.value = cur.copy(
                inited = true,
                loading = false,
                loggedIn = true,
                error = if (force) "课表组件还没准备好，退回上一页再进来试一次" else ""
            )
            return
        }
        appContext = c.context.applicationContext
        _state.value = cur.copy(inited = true, loading = true, loggedIn = true, error = "")
        resultReceived = false
        navMode = false
        httpTried = false
        cancelTimeout()
        scheduleTimeout()
        AppLog.i(
            "ChxTimetable",
            "开始同步课表（force=$force），先探一次接口确认 kb 域会话" +
                "（kb cookie=${SessionManager.kbCookieLength()} 字节：${SessionManager.kbCookieNames()}）"
        )
        // v1.16.1：不再走 `passport2/login?refer=schedule.html`。
        //
        // 那条路的 refer 指向一个**静态 HTML**，passport2 把用户送过去就结束了，
        // kb 侧从头到尾没有被真正请求过，会话（JSESSIONID 与用户绑定）也就没建立。
        // 用户看到的就是「登录成功 → 返回 → 还是没会话 → 再授权又要登录」的死循环。
        //
        // 现在直接请求接口本身：它有会话就回 JSON（一次导航搞定），
        // 没会话就 302 到 passport2 —— 那个 302 的 refer 正是接口地址，
        // 用户登录完会被送回接口，kb 顺理成章建立会话。这是服务端设计的正路。
        stage = Stage.PROBE
        webView(c).loadUrl(probeUrl())
        probeFallback?.let { handler.removeCallbacks(it) }
        val fb = Runnable {
            if (!resultReceived && stage == Stage.PROBE) {
                AppLog.w("ChxTimetable", "接口探测超时，退回课表页注入通道")
                stage = Stage.FETCH
                webView?.loadUrl(SCHEDULE_URL)
            }
        }
        probeFallback = fb
        handler.postDelayed(fb, PROBE_WAIT_MS)
    }

    /** SSO 走完（或没赶上）→ 进课表页并注入 fetch */
    private fun goFetch(view: WebView) {
        if (resultReceived) return
        probeFallback?.let { handler.removeCallbacks(it) }
        probeFallback = null
        if (stage == Stage.PROBE) {
            AppLog.i("ChxTimetable", "课表页就绪，开始注入抓取")
            stage = Stage.FETCH
        }
        val target = view
        handler.postDelayed({
            if (resultReceived || navMode || webView !== target) return@postDelayed
            target.evaluateJavascript(jsFetchLessons(_state.value.currentWeek), null)
        }, INJECT_DELAY_MS)
    }

    /** 学习通登录态变化 / 退出登录时清掉，免得下次进课表显示上一份 */
    fun onSessionCleared() {
        cancelTimeout()
        probeFallback?.let { handler.removeCallbacks(it) }
        probeFallback = null
        resultReceived = true
        navMode = false
        stage = Stage.PROBE
        _state.value = State(inited = true, loggedIn = false)
    }

    // ---------------------------------------------------------------- WebView

    @SuppressLint("SetJavaScriptEnabled")
    private fun webView(parent: FrameLayout): WebView {
        val existing = webView
        if (existing != null && existing.parent === parent) return existing
        if (existing != null) {
            // Activity 重建（转屏 / 主题切换 / 内存回收）后宿主会换成新容器，
            // 旧 WebView 已不在窗口树上。留着一个脱离窗口的实例，后面 loadUrl、
            // 注入 JS 全都打在一个看不见的对象上 —— 表现就是"抓取毫无反应"。
            runCatching {
                (existing.parent as? ViewGroup)?.removeView(existing)
                existing.destroy()
            }
            webView = null
        }
        val w = WebView(parent.context).apply {
            SessionManager.configure(this)
            settings.loadsImagesAutomatically = false
            settings.blockNetworkImage = true
            addJavascriptInterface(Bridge(), "AndroidChxTimetable")
            // 通道 3 直接导航到 JSON 接口；万一服务端带了 attachment，WebView 会走下载而
            // 不渲染页面 —— 那样 onPageFinished 永远不来，只能在这里收口报错。
            setDownloadListener { _, _, _, _, _ ->
                handler.post { webChannelFailed("接口返回的是附件，页面无法读取") }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val u = url.orEmpty()
                    if (resultReceived || view == null) return

                    // ① 落在 passport2：kb 域确实没有会话（接口唯一的 302 去向就是登录页）。
                    //    隐藏 WebView 里没法让用户输入账号，直接判 LOGIN_REQUIRED，
                    //    由界面引导去可见的授权页。这一步不需要"观察窗"——
                    //    因为探针就是接口本身，有会话时它绝不可能是登录页。
                    if (u.contains("passport2.chaoxing.com")) {
                        AppLog.w("ChxTimetable", "被重定向到 passport2（阶段=$stage）")
                        handleResult("LOGIN_REQUIRED")
                        return
                    }

                    if (navMode) {
                        // 通道 3：接口 JSON 会被 Chromium 当纯文本渲染，正文就是响应体
                        view.evaluateJavascript(NAV_READ_BODY_JS) { raw ->
                            handler.post { onNavText(raw) }
                        }
                        return
                    }

                    if (stage == Stage.PROBE) {
                        // 通道 0：直接导航到接口。能读到 JSON 就说明 kb 会话是好的，
                        // 一次导航解决，连课表页都不用加载。
                        if (!u.contains("kb.chaoxing.com")) return
                        view.evaluateJavascript(NAV_READ_BODY_JS) { raw ->
                            handler.post { onProbeText(raw) }
                        }
                        return
                    }

                    if (!u.contains("kb.chaoxing.com")) return
                    // schedule.html 加载完还会自己做一次前端路由跳转。**页面还在跳的时候
                    // 注入的 fetch 会被浏览器直接 abort**，抛出来的正是 `TypeError: Failed
                    // to fetch` —— 和真正的网络故障长得一模一样。所以先等页面稳定再注入。
                    goFetch(view)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    // navMode 下主框架失败也要往上抛，否则只能等总超时
                    if (request?.isForMainFrame == true && !resultReceived) {
                        val desc = error?.description?.toString().orEmpty().ifBlank { "页面加载失败" }
                        if (navMode) webChannelFailed("直连接口时页面加载失败（$desc）")
                        else webChannelFailed("学习通课表页加载失败（$desc）")
                    }
                }
            }
        }
        parent.addView(w, FrameLayout.LayoutParams(1, 1))
        webView = w
        return w
    }

    /**
     * JS 回调桥。不能写成 `inner class`（object 里不允许），
     * 所以这里用全限定名访问单例成员。
     */
    private class Bridge {
        @JavascriptInterface
        fun onResult(json: String) {
            ChxTimetableStore.handler.post { ChxTimetableStore.handleResult(json) }
        }

        /** 页内 fetch + XHR 都失败 → 请求原生层改用导航方式再试一次 */
        @JavascriptInterface
        fun onNavigate(reason: String) {
            ChxTimetableStore.handler.post { ChxTimetableStore.enterNavMode(reason) }
        }

        @JavascriptInterface
        fun onError(message: String) {
            ChxTimetableStore.handler.post {
                ChxTimetableStore.webChannelFailed(message.removePrefix("ERR_API:"))
            }
        }
    }

    private fun scheduleTimeout() {
        cancelTimeout()
        val r = Runnable { finalFail("学习通课表请求超时，请检查网络后重试") }
        timeout = r
        handler.postDelayed(r, TIMEOUT_MS)
    }

    private fun cancelTimeout() {
        timeout?.let { handler.removeCallbacks(it) }
        timeout = null
    }

    // ---------------------------------------------------------------- 通道降级

    /** JS 侧 fetch 与 XHR 都失败：直接导航到接口地址，绕开 CORS / CSP */
    private fun enterNavMode(reason: String) {
        if (resultReceived) return
        AppLog.w("ChxTimetable", "页内请求失败（$reason），改用导航读取接口正文")
        navMode = true
        probeFallback?.let { handler.removeCallbacks(it) }
        probeFallback = null
        val api = probeUrl()
        val w = webView
        if (w == null) {
            webChannelFailed(reason)
            return
        }
        w.loadUrl(api)
    }

    /** `evaluateJavascript` 回传的是 JSON 字符串字面量，这里还原成正文 */
    private fun decodeJsString(raw: String?): String =
        runCatching { JSONTokener(raw.orEmpty()).nextValue() as? String }
            .getOrNull()
            .orEmpty()
            .trim()

    /**
     * 通道 0（直接导航到接口）的正文。
     *
     * 拿到课表 JSON 就直接收口；拿到的不是 JSON（例如服务端换了返回体、
     * 或者被网关插了一页提示）就退回「课表页 + 注入 fetch」，不让一次探测失败
     * 把整条链路带沟里。
     */
    private fun onProbeText(raw: String?) {
        if (resultReceived) return
        val text = decodeJsString(raw)
        if (text.startsWith("{") &&
            (text.contains("lessonArray") || text.contains("curriculum"))
        ) {
            AppLog.i("ChxTimetable", "接口探测直接命中，跳过课表页加载")
            handleResult(text)
            return
        }
        AppLog.w("ChxTimetable", "接口探测没拿到课表 JSON（${text.length} 字节），退回课表页注入")
        stage = Stage.FETCH
        probeFallback?.let { handler.removeCallbacks(it) }
        probeFallback = null
        webView?.loadUrl(SCHEDULE_URL)
    }

    /** 通道 3 拿到的正文（evaluateJavascript 返回的是 JSON 字符串字面量） */
    private fun onNavText(raw: String?) {
        if (resultReceived) return
        val text = decodeJsString(raw)
        if (text.startsWith("{")) {
            handleResult(text)
            return
        }
        // 跳转到了登录页 / 空正文 —— 让 webChannelFailed 带着线索继续往 OkHttp 走
        val hint = when {
            text.isEmpty() -> "直连接口返回空正文"
            text.startsWith("<!DOCTYPE") || text.startsWith("<html") -> "直连接口被重定向到登录页"
            else -> "直连接口返回的不是课表数据（${text.take(40)}）"
        }
        webChannelFailed(hint)
    }

    /**
     * WebView 三条路都失败 → 最后用 OkHttp 直连一次。
     *
     * 这条通道的价值主要是**给出确切原因**（超时 / HTTP 码 / 302 跳登录），
     * 同时也能在「WebView 的 JS 被 CSP 拦死但 Cookie 可用」时救回来。
     * 注意 HttpOnly 的 Cookie 有时取不到，所以它排在 WebView 之后，只当兜底。
     */
    private fun webChannelFailed(reason: String) {
        if (resultReceived) return
        AppLog.w("ChxTimetable", "WebView 通道失败：$reason")
        if (httpTried) {
            finalFail("学习通课表同步失败：$reason")
            return
        }
        httpTried = true
        val cookie = runCatching {
            val cm = CookieManager.getInstance()
            listOf(
                "https://kb.chaoxing.com",
                "https://passport2.chaoxing.com",
                "https://chaoxing.com"
            ).mapNotNull { cm.getCookie(it) }
                .joinToString(";")
                .trim(';')
        }.getOrDefault("")

        Thread {
            val outcome = runCatching { httpFetchLessons(cookie) }
            handler.post {
                outcome.onSuccess { json -> handleResult(json) }
                    .onFailure { e ->
                        val why = (e as? IOException)?.message?.takeIf { it.isNotBlank() }
                            ?: "${e::class.java.simpleName}：${e.message.orEmpty()}"
                        finalFail("学习通课表同步失败：$reason；直连接口 $why")
                    }
            }
        }.apply { isDaemon = true }.start()
    }

    /** OkHttp 直连课表接口（IO 线程调用）。返回原始 JSON。 */
    private fun httpFetchLessons(cookie: String): String {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            // 不跟随跳转，才能把「302 → passport2」和真正的接口异常区分开
            .followRedirects(false)
            .build()
        val req = Request.Builder()
            .url(probeUrl())
            .header("User-Agent", SessionManager.DESKTOP_UA)
            .header("Referer", SCHEDULE_URL)
            .header("Accept", "application/json, text/plain, */*")
            .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code in 300..399) {
                val loc = resp.header("Location").orEmpty()
                throw IOException("HTTP ${resp.code} 跳转${if (loc.contains("passport2")) "登录页" else ""}")
            }
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            if (!body.trimStart().startsWith("{")) {
                throw IOException("返回非 JSON（${body.length} 字节）")
            }
            return body
        }
    }

    // ---------------------------------------------------------------- 收口

    private fun finalFail(message: String) {
        if (resultReceived) return
        resultReceived = true
        cancelTimeout()
        probeFallback?.let { handler.removeCallbacks(it) }
        probeFallback = null
        AppLog.e("ChxTimetable", "同步失败：$message")
        _state.value = _state.value.copy(loading = false, error = message)
    }

    private fun handleResult(json: String) {
        if (resultReceived) return
        if (json == "LOGIN_REQUIRED" || json == "\"LOGIN_REQUIRED\"") {
            resultReceived = true
            cancelTimeout()
            probeFallback?.let { handler.removeCallbacks(it) }
            probeFallback = null
            // 关键区分（v1.16.0 起）：学习通账号本身可能好好的，缺的只是课表子站的会话。
            // 以前一律置 loggedIn=false，界面于是显示"学习通还没登录"，把人引去重登账号 ——
            // 而用户明明刚登录过。现在按实际情况分别给话术，并留一条明确的出路。
            val accountOk = SessionManager.isLoggedIn()
            val kbCookie = SessionManager.kbCookieLength()
            val kbNames = SessionManager.kbCookieNames()
            AppLog.w(
                "ChxTimetable",
                "课表接口被重定向到登录页（账号会话=$accountOk，fid=${SessionManager.chaoxingFid()}，" +
                    "kb 域 cookie=$kbCookie 字节 [$kbNames]）"
            )
            _state.value = _state.value.copy(
                loading = false,
                loggedIn = accountOk,
                error = if (accountOk) {
                    "学习通账号是登录的，但课表服务（kb.chaoxing.com）还没有会话。" +
                        "点下面「一键授权课表」走一次，App 会自动回到这里刷新。"
                } else {
                    "学习通登录状态已失效，请重新登录学习通"
                }
            )
            return
        }
        resultReceived = true
        cancelTimeout()

        val data = try {
            ChxTimetable.parse(json)
        } catch (e: Exception) {
            AppLog.e("ChxTimetable", "解析失败", e)
            _state.value = _state.value.copy(
                loading = false,
                error = e.message?.takeIf { it.isNotBlank() } ?: "学习通课表解析失败"
            )
            return
        }
        if (data.lessons.isEmpty()) {
            _state.value = _state.value.copy(loading = false, error = "学习通课表里还没有课程")
            return
        }

        val courses = data.toSelectedCourses()
        _state.value = _state.value.copy(
            inited = true,
            loading = false,
            loggedIn = true,
            courses = courses,
            currentWeek = data.info.currentWeek,
            totalWeeks = data.info.maxWeek,
            termText = data.info.termText,
            userName = data.info.userName,
            error = "",
            updatedAt = System.currentTimeMillis()
        )

        // 落盘 + 刷新桌面小卡片（小卡片按当前数据源读缓存，见 WidgetDataStore.load）
        val ctx = appContext ?: container?.context?.applicationContext
        if (ctx != null) {
            runCatching {
                WidgetDataStore.saveChaoxing(ctx, courses)
                ScheduleWidgetSync.requestUpdate(ctx)
            }
        }

        // 诊断日志：导出日志时能看到每条排课的地点原文，
        // 万一地点和预期不一致，先看这里有没有解析到教室
        runCatching {
            val blank = data.lessons.count { it.location.isBlank() }
            AppLog.i(
                "ChxTimetable",
                "同步成功：${data.lessons.size} 条排课 / ${courses.size} 门课，" +
                    "教室为空 $blank 条，第${data.info.currentWeek}周（共${data.info.maxWeek}周）"
            )
            data.lessons.take(8).forEach { l ->
                AppLog.i(
                    "ChxTimetable",
                    "  ${l.name} 周${l.dayOfWeek} 第${l.beginNumber}-${l.beginNumber + l.length - 1}节 " +
                        "周次=${l.weeks.sorted()} @${l.location.ifBlank { "(空)" }}"
                )
            }
        }
    }

    /** 通道 3 读页面正文（JSON 被当纯文本渲染时，正文就是响应体） */
    private const val NAV_READ_BODY_JS = """
    (function(){
      try {
        var b = document.body;
        var t = b ? (b.innerText || b.textContent || '') : '';
        if (!t && document.documentElement) t = document.documentElement.textContent || '';
        return t;
      } catch (e) { return ''; }
    })()
    """

    /**
     * 注入课表页的 JS：先用 fetch 调课表页自己用的 `getMyLessons`，失败降级到 XHR，
     * 再失败就叫原生层改用导航方式（见 [enterNavMode]）。
     *
     * 用 ES5 语法（不用箭头函数 / 模板字符串 / 可选链），兼容 Android 8 的老内核。
     * [currentWeek] > 0 时 XHR 会补上 `week` 参数（接口文档里它是必填，但页面自己的
     * 调用却不带 —— 两种形态都试一次，免得跟着服务端改版一起挂）。
     */
    private fun jsFetchLessons(currentWeek: Int): String = """
    (function(){
      if (window.__ttRunning) return;
      window.__ttRunning = true;
      var BASE = 'https://kb.chaoxing.com/pc/curriculum/getMyLessons';
      var WEEK = $currentWeek;
      function report(x){ try { AndroidChxTimetable.onResult(x); } catch(e){} }
      function nav(m){ try { AndroidChxTimetable.onNavigate(m); } catch(e){} }
      if (location.href.indexOf('passport2.chaoxing.com') >= 0) { report('LOGIN_REQUIRED'); return; }
      function look(t){
        if (!t) return false;
        var s = String(t).replace(/^\s+/, '');
        if (s.charAt(0) !== '{') return false;
        if (s.indexOf('lessonArray') < 0 && s.indexOf('curriculum') < 0) return false;
        report(t);
        return true;
      }
      var u1 = BASE + '?curTime=' + Date.now();
      var u2 = u1 + (WEEK > 0 ? '&week=' + WEEK : '');
      var why = '';
      function step2(){
        try {
          var x = new XMLHttpRequest();
          x.open('GET', u2, true);
          x.withCredentials = true;
          x.onreadystatechange = function(){
            if (x.readyState !== 4) return;
            if (x.status >= 200 && x.status < 300 && look(x.responseText)) return;
            step3('XHR HTTP ' + x.status);
          };
          x.onerror = function(){ step3('XHR 网络错误'); };
          x.send();
        } catch(e) { step3('XHR 异常'); }
      }
      function step3(m){
        nav((why ? why + '；' : '') + m);
      }
      fetch(u1, { credentials: 'include', cache: 'no-store' }).then(function(r){
        if (!r.ok) { why = 'fetch HTTP ' + r.status; step2(); return; }
        return r.text().then(function(t){
          if (!look(t)) { why = 'fetch 返回非课表 JSON'; step2(); }
        });
      }).catch(function(e){
        why = 'fetch ' + String(e).replace(/\s+/g, ' ').slice(0, 60);
        step2();
      });
    })()
    """
}
