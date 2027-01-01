package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.ScoreGroup
import cn.aufe.campus.data.model.ScoreItem
import cn.aufe.campus.data.model.ScoreReport
import cn.aufe.campus.data.model.SecondClassActivity
import cn.aufe.campus.data.model.SecondClassApply
import cn.aufe.campus.data.model.SecondClassClub
import cn.aufe.campus.data.model.SecondClassClubDetail
import cn.aufe.campus.data.model.SecondClassDetail
import cn.aufe.campus.data.model.SecondClassField
import cn.aufe.campus.data.model.SecondClassNews
import cn.aufe.campus.data.model.SecondClassNewsDetail
import cn.aufe.campus.data.model.SecondClassOption
import cn.aufe.campus.data.model.SecondClassPage
import cn.aufe.campus.data.model.SecondClassPaged
import cn.aufe.campus.data.model.SecondClassPrize
import cn.aufe.campus.data.model.SecondClassSession
import cn.aufe.campus.data.model.SecondClassTeam
import cn.aufe.campus.data.model.SecondClassTeamDraft
import cn.aufe.campus.data.model.SecondClassTeamField
import cn.aufe.campus.data.model.SecondClassType
import cn.aufe.campus.data.model.TeamMember
import cn.aufe.campus.data.net.AufeClient
import cn.aufe.campus.data.net.Endpoints
import cn.aufe.campus.util.AppLog
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

/**
 * 爱安财（安徽财经大学第二课堂平台）成绩单 API。
 *
 * ## v1.14.7：为什么"老是提示登录已失效"
 *
 * 旧实现只在**登录那一刻**从 WebView 的 `localStorage.getItem('token')`
 * 取一次 token 存进本地，之后所有请求都用这一串，永不刷新。
 * 爱安财的 token 是短期的，过期之后每次请求都返回"参数不正确"，
 * 于是用户无论重登多少次、多久之后再看，都是同一句"登录已失效，请重新登录"。
 *
 * 现在对齐 LoveACE 的 `AACService`：**每次查询前走一遍 CAS 换票**
 * （`/cas/login?service=…CoreLoginCallback` → 逐跳 302 → `register?ticket=`），
 * 拿到应用票据后：
 *
 * - 作为 `ticket` 请求头带上（平台的标准用法）
 * - 同时拼进 `?t=` 参数（老的图片接口只认这个）
 *
 * 换不到票（或票据不被接受）时，回退到登录时拿到的 localStorage token，
 * 让用户至少有路可走；两条都失败才报错，并把**具体原因**写进日志与提示。
 */
class DektApi(private val client: AufeClient) {

    /** 当前可用的应用票据（CAS 换来的），null 表示还没换到 */
    @Volatile
    private var ticket: String? = null

    /** 票据换取时间，用于 TTL 判断 */
    @Volatile
    private var ticketAt = 0L

    /** 最近一次失败原因（写进诊断日志、也用于给用户看的提示） */
    @Volatile
    private var lastError: String = ""

    /** 登录态换了（重登/切号）时调用，强制下次重新换票 */
    fun invalidate() {
        ticket = null
        ticketAt = 0L
    }

    /**
     * 换票彻底失败时的补救通道，由 `AuthManager` 装配成"静默重登一次"。
     * 返回 true 表示统一认证已经重登成功、可以再换一次票。
     */
    @Volatile
    var sessionRefresher: (() -> Boolean)? = null

    fun lastErrorMessage(): String = lastError

    /** 获取成绩单明细 */
    fun fetchScoreDetail(fallbackToken: String): ScoreReport {
        val report = tryBoth(Endpoints.DEKT_SCORE_DETAIL, fallbackToken) { html ->
            val r = parseScoreDetail(html)
            // 判据用"解析出了人"而不是"没出现登录二字"：
            // 页面里带"登录"两个字太常见（导航栏、页脚），据此判失效会误伤
            if (r.userName.isNotBlank() || r.totalScore > 0.0 || r.groups.isNotEmpty()) r else null
        }
        return report ?: throw SessionExpiredException(scoreFailMessage())
    }

    /**
     * 官方 App 口径的学分总览（v1.17.0）。
     *
     * ## 为什么不继续用成绩单页面
     *
     * `ScoreDetailImageView` 那个页面只有一个「总分」，实测它是**五大类相加**
     * 的结果（本校 3.75），而学生手机上第二课堂 App 显示的是 3.8 分，
     * 下面还多一行「学校认定 1 分 · 社会实践不满1.00分」。
     * 拿两个界面对照着看，会觉得我们算错了。
     *
     * 差异的根在于：**学校认定分、评定说明、是否达标**这三样只存在于
     * `DoGetScoreInfo` 这个 JSON 接口里，HTML 页面从来不输出。
     * 所以这里按官方 App 的调用顺序取数：
     *
     * 1. `DoGetScoreInfo` → `TotalScore`（认定分）/ `IsTypeAdopt` / `TypeAdoptResult`
     * 2. `DoGetScoreList` → 五大类明细，相加得到主数字
     * 3. `DoGetUserInfo` → 姓名 / 学号 / 年级 / 班级（成绩单卡片下半部分）
     *
     * 任何一步拿不到就整体回退到成绩单页面，至少还有数可看。
     */
    fun fetchScoreOverview(fallbackToken: String): ScoreReport {
        readOfficialScore(fallbackToken)?.let { return it }
        AppLog.w("Dekt", "官方学分接口不可用（$lastError），回退成绩单页面")
        return fetchScoreDetail(fallbackToken)
    }

    // ---------- 官方口径（JSON） ----------

    /** 读官方学分总览；拿不到返回 null，由调用方回退 HTML */
    private fun readOfficialScore(fallbackToken: String): ScoreReport? {
        val creds = candidates(fallbackToken)
        if (creds.isEmpty()) {
            lastError = "没有可用的票据或 token"
            return null
        }

        fun attempt(label: String, token: String): ScoreReport? {
            val info = postJson(PATH_SCORE_INFO, token) ?: run {
                AppLog.w("Dekt", "[$label] DoGetScoreInfo 失败：$lastError")
                return null
            }
            val d = info.optJSONObject("data") ?: run {
                lastError = "总览没有 data 字段"
                return null
            }
            val total = d.optDouble("TotalScore", 0.0).let { if (it.isNaN()) 0.0 else it }
            val adopted = d.optBoolean("IsTypeAdopt", false)
            val result = d.optString("TypeAdoptResult").let { if (it == "null") "" else it }.trim()

            // 明细与用户信息是"锦上添花"，失败不能拖垮总览
            val groups = runCatching { readGroups(token) }.getOrDefault(emptyList())
            val user = runCatching { readUser(token) }.getOrNull()
            val detail = kotlin.math.round(groups.sumOf { it.totalScore.toDoubleOrNull() ?: 0.0 } * 100.0) / 100.0

            AppLog.i(
                "Dekt",
                "[$label] 官方口径 认定=$total 明细=$detail 达标=$adopted " +
                    "说明=${result.take(40)} 课组=${groups.size}"
            )

            lastError = ""
            return ScoreReport(
                userName = user?.name.orEmpty(),
                userNo = user?.no.orEmpty(),
                grade = user?.grade.orEmpty(),
                className = user?.className.orEmpty(),
                college = user?.college.orEmpty(),
                totalScore = total,
                evaluation = if (adopted) "合格" else "不合格",
                evaluationNote = result,
                groups = groups,
                official = true,
                adoptedFlag = adopted
            )
        }

        creds.forEach { (label, token) ->
            attempt(label, token)?.let { return it }
        }

        // 票据刚过期是常态：强制重换一次再试
        val fresh = ensureTicket(force = true)?.takeIf { t -> creds.none { it.second == t } }
        if (fresh != null) attempt("重换票据", fresh)?.let { return it }

        // CAS 会话本身也可能过期，补一次静默重登
        val refreshed = runCatching { sessionRefresher?.invoke() == true }.getOrDefault(false)
        if (refreshed) {
            invalidate()
            ensureTicket(force = true)?.let { attempt("重登后票据", it) }?.let { return it }
        }
        return null
    }

