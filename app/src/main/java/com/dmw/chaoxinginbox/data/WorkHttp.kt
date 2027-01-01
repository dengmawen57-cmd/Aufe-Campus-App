package com.dmw.chaoxinginbox.data

import android.webkit.CookieManager
import cn.aufe.campus.util.AppLog
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 学习通「作业」抓取器（v1.16.3 重写为纯 HTTP）。
 *
 * ## 为什么把 v1.16.2 的 WebView 方案推翻
 *
 * 旧方案靠 WebView 逐课导航：课程页 → 读 iframe → 导航到作业页 → 解析。
 * 一门课两次页面加载，23 门课就是 40 多次，实际跑下来**第一门就 25 秒超时**，
 * 连续三门超时后触发熔断，界面停在「正在读取 1/23 门课程…」然后报
 * 「有 3 门课取不到作业列表」—— 一门都没真正读过。
 *
 * 根因不是网速，而是**拿页面导航当 HTTP 客户端**：隐藏的 1×1 WebView 会被系统
 * 节流，`onPageFinished` 也只反映主框架，页面自身还在前端跳转时注入的脚本
 * 会被直接 abort。这条路本来就不该走。
 *
 * ## 现在的链路（v1.16.4 修了「明明有作业却显示没有」）
 *
 * v1.16.3 的链路是「课程页 → 提 iframe → 请求作业页」，理论上没错，但课程页默认
 * 展开的是「资料」页签，页面里根本没有作业 iframe —— 只有导航栏里一条
 * `data-url="…/mooc2/work/list"` 的**模板地址**（不带任何参数）。旧代码把这个模板
 * 当成作业地址，请求回来一个空壳，解析 0 条，再被归类成 OK + 空列表，于是 23 门课
 * 读出来「这些课程暂时没有作业」。
 *
 * 现在每门课最多三次普通 GET，共用一个连接池：
 *
 * ```
 * GET  mooc1.chaoxing.com/visit/stucoursemiddle?courseid&clazzid&cpi
 *   → 302 → mooc2-ans.chaoxing.com/…/mycourse/stu?…&enc=…&pageHeader=-1
 * GET  同一个地址但 pageHeader=8          ← 服务端这才渲染作业 iframe
 *   → 从 HTML 提 iframe src（t / stuenc / enc 全部拼好）
 * GET  那个 src → 作业列表 HTML → [WorkParser] 解析
 * ```
 *
 * 4 线程并发，23 门课通常 5 秒内跑完，每完成一门推一次增量。
 */
