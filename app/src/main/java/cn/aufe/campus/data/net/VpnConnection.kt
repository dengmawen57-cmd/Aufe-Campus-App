package cn.aufe.campus.data.net

import cn.aufe.campus.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * OkHttp 双级登录（对齐 LoveACE 的 AUFEConnection）：
 * 1) EC(VPN) 登录：RSA 加密密码
 * 2) UAAP(CAS) 登录：DES 加密密码
 *
 * 与 AufeClient 共享同一个 PersistentCookieStore，登录后所有接口直接可用。
 *
 * ## v1.14.6：学校给 VPN 门户加了图形验证码
 *
 * 原来的实现是写死 `svpn_rand_code=""` 一次性提交，学校要求验证码之后这条路必然失败，
 * 而且失败响应里带 `20041 maybe attacked`，被误判成"登录过于频繁"，用户只看到
 * "登录过于频繁，学校网关已临时限制"，怎么等都没用。
 *
 * 现在按 LoveACE 的三段式走：
 *
 * ```
 * GET  /por/login_auth.csp?apiversion=1   → TwfID / RSA 公钥 / CSRF 码 / <RndImg>
 * GET  /por/rand_code.csp  (Cookie: TWFID=…)  → 验证码图片
 * POST /por/login_psw.csp?anti_replay=1&encrypt=1&type=cs
 * ```
 *
 * `<RndImg>1</RndImg>` 表示这一轮必须带验证码；代验证码的上下文**单次使用**，
 * 提交一次就作废（无论成功失败），超时 [CAPTCHA_TTL_MS] 也作废。
 */
