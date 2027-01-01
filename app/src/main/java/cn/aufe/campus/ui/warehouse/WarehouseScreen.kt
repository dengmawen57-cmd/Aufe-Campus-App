package cn.aufe.campus.ui.warehouse

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cn.aufe.campus.data.net.Endpoints
import cn.aufe.campus.ui.components.FeatureScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlin.coroutines.resume

/**
 * 安心仓（v1.22.0）。
 *
 * 站点是用户自己搭的文件仓库（`imagesite.page.gd`），PHP + 原生 JS，
 * 没有 App 接口，所以这里只做一件事：把网页装进来，并把 WebView 默认做不到的
 * 两件事补上 —— **选文件上传** 和 **下载到本地**。
 *
 * ## 为什么下载要自己实现（v1.22.0 改）
 *
 * v1.21.0 交给系统 DownloadManager，结果下回来的全叫 `download.php`、还打不开。
 * 原因是站点架在 InfinityFree 上，有一层 `aes.js` 反爬：首次请求返回一段算 cookie
 * 的脚本，算出 `__test` 并种到域下，之后才放行。三个坑叠在一起：
 *
 * 1. 下载链接是 `api/download.php?id=14`，**URL 里没有文件名**，真正的名字只在
 *    响应头 `Content-Disposition` 里。DownloadManager 一旦拿到的是挑战页，
 *    响应头里自然没有这个名字，就退化成 URL 末段 `download.php`；
 * 2. DownloadManager 是独立进程，不共享 WebView 内存里的 cookie；
 * 3. 它自己还会注入一套 Cookie/UA，和我们手动 add 的相互覆盖，结果不可预期。
 *
 * 现在改成**同进程 HttpURLConnection 直接下**：cookie 从 WebView 的
 * `document.cookie` 现取（一定是最新的、含 `__test`），UA 用页面的 UA，
 * 再自己解析 `Content-Disposition` 拿中文原名，写入系统「下载」目录。
 * 万一 cookie 真过期，能识别出挑战页并让页面自动刷新，而不是存一个假文件。
 *
 * ## 关于 PDF
 *
 * Android WebView 不内置 PDF 渲染组件，站点的 PDF 预览是 iframe 内联打开的，
 * 在 App 里会是一片空白。点「下载」后用系统应用打开即可。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WarehouseScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui = remember { Handler(Looper.getMainLooper()) }

    var progress by remember { mutableIntStateOf(0) }
    var firstLoad by remember { mutableStateOf(true) }

    // 下载状态：pct < 0 表示没在下载；note 非空表示有结果要展示
    var dlPct by remember { mutableIntStateOf(-1) }
    var dlDone by remember { mutableLongStateOf(0L) }
    var dlTotal by remember { mutableLongStateOf(-1L) }
    var dlName by remember { mutableStateOf("") }
    var dlNote by remember { mutableStateOf("") }
    var dlUri by remember { mutableStateOf<Uri?>(null) }
    var dlMime by remember { mutableStateOf("") }

    // WebView 实例放进数组：View 不属于 Compose 快照状态，用 mutableStateOf 会平白触发重组
    val holder = remember { arrayOfNulls<WebView>(1) }
    // 同一时刻只允许一个文件选择请求，多次点击时把上一个回调作废，避免回调错乱
    val uploadCallback = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = uploadCallback[0]
        uploadCallback[0] = null
        cb?.onReceiveValue(collectUris(result))
    }

    fun goBack() {
        val w = holder[0]
        if (w != null && w.canGoBack()) w.goBack() else onClose()
    }

    BackHandler { goBack() }

    // 离开 App 时暂停 WebView，别让页面里的音视频在后台继续响
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> holder[0]?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                val w = holder[0] ?: return@runCatching
                w.stopLoading()
                (w.parent as? android.view.ViewGroup)?.removeView(w)
                w.destroy()
            }
            holder[0] = null
        }
    }

    /** 把下载状态的变化统一抛回主线程。下载循环跑在 IO 线程，不能直接写 Compose 状态 */
    fun postTick(done: Long, total: Long, name: String) = ui.post {
        dlPct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
        dlDone = done
        dlTotal = total
        if (name.isNotBlank()) dlName = name
    }

    FeatureScaffold(
        title = "安心仓",
        subtitle = "学校重要文件分享",
        onBack = { goBack() },
        actions = {
            IconButton(onClick = { holder[0]?.reload() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
            IconButton(onClick = {
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(Endpoints.WAREHOUSE))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) {
                Icon(Icons.Filled.OpenInNew, contentDescription = "用浏览器打开")
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (firstLoad && progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (dlPct >= 0 || dlNote.isNotBlank()) {
                DownloadBar(
                    name = dlName,
                    pct = dlPct,
                    done = dlDone,
                    total = dlTotal,
                    note = dlNote,
                    onOpen = { dlUri?.let { openFile(ctx, it, dlMime) } },
                    onDismiss = {
                        dlPct = -1
                        dlNote = ""
                        dlUri = null
                        dlName = ""
                    }
                )
            }
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        WebView(c).apply {
                            // ---- 基础能力：站点全靠 JS 渲染列表，Cookie 是它那层校验的通行证 ----
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.blockNetworkImage = false
                            // 站点是响应式的，别让 WebView 再按 980px 桌面视口排版
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(false)
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            // 站点可能引用 http 的静态资源，宽松一点，别整片白屏
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            // 管理后台的上传是由 JS 点击隐藏的 input 触发的，需要允许脚本开文件选择器
                            settings.allowFileAccess = true
                            settings.allowContentAccess = true

                            val cookie = CookieManager.getInstance()
                            cookie.setAcceptCookie(true)
                            // 站点只有同域资源，第三方面板 cookie 一并放开，避免某些 ROM 上静态资源 403
                            cookie.setAcceptThirdPartyCookies(this, true)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                    if (newProgress >= 100) firstLoad = false
                                }

                                /**
                                 * 网页点「选择文件」时走到这里。
                                 *
                                 * [FileChooserParams.createIntent] 会把页面的 accept / multiple
                                 * 翻译成对应的 Intent，直接 launch 即可；少数 ROM 会在这里抛
                                 * ActivityNotFoundException（没有文件管理器），捕获后回 null，
                                 * 页面会认为"用户取消"，不会卡在上传中。
                                 */
                                override fun onShowFileChooser(
                                    view: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    val cb = filePathCallback ?: return false
                                    // 上一次没回传就再点一次的情况：先把旧的置空，否则 Android 会抛
                                    uploadCallback[0]?.onReceiveValue(null)
                                    uploadCallback[0] = cb
                                    val intent = runCatching { fileChooserParams?.createIntent() }.getOrNull()
                                    if (intent == null) {
                                        uploadCallback[0] = null
                                        cb.onReceiveValue(null)
                                        return false
                                    }
                                    return try {
                                        filePicker.launch(intent)
                                        true
                                    } catch (e: Exception) {
                                        uploadCallback[0] = null
                                        cb.onReceiveValue(null)
                                        toast(c, "打不开文件选择器：${e.message?.take(30)}")
                                        false
                                    }
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val u = request?.url?.toString().orEmpty()
                                    // http(s) 一律留在站内；mailto/tel 之类交给系统
                                    return !(u.startsWith("http://") || u.startsWith("https://"))
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    // 只管主文档：图片/脚本失败很常见，不值得弹提示
                                    if (request?.isForMainFrame == true) {
                                        toast(
                                            c,
                                            "加载失败（${error?.description ?: "网络错误"}），右上角可刷新或改用浏览器打开"
                                        )
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    firstLoad = false
                                    // 站点靠 Cookie 记住"已经通过校验"，落盘一次，下次开 App 不用再算
                                    runCatching { CookieManager.getInstance().flush() }
                                }
                            }

                            setDownloadListener { url, userAgent, _, mimeType, _ ->
                                if (url.startsWith("blob:") || url.startsWith("data:")) {
                                    toast(c, "这种链接暂不支持下载")
                                    return@setDownloadListener
                                }
                                if (dlPct in 0..99) {
                                    toast(c, "上一个文件还在下载，请稍候")
                                    return@setDownloadListener
                                }
                                dlPct = 0
                                dlDone = 0L
                                dlTotal = -1L
                                dlNote = ""
                                dlUri = null
                                dlName = "准备下载…"
                                dlMime = mimeType.orEmpty()

                                scope.launch {
                                    val ua = userAgent?.takeIf { it.isNotBlank() }
                                        ?: settings.userAgentString
                                    try {
                                        val f = downloadFile(
                                            ctx = c,
                                            webView = this@apply,
                                            url = url,
                                            userAgent = ua,
                                            mimeHint = mimeType,
                                            referer = Endpoints.WAREHOUSE,
                                            onTick = { done, total, name -> postTick(done, total, name) }
                                        )
                                        dlPct = 100
                                        dlName = f.name
                                        dlUri = f.uri
                                        dlMime = f.mime
                                        dlNote = "已保存到${f.where}"
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        // 页面已关闭，用户看不到，也不用提示
                                    } catch (e: Exception) {
                                        val msg = e.message?.take(60) ?: "下载失败"
                                        dlPct = -1
                                        dlName = ""
                                        dlNote = ""
                                        toast(c, "下载失败：$msg")
                                        // 挑战页被识别出来时刷新一次，cookie 重算，用户再点即可
                                        if (msg.contains("校验已过期")) reload()
                                    }
                                }
                            }

                            loadUrl(Endpoints.WAREHOUSE)
                            holder[0] = this
                        }
                    },
                    update = { /* 页面状态由 WebView 自己维护，Compose 不需要回写 */ }
                )
            }
        }
    }
}