class WorkHttp(
    /** 增量回调（IO 线程调用，调用方负责切主线程） */
    private val onTick: (done: Int, total: Int, partial: List<WorkTask>) -> Unit
) {

    /** 一门课的处理结论。区分「没作业」和「取不到」——两者在界面上完全不同 */
    private enum class Outcome {
        OK,
        /** 课程页里没有作业 iframe：只提供教学资源的课，本来就没作业 */
        NO_MODULE,
        /** 服务端判无权限（令牌失效或不在班里） */
        DENIED,
        /** 网络异常 / 非 200 */
        NET,
        /** 被踢回登录页 */
        LOGIN,
        /**
         * 被风控挡住（【9010】操作异常，要求输入图片验证码）。
         *
         * v1.16.8 新增。这一种必须单独分出来：它不是程序错，是请求太密被超星
         * 拦了。混进「读取失败」里只会让人一遍遍点重试，越点越封得久。
         */
        VERIFY,
        /**
         * 拿到了页面，但既解析不出作业、页面也没说「没有作业」。
         *
         * v1.16.4 新增。以前这种情况被算成 [OK] + 空列表，于是界面显示
         * 「这些课程暂时没有作业」—— 用户明明有 9 项待交作业。宁可报错，
         * 也不能给一个看起来很正常的假答案。
         */
        UNKNOWN
    }

    private data class Result(
        val course: CourseTasks,
        val tasks: List<WorkTask>,
        val outcome: Outcome,
        val note: String = ""
    )

    private val cancelled = AtomicBoolean(false)

    fun cancel() {
        cancelled.set(true)
    }

    /**
     * 抓取全部课程的作业（阻塞，调用方放在后台线程）。
     */
    fun fetch(courses: List<CourseTasks>): WorkBatch {
        val list = courses.filter { it.courseid.isNotBlank() && it.clazzid.isNotBlank() }
        if (list.isEmpty()) return WorkBatch(emptyList(), emptyList())

        val total = list.size
        val done = AtomicInteger(0)
        val acc = Collections.synchronizedList(ArrayList<WorkTask>())
        val failed = Collections.synchronizedList(ArrayList<String>())
        val noModule = Collections.synchronizedList(ArrayList<String>())
        val notes = Collections.synchronizedList(ArrayList<String>())
        val loginLost = AtomicBoolean(false)
        val blocked = AtomicBoolean(false)

        // 并发度 2 + 每次请求之间至少 480ms（见 [Gate]）。
        //
        // v1.16.7 是 4 并发、没有任何间隔：23 门课 × 3 个请求瞬间打过去，
        // 秒级并发十几，超星直接回【9010】操作异常（要图片验证码），
        // 于是每门课拿到的都是验证页 → 没有 workEnc → 全判「没作业入口」。
        // 宁可慢 20 秒，也不能被当成爬虫。
        val pool = Executors.newFixedThreadPool(minOf(2, total))
        val latch = CountDownLatch(total)

        list.forEach { c ->
            pool.execute {
                try {
                    if (cancelled.get()) return@execute
                    // 已经确认被风控：剩下的一律不再发请求，越试封得越久
                    if (blocked.get()) {
                        notes.add("${c.name.ifBlank { c.courseid }}：被风控拦截，已跳过")
                        return@execute
                    }
                    val r = try {
                        oneCourse(c)
                    } catch (e: Exception) {
                        Result(c, emptyList(), Outcome.NET, e.message.orEmpty())
                    }
                    when (r.outcome) {
                        Outcome.OK -> if (r.tasks.isNotEmpty()) acc.addAll(r.tasks)
                        Outcome.NO_MODULE -> noModule.add(c.name.ifBlank { c.courseid })
                        Outcome.DENIED -> failed.add(c.name.ifBlank { c.courseid })
                        Outcome.LOGIN -> {
                            loginLost.set(true)
                            failed.add(c.name.ifBlank { c.courseid })
                        }
                        Outcome.VERIFY -> {
                            blocked.set(true)
                            failed.add(c.name.ifBlank { c.courseid })
                        }
                        Outcome.NET, Outcome.UNKNOWN ->
                            failed.add(c.name.ifBlank { c.courseid })
                    }
                    // 诊断：每门课的结论都留一行，界面里能看到到底卡在哪一步
                    notes.add(
                        "${c.name.ifBlank { c.courseid }}：" +
                            when (r.outcome) {
                                Outcome.OK -> "读到 ${r.tasks.size} 项"
                                Outcome.NO_MODULE -> "无作业入口"
                                Outcome.DENIED -> "被拒"
                                Outcome.LOGIN -> "登录失效"
                                Outcome.VERIFY -> "被要求验证码"
                                Outcome.NET -> "网络错误"
                                Outcome.UNKNOWN -> "页面读不懂"
                            } + if (r.note.isNotBlank()) " · ${r.note.take(90)}" else ""
                    )
                    if (r.note.isNotBlank()) {
                        AppLog.w("Chaoxing", "作业 ${c.name}：${r.outcome} ${r.note}")
                    }
                } finally {
                    latch.countDown()
                    if (!cancelled.get()) {
                        onTick(done.incrementAndGet(), total, WorkTask.sort(acc.toList()))
                    }
                }
            }
        }

        // 整体兜底：节流之后 23 门课大约 30~45 秒，留足余量
        val finished = latch.await(150, TimeUnit.SECONDS)
        pool.shutdownNow()
        if (!finished) AppLog.w("Chaoxing", "作业抓取整体超时，返回已拿到的 ${acc.size} 条")
        if (noModule.size == total && total > 0) {
            AppLog.w(
                "Chaoxing",
                "作业：$total 门课全都找不到作业 iframe —— 课程页结构可能变了，" +
                    "或者 CHAPTER_URL 返回的不是学生课程页"
            )
        } else if (noModule.isNotEmpty()) {
            AppLog.i(
                "Chaoxing",
                "作业：${noModule.size} 门课没有作业模块（${noModule.take(4).joinToString("、")}）"
            )
        }
        if (loginLost.get()) AppLog.w("Chaoxing", "作业：抓取过程中会话失效")
        if (blocked.get()) AppLog.w("Chaoxing", "作业：被超星风控拦截（9010），本次已中止")
        return WorkBatch(
            tasks = WorkTask.sort(acc.toList()),
            failed = failed.distinct(),
            loginLost = loginLost.get(),
            noModule = noModule.distinct(),
            notes = notes.toList(),
            blocked = blocked.get()
        )
    }

    // ---------------------------------------------------------------- 单门课

    private fun oneCourse(c: CourseTasks): Result {
        // ⓪ 令牌缓存：上一次成功过就用同一套 enc/t/workEnc 直接要列表。
        //    `stucoursemiddle` 是最容易被风控盯上的入口（23 门课连打），
        //    重试时能省掉这一趟就省掉一趟。
        val key = c.courseid + "|" + c.clazzid
        cache[key]?.let { tok ->
            if (System.currentTimeMillis() - tok.at < CACHE_TTL_MS) {
                val r = fetchList(c, workListUrl(c, tok.enc, tok.t, tok.workEnc), tok.pageUrl)
                if (r.outcome == Outcome.OK || r.outcome == Outcome.VERIFY ||
                    r.outcome == Outcome.LOGIN
                ) return r
                cache.remove(key)
            }
        }

        // ① 进入课程：`stucoursemiddle` 302 到 `mycourse/stu?…&enc=…&t=…`。
        //
        //    这一步是**唯一**能拿到成对 enc + t 的入口，实测（真实账号）：
        //    - `t` 自己造（currentTimeMillis）→ 课程页只剩 754 字节空壳；
        //    - 章节页那个同名 enc 是另一套令牌 → 同样是空壳。
        //    主机走 **mooc1-api**（见 [workListUrl] 的说明），mooc1 那条路
        //    实测已经被风控锁死，换网关才通。
        var page = fetch(middleUrl(c, api = true), SessionManager.COURSES_URL)
        if (page.blocked) return Result(c, emptyList(), Outcome.VERIFY, page.note)
        if (page.login) return Result(c, emptyList(), Outcome.LOGIN)
        if (!page.ok) {
            // 网关不认这条路径时才退回 mooc1（它更容易被风控，只作备胎）
            page = fetch(middleUrl(c, api = false), SessionManager.COURSES_URL)
            if (page.blocked) return Result(c, emptyList(), Outcome.VERIFY, page.note)
            if (page.login) return Result(c, emptyList(), Outcome.LOGIN)
            if (!page.ok) {
                return Result(c, emptyList(), Outcome.NET, page.note.ifBlank { "进入课程失败" })
            }
        }

        val enc = encFromUrl(page.url)
        if (enc.isBlank()) {
            return Result(
                c, emptyList(), Outcome.UNKNOWN,
                "落地地址没有 enc：${page.url.take(100)}"
            )
        }
        val t = tFromUrl(page.url)

        // ② 作业令牌与 Referer 都取自**这一张落地页**。
        //
        //    v1.16.8 之前还专门再请求一次 `pageHeader=8` 的作业页签，理由是
        //    「作业页有防盗链，Referer 必须是作业页签」。2026-11-26 实测推翻：
        //    拿落地页（pageHeader=-1）当 Referer，`work/list` 照样正常返回。
        //    少一次请求 = 少一份被风控的概率，23 门课能省 23 个请求。
        val tabUrl = page.url
        val workEnc = WorkParser.extractWorkEnc(page.body)

        val workUrl = if (workEnc.isNotBlank()) {
            workListUrl(c, enc, t, workEnc)
        } else {
            // 老路径兜底：万一哪天服务端真的把 iframe 渲染进 HTML 了
            WorkParser.extractWorkUrl(page.body, c.courseid, c.clazzid, c.cpi, enc)
        }

        if (workUrl.isNullOrBlank()) {
            return Result(
                c, emptyList(), Outcome.NO_MODULE,
                "课程页 ${page.body.length} 字，无 workEnc 也无 iframe"
            )
        }

        val r = fetchList(c, workUrl, tabUrl)
        if (r.outcome == Outcome.OK) {
            cache[key] = Tok(enc, t, workEnc, tabUrl, System.currentTimeMillis())
        }
        return r
    }

    /**
     * 拉作业列表并**自动翻完所有分页**。
     *
     * 列表一页 12 条，超出的部分只存在于第 2 页起（高数实测 12 + 9 = 21 条，
     * 顶部进度条写的就是 18/21）。不翻页会漏掉 43% 的作业，而且漏掉的
     * 恰好都是**早期作业** —— 表现为「越久远的作业越看不到」，和用户描述一致。
     */
    private fun fetchList(c: CourseTasks, firstUrl: String, referer: String): Result {
        val ref = referer.ifBlank { chapterUrl(c) }
        var first = fetch(firstUrl, ref)
        if (first.blocked) return Result(c, emptyList(), Outcome.VERIFY, first.note)
        if (first.login) return Result(c, emptyList(), Outcome.LOGIN)
        // 主地址失败时换 `mooc-ans` 这条老路径再试一次：两个域名前缀服务端都在用，
        // 真实页面里的分页链接走的就是 mooc-ans（详见 WorkParser.nextPageUrl）
        if (!first.ok && firstUrl.contains("mooc1-api.chaoxing.com")) {
            val alt = firstUrl.replace("mooc1-api.chaoxing.com", "mooc1.chaoxing.com")
            val again = fetch(alt, ref)
            if (again.blocked) return Result(c, emptyList(), Outcome.VERIFY, again.note)
            if (again.ok && again.body.isNotBlank()) first = again
        }
        if (!first.ok) return Result(c, emptyList(), Outcome.NET, first.note)
        if (first.body.isBlank()) return Result(c, emptyList(), Outcome.NET, "作业页空正文")

        val listHtml = first.body
        var parsed = WorkParser.parseList(listHtml, c.courseid, c.name, System.currentTimeMillis())

        // ⑥ PC 版解析不出来 → 换手机 UA 再要一次。服务端按 UA 下发不同模板，
        //    移动版那种卡片布局解析器已经能吃了（见 WorkParser.parseMobileCards）。
        if (parsed.tasks.isEmpty() && !parsed.emptyHint && !parsed.denied) {
            val mobile = fetch(firstUrl, ref, MOBILE_UA)
            if (mobile.ok && mobile.body.isNotBlank() && mobile.body != listHtml) {
                val again = WorkParser.parseList(
                    mobile.body, c.courseid, c.name, System.currentTimeMillis()
                )
                if (again.tasks.isNotEmpty()) {
                    AppLog.i("Chaoxing", "作业 ${c.name}：PC 版 0 条，手机版拿到 ${again.tasks.size} 条")
                    parsed = again
                }
            }
        }

        // 翻页（只在第一页确实解析出东西时才翻，避免对着错误页面空转）
        if (parsed.tasks.isNotEmpty()) {
            val pages = WorkParser.pageCount(listHtml)
            if (pages > 1) {
                val acc = ArrayList(parsed.tasks)
                val seen = HashSet<String>()
                acc.forEach { seen.add(it.workId.ifBlank { it.title }) }
                var pageNo = 1
                while (pageNo < pages && acc.size < 300) {
                    pageNo++
                    val u = WorkParser.nextPageUrl(
                        listHtml, c.courseid, c.clazzid, c.cpi, pageNo, firstUrl
                    )
                    val r = fetch(u, firstUrl)
                    if (!r.ok) break
                    val p = WorkParser.parseList(
                        r.body, c.courseid, c.name, System.currentTimeMillis()
                    )
                    if (p.tasks.isEmpty()) break
                    var added = 0
                    p.tasks.forEach { t ->
                        if (seen.add(t.workId.ifBlank { t.title })) {
                            acc.add(t)
                            added++
                        }
                    }
                    if (added == 0) break
                }
                if (acc.size > parsed.tasks.size) {
                    AppLog.i("Chaoxing", "作业 ${c.name}：$pages 页共 ${acc.size} 条（含翻页）")
                    parsed = WorkParser.Parsed(acc, parsed.denied, parsed.emptyHint)
                }
            }
        }

        return when {
            parsed.tasks.isNotEmpty() -> Result(c, parsed.tasks, Outcome.OK)
            parsed.denied -> Result(c, emptyList(), Outcome.DENIED, "服务端判无权限，令牌可能已过期")
            parsed.emptyHint -> Result(c, emptyList(), Outcome.OK, "页面明确显示暂无作业")
            else -> Result(
                c, emptyList(), Outcome.UNKNOWN,
                "作业页 ${listHtml.length} 字，解析 0 条且无空态文案；开头：" +
                    listHtml.replace(Regex("\\s+"), " ").take(160)
            )
        }
    }

    /** 任务点那边的课程页入口（不带 enc，服务端会补齐） */
    private fun chapterUrl(c: CourseTasks): String =
        "${SessionManager.CHAPTER_URL}?courseid=${c.courseid}" +
            "&clazzid=${c.clazzid}&cpi=${c.cpi}"

    /** 标准「进入课程」入口：302 到 mycourse/stu?…&enc=…，作业页要的 stuenc 就在里面 */
    private fun middleUrl(c: CourseTasks, api: Boolean = true): String =
        (if (api) "https://mooc1-api.chaoxing.com" else "https://mooc1.chaoxing.com") +
            "/visit/stucoursemiddle?courseid=${c.courseid}" +
            "&clazzid=${c.clazzid}&cpi=${c.cpi}&vc=1&ismooc2=1&v=2"


    /**
     * 作业列表地址。
     *
     * 注意主机是 **mooc1-api**，不是 mooc1：
     * 2026-11 实测，同一账号同一份 cookie，`mooc1.chaoxing.com/mooc2/work/list`
     * 会返回 202 + 【9010】验证码页，而 `mooc1-api.chaoxing.com` 同一路径正常
     * 返回列表，而且是**中文状态**（未交 / 待批阅）—— 少了解析英文模板这一层不确定。
     * 这条网关本来就是 App 自己在用，风控策略明显宽松。
     */
    private fun workListUrl(c: CourseTasks, enc: String, t: String, workEnc: String): String =
        buildString {
            append("https://mooc1-api.chaoxing.com/mooc2/work/list")
            append("?courseId=").append(c.courseid)
            append("&classId=").append(c.clazzid)
            append("&cpi=").append(c.cpi)
            append("&ut=s")
            if (t.isNotBlank()) append("&t=").append(t)
            if (enc.isNotBlank()) append("&stuenc=").append(enc)
            append("&enc=").append(workEnc)
        }

    /** 从课程页地址里取 enc（就是作业页要的 stuenc） */
    private fun encFromUrl(url: String): String =
        Regex("[?&]enc=([a-fA-F0-9]{16,})").find(url)?.groupValues?.get(1).orEmpty()

    /** 从课程页地址里取 t。它和 enc 是服务端成对下发的，自己造的一律是空壳 */
    private fun tFromUrl(url: String): String =
        Regex("[?&]t=(\\d{10,})").find(url)?.groupValues?.get(1).orEmpty()

    /**
     * 从课程页正文里取 enc。两种写法都见过：
     *  - 内嵌 iframe / 链接上的 `?courseid=..&enc=…`（最常见）
     *  - 脚本变量 `enc: "…"`
     */
    private fun encFromHtml(html: String): String =
        Regex("[?&]enc=([a-fA-F0-9]{16,})").find(html)?.groupValues?.get(1)
            ?: Regex("""(?:enc|courseEnc)["']?\s*[:=]\s*["']([a-fA-F0-9]{16,})["']""").find(html)
                ?.groupValues?.get(1).orEmpty()

    // ---------------------------------------------------------------- HTTP

    /**
     * 一次 GET 的结果。
     *
     * [url] 是**跟完重定向之后**的地址：`stucoursemiddle` 会 302 到
     * `mycourse/stu?…&enc=…`，那个 enc 只能从最终地址里拿。
     */
    private class Page(
        val body: String,
        val url: String,
        val ok: Boolean,
        val login: Boolean = false,
        /** 被风控拦住（9010 验证码页）。单独标出来，别当成普通失败 */
        val blocked: Boolean = false,
        val note: String = ""
    )

    private fun fetch(
        url: String,
        referer: String,
        ua: String = SessionManager.DESKTOP_UA
    ): Page {
        val clean = url.replace("&amp;", "&")
        val req = try {
            Request.Builder()
                .url(clean)
                .header("User-Agent", ua)
                .header(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .apply { if (referer.isNotBlank()) header("Referer", referer) }
                .build()
        } catch (e: IllegalArgumentException) {
            return Page("", "", false, note = "地址非法：${clean.take(80)}")
        }
        // 请求节流：所有课程共用同一道闸门
        Gate.await()
        return try {
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val body = resp.body?.string().orEmpty()
                if (finalUrl.contains("passport.chaoxing.com/login") ||
                    body.take(2000).contains("passport.chaoxing.com/login")
                ) {
                    return Page("", finalUrl, false, login = true)
                }
                if (isBlocked(finalUrl, body)) {
                    return Page(
                        "", finalUrl, false, blocked = true,
                        note = "【9010】操作异常，被要求输入验证码"
                    )
                }
                if (!resp.isSuccessful) return Page("", finalUrl, false, note = "HTTP ${resp.code}")
                if (body.isBlank()) return Page("", finalUrl, false, note = "空正文")
                Page(body, finalUrl, true)
            }
        } catch (e: IOException) {
            Page("", "", false, note = "${e::class.java.simpleName}：${e.message.orEmpty().take(60)}")
        } catch (e: Exception) {
            Page("", "", false, note = e.message.orEmpty().take(60))
        }
    }

    /** 风控页识别：地址被踢到 antispider，或正文里是那张「操作异常」提示页 */
    private fun isBlocked(url: String, body: String): Boolean =
        url.contains("antispider", ignoreCase = true) ||
            body.contains("antispiderShowVerify") ||
            body.contains("操作异常") ||
            (body.contains("请输入图片中的验证码") && body.length < 20000)

    /**
     * 全局节流闸门。
     *
     * 超星对「短时间大量页面请求」非常敏感：v1.16.7 用 4 线程无间隔跑完 23 门课，
     * 实测同一个账号、同一台机器直接收到【9010】操作异常 + 图片验证码，
     * 之后所有课程页都返回验证页 —— 只要被拦一次，后面每个请求都是废的。
     *
     * 1.1 秒间隔 + 2 线程 ≈ 每秒 1 个请求。实测（2026-11-26）：0.5 秒一发，
     * 第 16 门课就被拦；放到 1 秒一发才稳。慢一点总比全盘失败强。
     */
    private object Gate {
        private const val MIN_GAP_MS = 1100L
        private var last = 0L

        @Synchronized
        fun await() {
            val now = System.currentTimeMillis()
            val wait = last + MIN_GAP_MS - now
            if (wait > 0) {
                try {
                    Thread.sleep(wait + (0..90).random())
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            last = System.currentTimeMillis()
        }
    }

    /** 课程 → 上次成功用到的令牌（进程内缓存，重启即失效） */
    private data class Tok(
        val enc: String,
        val t: String,
        val workEnc: String,
        val pageUrl: String,
        val at: Long
    )

    companion object {
        private const val CACHE_TTL_MS = 25 * 60 * 1000L
        private val cache = java.util.concurrent.ConcurrentHashMap<String, Tok>()

        /** 手机 UA：PC 版页面解析不出来时用它重试，服务端会换成移动版模板 */
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        /**
         * 全局共用：连接复用能让 46 个请求省掉绝大部分 TLS 握手。
         *
         * Cookie 不走 OkHttp 自己的存储，而是桥接系统 CookieManager ——
         * 登录态在 WebView 里，两套 cookie 各存各的必然对不上。
         */
        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .cookieJar(WebCookieJar)
                // 兜底：`Cookie.parse` 遇到古怪字符会返回 null，那条 cookie 就悄悄丢了，
                // 表现为「有的站正常、有的站 302」。这里直接把 CookieManager 的原始
                // 字符串塞进请求头，解析失败也照样能通过鉴权。
                .addInterceptor { chain ->
                    val req = chain.request()
                    if (req.header("Cookie") != null) return@addInterceptor chain.proceed(req)
                    val raw = runCatching {
                        CookieManager.getInstance().getCookie(req.url.toString())
                    }.getOrNull().orEmpty()
                    val next = if (raw.isBlank()) req
                    else req.newBuilder().header("Cookie", raw).build()
                    chain.proceed(next)
                }
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        /** 把系统的 CookieManager 接给 OkHttp（读写双向） */
        private object WebCookieJar : CookieJar {
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val raw = runCatching {
                    CookieManager.getInstance().getCookie(url.toString())
                }.getOrNull().orEmpty()
                if (raw.isBlank()) return emptyList()
                return raw.split(";").mapNotNull { pair ->
                    runCatching { Cookie.parse(url, pair.trim()) }.getOrNull()
                }
            }

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                if (cookies.isEmpty()) return
                val cm = CookieManager.getInstance()
                cookies.forEach { c -> runCatching { cm.setCookie(url.toString(), c.toString()) } }
            }
        }
    }
}
