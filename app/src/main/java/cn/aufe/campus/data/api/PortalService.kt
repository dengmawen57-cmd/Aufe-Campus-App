package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.UniResponse
import cn.aufe.campus.data.net.AufeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * 泛微 e-cology 门户（`all.aufe.edu.cn`）的会话与通用请求。
 *
 * 门户和校园通原本接的那套接口不是一回事：那边是 CAS 票据 + JSON，
 * 这边是泛微自己的 `ecology_JSessionid`，必须先走一遍
 * `uaap CAS → wui/cas-entrance → wui/index.html` 的 SSO 跳转把它种下来，
 * 之后所有 `/api/...` 才认。
 *
 * 跳转有一个硬性约束：Location 里给的是 `all.aufe.edu.cn`，
 * 校内直连不通，必须逐跳改写成 WebVPN 的短横域名
 * （`all-aufe-edu-cn-s.vpn2.aufe.edu.cn:8118`）再发。
 * 所以这里用不跟随重定向的请求手动跟，不能让 OkHttp 自己跳。
 */
class PortalService(private val client: AufeClient) {

    @Volatile
    private var hrmResourceID: String? = null

    /** VPN 拦截冷却截止时间（毫秒），0 表示无冷却 */
    @Volatile
    private var interceptedUntil: Long = 0L

    private val sessionLock = Mutex()
    private var sessionInFlight: CompletableDeferred<String>? = null

    /** 门户请求客户端（同一 cookieJar，cookie 自动带） */
    fun simpleClient(): PortalHttp = PortalHttp(client)

    /**
     * 门户会话只建立一次：并发调用共享同一次 SSO；失败不缓存。
     *
     * 返回 `hrmResourceID`，门户的列表/表单接口都要拿它当 `hrmResourceID` 参数。
     */
    suspend fun ensureSession(): String {
        hrmResourceID?.let { return it }
        if (System.currentTimeMillis() < interceptedUntil) {
            throw PortalFailure.ParseError("学校 VPN 暂时拦截了门户请求，请彻底退出 App 后重新打开再试")
        }
        val (pending, owner) = sessionLock.withLock {
            val current = sessionInFlight
            if (current != null) {
                current to false
            } else {
                val created = CompletableDeferred<String>()
                sessionInFlight = created
                created to true
            }
        }
        if (!owner) return pending.await()
        return try {
            val uid = establishSession()
            pending.complete(uid)
            uid
        } catch (e: Throwable) {
            pending.completeExceptionally(
                if (e is CancellationException) IOException("门户会话建立已取消") else e
            )
            throw e
        } finally {
            withContext(NonCancellable) {
                sessionLock.withLock { sessionInFlight = null }
            }
        }
    }

    private suspend fun establishSession(): String = withContext(Dispatchers.IO) {
        var next = SSO_ENTRY_URL
        for (hop in 0 until MAX_REDIRECTS) {
            val target = followSsoHop(next) ?: break
            next = target
        }

        // 门户首页加载时会先拉一次网页代理配置；结果不用，失败也不影响后续
        runCatching {
            simpleClient().get("$BASE_URL/sf-webproxy/api/vpn-config", apiHeaders()).toReply()
        }

        val reply = simpleClient().post(apiURL(PATH_HPDATA), HPDATA_FORM, apiHeaders()).toReply()
        if (reply.code == 404 && reply.errorHeader == "securityIntercept") {
            interceptedUntil = System.currentTimeMillis() + INTERCEPT_COOLDOWN_MILLIS
            throw PortalFailure.ParseError("学校 VPN 拦截了门户请求。请彻底退出 App 后重新打开再试")
        }
        val hpinfo = parseObject(reply.body).optJSONObject("hpinfo")
        val uid = jsonText(hpinfo?.opt("userid"))?.takeIf { it.isNotBlank() }
            ?: throw PortalFailure.SessionExpired
        hrmResourceID = uid
        interceptedUntil = 0L
        uid
    }

    /** 单跳：只有 301..308 且带 Location 才继续，返回改写后的下一跳地址 */
    private fun followSsoHop(url: String): String? {
        return client.getNoRedirect(url).use { response ->
            if (response.code !in 301..308) return@use null
            val location = response.header("Location") ?: return@use null
            val resolved = response.request.url.resolve(location) ?: return@use null
            vpnUrl(resolved.toString())
        }
    }

    /** `all.aufe.edu.cn` → `all-aufe-edu-cn-s.vpn2.aufe.edu.cn:8118` */
    private fun vpnUrl(raw: String): String {
        val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return raw
        val host = uri.host?.lowercase() ?: return raw
        if (!host.endsWith("aufe.edu.cn") || host.endsWith("vpn2.aufe.edu.cn")) return raw
        val path = uri.rawPath.orEmpty().ifBlank { "/" }
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "http://${host.replace('.', '-')}.vpn2.aufe.edu.cn:8118$path$query"
    }

    fun clearCachedSession() {
        hrmResourceID = null
    }

    fun apiURL(path: String): String = apiURL(path, emptyMap())

    /**
     * 门户的 `api` 路径必须带 `sf_request_type=fetch`，否则拿到的是整页 HTML 而不是 JSON。
     * 参数顺序不动，只把 `sf_request_type` 追加到最后去重 —— 服务端对重复项取第一个。
     */
    fun apiURL(path: String, query: Map<String, String>): String = buildApiUrl(path, query)

    fun apiHeaders(
        refererPath: String = "/spa/portal/static/index.html",
        includeXRequestedWith: Boolean = true,
    ): Map<String, String> {
        val headers = mutableMapOf("Referer" to "$BASE_URL$refererPath")
        if (includeXRequestedWith) headers["X-Requested-With"] = "XMLHttpRequest"
        return headers
    }

