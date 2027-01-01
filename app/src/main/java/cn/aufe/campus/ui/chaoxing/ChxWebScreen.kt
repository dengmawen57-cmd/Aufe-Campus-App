package cn.aufe.campus.ui.chaoxing

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.aufe.campus.chxtt.ChxTimetableStore
import cn.aufe.campus.ui.components.FeatureScaffold
import com.dmw.chaoxinginbox.data.SessionManager

/**
 * 学习通的网页承载页（v1.13.0，v1.13.1 修登录页遮挡）。
 *
 * 两个用途共用一份实现：
 * 1. **登录**：学习通有滑块/验证码，纯接口登录不现实，只能把官方登录页塞进 WebView；
 *    登录成功后 passport 会跳到个人空间，检测到这个跳转就自动关页并刷新数据。
 * 2. **通知详情 / 课程中心**：这些页面依赖 `.chaoxing.com` 域 Cookie，用系统浏览器
 *    打开是没有登录态的（和智慧校园的情况相反 —— 那边是 App 内嵌渲染不出来）。
 *
 * 必须用桌面 UA：学习通的 PC 版和移动版是两套 DOM，任务点抓取脚本按 PC 版写的。
 *
 * ---
 * v1.13.1 为什么登录页要单独"整容"
 * ---
 * `passport2.chaoxing.com/login` 的样式是给桌面浏览器写的：
 *
 * ```css
 * .lg-container      { height: 100% }
 * .lg-container .main{ position:absolute; top:50%; left:50%; transform:translate(-50%,-50%) }
 * ```
 *
 * 但 `html/body` 没有定高（`common.css` 里只有 `body{font:...; overflow-x:auto}`），
 * 所以 `.lg-container` 的 `height:100%` 解析成 `auto`，只剩 1px 的 border-top。
 * 卡片于是"以 0 号位为中点"垂直居中 —— 上半截被顶到 **y<0**。
 * 浏览器的滚动原点在 0，负方向永远滚不到，结果账号框、密码框、登录按钮上半截
 * 全部不可达（用户截图里正好卡在"登录"按钮中间）。
 *
 * 两个动作配合解决：
 * - `useWideViewPort=false`：不再按 980px 桌面视口排版，让布局宽度跟随屏幕；
 * - [LOGIN_FIX_CSS]：把绝对定位的卡片拉回文档流，900px 双栏卡片压成单列，
 *   输入框/按钮 100% 宽，右侧扫码块隐藏（同一台手机上扫自己的屏幕没有意义）。
 *
 * 抓取用的隐藏 WebView 不受影响 —— 那套 DOM 要靠桌面布局，[SessionManager.configure]
 * 里的宽视口设置在它身上保持原样。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChxWebScreen(
    url: String,
    title: String,
    onClose: () -> Unit,
    watchLogin: Boolean = false,
    onLoginSuccess: () -> Unit = {}
) {
    var progress by remember { mutableIntStateOf(0) }
    // 用普通数组当持有器：WebView 塞进 mutableStateOf 会造成不必要的重组，
    // 而且 View 实例本身不属于 Compose 的快照状态
    val holder = remember { arrayOfNulls<WebView>(1) }
    // url 是登录页时走"整容"分支，其余页面保持桌面版原样
    val isLoginPage = SessionManager.isLoginPage(url)

    fun goBack() {
        val w = holder[0]
        if (w != null && w.canGoBack()) w.goBack() else onClose()
    }

    BackHandler { goBack() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                val w = holder[0] ?: return@runCatching
                w.stopLoading()
                (w.parent as? ViewGroup)?.removeView(w)
                w.destroy()
            }
            holder[0] = null
        }
    }

    FeatureScaffold(
        title = title,
        onBack = { goBack() },
        actions = {
            IconButton(onClick = { holder[0]?.reload() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        SessionManager.configure(this)
                        // 抓取用的隐藏 WebView 关了图片，可见的这层要开
                        settings.loadsImagesAutomatically = true
                        settings.blockNetworkImage = false
                        if (isLoginPage) {
                            settings.useWideViewPort = false
                            settings.loadWithOverviewMode = false
                            // 注入样式前先别亮：否则会先闪一下"残缺版"卡片再跳成正常版
                            visibility = View.INVISIBLE
                            // 兜底：万一注入没执行（脚本报错/页面结构变了），3 秒后也要看得见
                            postDelayed({ visibility = View.VISIBLE }, 3000)
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val u = request?.url?.toString().orEmpty()
                                if (watchLogin && SessionManager.isLoginSuccessUrl(u)) {
                                    SessionManager.flush()
                                    onLoginSuccess()
                                    return true
                                }
                                // http/https 留在 WebView 内，其余 scheme 交给系统
                                return !(u.startsWith("http://") || u.startsWith("https://"))
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (SessionManager.isLoginPage(url)) {
                                    // 整容 + 回到顶部；注入完成再显示，避免闪一下旧版式
                                    view?.evaluateJavascript(LOGIN_FIX_JS) {
                                        view.visibility = View.VISIBLE
                                    }
                                }
                                if (watchLogin && SessionManager.isLoginSuccessUrl(url)) {
                                    SessionManager.flush()
                                    onLoginSuccess()
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                // 断网时 onPageFinished 不会来，别让页面一直隐藏着
                                if (request?.isForMainFrame == true) {
                                    view?.visibility = View.VISIBLE
                                }
                            }
                        }
                        loadUrl(url)
                        holder[0] = this
                    }
                }
            )
        }
    }
}

/**
 * 学习通登录页的版式修正。
 *
 * 只做"排版"这一件事，`id` 一个都不碰 —— 登录按钮仍是 `onclick="loginByPhoneAndPwd()"`，
 * 输入框仍是 `#phone` / `#pwd`，滑块验证码的 DOM 也不动，页面自己的 JS 完全不受影响。
 *
 * 之所以每一条都带 `!important`：登录页里 `#passportAgreement` 带的是**内联**
 * `style="bottom:-25px"`，不加 `!important` 压不住。
 */