/**
 * 下载进度 / 结果条。
 *
 * 下载中显示百分比，完成后换成「已保存到下载 · 打开」，不自动消失 ——
 * 用户经常下完就想立刻打开看一眼，留个按钮比让他去文件管理器里翻更省事。
 */
@Composable
private fun DownloadBar(
    name: String,
    pct: Int,
    done: Long,
    total: Long,
    note: String,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name.ifBlank { "文件" },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        when {
                            note.isNotBlank() -> "$note · ${humanSize(done)}"
                            total > 0 -> "${humanSize(done)} / ${humanSize(total)}"
                            else -> "已下载 ${humanSize(done)}"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (note.isNotBlank()) {
                    TextButton(onClick = onOpen) { Text("打开", fontSize = 13.sp) }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "关闭",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Text("$pct%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (note.isBlank()) {
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        }
    }
}

/** 把系统文件选择的结果摊平成 Uri 数组：多选走 clipData，单选走 data */
private fun collectUris(result: ActivityResult): Array<Uri>? {
    if (result.resultCode != android.app.Activity.RESULT_OK) return null
    val data = result.data ?: return null
    val clip = data.clipData
    if (clip != null && clip.itemCount > 0) {
        return Array(clip.itemCount) { clip.getItemAt(it).uri }
    }
    return data.data?.let { arrayOf(it) }
}

private data class SavedFile(val uri: Uri, val name: String, val where: String, val mime: String)

private class DownloadFailed(message: String) : Exception(message)

/**
 * 在 App 进程里下载。
 *
 * 与 v1.21.0 的区别：不再经过 DownloadManager，就为了三件事能自己说了算 ——
 * 带对 cookie、拿到真实文件名、识别出「下回来的是挑战页」而不是闷头存个假文件。
 */
private suspend fun downloadFile(
    ctx: Context,
    webView: WebView,
    url: String,
    userAgent: String?,
    mimeHint: String?,
    referer: String,
    onTick: (Long, Long, String) -> Unit
): SavedFile = withContext(Dispatchers.IO) {
    val cookie = pageCookie(webView, url)
    val ua = userAgent?.takeIf { it.isNotBlank() } ?: "Mozilla/5.0 (Linux; Android 13) Mobile"

    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 20_000
        readTimeout = 90_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", ua)
        if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
        setRequestProperty("Referer", referer)
        setRequestProperty("Accept", "*/*")
        // 别让中间层缓存挑战页
        setRequestProperty("Cache-Control", "no-cache")
    }

    try {
        val code = conn.responseCode
        if (code !in 200..299) throw DownloadFailed("服务器返回 HTTP $code")

        val ctype = conn.contentType?.substringBefore(';')?.trim().orEmpty()
        val disposition = conn.getHeaderField("Content-Disposition")
        val length = conn.contentLengthLong

        // 挑战页：text/html 且不是附件。绝不能把它当文件存下去
        if ((ctype.startsWith("text/html") || ctype.isBlank()) && disposition.isNullOrBlank()) {
            throw DownloadFailed("站点校验已过期，正在刷新页面，请再点一次下载")
        }

        val name = fileNameFrom(disposition)
            ?: lookupRemoteName(Uri.parse(url).getQueryParameter("id"), cookie, ua)
            ?: URLUtil.guessFileName(url, disposition, ctype)
                .takeIf { it.isNotBlank() && !it.startsWith("download.") }
            ?: "安心仓文件_${System.currentTimeMillis()}"

        val mime = ctype.ifBlank { mimeHint?.takeIf { it.isNotBlank() } ?: "application/octet-stream" }
        val display = safeFileName(name)

        onTick(0L, length, display)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToDownloads(ctx, conn, display, mime, length, onTick)
        } else {
            saveToAppDir(ctx, conn, display, mime, length, onTick)
        }
    } finally {
        runCatching { conn.disconnect() }
    }
}