    /** 拿一组可用凭据：CAS 票据优先，本地 token 兜底 */
    private fun candidates(fallbackToken: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        ensureTicket(force = true)?.takeIf { it.isNotBlank() }?.let { out.add("CAS票据" to it) }
        if (fallbackToken.isNotBlank() && out.none { it.second == fallbackToken }) {
            out.add("本地token" to fallbackToken)
        }
        return out
    }

    /** POST 一个业务 JSON 接口，返回解析好的 JSONObject；失败返回 null 并记 lastError */
    private fun postJson(
        path: String,
        token: String,
        params: Map<String, String> = emptyMap()
    ): JSONObject? {
        val url = Endpoints.DEKT_BASE + path
        val text = runCatching {
            // 第二课堂的接口普遍慢（排队 + VPN 隧道），必须用慢客户端，否则 30 秒就超时
            client.postFormText(url, params, jsonHeaders(token), slow = true)
        }.getOrElse { e ->
            // 直接把 `SocketTimeoutException: timeout` 甩到界面上，用户只会以为应用坏了。
            // 真正的原因是第二课堂高峰期排队，明确说清楚并让他重试。
            AppLog.w("Dekt", "[$path] 请求失败：${e::class.java.simpleName} ${e.message.orEmpty()}")
            lastError = friendlyNetError(e)
            return null
        }
        if (text.isBlank()) {
            lastError = "空响应"
            return null
        }
        if (text.trimStart().startsWith("<")) {
            lastError = if (isLoginPage(text)) "登录页" else "返回了网页"
            return null
        }
        val o = runCatching { JSONObject(text) }.getOrNull()
        if (o == null) {
            lastError = "非 JSON（len=${text.length}）"
            return null
        }
        val code = o.optInt("code", -1)
        if (code != 0) {
            lastError = o.optString("msg").ifBlank { "code=$code" }
            return null
        }
        return o
    }

    /**
     * JSON 接口的请求头。
     *
     * 比图片接口多了 `Referer` / `Origin`：平台的鉴权过滤器在缺这两个头时
     * 会直接把请求判成「凭据不正确」，而网页端天然会带，所以以前没暴露。
     */
    private fun jsonHeaders(token: String): Map<String, String> {
        val h = apiHeaders(token).toMutableMap()
        h["Referer"] = Endpoints.DEKT_BASE + "/"
        h["Origin"] = Endpoints.DEKT_BASE
        h["Accept"] = "application/json, text/plain, */*"
        return h
    }

    /** 五大类明细：`DoGetScoreList` → `[{TypeName, TotalScore, children:[{Title, TypeName, Score}]}]` */
    private fun readGroups(token: String): List<ScoreGroup> {
        val o = postJson(PATH_SCORE_LIST, token) ?: return emptyList()
        val arr = o.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<ScoreGroup>()
        for (i in 0 until arr.length()) {
            val g = arr.optJSONObject(i) ?: continue
            val items = mutableListOf<ScoreItem>()
            val children = g.optJSONArray("children")
            if (children != null) {
                for (j in 0 until children.length()) {
                    val c = children.optJSONObject(j) ?: continue
                    items.add(
                        ScoreItem(
                            name = c.optString("Title").clean(),
                            award = c.optString("TypeName").clean(),
                            score = fmtNum(c.optDouble("Score", 0.0))
                        )
                    )
                }
            }
            out.add(
                ScoreGroup(
                    groupName = g.optString("TypeName").clean(),
                    totalScore = fmtNum(g.optDouble("TotalScore", 0.0)),
                    items = items
                )
            )
        }
        return out
    }

    private data class OfficialUser(
        val name: String,
        val no: String,
        val grade: String,
        val className: String,
        val college: String
    )

    /** 用户信息：`DoGetUserInfo` 的字段平铺在顶层，没有 data 包裹 */
    private fun readUser(token: String): OfficialUser? {
        val o = postJson(PATH_USER_INFO, token) ?: return null
        val name = o.optString("Name").clean()
        if (name.isBlank()) return null
        return OfficialUser(
            name = name,
            no = o.optString("UserNo").clean(),
            grade = o.optString("Grade").clean(),
            className = o.optString("ClassName").clean(),
            college = o.optString("DepartName").clean()
        )
    }

    private fun String.clean(): String = if (this == "null") "" else this.trim()

    /** 3.80 → "3.8"，2.00 → "2"：与官方 App 的数字写法保持一致 */
    private fun fmtNum(v: Double): String {
        if (v.isNaN()) return "0"
        if (kotlin.math.abs(v - v.toLong()) < 0.005) return v.toLong().toString()
        return String.format(java.util.Locale.CHINA, "%.2f", v).trimEnd('0').trimEnd('.')
    }

    /** 获取成绩单证书信息 */
    fun fetchCertificate(fallbackToken: String): ScoreReport {
        val report = tryBoth(Endpoints.DEKT_CERTIFICATE, fallbackToken) { html ->
            val r = parseCertificate(html)
            if (r.userName.isNotBlank() || r.totalScore > 0.0) r else null
        }
        return report ?: throw SessionExpiredException(scoreFailMessage())
    }

    private fun scoreFailMessage(): String = when {
        lastError.contains("参数不正确") || lastError.contains("登录页") ->
            "爱安财登录已失效，且自动续期没成功。请退出后重新登录一次"
        lastError.isBlank() -> "爱安财没有返回可解析的成绩单（可能平台改版了，已记录日志）"
        else -> "爱安财请求失败：$lastError"
    }

    /**
     * 依次用「CAS 票据」和「本地 token」请求同一个接口，任一能解析出内容就返回。
     *
     * [parse] 返回 null 表示"这份 HTML 不是我们要的数据"（登录页 / 参数错误 / 改版）。
     */
    private fun <T> tryBoth(
        url: String,
        fallbackToken: String,
        parse: (String) -> T?
    ): T? {
        val attempts = mutableListOf<Pair<String, String>>()
        ensureTicket(force = true)?.let { attempts.add("CAS票据" to it) }
        if (fallbackToken.isNotBlank() && attempts.none { it.second == fallbackToken }) {
            attempts.add("本地token" to fallbackToken)
        }
        if (attempts.isEmpty()) {
            lastError = "没有可用的票据或 token"
            AppLog.w("Dekt", "无可用凭据：CAS 换票失败，且本地 token 为空")
            return null
        }

        for ((label, token) in attempts) {
            val html = runCatching { fetch(url, token) }.getOrElse { e ->
                lastError = "${e::class.java.simpleName}: ${e.message.orEmpty().take(80)}"
                AppLog.w("Dekt", "[$label] 请求异常：$lastError")
                return@getOrElse ""
            }
            if (html.isBlank()) continue

            val looksLogin = isLoginPage(html)
            val badParam = html.contains("参数不正确")
            AppLog.i(
                "Dekt",
                "[$label] len=${html.length} 登录页=$looksLogin 参数错=$badParam " +
                    "开头=${html.take(80).replace(Regex("\\s+"), " ")}"
            )
            if (looksLogin) {
                lastError = "登录页"
                continue
            }
            if (badParam) {
                lastError = "参数不正确"
                continue
            }
            parse(html)?.let {
                lastError = ""
                AppLog.i("Dekt", "[$label] 解析成功")
                return it
            }
            lastError = "页面无法解析（len=${html.length}）"
        }

        // 票据可能刚过期：强制重换一次再试（只重试票据这一路）
        AppLog.w("Dekt", "两种凭据都没成功（$lastError），强制重换票据后重试")
        var fresh = ensureTicket(force = true)
        if (fresh != null && attempts.none { it.second == fresh }) {
            retryWith(url, fresh, parse)?.let { return it }
        }

        // 还是不行：CAS 会话本身可能过期了（CASTGC 失效），补一次统一认证登录再换票
        val refreshed = runCatching { sessionRefresher?.invoke() == true }.getOrDefault(false)
        AppLog.i("Dekt", "换票仍失败，补一次统一认证登录：$refreshed")
        if (refreshed) {
            invalidate()
            fresh = ensureTicket(force = true)
            if (fresh != null) retryWith(url, fresh, parse)?.let { return it }
        }
        return null
    }

