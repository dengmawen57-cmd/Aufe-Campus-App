package com.aggapp.platform.pdd

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * PDD anti-content 生成器（pdd.md §3）：App 端无 jsdom，改用**隐藏 WebView** 跑逆向出的
 * fbeZ 模块（assets/pdd/module_fbeZ.js + module_8oxB.js，与 PC Node 实测脚本同源）。
 *
 * 链路：GET api.pinduoduo.com/api/server/_stm 取 server_time → WebView 内
 * `new C({serverTime}).messagePackSync()` → ~330 字符 anti-content（实测服务端不校验完整指纹，
 * 330 字符可通过，pdd.md §3.3）。
 *
 * v1.31.1 修复（「小组件进身份码要等很久」根因一）：
 *  - 旧实现 loadDataWithBaseURL 之后立刻 evaluateJavascript 调 window.startAnti，
 *    页面还没 load 完时 startAnti 未定义 → JS ReferenceError 但 __acErr 仍为空 →
 *    轮询空转直到 15s 超时，首次（冷启动）生成必然卡住。
 *    现在用 WebViewClient.onPageFinished 标记就绪，未就绪先挂起等待。
 *  - 加 JavascriptInterface 结果回调，替代 150ms 轮询。
 *  - 提供 [warmUp]：冷启动时提前在后台读 assets + 主线程建 WebView 并开始加载页面，
 *    与首屏渲染并行。
 *  - server_time 请求加连接/读超时并缓存（服务端只验形态不校验新鲜度）。
 *
 * 线程：WebView 须在主线程创建与 evaluate；结果经 suspend 回调。
 * 由 :app AppModule 提供（传 applicationContext），本模块保持无 Hilt 依赖。
 */
class PddAntiContent(private val context: Context) {

    private val started = AtomicBoolean(false)
    @Volatile private var webView: WebView? = null
    @Volatile private var pageError: String? = null
    private val pageReady = CompletableDeferred<Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var htmlCache: String? = null
    @Volatile private var serverTimeCache: Pair<String, Long>? = null
    @Volatile private var pending: CompletableDeferred<AntiResult>? = null

    private data class AntiResult(val value: String?, val error: String?)

    /** JS 桥：页面里生成成功后直接回调，不再轮询 */
    private inner class Bridge {
        @JavascriptInterface
        fun onResult(value: String?) {
            pending?.complete(AntiResult(value, null))
        }

        @JavascriptInterface
        fun onError(message: String?) {
            pending?.complete(AntiResult(null, message ?: "unknown"))
        }
    }

    /** 预热：后台线程读 assets 拼 HTML → 主线程建 WebView 并开始加载页面（不等结果） */
    fun warmUp() {
        if (started.get()) return
        Thread({
            val html = runCatching { htmlText() }.getOrNull() ?: return@Thread
            mainHandler.post { runCatching { ensureWebView(html) } }
        }, "pdd-anti-warmup").start()
    }

    /** 生成一个 anti-content（~330 字符）。每次调用独立生成，失败抛 IllegalStateException。 */
    suspend fun generate(): String = withTimeout(TIMEOUT_MS) {
        val html = withContext(Dispatchers.IO) { htmlText() }
        coroutineScope {
            // server_time 网络请求与 WebView 页面加载并行
            val serverTimeAsync = async(Dispatchers.IO) { fetchServerTime() }
            withContext(Dispatchers.Main) {
                ensureWebView(html)
                pageReady.await()
            }
            pageError?.let { throw IllegalStateException("anti-content 页面加载失败: $it") }
            val serverTime = serverTimeAsync.await()
            val wv = webView ?: error("WebView 未初始化")
            val result = withContext(Dispatchers.Main) {
                val deferred = CompletableDeferred<AntiResult>()
                pending = deferred
                try {
                    // 外层 try：即便页面里 startAnti 缺失也能立即回错，不再干等到超时
                    wv.evaluateJavascript(
                        "(function(){try{window.startAnti(" + JSONObject.quote(serverTime) + ")}" +
                            "catch(e){window.__acErr=String(e);" +
                            "try{window.PddAnti.onError(String(e))}catch(_){}}})()",
                        null,
                    )
                } catch (e: Exception) {
                    deferred.complete(AntiResult(null, e.message ?: "evaluate 失败"))
                }
                deferred.await()
            }
            val value = result.value
            if (!value.isNullOrEmpty() && value.length > 50) value
            else throw IllegalStateException("anti-content 生成失败: ${result.error ?: "empty"}")
        }
    }