/** Android 10+：写系统「下载」目录，不需要任何权限 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private fun saveToDownloads(
    ctx: Context,
    conn: HttpURLConnection,
    display: String,
    mime: String,
    total: Long,
    onTick: (Long, Long, String) -> Unit
): SavedFile {
    val resolver = ctx.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, display)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw DownloadFailed("系统下载库拒绝写入")

    try {
        val out = resolver.openOutputStream(uri) ?: throw DownloadFailed("无法写入文件")
        out.use { copyWithProgress(conn, it, total, display, onTick) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } catch (e: Exception) {
        // 半截文件不要留在下载目录里，否则用户会以为下载成功了
        runCatching { resolver.delete(uri, null, null) }
        // 用户中途退出页面时协程被取消，这不是失败，别弹提示
        if (e is kotlinx.coroutines.CancellationException) throw e
        throw if (e is DownloadFailed) e else DownloadFailed(e.message ?: "写入失败")
    }

    val realName = runCatching {
        resolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else display }
    }.getOrNull() ?: display

    return SavedFile(uri, realName, "系统下载目录", mime)
}

/** Android 9 及以下：公共目录要权限，索性落到应用专属目录，再从 FileProvider 打开 */
private fun saveToAppDir(
    ctx: Context,
    conn: HttpURLConnection,
    display: String,
    mime: String,
    total: Long,
    onTick: (Long, Long, String) -> Unit
): SavedFile {
    val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: File(ctx.filesDir, "downloads").apply { mkdirs() }
    val file = uniqueFile(dir, display)
    try {
        file.outputStream().use { copyWithProgress(conn, it, total, file.name, onTick) }
    } catch (e: Exception) {
        runCatching { file.delete() }
        if (e is kotlinx.coroutines.CancellationException) throw e
        throw DownloadFailed(e.message ?: "写入失败")
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    return SavedFile(uri, file.name, "应用目录 Download", mime)
}

private fun copyWithProgress(
    conn: HttpURLConnection,
    out: java.io.OutputStream,
    total: Long,
    name: String,
    onTick: (Long, Long, String) -> Unit
) {
    val buf = ByteArray(64 * 1024)
    var done = 0L
    var last = 0L
    conn.inputStream.use { input ->
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            // 每 128KB 回报一次，别把主线程刷爆
            if (done - last >= 128 * 1024) {
                last = done
                onTick(done, total, name)
            }
        }
    }
    out.flush()
    if (done == 0L) throw IOException("服务器返回了空文件")
    onTick(done, total, name)
}

