package com.dmw.chaoxinginbox.data

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONException

/**
 * 章节任务点抓取器：隐藏 WebView 加载课程列表页（与章节页同域），
 * 注入 [ChapterJs] 批量 fetch 每门课的章节页并解析任务点完成情况，一次回传全部数据。
 *
 * 相比逐个 WebView 加载，同源 fetch 更快且能一次拿到全部课程的章节明细。
 *
 * 【v1.2.1】课程列表是 AJAX 异步渲染的，onPageFinished 时 DOM 里还没有课程卡片，
 * 因此 JS 内部会自行轮询等待；这里同时放宽注入时机（允许重定向后的目标页再次注入）
 * 并加入 60s 超时兜底，避免出现「一直转圈」或静默显示 0/0 而无从判断原因。
 */
class ChapterRepository(
    private val container: FrameLayout,
    private val onState: (State) -> Unit
) {
    sealed class State {
        object Loading : State()
        data class Progress(val done: Int, val total: Int) : State()
        data class Success(val courses: List<CourseTasks>, val summary: TaskSummary) : State()
        data class Error(val message: String) : State()
        object LoginRequired : State()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null
    private var resultReceived = false

    @SuppressLint("SetJavaScriptEnabled")
    private val webView: WebView = WebView(container.context).apply {
        SessionManager.configure(this)
        settings.loadsImagesAutomatically = false
        settings.blockNetworkImage = true
        addJavascriptInterface(object {
            @JavascriptInterface
            fun onResult(json: String) {
                container.post { handleResult(json) }
            }

            @JavascriptInterface
            fun onProgress(done: Int, total: Int) {
                container.post {
                    if (!resultReceived) onState(State.Progress(done, total))
                }
            }
        }, "AndroidChapter")

        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                maybeInject(view, url)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && !resultReceived) {
                    fail(error?.description?.toString() ?: "课程页加载失败")
                }
            }
        }
    }

    init {
        container.addView(webView, FrameLayout.LayoutParams(1, 1))
    }

    /** 只在目标课程页（或登录页）注入；JS 自带防重入，重复 onPageFinished 不会重复抓取。 */
    private fun maybeInject(view: WebView?, url: String?) {
        if (resultReceived || view == null) return
        val u = url.orEmpty()
        val target = u.contains("mooc2-ans.chaoxing.com") ||
            u.contains("visit/interaction") ||
            u.contains("passport2.chaoxing.com/login")
        if (!target) return
        view.evaluateJavascript(ChapterJs.COLLECT_ALL, null)
        scheduleTimeout()
    }

    private fun scheduleTimeout() {
        cancelTimeout()
        val r = Runnable {
            if (!resultReceived) {
                fail("章节任务点获取超时，请检查网络后重试")
            }
        }
        timeoutRunnable = r
        handler.postDelayed(r, 60_000L)
    }

    private fun cancelTimeout() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private fun fail(message: String) {
        if (resultReceived) return
        resultReceived = true
        cancelTimeout()
        onState(State.Error(message))
    }

    fun load() {
        resultReceived = false
        cancelTimeout()
        onState(State.Loading)
        webView.loadUrl(SessionManager.COURSES_URL)
    }

    private fun handleResult(json: String) {
        if (resultReceived) return
        resultReceived = true
        cancelTimeout()

        val raw = if (json.length >= 2 && json.startsWith("\"") && json.endsWith("\"")) {
            json.substring(1, json.length - 1)
        } else json

        when {
            raw == "LOGIN_REQUIRED" -> {
                onState(State.LoginRequired)
                return
            }
            raw.startsWith("ERR:") -> {
                onState(State.Error(raw.removePrefix("ERR:")))
                return
            }
        }

        val list = try {
            CourseTasks.parse(json)
        } catch (e: JSONException) {
            onState(State.Error("章节数据解析失败，请重试"))
            return
        }
        if (list.isEmpty()) {
            if (!SessionManager.isLoggedIn()) {
                onState(State.LoginRequired)
            } else {
                onState(State.Error("未获取到课程列表，请检查网络或重新登录"))
            }
            return
        }
        onState(State.Success(list, CourseTasks.summary(list)))
    }

    fun destroy() {
        cancelTimeout()
        webView.stopLoading()
        webView.removeJavascriptInterface("AndroidChapter")
        webView.destroy()
        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
    }
}