class VpnConnection(
    private val userId: String,
    private val ecPassword: String,
    private val password: String,
    private val cookieStore: PersistentCookieStore
) {
    private val client: OkHttpClient = sharedClient(cookieStore)

    /**
     * CAS 登录专用客户端：**不跟随重定向**（v1.14.8 移植回 v1.14.6 的根因修复）。
     *
     * [Endpoints.UAAP_LOGIN_PAGE] 的 service 参数是内网直连地址
     * `http://jwcxk2.aufe.edu.cn/j_spring_cas_security_check`，公网不可达。
     * CAS 认证成功后会 302 过去，旧实现 followRedirects(true) 跟过去必然
     * ConnectException —— 2026-11-16 日志中的「上次恢复结果：NetworkError」
     * 「未找到 lt」即由此而来（本分支此前没有这个修复，静默重登在隔夜后必失败）。
     *
     * 认证的目的只是让 CAS 下发 CASTGC(TGT) Cookie，后续业务请求由 WebVPN 网关
     * 凭 TGT 自行换票，**不需要访问 service 回调**。成功判定只看 302 的
     * Location 是否带 ticket。
     */
    private val casClient: OkHttpClient = sharedClient(cookieStore).newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    var twfId: String? = null
        private set

    /**
     * 本次实例的 VPN 门户是否已登录成功。
     *
     * 登录失败重试时复用同一个实例，靠它跳过 EC —— 否则重试会重新拉验证码，
     * 用户会莫名其妙地"输对了还换一张图"。
     */
    @Volatile
    private var ecLogged = false

    /** EC 认证页解析结果（验证码上下文的一部分） */
    private class EcAuthPage(
        val twfId: String,
        val csrf: String,
        val rsaKey: String,
        val rsaExp: String,
        /** 服务端是否要求验证码 */
        val needCaptcha: Boolean
    )

    private class PendingCaptcha(val page: EcAuthPage, val createdAt: Long)

    /**
     * 步骤 1：VPN 门户登录。
     *
     * [captcha] 为 null：取认证页，若服务端要求验证码就返回 [EcLoginResult.NeedCaptcha]
     * （附图片），**不提交密码**；否则直接提交空验证码。
     *
     * [captcha] 非空：必须用上一次发图时保存的认证上下文提交；上下文缺失或过期时
     * 不提交，改为重新发一张图（不计失败）。
     */
    suspend fun ecLogin(captcha: String? = null): EcLoginResult = withContext(Dispatchers.IO) {
        runCatching { performEcLogin(captcha?.trim()?.takeIf { it.isNotEmpty() }) }
            .getOrElse { e ->
                AppLog.w("Vpn", "EC 登录异常：${e::class.simpleName}: ${e.message}")
                EcLoginResult.Failed(e.message ?: "VPN 登录异常")
            }
    }

    private fun performEcLogin(captcha: String?): EcLoginResult {
        if (captcha == null) {
            pendingCaptcha = null
            val page = fetchAuthPage()
            if (page.needCaptcha) {
                AppLog.i("Vpn", "门户要求验证码（RndImg=1）")
                return issueCaptcha(page)
            }
            val r = postEcLogin(page, "", codeSubmitted = false)
            // 认证页说不要验证码、提交后却要求 → 换一张新认证页再发图
            return if (r is EcLoginResult.NeedCaptcha) issueCaptcha(fetchAuthPage()) else r
        }

        // 上下文单次使用：取出即清空，成功失败都不复用
        val pending = pendingCaptcha
        pendingCaptcha = null
        if (pending == null || System.currentTimeMillis() - pending.createdAt > CAPTCHA_TTL_MS) {
            AppLog.i("Vpn", "验证码上下文缺失或已过期，重新发图")
            return issueCaptcha(fetchAuthPage())
        }
        val r = postEcLogin(pending.page, captcha, codeSubmitted = true)
        return if (r is EcLoginResult.NeedCaptcha) issueCaptcha(fetchAuthPage(), wrong = r.wrong) else r
    }

    /** GET 认证页并解析 */
    private fun fetchAuthPage(): EcAuthPage {
        val body = getText(Endpoints.VPN_AUTH)
        val twf = Regex("<TwfID>(.*?)</TwfID>").find(body)?.groupValues?.get(1)
            ?: throw Exception("未找到 TwfID（VPN 门户结构可能已改版）")
        val rsaKey = Regex("<RSA_ENCRYPT_KEY>(.*?)</RSA_ENCRYPT_KEY>").find(body)?.groupValues?.get(1)
            ?: throw Exception("未找到 RSA 公钥")
        val rsaExp = Regex("<RSA_ENCRYPT_EXP>(.*?)</RSA_ENCRYPT_EXP>").find(body)?.groupValues?.get(1)
            ?: throw Exception("未找到 RSA 指数")
        val csrf = Regex("<CSRF_RAND_CODE>(.*?)</CSRF_RAND_CODE>").find(body)?.groupValues?.get(1)
            ?: throw Exception("未找到 CSRF 码")
        val rndImg = Regex("<RndImg>(.*?)</RndImg>").find(body)?.groupValues?.get(1)?.trim() == "1"
        twfId = twf
        syncTwfId(twf)
        return EcAuthPage(twf, csrf, rsaKey, rsaExp, rndImg)
    }

    /**
     * 把认证页给出的 TwfID 同步进 CookieJar，**并清掉其它桶里的旧 TWFID**。
     *
     * 这一步是 v1.14.7 修"验证码输对了还给新图"的关键：
     *
     * OkHttp 的 BridgeInterceptor 会用 cookieJar 的结果**覆盖**请求上手工写的
     * `Cookie` 头（`header()` 是替换而非追加）。所以
     * `Request.header("Cookie", "TWFID=…")` 其实起不到任何作用——只要 cookieJar
     * 里留着上一轮的 TWFID，取验证码图、提交密码全部落在**旧会话**上。
     * 验证码是绑在会话上的，会话对不上，服务端只会告诉你"验证码错了"，
     * 再发一张新图，如此循环，用户永远登不进去。
     */
    private fun syncTwfId(twf: String) {
        runCatching { cookieStore.overwriteGlobalCookie("TWFID", twf) }
            .onFailure { AppLog.w("Vpn", "同步 TWFID 失败：${it.message}") }
    }

    /** 为该认证页取验证码图片，并保存单次使用的上下文 */
    private fun issueCaptcha(page: EcAuthPage, wrong: Boolean = false): EcLoginResult {
        val image = fetchCaptchaImage(page.twfId)
        if (image == null || image.isEmpty()) {
            return EcLoginResult.Failed("验证码图片加载失败，请重试")
        }
        pendingCaptcha = PendingCaptcha(page, System.currentTimeMillis())
        return EcLoginResult.NeedCaptcha(image, wrong)
    }

    /**
     * GET /por/rand_code.csp。
     * 必须显式带与认证页同一个 TWFID 的 Cookie —— 图片是绑在这个会话上的，
     * 换了 TWFID 提交时就会判验证码错误。
     */
    private fun fetchCaptchaImage(twfId: String): ByteArray? = runCatching {
        val resp = client.newCall(
            Request.Builder()
                .url("${Endpoints.VPN_BASE}/por/rand_code.csp")
                .header("Cookie", "TWFID=$twfId")
                .get()
                .build()
        ).execute()
        val bytes = resp.body?.bytes()
        val code = resp.code
        resp.close()
        AppLog.i("Vpn", "验证码图片 ${bytes?.size ?: 0} 字节（HTTP $code）")
        bytes?.takeIf { it.isNotEmpty() }
    }.getOrElse {
        AppLog.w("Vpn", "验证码图片获取失败：${it.message}")
        null
    }

    private fun postEcLogin(page: EcAuthPage, captcha: String, codeSubmitted: Boolean): EcLoginResult {
        val encrypted = VpnCrypto.rsaEncrypt("${ecPassword}_${page.csrf}", page.rsaKey, page.rsaExp)
        // 提交前再同步一次：取图与提交必须落在**同一个** TwfID 会话上
        syncTwfId(page.twfId)
        val form = FormBody.Builder()
            .add("svpn_rand_code", captcha)
            .add("mitm", "")
            .add("svpn_req_randcode", page.csrf)
            .add("svpn_name", userId)
            .add("svpn_password", encrypted)
            .build()
        val resp = client.newCall(
            Request.Builder()
                .url(Endpoints.VPN_LOGIN)
                .header("Cookie", "TWFID=${page.twfId}")
                .post(form)
                .build()
        ).execute()
        val text = resp.body?.string() ?: ""
        val code = resp.code
        resp.close()

        if (text.contains("<Result>1</Result>")) {
            twfId = page.twfId
            syncTwfId(page.twfId)
            cookieStore.persist()
            AppLog.i("Vpn", "VPN 门户登录成功${if (codeSubmitted) "（验证码已通过）" else ""}")
            return EcLoginResult.Success
        }
        // 响应原文必须进日志：验证码/密码哪一步错，全看这一行
        AppLog.w(
            "Vpn",
            "门户登录失败 HTTP $code 提交过验证码=$codeSubmitted 响应=" +
                text.replace(Regex("\\s+"), " ").take(200)
        )
        return classifyEcFailure(text, codeSubmitted, code)
    }

    /**
     * 失败分类。
     *
     * 顺序很重要（v1.14.7）：**密码错优先于验证码错**。
     * 深信服门户在"账号密码错"时也会顺带带一个 `20023`（验证码相关）错误码，
     * 旧实现先匹配 20023，于是密码错被当成"验证码又错了"——用户输入正确的验证码
     * 仍然被换一张新图，永远看不到"密码错误"这五个字。
     */
    private fun classifyEcFailure(body: String, codeSubmitted: Boolean, httpCode: Int): EcLoginResult {
        // 1) 账号/密码错误：明确的业务错误，必须原样告诉用户
        val pwdWrong = body.contains("Invalid username or password", true) ||
            body.contains("用户名或密码错误") ||
            body.contains("账号或密码错误") ||
            body.contains("密码错误") ||
            body.contains("<Reason>20004</Reason>") ||
            body.contains("20004")
        if (pwdWrong) {
            AppLog.w("Vpn", "判定：账号或密码错误")
            return EcLoginResult.BadCredentials
        }

        // 2) 验证码相关
        val captchaWrong = body.contains("20023") ||
            body.contains("CAPTCHA required", true) ||
            body.contains("characters are incorrect", true)
        val captchaNeeded = body.contains("20041") || body.contains("maybe attacked", true)
        return when {
            // 提交过验证码还被判验证码错 → 就是验证码输错了（要给用户提示）
            captchaWrong && codeSubmitted -> {
                AppLog.w("Vpn", "判定：验证码错误")
                EcLoginResult.NeedCaptcha(ByteArray(0), wrong = true)
            }
            captchaWrong || captchaNeeded -> EcLoginResult.NeedCaptcha(ByteArray(0), wrong = false)
            httpCode !in 200..299 -> EcLoginResult.Failed("VPN 登录失败（HTTP $httpCode）")
            else -> {
                AppLog.w("Vpn", "VPN 登录未识别响应：${body.take(120)}")
                EcLoginResult.Failed("VPN 登录失败：${body.take(60)}")
            }
        }
    }

    /** 步骤 2：CAS 统一身份认证登录（v1.14.8：全程不跟随重定向，见 [casClient] 注释） */
    suspend fun uaapLogin(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // 已有有效 TGT 时，GET 登录页会直接 302 到 service —— 同样不能跟随
            val pageResp = casClient.newCall(
                Request.Builder().url(Endpoints.UAAP_LOGIN_PAGE).get().build()
            ).execute()
            val pageBody = pageResp.body?.string().orEmpty()
            val pageCode = pageResp.code
            val pageLocation = pageResp.header("Location").orEmpty()
            pageResp.close()

            if (pageCode in 300..399 && isCasTicketRedirect(pageLocation)) return@runCatching
            if (!pageBody.contains("name=\"lt\"") && !pageBody.contains("name='lt'")) {
                // 可能已经登录（响应里直接带票据），视为成功
                if (pageBody.contains("ticket=") || pageBody.contains("j_spring_cas_security_check")) {
                    return@runCatching
                }
            }

            val lt = inputValue(pageBody, "lt")
                ?: run {
                    // v1.14.8：留现场 —— 2026-11-16 的「未找到 lt」实际是网络波动拿到异常
                    // 页面，却误报成"页面结构改版"，把排障方向带偏了
                    val intercepted = pageBody.contains("g_midatk") ||
                        pageBody.contains("does not support JavaScript") ||
                        pageBody.contains("login_auth.csp")
                    AppLog.e(
                        "Vpn",
                        "CAS 登录页未找到 lt：code=$pageCode len=${pageBody.length} " +
                            "拦截页=$intercepted location=$pageLocation " +
                            "片段=${AppLog.snippet(pageBody, 300)}"
                    )
                    throw Exception(
                        if (intercepted) "CAS 登录页被 VPN 网关拦截（网络波动），请稍后重试"
                        else "未找到 lt（CAS 页面结构可能已改版）"
                    )
                }
            val execution = inputValue(pageBody, "execution").orEmpty()

            // 带上页面里所有 hidden 字段，兼容 CAS 改版新增的参数
            val formBuilder = FormBody.Builder()
            Regex("""<input[^>]*type=["']hidden["'][^>]*>""", RegexOption.IGNORE_CASE)
                .findAll(pageBody).forEach { m ->
                    val tag = m.value
                    val n = Regex("""name=["'](.*?)["']""").find(tag)?.groupValues?.get(1)
                    val v = Regex("""value=["'](.*?)["']""").find(tag)?.groupValues?.get(1).orEmpty()
                    if (!n.isNullOrBlank() && n != "lt" && n != "execution") formBuilder.add(n, v)
                }
            formBuilder.add("username", userId)
            formBuilder.add("password", VpnCrypto.desEncrypt(password, lt))
            formBuilder.add("lt", lt)
            if (execution.isNotBlank()) formBuilder.add("execution", execution)
            formBuilder.add("_eventId", "submit")
            formBuilder.add("submit", "LOGIN")

            val resp = casClient.newCall(
                Request.Builder().url(Endpoints.UAAP_LOGIN_PAGE).post(formBuilder.build()).build()
            ).execute()
            val text = resp.body?.string() ?: ""
            val code = resp.code
            val location = resp.header("Location").orEmpty()
            val finalUrl = resp.request.url.toString()
            resp.close()

            // 学校强制改密：TGT 已铸出（说明密码正确）但 CAS 不签发票据，302 到改密页。
            // 必须先于"密码错误"判定——这种情况清凭据、反复重试都没有意义。
            if (location.contains("completeInfo/password") || location.contains("/acp/") ||
                finalUrl.contains("completeInfo/password") || finalUrl.contains("/acp/")
            ) {
                throw PasswordChangeRequiredException()
            }
            if (text.contains("Invalid username or password") ||
                text.contains("用户名或密码错误") ||
                text.contains("密码错误")
            ) throw Exception("教务/统一认证密码错误")
            if (text.contains("maybe attacked")) {
                throw TooManyLoginsException("登录过于频繁，学校网关已临时限制")
            }

            // 成功 = CAS 签发了票据（302 Location 带 ticket），或响应已不再是登录表单。
            // 注意：绝不去访问 location 指向的 service —— 那是内网直连地址。
            val ticketIssued = code in 300..399 && isCasTicketRedirect(location)
            val stillLoginPage = text.contains("name=\"lt\"") || text.contains("name='lt'")
            if (!ticketIssued && stillLoginPage) throw Exception("CAS 登录失败：仍在登录页")
            AppLog.i("Vpn", "CAS 登录成功 ticket=$ticketIssued final=${finalUrl.take(80)}")
        }
    }

    private fun isCasTicketRedirect(location: String): Boolean =
        location.contains("ticket=") || location.contains("j_spring_cas_security_check")

    /**
     * 完整登录：EC（可能需验证码）+ CAS。
     *
     * [ecLogged] 决定要不要再走一遍 EC：VPN 门户一旦登录成功，后续重试就
     * **只补 CAS**，绝不再去要一次验证码。
     *
     * v1.14.7 之前的实现没有这个状态：EC 成功、CAS 失败后上层重试，
     * 而 `pendingCaptcha` 已被消耗，于是又拉一张新验证码图给用户——
     * 表现就是"验证码明明输入正确，却又给我一张，还什么提示都没有"。
     */
    suspend fun loginAll(captcha: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        if (!ecLogged) {
            when (val r = ecLogin(captcha)) {
                is EcLoginResult.Success -> ecLogged = true
                is EcLoginResult.NeedCaptcha ->
                    return@withContext Result.failure(CaptchaRequiredException(r.image, r.wrong))
                is EcLoginResult.BadCredentials ->
                    return@withContext Result.failure(InvalidCredentialsException("VPN 账号或密码错误"))
                is EcLoginResult.Failed ->
                    return@withContext Result.failure(Exception(r.message))
            }
        } else {
            AppLog.i("Vpn", "VPN 门户已登录，跳过 EC，直接补统一认证")
        }
        uaapLogin()
    }

    /**
     * 保活（对齐参考 app 的心跳）：访问门户授权接口，刷新网关的空闲计时，
     * 让 VPN 会话不会因为我们"什么都没干"而被回收。
     * 注意：这个接口即使用户未登录也会返回 TwfID，所以它**只能保活，不能判断是否掉线**。
     */
    suspend fun warmPing(): Boolean = withContext(Dispatchers.IO) {
        runCatching { getText(Endpoints.VPN_AUTH).isNotBlank() }.getOrDefault(false)
    }

    /**
     * 真实探活：请求一次教务页面，若被网关重定向到登录页即判定会话已失效。
     * 这是"心跳"真正该看的东西——门户接口 ping 通不代表教务会话还在。
     */
    suspend fun isSessionAlive(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(Request.Builder().url(Endpoints.JW_SCHEDULE_PAGE).get().build()).execute()
            val text = resp.body?.string() ?: ""
            val url = resp.request.url.toString()
            resp.close()
            if (url.contains("cas/login", true) || url.contains("login_auth.csp")) return@runCatching false
            !(text.contains("does not support JavaScript") ||
                text.contains("g_midatk") ||
                text.contains("svpn_name") ||
                text.contains("login_auth.csp"))
        }.getOrDefault(false)
    }

    /** 兼容旧调用：等价于 [isSessionAlive] */
    suspend fun heartbeat(): Boolean = isSessionAlive()

    private fun getText(url: String): String {
        val resp = client.newCall(Request.Builder().url(url).get().build()).execute()
        val text = resp.body?.string() ?: ""
        resp.close()
        return text
    }

    /**
     * 取表单里指定 name 的 input 的 value，不依赖属性顺序
     * （原实现要求 `name="lt" value="..."` 连续出现，CAS 改版调整属性顺序就会失败）
     */
    private fun inputValue(html: String, name: String): String? {
        Regex("""<input[^>]*\bname=["']$name["'][^>]*>""", RegexOption.IGNORE_CASE)
            .find(html)?.value?.let { tag ->
                Regex("""\bvalue=["'](.*?)["']""", RegexOption.IGNORE_CASE)
                    .find(tag)?.groupValues?.get(1)?.let { return it }
            }
        // 兜底：value 在 name 之前的写法
        return Regex("""<input[^>]*\bvalue=["']([^"']*)["'][^>]*\bname=["']$name["'][^>]*>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
    }

    companion object {
        /** 验证码上下文有效期：超时后即使提交也必然判错，不如重新发一张 */
        private const val CAPTCHA_TTL_MS = 180_000L

        /**
         * 待提交的验证码上下文。
         *
         * 放 companion 而不是实例字段：验证码是"发图 → 用户输入 → 提交"两次调用，
         * 而 [AuthManager] 每次登录都会新建 [VpnConnection]，实例字段活不过这两次调用。
         * 全局只有一条登录流程，所以用单例槽位是安全的，并且提交后立刻清空。
         */
        @Volatile
        private var pendingCaptcha: PendingCaptcha? = null
    }
}

/** EC（VPN 门户）单步登录结果 */
sealed class EcLoginResult {
    object Success : EcLoginResult()

    /**
     * 需要用户输入验证码。
     * [image] 是验证码图片字节；[wrong] 表示上一次输入的码是错的（要提示用户）。
     * 个别情况下 [image] 为空（`ByteArray(0)`）——那只是"服务端又要求验证码"的内部信号，
     * 由上层再换一张图，不会直接展示给用户。
     */
    data class NeedCaptcha(val image: ByteArray, val wrong: Boolean = false) : EcLoginResult() {
        override fun equals(other: Any?): Boolean =
            other is NeedCaptcha && wrong == other.wrong && image.contentEquals(other.image)

        override fun hashCode(): Int = 31 * image.contentHashCode() + wrong.hashCode()
    }

    object BadCredentials : EcLoginResult()

    data class Failed(val message: String) : EcLoginResult()
}

/**
 * 登录需要人工输入验证码：不是错误，不能计入失败次数，也不能自动重试
 * （用户不在登录页时没人能填）。静默重连拿到它应当原样放弃本次尝试。
 */
class CaptchaRequiredException(
    val image: ByteArray,
    /** 上一次提交的验证码是否错误 */
    val wrong: Boolean = false
) : Exception("学校要求输入登录验证码")

/**
 * 账号或密码被服务端明确拒绝（v1.14.7 独立成类型）。
 *
 * 单独区分出来的原因：这个错误必须**原样展示**给用户（"密码错误"），
 * 而不是被上层的"验证码 / 网络异常"分支吞掉，让人以为只是码输错了。
 */
class InvalidCredentialsException(message: String) : Exception(message)

/**
 * 学校强制修改统一身份认证密码（密码本身是对的）：
 * 不计入"密码错误"、不清凭据、不自动重试。
 */
class PasswordChangeRequiredException :
    Exception("学校要求先修改统一身份认证密码")

/** 登录过于频繁被网关限流：需要长退避，不能继续猛打 */
class TooManyLoginsException(message: String) : Exception(message)

/**
 * 复用一个 OkHttpClient：心跳/静默重登会反复创建 VpnConnection，
 * 若每次都新建 client 会不断堆积连接池与线程（长时间运行必然出问题）。
 */
private val vpnClientLock = Any()
private var vpnClientRef: OkHttpClient? = null
private var vpnClientJar: PersistentCookieStore? = null

private fun sharedClient(store: PersistentCookieStore): OkHttpClient = synchronized(vpnClientLock) {
    val cached = vpnClientRef
    if (cached != null && vpnClientJar === store) {
        cached
    } else {
        val built = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // v1.14.8：DNS 失败自动重试 + 缓存 IP 兜底（静默重登链路同样受益）
            .dns(ResilientDns)
            .followRedirects(true)
            .followSslRedirects(true)
            .cookieJar(store)
            .build()
        vpnClientRef = built
        vpnClientJar = store
        built
    }
}