/**
 * 取当前页面能读到的 cookie，并与 CookieManager 合并。
 *
 * 为什么优先 `document.cookie`：站点的 `__test` 是 `aes.js` 在渲染进程里算出来、
 * 用 JS 直接写的，`document.cookie` 读到的就是刚刚生效的那一份；
 * CookieManager 有时要等 flush 才同步，拿它单干偶尔会慢一拍。
 */
private suspend fun pageCookie(webView: WebView, url: String): String {
    val fromPage = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<String> { cont ->
            val done = { s: String -> if (cont.isActive) cont.resume(s) }
            runCatching {
                webView.evaluateJavascript("document.cookie") { raw -> done(decodeJsString(raw)) }
            }.onFailure { done("") }
        }
    }
    val stored = CookieManager.getInstance().getCookie(url).orEmpty()
    return mergeCookies(fromPage, stored)
}

/** evaluateJavascript 回来的是 JSON 字符串字面量，交给 JSONObject 去解转义 */
private fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    return runCatching { JSONObject("{\"v\":$raw}").optString("v") }.getOrDefault("")
}

private fun mergeCookies(primary: String, secondary: String): String {
    val map = LinkedHashMap<String, String>()
    listOf(primary, secondary).forEach { src ->
        src.split(';').forEach { part ->
            val kv = part.trim()
            val i = kv.indexOf('=')
            if (i <= 0) return@forEach
            val k = kv.substring(0, i).trim()
            if (!map.containsKey(k)) map[k] = kv.substring(i + 1).trim()
        }
    }
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

/**
 * 从 `Content-Disposition` 取文件名。
 *
 * 服务端给的是 `filename="file.pdf"; filename*=UTF-8''%E5%85%A5...pdf`，
 * `filename*` 才是带中文的那个，优先用它；只有 `filename` 时，
 * HttpURLConnection 按 ISO-8859-1 解的，中文要按字节还原一次。
 */
internal fun fileNameFrom(disposition: String?): String? {
    if (disposition.isNullOrBlank()) return null

    val star = Regex("""filename\*\s*=\s*([^']*)''([^;]+)""", RegexOption.IGNORE_CASE).find(disposition)
    if (star != null) {
        val charset = star.groupValues[1].ifBlank { "UTF-8" }
        val raw = star.groupValues[2].trim().trim('"')
        val decoded = runCatching { URLDecoder.decode(raw, charset) }.getOrNull()
        if (!decoded.isNullOrBlank()) return decoded
    }

    val plain = Regex("""filename\s*=\s*"([^"]*)"|filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
        .find(disposition) ?: return null
    val raw = plain.groupValues[1].ifBlank { plain.groupValues[2] }.trim()
    if (raw.isBlank()) return null
    // 只有非 ASCII 才需要还原，纯英文两种解法结果一样
    return runCatching {
        String(raw.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
    }.getOrDefault(raw)
}

/**
 * 兜底：从站点的列表接口按 id 反查原始文件名。
 *
 * `download.php?id=14` 本身不带名字，万一服务端哪天不发 `Content-Disposition`，
 * 还能靠列表里的 `orig_name` 补上，总比存成 `download.php` 强。
 */
private fun lookupRemoteName(id: String?, cookie: String, ua: String): String? {
    if (id.isNullOrBlank()) return null
    val base = Endpoints.WAREHOUSE.trimEnd('/')
    val conn = runCatching {
        (URL("$base/api/files.php?a=list").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", ua)
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            setRequestProperty("Referer", Endpoints.WAREHOUSE)
        }
    }.getOrNull() ?: return null

    return try {
        if (conn.responseCode !in 200..299) return null
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val arr = JSONObject(text).optJSONArray("data") ?: return null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                val n = o.optString("orig_name")
                if (n.isNotBlank()) return n
            }
        }
        null
    } catch (e: Exception) {
        null
    } finally {
        runCatching { conn.disconnect() }
    }
}

/** 重名时加 (1)、(2)，别把已有文件覆盖掉 */
private fun uniqueFile(dir: File, name: String): File {
    var f = File(dir, name)
    if (!f.exists()) return f
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    var i = 1
    while (f.exists()) {
        f = File(dir, "$stem($i)$ext")
        i++
    }
    return f
}

/** 文件名只保留常见安全字符，避免路径穿越和系统拒绝写入 */
internal fun safeFileName(raw: String): String {
    val cleaned = raw.replace(Regex("""[\\/:*?"<>|\r\n\t]"""), "_").trim().trim('.')
    val name = cleaned.ifBlank { "安心仓文件_${System.currentTimeMillis()}" }
    return if (name.length <= 80) name else {
        val dot = name.lastIndexOf('.')
        if (dot > 0 && name.length - dot <= 10) {
            name.take(70) + name.substring(dot)
        } else {
            name.take(80)
        }
    }
}

private fun humanSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.0f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
}

private fun openFile(ctx: Context, uri: Uri, mime: String) {
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime.ifBlank { "application/octet-stream" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        toast(ctx, "没有能打开这个文件的应用")
    }
}

private fun toast(ctx: Context, msg: String) {
    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}
