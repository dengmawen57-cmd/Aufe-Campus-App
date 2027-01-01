package cn.aufe.campus.zx

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class ZxException(val code: Int, override val message: String) : Exception(message)

/** 分享页在 init 时返回的应用信息（名称、简介、欢迎语） */
data class ZxProfile(
    val name: String,
    val intro: String,
    val welcomeText: String
)

/**
 * 安财小智客户端（v1.16.0，从独立版迁入校园通）。
 *
 * ## 接口事实（2026-11-24 抓包确认）
 *
 * - `GET  /api/core/chat/outLink/init?chatId=&shareId=&outLinkUid=`
 *   → 应用名 / 简介 / 欢迎语，顺带验证 shareId 是否还有效；
 * - `POST /api/v2/chat/completions`，body 走 SSE 流：
 *   - `event: answer`        逐字增量，`choices[0].delta.content`；
 *   - `event: flowNodeStatus` 工作流节点（问题重写 / 知识库检索 / AI 对话）；
 *   - `event: flowNodeResponse` 节点结果，含检索耗时；
 *   - `event: workflowDuration` 总耗时；
 *   - `data: [DONE]` 结束。
 *
 * 两条接口都**免登录**，靠 shareId + outLinkUid 识别访客。
 *
 * ## 证书
 *
 * 站点在 8080 端口，证书由校内 CA 签发，系统信任库没有。策略：先用系统信任库
 * 严格校验；只有判定为证书问题、且用户开着「证书兼容模式」时，才用放宽校验的
 * 客户端重试一次，且主机名必须等于配置的域名。
 */
class ZxApi(private val context: Context) {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val base: String get() = ZxPrefs.baseUrl(context)

    private val host: String =
        runCatching { base.toHttpUrlOrNull()?.host }.getOrNull().orEmpty()

    private val strict: OkHttpClient by lazy { client(relaxed = false) }
    private val relaxed: OkHttpClient by lazy { client(relaxed = true) }

    /** 本次进程内是否已降级到兼容证书模式（界面用来提示"证书是自签的"） */
    @Volatile
    var usedRelaxedTls: Boolean = false
        private set

    // ------------------------------------------------------------------ 网络