    /** 会话失效时清掉缓存的 hrmResourceID，异常继续向上抛 */
    suspend fun <T> resettingSession(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: PortalFailure) {
            if (e is PortalFailure.SessionExpired) hrmResourceID = null
            throw e
        }
    }

    /** 统一把异常转成界面可直接显示的结果；只记步骤名，不记内容 */
    suspend fun <T> portalCall(step: String, block: suspend () -> T): UniResponse<T> =
        withContext(Dispatchers.IO) {
            try {
                UniResponse.success<T>(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UniResponse.failure<T>(
                    error = portalMessage(e),
                    retryable = e !is PortalFailure.SessionExpired && e !is PortalFailure.NoSession,
                )
            }
        }

    private fun portalMessage(e: Exception): String = when (e) {
        is PortalFailure -> e.message ?: "加载失败，请稍后重试"
        is IOException -> "网络连接异常，请检查网络后重试"
        else -> "加载失败，请稍后重试"
    }

    companion object {
        const val VPN_HOST = "all-aufe-edu-cn-s.vpn2.aufe.edu.cn"
        private const val VPN_PORT = 8118
        const val BASE_URL = "http://$VPN_HOST:$VPN_PORT"

        private const val SSO_ENTRY_URL =
            "http://uaap-aufe-edu-cn.vpn2.aufe.edu.cn:8118/cas/login?service=" +
                "http%3A%2F%2Fall.aufe.edu.cn%2Fwui%2Fcas-entrance.jsp%3Fpath%3D" +
                "https%253A%252F%252Fall.aufe.edu.cn%252Fwui%252Findex.html%2523%252Fmain%26ssoType%3DCAS"

        internal fun buildApiUrl(path: String, query: Map<String, String> = emptyMap()): String {
            val params = LinkedHashMap<String, String>()
            query.forEach { (k, v) -> if (k != "sf_request_type") params[k] = v }
            params["sf_request_type"] = "fetch"
            val qs = params.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
            return "$BASE_URL$path?$qs"
        }

        private const val MAX_REDIRECTS = 10
        private const val INTERCEPT_COOLDOWN_MILLIS = 180_000L
        private const val PATH_HPDATA = "/api/portal/homepage/hpdata"

        private val HPDATA_FORM = mapOf(
            "hpid" to "38522",
            "subCompanyId" to "21",
            "menuIds" to "-665,-1001",
            "menuPathIds" to "-665,-1001",
            "isSetting" to "false",
            "isfromportal" to "1",
            "isfromhp" to "0",
        )
    }
}

/** 门户内部失败；message 即界面文案 */
sealed class PortalFailure(message: String) : Exception(message) {
    object SessionExpired : PortalFailure("门户会话已失效，请重新登录")
    object NoSession : PortalFailure("请先登录")
    object EmptyResponse : PortalFailure("门户没有返回数据")
    class ParseError(message: String) : PortalFailure(message)
}

/** 门户响应：状态码 + 泛微的 Errormsg 头 + 原始字节 */
class Reply(val code: Int, val errorHeader: String?, val body: ByteArray)

/** Support 那批扩展函数是照着 `.toReply()` 写的，这里让它原样成立 */
fun Reply.toReply(): Reply = this

/**
 * 门户请求客户端。
 *
 * 只提供一站式真正用到的三种形态（GET / 表单 POST / 单文件 multipart），
 * cookie 由 AufeClient 的 cookieJar 统一管理，不需要在这里操心。
 */
class PortalHttp(private val client: AufeClient) {

    fun get(url: String, headers: Map<String, String> = emptyMap()): Reply =
        client.get(url, headers).use { r ->
            Reply(r.code, r.header("Errormsg"), r.body?.bytes() ?: ByteArray(0))
        }

    fun post(
        url: String,
        formData: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
    ): Reply = client.postForm(url, formData, headers).use { r ->
        Reply(r.code, r.header("Errormsg"), r.body?.bytes() ?: ByteArray(0))
    }

    fun postMultipart(
        url: String,
        fields: Map<String, String>,
        filePartName: String,
        fileName: String,
        fileBytes: ByteArray,
        fileMimeType: String,
        headers: Map<String, String> = emptyMap(),
    ): Reply {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            fields.forEach { (k, v) -> addFormDataPart(k, v) }
            addFormDataPart(
                filePartName,
                fileName,
                fileBytes.toRequestBody(fileMimeType.toMediaTypeOrNull())
            )
        }.build()
        val builder = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> builder.header(k, v) }
        builder.header("User-Agent", client.userAgent)
        return client.okHttp.newCall(builder.build()).execute().use { r ->
            Reply(r.code, r.header("Errormsg"), r.body?.bytes() ?: ByteArray(0))
        }
    }
}

/** 门户响应按 JSON 解析；拿到登录页时明确报会话失效，别让上层当成空数据 */
fun parseObject(bytes: ByteArray): JSONObject {
    if (bytes.isEmpty()) throw PortalFailure.EmptyResponse
    val text = String(bytes, Charsets.UTF_8)
    try {
        return JSONObject(text)
    } catch (_: Exception) {
    }
    val head = String(bytes, 0, minOf(512, bytes.size), Charsets.UTF_8).lowercase()
    if (head.contains("<html") || head.contains("login_auth.csp") || head.contains("svpn_name")) {
        throw PortalFailure.SessionExpired
    }
    throw PortalFailure.ParseError("门户响应格式异常")
}

internal fun jsonText(value: Any?): String? = when (value) {
    null, JSONObject.NULL -> null
    is String -> value
    is Number -> value.toString()
    else -> null
}