    /** 懒拼页面 HTML（78KB JS 内嵌）：只在首次读 assets，之后走缓存 */
    private fun htmlText(): String {
        htmlCache?.let { return it }
        synchronized(this) {
            htmlCache?.let { return it }
            val shim = context.assets.open("pdd/module_8oxB.js").bufferedReader().use { it.readText() }
            val fbeZ = context.assets.open("pdd/module_fbeZ.js").bufferedReader().use {
                it.readText().trimStart().removePrefix("fbeZ:")
            }
            // 与 pdd/js/test_live.js 的 webpack 迷你注册表一致；genAntiContent 暴露到 window
            val html = buildString {
                append("<html><body><script>\n")
                append("var registry={};\n")
                append("function req(key){\n")
                append("  if(registry[key]) return registry[key].exports;\n")
                append("  var mod=registry[key]={i:key,l:false,exports:{}};\n")
                append("  if(key==='8oxB'){ new Function('e','t',").append(q(shim)).append(")(mod.exports,mod); }\n")
                append("  else { var make=new Function('return ('+").append(q(fbeZ)).append("+');'); make()(mod,mod.exports,req); }\n")
                append("  mod.l=true; return mod.exports;\n")
                append("}\n")
                append("window.__ac=null; window.__acErr=null;\n")
                append("function __ok(v){ window.__ac=String(v); try{ window.PddAnti.onResult(String(v)); }catch(_){} }\n")
                append("function __fail(e){ window.__acErr=String(e); try{ window.PddAnti.onError(String(e)); }catch(_){} }\n")
                append("window.startAnti = function(serverTime){\n")
                append("  window.__ac=null; window.__acErr=null;\n")
                append("  try{ var C=req('fbeZ'); new C({serverTime:String(serverTime)}).messagePackSync().then(__ok, __fail); }\n")
                append("  catch(e){ __fail(e); }\n")
                append("};\n")
                append("</script></body></html>")
            }
            htmlCache = html
            return html
        }
    }

    /** 只做「建 WebView + 加载页面」（主线程）；重复调用安全 */
    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(html: String) {
        if (!started.compareAndSet(false, true)) return
        val ctx = context.applicationContext
        val wv = WebView(ctx)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.addJavascriptInterface(Bridge(), "PddAnti")
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady.complete(Unit)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                pageError = error?.description?.toString() ?: "页面加载失败"
                pageReady.complete(Unit)
            }
        }
        wv.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
        webView = wv
    }

    /** GET api.pinduoduo.com/api/server/_stm → server_time（加超时并缓存；失败退当前时间，test_live.js 同款） */
    private fun fetchServerTime(): String {
        val now = System.currentTimeMillis()
        serverTimeCache?.let { (v, at) ->
            if (now - at in 0 until SERVER_TIME_TTL_MS) return v
        }
        val fetched = try {
            val conn = (URL(SERVER_TIME_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 2000
                requestMethod = "GET"
            }
            try {
                conn.inputStream.bufferedReader().use { JSONObject(it.readText()).optString("server_time") }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            ""
        }
        if (fetched.isNotBlank()) {
            serverTimeCache = fetched to now
            return fetched
        }
        return System.currentTimeMillis().toString()
    }

    private fun q(s: String): String = JSONObject.quote(s)

    private companion object {
        const val BASE_URL = "https://mdkd.pinduoduo.com/weixin/package" // pdd.md §3.3：URL 上下文必须一致
        const val SERVER_TIME_URL = "https://api.pinduoduo.com/api/server/_stm"
        const val TIMEOUT_MS = 12_000L
        const val SERVER_TIME_TTL_MS = 5 * 60_000L
    }
}
