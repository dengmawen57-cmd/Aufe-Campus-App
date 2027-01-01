package com.dmw.chaoxinginbox.data

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import org.json.JSONException

/**
 * 无界面抓取器：把一个 1x1 的 WebView 挂到隐藏容器里，加载收件箱页面，
 * 注入 JS 提取通知列表（含批量解析每条详情的截止时间），
 * 通过 JavascriptInterface 回传，供列表展示。
 *
 * ## v1.16.5：从「点一次抓一页」改成「自动翻到底」
 *
 * 老版本首页只给 20 条，剩下的要用户点「加载更多」，点一次栈一页。问题是：
 *
 *  - 作业页在作业列表读不出来时会拿通知兜底，通知只有第一页 → 兜底也只有
 *    第一页里那几条作业（实测 8 条，而设备上待办有 28 条）；
 *  - 「加载更多」按钮在列表底部，用户翻不到那儿根本不知道还有内容。
 *
 * 现在首页一到手就自己往下翻，每翻一页推一次增量（[State.Success]），
 * 界面边翻边铺，不用等全量结束。停止条件有四个，任一条命中就收手：
 *
 *  1. 页面没有「加载更多」入口（到底了）；
 *  2. 翻页后 DOM 条数没长（服务端返回空页，再点也是死循环）；
 *  3. 到 [MAX_PAGES] 页上限（防止异常页面无限翻）；
 *  4. 单页 35 秒没回传（网络卡住，已有的照常显示）。
 */