    /** 用指定票据再请求一次并解析 */
    private fun <T> retryWith(url: String, token: String, parse: (String) -> T?): T? {
        val html = runCatching { fetch(url, token) }.getOrNull().orEmpty()
        if (html.isBlank()) return null
        if (isLoginPage(html)) {
            lastError = "登录页"
            return null
        }
        if (html.contains("参数不正确")) {
            lastError = "参数不正确"
            return null
        }
        return parse(html)?.also {
            lastError = ""
            AppLog.i("Dekt", "[重换票据] 解析成功")
        }
    }

    /** 真正的 HTTP 请求：`?web=1&t=` + 平台标准的两个请求头 */
    private fun fetch(url: String, token: String): String {
        val headers = apiHeaders(token)
        return client.getText("$url?web=1&t=${token.encode()}", headers, slow = true)
    }

    /**
     * 平台要求的请求头：
     * - `ticket`：应用票据（接口据此认人）
     * - `sdp-app-session`：VPN 会话号，取本地 TWFID
     */
    private fun apiHeaders(token: String): Map<String, String> {
        val h = mutableMapOf<String, String>()
        h["ticket"] = token
        client.cookieStore.cookieValue("TWFID")?.takeIf { it.isNotBlank() }?.let {
            h["sdp-app-session"] = it
        }
        return h
    }

    /** 是不是登录/无权限页（只认明确的特征，避免"正文里恰好有登录两个字"的误判） */
    private fun isLoginPage(html: String): Boolean {
        val head = html.take(3_000)
        return head.contains("userPassword") ||
            head.contains("name=\"lt\"") || head.contains("name='lt'") ||
            head.contains("login_auth.csp") ||
            head.contains("does not support JavaScript") ||
            head.contains("请先登录") || head.contains("未登录") ||
            head.contains("登录已过期") || head.contains("登录超时")
    }

    // ---------- CAS 换票 ----------

    /**
     * 走一遍 CAS 换到爱安财的应用票据。
     *
     * [force] = false 且票据还在 TTL 内时直接复用（同一页里同时要成绩和证书时省一次往返）。
     */
    private fun ensureTicket(force: Boolean): String? {
        val now = System.currentTimeMillis()
        if (!force && ticket != null && now - ticketAt < TICKET_TTL_MS) return ticket
        val t = fetchTicket()
        ticket = t
        ticketAt = if (t != null) now else 0L
        return t
    }

    /**
     * 手工跟随重定向找 `ticket=`（对齐 LoveACE 的 `fetchTicket`）。
     *
     * 为什么用 `followRedirects(false)`：应用票据只出现在**中间某一跳**的
     * `Location: …register?ticket=ST-…` 上，自动跟随会一路跳到前端首页，
     * 票据就再也看不到了。
     */
    private fun fetchTicket(): String? {
        // 换票要连 CAS 连跳 3~5 跳，每一跳都走 WebVPN 隧道，
        // 用默认的 10s 连接 / 30s 读取会在慢的时候直接断在半路
        val bare = client.okHttp.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        var url = Endpoints.DEKT_LOGIN_CAS
        var hops = 0
        // CAS 自己发的服务票据（ST-…）只是"路过"，真正能用的是回调后
        // `#/register?ticket=…` 上的**应用票据**。先记下来当后备，优先等应用票据。
        var fallback: String? = null
        return try {
            while (hops < MAX_HOPS) {
                val resp = bare.newCall(
                    Request.Builder().url(url).header("User-Agent", UA).get().build()
                ).execute()
                val code = resp.code
                val location = resp.header("Location")
                val body = if (location == null) {
                    runCatching { resp.peekBody(16_000).string() }.getOrDefault("")
                } else ""
                resp.close()

                if (code in 300..399 && location != null) {
                    url = resolve(url, location)
                    // 强制改密：CAS 校验过了但不签票，不是密码错误
                    if (url.contains("completeInfo/password") || url.contains("/mng/acp/")) {
                        lastError = "学校要求先修改统一认证密码"
                        AppLog.w("Dekt", "换票被改密页拦截：${url.take(70)}")
                        return null
                    }
                    val tk = ticketIn(url)
                    if (tk != null) {
                        if (url.contains("register", true)) {
                            AppLog.i("Dekt", "换到应用票据（第 ${hops + 1} 跳）len=${tk.length}")
                            return tk
                        }
                        if (fallback == null) {
                            fallback = tk
                            AppLog.i("Dekt", "记下候选票据（第 ${hops + 1} 跳，尚未到 register）")
                        }
                    }
                    hops++
                } else {
                    val tk = ticketIn(body)
                    if (tk != null) {
                        if (body.contains("register", true) || fallback == null) {
                            AppLog.i("Dekt", "正文里换到票据（第 ${hops + 1} 跳）len=${tk.length}")
                            return tk
                        }
                    }
                    AppLog.w(
                        "Dekt",
                        "换票没拿到票据：HTTP $code final=${url.take(72)} " +
                            "body=${body.take(160).replace(Regex("\\s+"), " ")}"
                    )
                    if (fallback != null) {
                        AppLog.i("Dekt", "改用候选票据（未走到 register）")
                        return fallback
                    }
                    lastError = "换票终止：HTTP $code"
                    return null
                }
            }
            if (fallback != null) {
                AppLog.i("Dekt", "跳转上限，改用候选票据")
                return fallback
            }
            lastError = "换票跳转过多（$MAX_HOPS 跳）"
            AppLog.w("Dekt", lastError)
            null
        } catch (e: Exception) {
            lastError = "${e::class.java.simpleName}: ${e.message.orEmpty().take(80)}"
            AppLog.w("Dekt", "换票异常：$lastError")
            null
        }
    }

    /** 从 URL 或正文里抠出 `ticket=` 的值（已做 URL 解码） */
    private fun ticketIn(text: String): String? {
        val m = Regex("ticket=([^&#\"'\\s]+)").find(text) ?: return null
        val raw = m.groupValues[1]
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }

    private fun resolve(base: String, location: String): String = runCatching {
        URI(base).resolve(location).toString()
    }.getOrElse {
        // Location 可能是相对路径，手工兜底
        if (location.startsWith("http")) location
        else {
            val u = URI(base)
            "${u.scheme}://${u.authority}${if (location.startsWith("/")) location else "/$location"}"
        }
    }

    // ---------- 解析 ----------

    private fun parseScoreDetail(html: String): ScoreReport {
        fun field(label: String): String =
            Regex("$label[：:]\\s*([^<\\s]+)").find(html)?.groupValues?.get(1)?.trim() ?: ""

        val totalScore = Regex("class=\"tabt\">([\\d.]+)分").find(html)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        // 评定：<span style="color:red">不合格\n社会实践不满1.00分</span>
        val evalRaw = Regex("评定[：:]\\s*<span[^>]*>([\\s\\S]*?)</span>").find(html)
            ?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val evaluation = evalRaw.substringBefore(" ").trim()
        val note = evalRaw.substringAfter(" ", "").trim().ifBlank {
            Regex("社会实践不满[\\d.]+分").find(html)?.value?.trim().orEmpty()
        }

        // 学分明细：按 scoreList 块解析课组
        val groups = mutableListOf<ScoreGroup>()
        val blocks = html.split(Regex("<div class=\"scoreList\""))
        for (i in 1 until blocks.size) {
            val block = blocks[i]
            // title1"> 与 （ 之间有换行/空白，组名本身含全角括号，需惰性匹配
            val titleM = Regex("title1\">\\s*（(.+?)[：:]([\\d.]+)分\\s*）").find(block)
            val groupName = titleM?.groupValues?.get(1)?.trim().orEmpty()
            val groupScore = titleM?.groupValues?.get(2)?.trim().orEmpty()
            // 行结构：<div class="row"><div>类别</div><div>项目</div><div>分值</div></div>（扁平无嵌套）
            val items = parseRowItems(block, swapFirstTwo = true)
            if (groupName.isNotEmpty()) {
                groups.add(ScoreGroup(groupName, groupScore, items))
            }
        }

        // 工作履历 / 获奖信息：tabtitle 之后的 infolist 块（列：职务全称/学期/分值、活动名称/奖项/分值）
        val jobs = parseInfoSection(html, "工作履历")
        val awards = parseInfoSection(html, "获奖信息")

        return ScoreReport(
            userName = field("姓名"),
            userNo = field("学号"),
            grade = field("年级"),
            className = field("班级"),
            college = field("学院").removePrefix("学院").trim().ifBlank { field("学院") },
            totalScore = totalScore,
            evaluation = evaluation,
            evaluationNote = note,
            jobs = jobs,
            awards = awards,
            groups = groups
        )
    }