    private fun client(relaxed: Boolean): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
        if (relaxed) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
            b.sslSocketFactory(ctx.socketFactory, tm)
            if (host.isNotBlank()) b.hostnameVerifier { h, _ -> h.equals(host, ignoreCase = true) }
        }
        return b.build()
    }

    private fun <T> withTls(block: (OkHttpClient) -> T): T {
        if (usedRelaxedTls) return block(relaxed)
        return try {
            block(strict)
        } catch (e: IOException) {
            if (ZxPrefs.allowInsecureTls(context) && isCertError(e)) {
                val r = block(relaxed)
                usedRelaxedTls = true
                r
            } else {
                throw e
            }
        }
    }

    private fun isCertError(t: Throwable?): Boolean {
        var c = t
        var guard = 0
        while (c != null && guard++ < 8) {
            if (c is CertificateException || c is SSLHandshakeException) return true
            val m = c.message.orEmpty().lowercase()
            if (c is SSLException && (m.contains("cert") || m.contains("trust") || m.contains("handshake"))) return true
            if (m.contains("trust anchor") || m.contains("certpath") ||
                m.contains("hostname") || m.contains("certificate")
            ) return true
            c = c.cause
        }
        return false
    }

    /** 把异常翻成"看一眼就知道下一步做什么"的一句话 */
    private fun describe(e: Throwable): String {
        var c: Throwable = e
        var guard = 0
        while (c.cause != null && c.cause !== c && guard++ < 8) c = c.cause!!
        fun line(s: String?) = s.orEmpty().replace('\n', ' ').trim().take(120)
        return when (c) {
            is UnknownHostException -> "域名解析失败，请确认已连接校园网或学校 VPN"
            is SocketTimeoutException -> "连接超时，8080 端口通常只在校内网开放"
            is ConnectException -> "无法连接服务器，端口可能未对外开放"
            is SSLHandshakeException -> "HTTPS 证书校验未通过（校内证书需兼容模式）"
            is SSLException -> "TLS 握手失败：${line(c.message)}"
            is SocketException -> "网络连接被中断：${line(c.message)}"
            else -> "${c.javaClass.simpleName}：${line(c.message)}"
        }
    }

    // ------------------------------------------------------------------ init

    /** 拉应用信息，同时验证 shareId 是否还有效 */
    suspend fun profile(chatId: String): ZxProfile = withContext(Dispatchers.IO) {
        val hp = base.toHttpUrlOrNull() ?: throw ZxException(-1, "服务器地址格式不正确")
        val u = hp.newBuilder()
            .addPathSegments("api/core/chat/outLink/init")
            .addQueryParameter("chatId", chatId)
            .addQueryParameter("shareId", ZxPrefs.shareId(context))
            .addQueryParameter("outLinkUid", ZxPrefs.uid(context))
            .build()

        val req = Request.Builder()
            .url(u)
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()

        val text = try {
            withTls { c ->
                c.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw ZxException(resp.code, prettyError(body, resp.code))
                    body
                }
            }
        } catch (e: IOException) {
            throw ZxException(-2, describe(e))
        }

        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: throw ZxException(-3, "服务器返回了无法识别的内容")
        val code = root.optInt("code", -1)
        if (code != 200) {
            throw ZxException(code, root.optString("message").ifBlank { "初始化失败（$code）" })
        }
        val data = root.optJSONObject("data") ?: JSONObject()
        val app = data.optJSONObject("app") ?: JSONObject()
        val cfg = app.optJSONObject("chatConfig") ?: JSONObject()
        ZxProfile(
            name = app.optString("name").ifBlank { "安财小智" },
            intro = app.optString("intro"),
            welcomeText = cfg.optString("welcomeText")
        )
    }

    // ------------------------------------------------------------------ chat

    /**
     * 流式对话。[history] 是**本轮之前**的全部消息，[prompt] 是这次提问。
     * 服务端要求把新问题也追加进 messages，所以在 [buildPayload] 里一并写入。
     */
    suspend fun streamChat(
        chatId: String,
        history: List<Pair<String, String>>,
        prompt: String,
        onStatus: (String) -> Unit,
        onDelta: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val payload = buildPayload(
            chatId = chatId,
            history = history,
            prompt = prompt,
            shareId = ZxPrefs.shareId(context),
            uid = ZxPrefs.uid(context)
        )
        val req = Request.Builder()
            .url("$base/api/v2/chat/completions")
            .header("Accept", "text/event-stream")
            .header("Content-Type", "application/json")
            .header("x-fastgpt-stream-resume", "1")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        var call: okhttp3.Call? = null
        val hook = currentCoroutineContext()[Job]?.invokeOnCompletion { call?.cancel() }
        try {
            withTls { c ->
                val real = c.newCall(req)
                call = real
                real.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        throw ZxException(resp.code, prettyError(body, resp.code))
                    }
                    val source = resp.body?.source() ?: throw ZxException(-1, "响应为空")
                    val parser = SseParser { ev, data -> handleEvent(ev, data, onStatus, onDelta) }
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (!parser.feed(line)) break
                    }
                    parser.end()
                }
            }
        } catch (e: IOException) {
            if (call?.isCanceled() == true) throw CancellationException("cancelled")
            throw ZxException(-2, describe(e))
        } finally {
            hook?.dispose()
        }
    }

    private fun handleEvent(
        event: String,
        raw: String,
        onStatus: (String) -> Unit,
        onDelta: (String) -> Unit
    ) {
        if (raw.isEmpty() || raw == "[DONE]") return
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return

        when (event) {
            "answer", "" -> {
                val choices = o.optJSONArray("choices") ?: return
                val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: return
                val content = delta.optString("content")
                if (content.isNotEmpty() && content != "null") onDelta(content)
                val err = o.optString("statusText")
                if (o.optInt("code", 200) != 200 && err.isNotBlank()) {
                    throw ZxException(o.optInt("code"), err)
                }
            }

            "flowNodeStatus" -> {
                if (o.optString("status") == "running") {
                    onStatus(mapStatus(o.optString("name")))
                }
            }

            "error" -> {
                val msg = o.optString("message").ifBlank { o.optString("statusText") }
                throw ZxException(o.optInt("code", -1), msg.ifBlank { "生成失败，请重试" })
            }
        }
    }

    private fun mapStatus(node: String): String {
        val cjk = Regex("[\\u4e00-\\u9fa5]")
        return when {
            node.contains("重写") || node.contains("改写") || node.contains("优化") -> "正在理解你的问题"
            node.contains("搜索") || node.contains("知识库") || node.contains("检索") -> "正在检索知识库"
            node.contains("对话") || node.contains("回答") || node.contains("生成") -> "正在生成回答"
            node.isBlank() -> "正在思考"
            cjk.containsMatchIn(node) -> "正在执行：$node"
            else -> "正在处理"
        }
    }

    private fun prettyError(body: String, httpCode: Int): String {
        val parsed = runCatching { JSONObject(body) }.getOrNull()
        if (parsed != null) {
            val m = parsed.optString("message")
            if (m.isNotBlank()) return m
            val st = parsed.optString("statusText")
            if (st.isNotBlank()) return st
        }
        return when (httpCode) {
            401, 403 -> "无权访问该分享（分享 ID 可能已失效）"
            404 -> "接口不存在，请检查服务器地址"
            502, 503, 504 -> "服务暂时不可用，请稍后再试"
            else -> "请求失败（HTTP $httpCode）"
        }
    }

    companion object {

        /**
         * 组装 `/api/v2/chat/completions` 的请求体，字段与网页端逐一对齐。
         * 抽成纯函数是为了能在 JVM 上直接断言（见 ZxTest）。
         */
        fun buildPayload(
            chatId: String,
            history: List<Pair<String, String>>,
            prompt: String,
            shareId: String,
            uid: String
        ): JSONObject {
            val arr = JSONArray()
            history.forEach { (role, content) ->
                arr.put(
                    JSONObject()
                        .put("dataId", ZxIds.nano(24))
                        .put("hideInUI", false)
                        .put("role", role)
                        .put("content", content)
                )
            }
            arr.put(
                JSONObject()
                    .put("dataId", ZxIds.nano(24))
                    .put("hideInUI", false)
                    .put("role", "user")
                    .put("content", prompt)
            )

            return JSONObject()
                .put("messages", arr)
                .put("variables", JSONObject().put("cTime", nowText()))
                .put("responseChatItemId", ZxIds.nano(24))
                .put("chatId", chatId)
                .put("shareId", shareId)
                .put("outLinkUid", uid)
                .put("retainDatasetCite", false)
                .put("showSkillReferences", false)
                .put("detail", true)
                .put("stream", true)
        }

        fun nowText(): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss EEEE", Locale.ENGLISH).format(Date())
    }
}

/**
 * 极简 SSE 行解析器（与独立版同一份实现）。
 * 输入是服务端逐行下发的文本，输出组装好的 (event, data)。
 */
class SseParser(private val sink: (event: String, data: String) -> Unit) {

    private var event = ""
    private val data = StringBuilder()

    /** 返回 false 表示收到 `[DONE]`，调用方应停止读取 */
    fun feed(line: String): Boolean {
        when {
            line.isEmpty() -> flush()
            line.startsWith(":") -> Unit
            line.startsWith("event:") -> event = line.substring(6).trim()
            line.startsWith("data:") -> {
                val v = line.substring(5).let { if (it.startsWith(" ")) it.substring(1) else it }
                if (v == "[DONE]") {
                    data.setLength(0)
                    return false
                }
                if (data.isNotEmpty()) data.append('\n')
                data.append(v)
            }
            line.startsWith("{") -> {
                data.setLength(0)
                data.append(line)
            }
        }
        return true
    }

    /** 流结束时补齐最后一个未以空行结尾的事件 */
    fun end() = flush()

    private fun flush() {
        if (data.isEmpty()) {
            event = ""
            return
        }
        val payload = data.toString()
        data.setLength(0)
        val ev = event
        event = ""
        sink(ev, payload)
    }
}