private val LOGIN_FIX_CSS: String = """
    html,body{height:auto!important;min-height:100%!important}
    body{background:#F2F4F7!important;overflow-x:hidden!important}
    .lg-container{height:auto!important;min-height:100vh!important;padding:6px 0 26px!important;box-sizing:border-box!important}
    .lg-container .main{position:static!important;top:auto!important;left:auto!important;transform:none!important;margin:0!important;padding:0 10px!important;width:auto!important;max-width:none!important}
    .default-login{width:100%!important;max-width:520px!important;height:auto!important;min-height:0!important;margin:0 auto!important;overflow:visible!important;box-shadow:0 0 16px 0 rgba(175,187,204,.18)!important}
    .default-login .left{width:100%!important;height:auto!important;float:none!important;padding:24px 18px 30px!important}
    .default-login .right{display:none!important}
    .lg-container .lg-top{height:auto!important;line-height:22px!important}
    .lg-container .lg-top .service{position:static!important;display:inline-block!important;float:right!important}
    .lg-title{margin-bottom:18px!important;font-size:19px!important}
    .lg-container .lg-item,.lg-container .item-tel,.lg-container .item-tel .ipt-focus,.lg-container .btn-big-blue,.btns-box{width:100%!important;max-width:100%!important;box-sizing:border-box!important}
    .lg-container .lg-item input{width:100%!important}
    .btns-box .btn-big-blue{margin-top:12px!important;margin-bottom:16px!important}
    .clearaft{display:flex!important;flex-wrap:wrap!important;align-items:center!important;gap:8px!important;height:auto!important}
    .clearaft .auto-lg-next,.clearaft .lg-opr-right{float:none!important;position:static!important}
    .clearaft .lg-opr-right a{float:none!important;display:inline-block!important;margin-left:14px!important}
    .lg-container .line{margin-top:14px!important;padding-top:18px!important}
    #passportAgreement{position:static!important;bottom:auto!important;left:auto!important;display:block!important;margin-top:14px!important;line-height:1.7!important;text-align:left!important}
    .social-login{position:static!important;bottom:auto!important;margin-top:10px!important}
""".trimIndent().replace("\n", "")