    /**
     * 解析扁平行表格：按 `<div class="row">` 切块，每块取前 3 个单元格。
     * swapFirstTwo=true 时交换前两列（学分明细：类别/项目/分值 → 项目名/类别/分值）。
     */
    private fun parseRowItems(block: String, swapFirstTwo: Boolean): List<ScoreItem> {
        return block.split(Regex("<div class=\"row\">")).drop(1).mapNotNull { chunk ->
            val cells = Regex("<div[^>]*>([^<]*)</div>").findAll(chunk)
                .map { it.groupValues[1].replace("&nbsp;", " ").trim() }
                .filter { it.isNotEmpty() }
                .take(3)
                .toList()
            if (cells.size >= 3) {
                if (swapFirstTwo) ScoreItem(cells[1], cells[0], cells[2])
                else ScoreItem(cells[0], cells[1], cells[2])
            } else null
        }
    }

    /** 解析"工作履历 / 获奖信息"区块：找到 tabtitle 标签后的第一个 infolist */
    private fun parseInfoSection(html: String, label: String): List<ScoreItem> {
        val idx = html.indexOf(label)
        if (idx < 0) return emptyList()
        val seg = html.substring(idx)
        val listStart = seg.indexOf("<div class=\"infolist\">")
        if (listStart < 0) return emptyList()
        var block = seg.substring(listStart + "<div class=\"infolist\">".length)
        // 截断到下一个 tabtitle（下一区块）为止
        val end = block.indexOf("<div class=\"tabtitle\"")
        if (end > 0) block = block.substring(0, end)
        return parseRowItems(block, swapFirstTwo = false)
    }

    private fun parseCertificate(html: String): ScoreReport {
        fun info(cls: String): String =
            Regex("class=\"info $cls\">([^<]*)<").find(html)?.groupValues?.get(1)?.trim() ?: ""
        return ScoreReport(
            userName = info("info_name"),
            userNo = info("info_userno"),
            className = info("info_class"),
            totalScore = info("info_score").toDoubleOrNull() ?: 0.0,
            evaluation = Regex("【([^】]+)】").find(html)?.groupValues?.get(1)?.trim().orEmpty(),
            evaluationNote = Regex("【[^】]+】</span>\\s*<span[^>]*>([^<]*)</span>").find(html)
                ?.groupValues?.get(1)?.trim().orEmpty()
        )
    }

    // ---------- 第二课堂活动（v1.18.0 内置板块） ----------

    /**
     * 带凭据重试的统一入口。
     *
     * 顺序和学分接口一致：CAS 票据 → 本地 token → 强制重换票据。
     * 任意一档成功就返回；全挂才把 [lastError] 抛给页面，
     * 让用户看到的是「凭据不正确」这种真原因，而不是笼统的"加载失败"。
     */
    private fun <T> withCreds(fallbackToken: String, block: (String) -> T?): T? {
        candidates(fallbackToken).forEach { (label, token) ->
            val r = runCatching { block(token) }.getOrNull()
            if (r != null) {
                lastError = ""
                return r
            }
            AppLog.w("Dekt", "[$label] 活动接口失败：$lastError")
        }
        val fresh = ensureTicket(force = true)?.takeIf { it.isNotBlank() }
        if (fresh != null) {
            val r = runCatching { block(fresh) }.getOrNull()
            if (r != null) {
                lastError = ""
                return r
            }
        }
        return null
    }