class NoticeRepository(
    private val container: FrameLayout,
    private val onState: (State) -> Unit
) {
    sealed class State {
        object Loading : State()

        /**
         * @param notices 累计到现在的全部通知（已按 key 去重）
         * @param append  true = 这是在已有列表上补的第 2+ 页
         * @param hasMore 服务端还有下一页（不代表正在翻，见 [auto]）
         * @param page    已采集到第几页（1 起）
         * @param auto    true = 这一轮自动翻页还没结束，后面还会再来一版
         */
        data class Success(
            val notices: List<Notice>,
            val append: Boolean,
            val hasMore: Boolean,
            val page: Int = 1,
            val auto: Boolean = false
        ) : State()

        data class Error(val message: String) : State()
        object LoginRequired : State()
    }

    /** 按 [Notice.key] 累积。翻页时 DOM 回传的是整页 li（含之前那些），必须去重 */
    private val acc = LinkedHashMap<String, Notice>()

    /** 已采集页数，1 起；0 表示还没开始 */
    private var page = 0

    /** 是否允许自动继续翻页（手动「继续加载」时会重新置 true） */
    private var auto = true

    /** 首页是否已经 loadUrl 完成 */
    private var finished = false

    /** 本轮采集有没有回来（超时判定用） */
    private var resultReceived = false

    /** 已经发过一次 COLLECT，防止 onPageFinished 被子框架重复触发 */
    private var collecting = false

    /**
     * 单页兜底超时：JS 侧补截止时间最多等 30 秒，再加 5 秒余量。
     * 到点还没回传就按「这页拿不到」处理，别让整条链路僵在这儿。
     */
    private val pageTimeout = Runnable {
        if (resultReceived) return@Runnable
        resultReceived = true
        collecting = false
        if (acc.isEmpty()) {
            onState(State.Error("获取通知超时，请检查网络后重试"))
        } else {
            // 已经有数据了就不报错，把已拿到的交出去，界面上不至于变成一片错误
            onState(State.Success(acc.values.toList(), page > 1, true, page, auto = false))
        }
    }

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
        }, "AndroidBridge")

        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                finished = true
                stepCollect()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    resultReceived = true
                    collecting = false
                    container.removeCallbacks(pageTimeout)
                    if (acc.isEmpty()) {
                        onState(State.Error(error?.description?.toString() ?: "页面加载失败"))
                    } else {
                        onState(State.Success(acc.values.toList(), page > 1, true, page, auto = false))
                    }
                }
            }
        }
    }

    init {
        container.addView(webView, FrameLayout.LayoutParams(1, 1))
    }

    /**
     * [append] = false：重新加载页面，从第一页开始全量扫。
     * [append] = true ：页面还在，从当前 DOM 继续往下翻（点「继续加载」时用）。
     */
    fun load(append: Boolean = false) {
        if (append) {
            if (!finished) {
                onState(State.Loading)
                webView.loadUrl(SessionManager.INBOX_URL)
                return
            }
            auto = true
            // 手动继续时把页计数归零：否则上一轮已经撞到 MAX_PAGES，这里
            // 一次都翻不动。acc 不清空，新拿到的按 key 并进去就行。
            page = 0
            onState(State.Loading)
            stepClickMore()
        } else {
            acc.clear()
            page = 0
            auto = true
            finished = false
            collecting = false
            resultReceived = false
            onState(State.Loading)
            container.removeCallbacks(pageTimeout)
            webView.loadUrl(SessionManager.INBOX_URL)
        }
    }

    /** 注入采集脚本（带重入保护） */
    private fun stepCollect() {
        if (collecting) return
        collecting = true
        resultReceived = false
        container.removeCallbacks(pageTimeout)
        container.postDelayed(pageTimeout, PAGE_TIMEOUT_MS)
        webView.evaluateJavascript(NoticeJs.COLLECT_AND_REPORT, null)
    }

    /** 点「加载更多」，点到了就等 AJAX 追加完再采集 */
    private fun stepClickMore() {
        if (!finished) {
            auto = false
            onState(State.Success(acc.values.toList(), true, true, page, auto = false))
            return
        }
        webView.evaluateJavascript(NoticeJs.LOAD_MORE) { r ->
            if (r == "\"1\"") {
                // 服务端追加 li 之后页面还要重排，给 1.5 秒余量
                container.postDelayed({ stepCollect() }, MORE_WAIT_MS)
            } else {
                auto = false
                resultReceived = true
                container.removeCallbacks(pageTimeout)
                collecting = false
                // 没有「加载更多」入口了：服务端确实到底
                onState(State.Success(acc.values.toList(), true, false, page, auto = false))
            }
        }
    }

    private fun handleResult(json: String) {
        collecting = false
        if (json == "\"LOGIN_REQUIRED\"" || json == "LOGIN_REQUIRED") {
            resultReceived = true
            container.removeCallbacks(pageTimeout)
            onState(State.LoginRequired)
            return
        }
        val pd = try {
            Notice.parsePage(json)
        } catch (e: JSONException) {
            Notice.Page(emptyList(), false, 0)
        }
        resultReceived = true
        container.removeCallbacks(pageTimeout)

        if (pd.notices.isEmpty() && acc.isEmpty() && !SessionManager.isLoggedIn()) {
            onState(State.LoginRequired)
            return
        }

        val before = acc.size
        pd.notices.forEach { n ->
            if (n.key.isNotBlank()) acc[n.key] = n
        }
        page++

        // 第一页哪怕 acc 没长（真的是空收件箱）也算「有效」，
        // 后面几页如果一条新东西都没长出来，说明服务端返回了空页 —— 再点就是死循环
        val grew = acc.size > before || page == 1
        val more = pd.hasMore && grew && auto && page < MAX_PAGES

        // hasMore 报「服务端还有没有下一页」（可能因为撞上限而停下），
        // auto 报「这一轮还在跑」—— 两者分开，界面才知道该显示进度还是按钮
        onState(
            State.Success(
                acc.values.toList(), page > 1, pd.hasMore, page, auto = more
            )
        )

        if (more) {
            container.postDelayed({ stepClickMore() }, MORE_DELAY_MS)
        }
    }

    fun destroy() {
        container.removeCallbacks(pageTimeout)
        webView.stopLoading()
        webView.removeJavascriptInterface("AndroidBridge")
        webView.destroy()
        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
    }

    private companion object {
        /** 单页最长等待：JS 内部 30 秒 guard + 5 秒余量 */
        const val PAGE_TIMEOUT_MS = 35_000L

        /** 点完「加载更多」到采集之间的间隔 */
        const val MORE_WAIT_MS = 1_500L

        /** 两页之间的呼吸间隔，别把服务端当压测对象 */
        const val MORE_DELAY_MS = 400L

        /**
         * 页数上限。一页 20 条 → 最多 240 条。
         * 再往上翻收益很低（半年前的旧通知），而且每条都要打一次详情接口。
         */
        const val MAX_PAGES = 12
    }
}