/**
 * 注入 [LOGIN_FIX_CSS] 并回到顶部。
 *
 * 用 `<style>` + `createTextNode` 而不是 `document.body.style`：前者不会覆盖页面
 * 已有的内联样式，也不需要拼一长串 `element.style.xxx=`。
 * 顺带 `scrollTo(0,0)` —— 登录页有时会因为上一次输入框聚焦把滚动位置留在中间。
 */
private val LOGIN_FIX_JS: String =
    "(function(){try{" +
        "var id='aufe-chx-login-fix';" +
        "var old=document.getElementById(id);if(old&&old.parentNode){old.parentNode.removeChild(old);}" +
        "var s=document.createElement('style');s.id=id;s.type='text/css';" +
        "s.appendChild(document.createTextNode('$LOGIN_FIX_CSS'));" +
        "(document.head||document.documentElement).appendChild(s);" +
        "window.scrollTo(0,0);" +
        "}catch(e){}})()"

/**
 * 学习通课表「一键授权」页（v1.16.1）。
 *
 * ## 为什么需要这么一页
 *
 * 课表数据在 `kb.chaoxing.com`，它跟 `i.mooc` / `notice` **不共用会话**：
 * 账号在别处登录着，只说明 `.chaoxing.com` 域有 `_uid`；
 * `kb` 自己还要一次「带着这个身份真正走一遍它的接口」才会把 `JSESSIONID` 绑上用户。
 *
 * v1.16.0 用的是 `passport2/login?refer=…schedule.html`，refer 指向一个**静态 HTML**，
 * passport2 把用户送过去就结束了，kb 侧一次都没有被请求过 —— 会话自然建不起来。
 * 用户看到的就是「授权了 → 返回还是不行 → 再授权又要登录」。
 *
 * 这一页把入口换成**接口本身**：
 * - 有会话 → 直接回 JSON，读一眼就关，用户几乎看不到这一页；
 * - 没会话 → 接口 302 到 passport2 登录页，用户登录完被 refer 送回接口，
 *   kb 顺势建立会话，页面拿到 JSON 后自动关闭并刷新课表。
 *
 * 这是服务端设计的正常链路，不依赖任何猜测的 cookie 名。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChxKbAuthScreen(
    onClose: () -> Unit,
    onAuthorized: () -> Unit
) {
    var progress by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf("正在确认课表会话…") }
    val holder = remember { arrayOfNulls<WebView>(1) }
    val main = remember { Handler(Looper.getMainLooper()) }
    // 用数组当持有器：这些是 WebView 回调里读写的瞬时标志，不该进快照状态
    val done = remember { arrayOf(false) }
    val bounced = remember { arrayOf(false) }
    // 登录页出现次数：kb 与 passport2 互相踢皮球时，用它把死循环变成一句人话
    val psCount = remember { arrayOf(0) }
    val entry = remember { ChxTimetableStore.probeUrl() }

    fun goBack() {
        val w = holder[0]
        if (w != null && w.canGoBack()) w.goBack() else onClose()
    }

    fun finishOk() {
        if (done[0]) return
        done[0] = true
        hint = "课表会话已建立，正在返回…"
        SessionManager.flush()
        // CookieManager 的落盘是异步的，给一拍再让外面去读
        main.postDelayed({ onAuthorized() }, 350)
    }

    BackHandler { goBack() }

    DisposableEffect(Unit) {
        onDispose {
            done[0] = true
            // 成功后有 350ms 的延迟回调；用户此时手动返回已经销毁了本页，
            // 不撤掉的话会对着一个已经出栈的路由再 pop 一次
            main.removeCallbacksAndMessages(null)
            runCatching {
                val w = holder[0] ?: return@runCatching
                w.stopLoading()
                (w.parent as? ViewGroup)?.removeView(w)
                w.destroy()
            }
            holder[0] = null
        }
    }

    FeatureScaffold(
        title = "授权学习通课表",
        onBack = { goBack() },
        actions = {
            IconButton(onClick = {
                done[0] = false
                bounced[0] = false
                psCount[0] = 0
                hint = "正在重新确认课表会话…"
                holder[0]?.loadUrl(entry)
            }) {
                Icon(Icons.Filled.Refresh, contentDescription = "重新授权")
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        SessionManager.configure(this)
                        settings.loadsImagesAutomatically = true
                        settings.blockNetworkImage = false
                        // 万一直接落在登录页，先藏着，等整容脚本执行完再显示
                        visibility = View.INVISIBLE
                        postDelayed({ visibility = View.VISIBLE }, 2500)

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val u = request?.url?.toString().orEmpty()
                                // 只留 http(s) 在站内，其它 scheme 交系统
                                return !(u.startsWith("http://") || u.startsWith("https://"))
                            }

                            override fun onPageStarted(
                                view: WebView?,
                                url: String?,
                                favicon: android.graphics.Bitmap?
                            ) {
                                super.onPageStarted(view, url, favicon)
                                if (SessionManager.isLoginPage(url)) {
                                    psCount[0]++
                                    hint = when {
                                        psCount[0] <= 1 -> "请用学习通账号登录，登录成功会自动返回课表"
                                        psCount[0] == 2 -> "又回到登录页了。请确认上次登录已经成功，再试一次"
                                        else -> "反复回到登录页：课表子系统可能没有给这个账号建会话，先点右上角刷新；仍然不行就导出日志发我"
                                    }
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (view == null || done[0]) return
                                val u = url.orEmpty()

                                // ① 登录页：先整容再显示（桌面版式在手机上会把输入框顶出屏幕）
                                if (SessionManager.isLoginPage(u)) {
                                    view.evaluateJavascript(LOGIN_FIX_JS) {
                                        view.visibility = View.VISIBLE
                                    }
                                    return
                                }

                                // ② passport2 的其它页（选单位、公告）：同样保持可见
                                if (u.contains("passport2.chaoxing.com")) {
                                    view.visibility = View.VISIBLE
                                    return
                                }

                                // ③ 登录完被送到了个人空间而不是 refer —— 补救一次，只补一次
                                if (!u.contains("kb.chaoxing.com")) {
                                    val onSpace = u.contains("i.chaoxing.com") ||
                                        u.contains("i.mooc.chaoxing.com") ||
                                        u.contains("mooc1.chaoxing.com") ||
                                        u.contains("mooc2-ans.chaoxing.com")
                                    if (onSpace && !bounced[0]) {
                                        bounced[0] = true
                                        hint = "登录成功，正在建立课表会话…"
                                        view.loadUrl(entry)
                                    }
                                    return
                                }

                                // ④ 落在 kb：正文是课表 JSON 就成功，否则给一条可操作的提示
                                view.evaluateJavascript(AUTH_READ_BODY_JS) { raw ->
                                    val text = runCatching {
                                        org.json.JSONTokener(raw.orEmpty())
                                            .nextValue() as? String
                                    }.getOrNull().orEmpty().trim()
                                    main.post {
                                        if (done[0]) return@post
                                        if (text.startsWith("{") &&
                                            (text.contains("lessonArray") ||
                                                text.contains("curriculum"))
                                        ) {
                                            finishOk()
                                        } else {
                                            hint = "课表服务没返回数据，点右上角刷新再试一次"
                                        }
                                    }
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) {
                                    view?.visibility = View.VISIBLE
                                    hint = "页面加载失败（${error?.description ?: "网络错误"}），点右上角刷新重试"
                                }
                            }
                        }
                        loadUrl(entry)
                        holder[0] = this
                    }
                }
            )
        }
    }
}

/** 读当前页面正文（接口 JSON 被 Chromium 当纯文本渲染时，正文就是响应体） */
private const val AUTH_READ_BODY_JS = """
(function(){
  try {
    var b = document.body;
    var t = b ? (b.innerText || b.textContent || '') : '';
    if (!t && document.documentElement) t = document.documentElement.textContent || '';
    return t;
  } catch (e) { return ''; }
})()
"""