    /** 活动大厅：分类 + 关键字 + 分页（对应官方 App 的「活动」页） */
    fun fetchActivityPage(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 10,
        typeId: String? = null,
        keyword: String? = null
    ): SecondClassPage {
        val params = mutableMapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString(),
            "isClass" to "false"
        )
        if (!typeId.isNullOrBlank()) params["typeID"] = typeId
        // 实测搜索参数名是 key，不是 keyword
        if (!keyword.isNullOrBlank()) params["key"] = keyword
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_PAGE, token, params)?.let { parseActivityPage(it, pageIndex, pageSize) }
        }
        return page ?: throw DektCallException(activityFailMessage("活动列表"))
    }

    /**
     * 我参加的活动。
     *
     * [progress]：1 进行中 / 2 待完结 / 3 已完结 —— 官方 App 的三个分段就是这三个值。
     */
    fun fetchMyActivityPage(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 10,
        progress: Int = 1
    ): SecondClassPage {
        val params = mapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString(),
            "progress" to progress.toString()
        )
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_MINE, token, params)?.let { parseActivityPage(it, pageIndex, pageSize) }
        }
        return page ?: throw DektCallException(activityFailMessage("我的活动"))
    }

    /** 活动详情：基本信息 + formData（活动对象 / 地点 / 内容…） */
    fun fetchActivityDetail(fallbackToken: String, id: String): SecondClassDetail {
        val detail = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_DETAIL, token, mapOf("ID" to id))?.let { parseActivityDetail(it, id) }
        }
        return detail ?: throw DektCallException(activityFailMessage("活动详情"))
    }

    /** 报名。成功返回平台给的提示语，失败抛 [DektCallException]（里面是平台原话） */
    fun applyJoinActivity(fallbackToken: String, id: String): String {
        val msg = withCreds(fallbackToken) { token ->
            postJson(
                PATH_ACTIVITY_JOIN,
                token,
                mapOf("ID" to id, "ActivityID" to id, "MemberType" to "1")
            )?.optString("msg")?.ifBlank { "报名成功" } ?: "报名成功"
        }
        return msg ?: throw DektCallException(activityFailMessage("报名"))
    }

    /** 一级分类。失败返回空表——分类挂掉不该拦住整个活动列表 */
    fun fetchActivityTypes(fallbackToken: String): List<SecondClassType> {
        val out = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_TYPES, token, mapOf("parentID" to ""))?.let { o ->
                val arr = o.optJSONArray("data") ?: return@let emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        val name = t.optString("Name").clean()
                        if (name.isBlank()) continue
                        add(SecondClassType(id = t.optString("ID").clean(), name = name))
                    }
                }
            }
        }
        return out.orEmpty()
    }

    private fun parseActivityPage(o: JSONObject, pageIndex: Int, pageSize: Int): SecondClassPage {
        val items = mutableListOf<SecondClassActivity>()
        val arr = o.optJSONArray("data")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { items.add(parseActivity(it)) }
            }
        }
        val meta = o.optJSONObject("pageInfo")
        return SecondClassPage(
            items = items,
            total = meta?.optInt("TotalItemCount", 0) ?: 0,
            pageIndex = meta?.optInt("CurrentPageIndex", pageIndex) ?: pageIndex,
            pageSize = meta?.optInt("PageSize", pageSize) ?: pageSize
        )
    }

    private fun parseActivity(o: JSONObject): SecondClassActivity = SecondClassActivity(
        id = o.optString("ID").clean(),
        title = o.optString("Title").clean(),
        typeName = o.optString("TypeName").clean(),
        levelName = o.optString("LevelName").clean(),
        hourNum = o.optDouble("HourNum", 0.0).let { if (it.isNaN()) 0.0 else it },
        state = o.optInt("State", 0),
        stateName = o.optString("StateName").clean(),
        startTime = o.optString("StartTime").clean(),
        endTime = o.optString("EndTime").clean(),
        chargeUserName = o.optString("ChargeUserName").clean(),
        clubName = o.optString("ClubName").clean(),
        memberNum = o.optInt("MemberNum", 0),
        isNeedApply = o.optBoolean("IsNeedApply", false)
    )

    private fun parseActivityDetail(o: JSONObject, fallbackId: String): SecondClassDetail {
        val d = o.optJSONObject("data") ?: JSONObject()
        val fields = mutableListOf<SecondClassField>()
        o.optJSONArray("formData")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                fields.add(
                    SecondClassField(
                        name = f.optString("Name").clean(),
                        value = f.optString("Value").clean(),
                        fieldType = f.optInt("FieldType", 1)
                    )
                )
            }
        }
        return SecondClassDetail(
            id = d.optString("ID").clean().ifBlank { fallbackId },
            title = d.optString("Title").clean(),
            state = d.optInt("State", 0),
            typeName = d.optString("TypeName").clean(),
            typeItemName = d.optString("TypeItemName").clean(),
            levelName = d.optString("LevelName").clean(),
            hourNum = d.optDouble("HourNum", 0.0).let { if (it.isNaN()) 0.0 else it },
            startTime = d.optString("StartTime").clean(),
            endTime = d.optString("EndTime").clean(),
            applyStartTime = d.optString("ApplyStartTime").clean(),
            applyEndTime = d.optString("ApplyEndTime").clean(),
            chargeUserName = d.optString("ChargeUserName").clean(),
            clubName = d.optString("ClubName").clean(),
            className = d.optString("ClassName").clean(),
            memberNum = d.optInt("MemberNum", 0),
            peopleNum = d.optInt("PeopleNum", -1),
            isMember = d.optBoolean("IsMember", false),
            isNeedApply = d.optBoolean("IsNeedApply", false),
            applyIsNeedExam = d.optBoolean("ApplyIsNeedExam", false),
            fields = fields
        )
    }

    // -----------------------------------------------------------------------
    // v1.19.0：官方首页另外六个入口的数据通道
    // 路径与参数全部照官方 App 的 Api.kt 抄，注释里标了那些"不按常理"的点。
    // -----------------------------------------------------------------------

    /** 通知公告列表（`DoGetPageList`，默认 20 条够首页和列表页共用） */
    fun fetchNewsPage(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 20
    ): SecondClassPaged<SecondClassNews> {
        val params = mapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString()
        )
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_NEWS_PAGE, token, params)?.let { o ->
                val items = mutableListOf<SecondClassNews>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val n = arr.optJSONObject(i) ?: continue
                        items.add(
                            SecondClassNews(
                                id = n.optString("ID").clean(),
                                title = n.optString("Title").clean(),
                                typeName = n.optString("TypeName").clean(),
                                addTime = n.optString("AddTime").clean(),
                                addUserName = n.optString("AddUserName").clean()
                            )
                        )
                    }
                }
                pagedOf(items, o.optJSONObject("pageInfo"), pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("通知公告"))
    }

    /**
     * 公告正文。
     *
     * 参数名必须是小写 `id`：网页端组件里就是 `ID` 作为路由、`id` 作为入参，
     * 写成大写服务端返回空对象（官方 App 源码里也专门注释了这一点）。
     */
    fun fetchNewsDetail(fallbackToken: String, id: String): SecondClassNewsDetail {
        val d = withCreds(fallbackToken) { token ->
            postJson(PATH_NEWS_DETAIL, token, mapOf("id" to id))?.let { o ->
                val b = o.optJSONObject("data") ?: JSONObject()
                SecondClassNewsDetail(
                    id = b.optString("ID").clean().ifBlank { id },
                    title = b.optString("Title").clean(),
                    addTime = b.optString("AddTime").clean(),
                    addUserName = b.optString("AddUserName").clean(),
                    typeName = b.optString("TypeName").clean(),
                    content = b.optString("Content").clean()
                )
            }
        }
        return d ?: throw DektCallException(activityFailMessage("公告正文"))
    }

    /**
     * 学生组织。
     *
     * [relation]：0 全部（可搜关键字）、1 我加入的、2 我管理的。
     * 三档走三个接口，其中「我管理的」不分页、没有 pageInfo，返回 `data` 数组。
     */
    fun fetchClubPage(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 10,
        relation: Int = 0,
        keyword: String? = null
    ): SecondClassPaged<SecondClassClub> {
        val path = when (relation) {
            1 -> PATH_CLUB_MINE
            2 -> PATH_CLUB_MANAGE
            else -> PATH_CLUB_PAGE
        }
        val params = mutableMapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString()
        )
        if (relation == 0 && !keyword.isNullOrBlank()) params["key"] = keyword
        val page = withCreds(fallbackToken) { token ->
            postJson(path, token, params)?.let { o ->
                val items = parseClubs(o, relation)
                pagedOf(items, o.optJSONObject("pageInfo"), pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("学生组织"))
    }

    fun fetchClubDetail(fallbackToken: String, id: String): SecondClassClubDetail {
        val d = withCreds(fallbackToken) { token ->
            postJson(PATH_CLUB_DETAIL, token, mapOf("ID" to id))?.let { o ->
                val b = o.optJSONObject("data") ?: JSONObject()
                SecondClassClubDetail(
                    id = b.optString("ID").clean().ifBlank { id },
                    name = b.optString("Name").clean(),
                    typeName = b.optString("TypeName").clean(),
                    // 平台把 Department 拼成了 Dpeart，两个都试
                    departName = b.optString("DpeartName").clean()
                        .ifBlank { b.optString("DepartName").clean() },
                    chairman = b.optString("CairmanName").clean()
                        .ifBlank { b.optString("ChairmanName").clean() }
                        .ifBlank { b.optString("ManagerName").clean() },
                    desc = b.optString("Desc").clean()
                        .ifBlank { b.optString("Description").clean() },
                    isEnable = b.optBoolean("IsEnable", true),
                    // 详情接口把「我是不是成员」放在外层，不在 data 里
                    isMember = o.optBoolean("isMember", b.optBoolean("IsJoin", false)),
                    isManager = o.optBoolean("isManager", false)
                )
            }
        }
        return d ?: throw DektCallException(activityFailMessage("组织详情"))
    }

    /** 获奖记录 */
    fun fetchPrizes(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 20
    ): SecondClassPaged<SecondClassPrize> {
        val params = mapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString()
        )
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_PRIZE_PAGE, token, params)?.let { o ->
                val items = mutableListOf<SecondClassPrize>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        items.add(
                            SecondClassPrize(
                                id = p.optString("ID").clean(),
                                title = p.optString("Title").clean()
                                    .ifBlank { p.optString("ActivityTitle").clean() },
                                typeName = p.optString("TypeName").clean(),
                                levelName = p.optString("LevelName").clean(),
                                addTime = p.optString("AddTime").clean(),
                                stateName = p.optString("StateName").clean()
                            )
                        )
                    }
                }
                pagedOf(items, o.optJSONObject("pageInfo"), pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("获奖记录"))
    }

    /** 社会实践批次（寒暑假）。失败返回空表，不拦页面 */
    fun fetchPracticeSessions(fallbackToken: String, onlyEnabled: Boolean = false): List<SecondClassSession> {
        val path = if (onlyEnabled) PATH_PRACTICE_SESSIONS_ENABLE else PATH_PRACTICE_SESSIONS
        val out = withCreds(fallbackToken) { token ->
            postJson(path, token, emptyMap())?.let { o ->
                val items = mutableListOf<SecondClassSession>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val s = arr.optJSONObject(i) ?: continue
                        val name = s.optString("Name").clean()
                        if (name.isBlank()) continue
                        items.add(
                            SecondClassSession(
                                id = s.optString("ID").clean(),
                                name = name,
                                startTime = s.optString("StartTime").clean(),
                                endTime = s.optString("EndTime").clean(),
                                typeName = s.optString("TypeName").clean(),
                                enabled = s.optBoolean("IsEnable", false)
                            )
                        )
                    }
                }
                items
            }
        }
        return out.orEmpty()
    }

    /**
     * 实践团队列表。
     *
     * [joined] true = 我参与的（DoGetJoinPageList），false = 全部/我申请的（DoGetApplyPageList）。
     * 参数名是 `sessionID`（大写 ID），学院用的是 `departCode` 而不是 ID。
     */
    fun fetchPracticeTeams(
        fallbackToken: String,
        sessionId: String,
        pageIndex: Int,
        pageSize: Int = 10,
        joined: Boolean = false,
        keyword: String? = null
    ): SecondClassPaged<SecondClassTeam> {
        val params = mutableMapOf(
            "sessionID" to sessionId,
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString()
        )
        if (!keyword.isNullOrBlank()) params["key"] = keyword
        val path = if (joined) PATH_PRACTICE_JOINED else PATH_PRACTICE_APPLY
        val page = withCreds(fallbackToken) { token ->
            postJson(path, token, params)?.let { o ->
                val items = mutableListOf<SecondClassTeam>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        items.add(
                            SecondClassTeam(
                                id = firstOf(t, "ID", "TeamID", "PracticeTeamID"),
                                name = firstOf(t, "TeamName", "Name", "Title", "PracticeTeamName"),
                                themeName = firstOf(t, "ActivityTheme", "ActivityThemeName", "ThemeName"),
                                chargeUserName = firstOf(
                                    t, "ChargeUserName", "UserRealName", "LeaderName", "UserName"
                                ),
                                teamTypeName = firstOf(t, "TeamTypeName", "TypeName"),
                                practiceThemeName = firstOf(t, "PracticeThemeName", "SubjectName"),
                                departName = firstOf(t, "DepartName", "CollegeName", "DepartmentName"),
                                address = firstOf(t, "Address", "Place", "PracticeAddress"),
                                stateName = firstOf(t, "StateName", "AuditStateName", "StatusName"),
                                state = t.optInt("State", t.optInt("AuditState", 0)),
                                memberNum = t.optInt("MemberNum", t.optInt("PeopleNum", 0)),
                                addTime = firstOf(t, "AddTime", "ApplyTime", "CreateTime")
                            )
                        )
                    }
                }
                pagedOf(items, o.optJSONObject("pageInfo"), pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("实践团队"))
    }

    // ------------------- 注册团队（v1.20.0） -------------------

    /**
     * 申报表单的字典项。
     *
     * 四个接口形状一致（`data:[{ID,Name,Code}]`），只有学院多一个 `Code`
     * 并且提交时用的是 `Code` 而不是 `ID` —— 这点踩过一次坑。
     */
    fun fetchOptions(fallbackToken: String, path: String): List<SecondClassOption> =
        withCreds(fallbackToken) { token ->
            postJson(path, token, emptyMap())?.let { o ->
                val out = mutableListOf<SecondClassOption>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        val name = firstOf(b, "Name", "Value", "Title")
                        if (name.isBlank()) continue
                        out.add(
                            SecondClassOption(
                                id = b.optString("ID").clean().ifBlank { b.optInt("Key", 0).toString() },
                                code = b.optString("Code").clean(),
                                name = name
                            )
                        )
                    }
                }
                out
            }
        }.orEmpty()

    fun fetchTeamTypes(fallbackToken: String): List<SecondClassOption> =
        fetchOptions(fallbackToken, PATH_TEAM_TYPES)

    fun fetchTeamThemes(fallbackToken: String): List<SecondClassOption> =
        fetchOptions(fallbackToken, PATH_TEAM_THEMES)

    fun fetchDeparts(fallbackToken: String): List<SecondClassOption> =
        fetchOptions(fallbackToken, PATH_DEPARTS)

    fun fetchProvinces(fallbackToken: String): List<SecondClassOption> =
        fetchOptions(fallbackToken, PATH_PROVINCES)

    /** 城市列表按省查（`provinceID` 是参数名，`ParentID` 无效） */
    fun fetchCities(fallbackToken: String, provinceId: String): List<SecondClassOption> =
        withCreds(fallbackToken) { token ->
            postJson(PATH_CITIES, token, mapOf("provinceID" to provinceId))?.let { o ->
                val out = mutableListOf<SecondClassOption>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        val name = b.optString("Name").clean()
                        if (name.isBlank()) continue
                        out.add(SecondClassOption(id = b.optString("ID").clean(), name = name))
                    }
                }
                out
            }
        }.orEmpty()

    /** 申报表单的字段模板（活动时间、经费、成果形式…） */
    fun fetchTeamFields(fallbackToken: String): List<SecondClassTeamField> =
        withCreds(fallbackToken) { token ->
            postJson(PATH_TEAM_FORM, token, emptyMap())?.let { o ->
                val out = mutableListOf<SecondClassTeamField>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        out.add(
                            SecondClassTeamField(
                                id = b.optString("ID").clean(),
                                name = b.optString("Name").clean(),
                                fieldType = b.optInt("FieldType", 2),
                                must = b.optBoolean("IsMust", false),
                                regular = b.optString("Regular").clean()
                            )
                        )
                    }
                }
                out
            }
        }.orEmpty()

    /** 一条团队申报的详情：基本信息 + 已填的表单字段值 */
    fun fetchTeamDetail(fallbackToken: String, id: String): SecondClassTeamDraft {
        val d = withCreds(fallbackToken) { token ->
            postJson(PATH_TEAM_DETAIL, token, mapOf("id" to id))?.let { o ->
                val b = o.optJSONObject("data") ?: JSONObject()
                val fields = mutableListOf<SecondClassTeamField>()
                o.optJSONArray("formData")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val f = arr.optJSONObject(i) ?: continue
                        fields.add(
                            SecondClassTeamField(
                                id = f.optString("ID").clean(),
                                name = f.optString("Name").clean(),
                                fieldType = f.optInt("FieldType", 2),
                                must = f.optBoolean("IsMust", false),
                                regular = f.optString("Regular").clean(),
                                value = f.optString("Value").clean()
                            )
                        )
                    }
                }
                SecondClassTeamDraft(
                    id = b.optString("ID").clean().ifBlank { id },
                    no = b.optString("No").clean(),
                    title = firstOf(b, "Title", "TeamName", "Name"),
                    sessionId = b.optString("SessionID").clean(),
                    sessionName = b.optString("SessionName").clean(),
                    themeId = b.optString("ThemeID").clean().ifBlank { b.optString("Theme").clean() },
                    themeName = b.optString("ThemeName").clean(),
                    typeId = b.optString("TypeID").clean(),
                    typeName = b.optString("TypeName").clean(),
                    departCode = b.optString("DepartCode").clean(),
                    departName = b.optString("DepartName").clean(),
                    provinceId = b.optString("ProvinceID").clean(),
                    cityId = b.optString("CityID").clean(),
                    cityName = b.optString("CityName").clean(),
                    phone = b.optString("ChargeUserPhone").clean(),
                    state = b.optInt("State", 1),
                    stateName = b.optString("StateName").clean(),
                    memberNum = b.optInt("MemberNum", 0),
                    fields = fields
                )
            }
        }
        return d ?: throw DektCallException(activityFailMessage("团队申报"))
    }

    /**
     * 暂存 / 更新团队申报。
     *
     * 平台的两个接口只差 `id`：新建走 `DoAdd`，改稿走 `DoUpdate`。
     * 表单字段按「字段 ID 当参数名」提交，这是它前端的真实做法。
     */
    fun saveTeam(
        fallbackToken: String,
        draft: SecondClassTeamDraft,
        fields: List<SecondClassTeamField>,
        create: Boolean
    ): String {
        val params = mutableMapOf(
            "sessionID" to draft.sessionId,
            "Title" to draft.title,
            "Theme" to draft.themeId,
            "ThemeID" to draft.themeId,
            "TypeID" to draft.typeId,
            "DepartCode" to draft.departCode,
            "CityID" to draft.cityId,
            "ChargeUserPhone" to draft.phone
        )
        if (!create) params["id"] = draft.id
        fields.forEach { f ->
            if (f.id.isNotBlank()) params[f.id] = f.value
        }
        val path = if (create) PATH_TEAM_ADD else PATH_TEAM_UPDATE
        return runAction(fallbackToken, path, params, "已保存")
    }

    fun submitTeam(fallbackToken: String, id: String): String =
        runAction(fallbackToken, PATH_TEAM_SUBMIT, mapOf("id" to id), "已提交")

    fun deleteTeam(fallbackToken: String, id: String): String =
        runAction(fallbackToken, PATH_TEAM_DELETE, mapOf("id" to id), "已删除")

    /**
     * 撤回已提交的申报（v1.26.0）。
     *
     * 提交后平台把记录锁成只读，网页端在「我的申报」里给了红色「撤销」按钮，
     * 走的就是 `DoReturn` —— 之前只有网页有，App 只能干看着。
     */
    fun returnTeam(fallbackToken: String, id: String): String =
        runAction(fallbackToken, PATH_TEAM_RETURN, mapOf("id" to id), "已撤回，可以继续修改")

    /**
     * 团队成员列表。
     *
     * 参数是 `teamID`（团队 ID）而不是 `sessionID` —— 这里跟团队列表接口不一样，
     * 传错会直接 500（空引用）。
     */
    fun fetchTeamMembers(fallbackToken: String, teamId: String): List<TeamMember> =
        withCreds(fallbackToken) { token ->
            postJson(
                PATH_TEAM_MEMBERS, token,
                mapOf("teamID" to teamId, "pageIndex" to "1", "pageSize" to "200")
            )?.let { o ->
                val out = mutableListOf<TeamMember>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        val userNo = b.optString("UserNo").clean()
                        if (userNo.isBlank()) continue
                        out.add(
                            TeamMember(
                                id = b.optString("ID").clean(),
                                userNo = userNo,
                                name = b.optString("Name").clean(),
                                captain = b.optBoolean("IsCaptain", false),
                                addTime = b.optString("AddTime").clean()
                            )
                        )
                    }
                }
                out.sortedWith(compareByDescending<TeamMember> { it.captain }.thenBy { it.addTime })
            }
        }.orEmpty()

    /**
     * 按学号加人。
     *
     * 平台只认 `teamID` + `UserNo`：姓名、学院都由服务端按学号补，
     * 所以 App 这边只让用户输学号，不用自己拼名字。
     */
    fun addTeamMember(fallbackToken: String, teamId: String, userNo: String): String =
        runAction(
            fallbackToken,
            PATH_TEAM_MEMBER_ADD,
            mapOf("teamID" to teamId, "UserNo" to userNo.trim()),
            "已加入团队"
        )

    /** 移除成员：参数名是小写 `id`，值是成员记录 ID（不是学号） */
    fun removeTeamMember(fallbackToken: String, memberId: String): String =
        runAction(fallbackToken, PATH_TEAM_MEMBER_DEL, mapOf("id" to memberId), "已移出团队")

    // ------------------- 加入 / 退出学生组织（v1.20.0） -------------------

    /** 申请加入组织。参数名就是网页端的 `clubID` + `Reason`（大小写敏感） */
    fun applyJoinClub(fallbackToken: String, clubId: String, reason: String): String =
        runAction(
            fallbackToken,
            PATH_CLUB_JOIN,
            mapOf("clubID" to clubId, "Reason" to reason),
            "申请已提交，等待组织负责人审核"
        )

    /** 退出组织。这个接口参数名又叫 `id`，跟加入不一样 */
    fun quitClub(fallbackToken: String, clubId: String): String =
        runAction(fallbackToken, PATH_CLUB_OUT, mapOf("id" to clubId), "已退出该组织")

    /**
     * 写操作统一收口：成功取平台的 `msg`，失败把平台原话抛出去。
     *
     * 不能复用 [postJson] 的 null 语义 —— 「名额已满」「权限不足」这类
     * 业务拒绝和网络失败必须让用户看见，不能糊成一句"操作失败"。
     */
    private fun runAction(
        fallbackToken: String,
        path: String,
        params: Map<String, String>,
        okText: String
    ): String {
        val msg = withCreds(fallbackToken) { token ->
            postJson(path, token, params)?.optString("msg")?.clean()?.ifBlank { okText }
        }
        return msg ?: throw DektCallException(
            when {
                lastError == "登录页" -> "登录状态已失效，请重新登录后再试"
                lastError.isBlank() -> "操作失败，请稍后重试"
                else -> lastError
            }
        )
    }

    /**
     * 我发起的活动（管理活动）。
     *
     * 普通账号没有管理权限时平台返回「权限不足」，这里照原话抛出去，
     * 页面会显示成一条提示，而不是空白列表 —— 否则用户会以为是自己没活动。
     */
    fun fetchManageActivityPage(
        fallbackToken: String,
        pageIndex: Int,
        pageSize: Int = 10,
        progress: Int = 1
    ): SecondClassPage {
        val params = mapOf(
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString(),
            "progress" to progress.toString()
        )
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_MANAGE, token, params)?.let {
                parseActivityPage(it, pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("我发起的活动"))
    }

    /**
     * 某个活动的报名申请列表（管理活动 → 报名审核）。
     *
     * 只有活动负责人 / 组织管理员有权限，普通账号平台会回「权限不足」，
     * 这里照原话抛出去 —— 页面显示提示，比一个空列表诚实。
     */
    fun fetchActivityApplies(
        fallbackToken: String,
        activityId: String,
        pageIndex: Int,
        pageSize: Int = 20
    ): SecondClassPaged<SecondClassApply> {
        val params = mapOf(
            "activityID" to activityId,
            "pageIndex" to pageIndex.toString(),
            "pageSize" to pageSize.toString()
        )
        val page = withCreds(fallbackToken) { token ->
            postJson(PATH_ACTIVITY_APPLIES, token, params)?.let { o ->
                val items = mutableListOf<SecondClassApply>()
                o.optJSONArray("data")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val a = arr.optJSONObject(i) ?: continue
                        items.add(
                            SecondClassApply(
                                id = a.optString("ID").clean(),
                                name = firstOf(a, "Name", "UserName", "RealName"),
                                userNo = firstOf(a, "UserNo", "No"),
                                memberTypeName = firstOf(a, "MemberTypeName", "TypeName"),
                                reason = firstOf(a, "Reason", "ApplyReason"),
                                addTime = a.optString("AddTime").clean(),
                                isAgree = agreeState(a),
                                replyComment = firstOf(a, "ReplyComment", "Comment", "ExamComment")
                            )
                        )
                    }
                }
                pagedOf(items, o.optJSONObject("pageInfo"), pageIndex, pageSize)
            }
        }
        return page ?: throw DektCallException(activityFailMessage("报名申请"))
    }

    /** 审核一条报名；成功返回平台提示（"已通过" / "已拒绝"） */
    fun examActivityApply(
        fallbackToken: String,
        applyId: String,
        agree: Boolean,
        comment: String = ""
    ): String {
        val msg = withCreds(fallbackToken) { token ->
            postJson(
                PATH_ACTIVITY_EXAM, token,
                mapOf("id" to applyId, "isAgree" to if (agree) "1" else "2", "comment" to comment)
            )?.optString("msg")?.ifBlank { if (agree) "已通过" else "已拒绝" }
        }
        return msg ?: throw DektCallException(activityFailMessage("审核"))
    }

    /** 审核状态字段在不同接口里叫法不同：IsAgree / State / GetConfirmState */
    private fun agreeState(o: JSONObject): Int {
        if (o.has("IsAgree")) return o.optInt("IsAgree", 0)
        if (o.has("GetConfirmState")) return o.optInt("GetConfirmState", 0)
        return o.optInt("State", 0)
    }

    /** 五大类明细（学分明细页）：与成绩页同一个接口，只是这里要完整列表 */
    fun fetchScoreGroups(fallbackToken: String): List<ScoreGroup> =
        withCreds(fallbackToken) { readGroups(it) }.orEmpty()

    // --------------------------- 解析小工具 ---------------------------

    private fun <T> pagedOf(
        items: List<T>,
        meta: JSONObject?,
        pageIndex: Int,
        pageSize: Int
    ): SecondClassPaged<T> = SecondClassPaged(
        items = items,
        total = meta?.optInt("TotalItemCount", 0) ?: 0,
        pageIndex = meta?.optInt("CurrentPageIndex", pageIndex) ?: pageIndex,
        pageSize = meta?.optInt("PageSize", pageSize) ?: pageSize
    )

    private fun parseClubs(o: JSONObject, relation: Int): List<SecondClassClub> {
        val items = mutableListOf<SecondClassClub>()
        o.optJSONArray("data")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val name = firstOf(c, "Name", "ClubName")
                if (name.isBlank()) continue
                items.add(
                    SecondClassClub(
                        id = c.optString("ID").clean(),
                        name = name,
                        typeName = c.optString("TypeName").clean(),
                        departName = firstOf(c, "DpeartName", "DepartName"),
                        managerName = firstOf(
                            c, "CairmanName", "ChairmanName", "ManagerName", "ChargeUserName"
                        ),
                        chairmanNo = firstOf(c, "ChairmanNo", "ChargeUserNo"),
                        memberNum = c.optInt("MemberNum", 0),
                        stateName = c.optString("StateName").clean(),
                        addTime = c.optString("AddTime").clean(),
                        desc = firstOf(c, "Desc", "Description", "Remark"),
                        relation = relation
                    )
                )
            }
        }
        return items
    }

    /** 多候选字段名：平台的拼写在不同接口里并不统一 */
    private fun firstOf(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = o.optString(k).clean()
            if (v.isNotBlank()) return v
        }
        return ""
    }

    /** 活动接口失败文案：把平台原话带上，别用一句"加载失败"糊过去 */
    /** 网络异常翻译成人话；认不出来的保留类名，方便用户反馈时对照日志 */
    private fun friendlyNetError(e: Throwable): String = when (e) {
        is java.net.SocketTimeoutException ->
            "第二课堂服务器响应超时（选课、评优高峰常见），请稍后再试"
        is java.net.UnknownHostException ->
            "域名解析失败（网络波动），可开关一次飞行模式后重试"
        is java.net.ConnectException ->
            "连不上第二课堂服务器，请稍后重试"
        else -> "${e::class.java.simpleName}: ${e.message.orEmpty().take(60)}"
    }

    private fun activityFailMessage(what: String): String = when {
        lastError.isBlank() -> "$what 加载失败，请稍后重试"
        lastError == "登录页" -> "登录状态已失效，请重新登录后再试"
        else -> "$what 加载失败：$lastError"
    }

    private fun String.encode(): String = java.net.URLEncoder.encode(this, "UTF-8")

    private companion object {
        /** 票据本地有效期：同一页面里既查总分又查明细时复用，别把 CAS 当无底洞 */
        const val TICKET_TTL_MS = 5 * 60_000L

        /** 换票最多跟随多少跳（正常 3~5 跳） */
        const val MAX_HOPS = 20

        const val PATH_SCORE_INFO = "/User/Center/DoGetScoreInfo"
        const val PATH_SCORE_LIST = "/User/Center/DoGetScoreList"
        const val PATH_USER_INFO = "/User/Center/DoGetUserInfo"

        // v1.18.0：第二课堂板块
        const val PATH_ACTIVITY_PAGE = "/User/Activity/DoGetPageList"
        const val PATH_ACTIVITY_MINE = "/User/Activity/DoGetJoinPageList"
        const val PATH_ACTIVITY_MANAGE = "/User/Activity/DoGetManagePageList"
        const val PATH_ACTIVITY_DETAIL = "/User/Activity/DoGetDetail"
        const val PATH_ACTIVITY_JOIN = "/User/Activity/DoApplyJoin"
        const val PATH_ACTIVITY_TYPES = "/Common/DoGetActivityTypeListByParentID"

        // v1.19.0：通知公告 / 学生组织 / 获奖 / 实践团队
        const val PATH_NEWS_PAGE = "/Common/DoGetNewsPageList"
        const val PATH_NEWS_DETAIL = "/Common/DoGetNewsDetail"
        const val PATH_CLUB_PAGE = "/User/Club/DoGetPageList"
        const val PATH_CLUB_MINE = "/User/Club/DoGetJoinList"
        const val PATH_CLUB_MANAGE = "/User/Club/DoGetManageList"
        const val PATH_CLUB_DETAIL = "/User/Club/DoGetDetail"
        const val PATH_PRIZE_PAGE = "/User/Center/DoGetPrizePageList"
        const val PATH_ACTIVITY_APPLIES = "/User/ActivityApply/DoGetPageList"
        const val PATH_ACTIVITY_EXAM = "/User/ActivityApply/DoExam"
        const val PATH_PRACTICE_SESSIONS = "/Common/DoGetPracticeSessionList"
        const val PATH_PRACTICE_SESSIONS_ENABLE = "/Common/DoGetEnablePracticeSessionList"
        const val PATH_PRACTICE_APPLY = "/User/PracticeTeam/DoGetApplyPageList"
        const val PATH_PRACTICE_JOINED = "/User/PracticeTeam/DoGetJoinPageList"
        const val PATH_TEAM_FORM = "/User/PracticeTeam/DoGetFormList"
        const val PATH_TEAM_DETAIL = "/User/PracticeTeam/DoGetDetail"
        const val PATH_TEAM_ADD = "/User/PracticeTeam/DoAdd"
        const val PATH_TEAM_UPDATE = "/User/PracticeTeam/DoUpdate"
        const val PATH_TEAM_SUBMIT = "/User/PracticeTeam/DoSubmit"
        const val PATH_TEAM_DELETE = "/User/PracticeTeam/DoDelete"
        const val PATH_TEAM_RETURN = "/User/PracticeTeam/DoReturn"
        const val PATH_TEAM_MEMBERS = "/User/PracticeTeamMember/DoGetPageList"
        const val PATH_TEAM_MEMBER_ADD = "/User/PracticeTeamMember/DoAdd"
        const val PATH_TEAM_MEMBER_DEL = "/User/PracticeTeamMember/DoDelete"
        const val PATH_TEAM_TYPES = "/Common/DoGetPracticeTeamTypeList"
        const val PATH_TEAM_THEMES = "/Common/DoGetPracticeSessionThemeList"
        const val PATH_DEPARTS = "/Common/DoGetDepartList"
        const val PATH_PROVINCES = "/Common/DoGetProvinceList"
        const val PATH_CITIES = "/Common/DoGetCityList"
        const val PATH_CLUB_JOIN = "/User/Club/DoApplyJoin"
        const val PATH_CLUB_OUT = "/User/Club/DoOut"

        const val UA =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}

/** 会话失效异常 */
class SessionExpiredException(message: String) : Exception(message)

/**
 * 第二课堂业务接口失败（v1.18.0）。
 *
 * 和 [SessionExpiredException] 分开：那个专门表示「登录态没了、要去重登」，
 * 而这个可能只是网络抖动或平台返回了一句业务错误（比如「名额已满」），
 * 混在一起会让页面把普通失败也渲染成"请重新登录"。
 */
class DektCallException(message: String) : Exception(message)
