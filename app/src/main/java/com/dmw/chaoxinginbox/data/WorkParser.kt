package com.dmw.chaoxinginbox.data

import cn.aufe.campus.util.AppLog
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 学习通作业页的 HTML 解析（v1.16.3 从 [WorkHttp] 抽出，便于单测）。
 *
 * 抽出来的理由很直接：网络能不能通要看账号和网络，**解析对不对只取决于 HTML**，
 * 后者完全可以用构造出来的页面离线验证。把这两件事分开之后，
 * 解析逻辑可以写一堆用例覆盖「结构变了」的各种情况，而不用连学习通。
 *
 * ## 不锚定容器类名
 *
 * 作业列表的容器叫过 `workList`、`ulDiv`、`work-list`…每次改版都换名字。
 * 所以这里锚定的是**业务特征**：一条作业一定能点进详情页，也就是一定带
 * `workId`。三路兜底按可靠性排序：
 *
 * 1. `li[data]` —— 服务端把详情直链塞在 `data` 属性里，最可靠；
 * 2. `li[data-workid]` —— 较新的版本把 workId 单独拆成属性；
 * 3. 任何 `a[href*=workId]` 的最近祖先 `li` —— 连 data 属性都没有的版本也能吃。
 */
object WorkParser {

    class Parsed(
        val tasks: List<WorkTask>,
        /** 页面明确说「无权限」——和「这门课没作业」是两件事 */
        val denied: Boolean,
        /**
         * 页面里出现了明确的空态文案（「暂无作业」之类）。
         *
         * v1.16.4 加这个是因为踩了个坑：解析不出任何条目时，上层一律当成
         * 「这门课没作业」，于是 23 门课读出来 0 条，界面理直气壮地写
         * 「这些课程暂时没有作业」——而用户明明有 9 项待交作业。
         * 现在「页面说没有」和「我们没读懂」必须分开：
         * 只有 [emptyHint] 为 true 才算真的没作业，否则算读取失败。
         */
        val emptyHint: Boolean = false
    )

    /**
     * 从课程页 HTML 里找作业列表地址。
     *
     * 优先读 `#frame_content-zy` 的 src：那是服务端自己拼好的完整地址，
     * `t` / `stuenc` / `enc` 三个令牌都在里面，不需要我们猜任何一个。
     * 退而求其次才扫引号字符串，最后才用 workEnc 手工拼。
     */
    fun extractWorkUrl(
        html: String,
        courseId: String,
        clazzid: String,
        cpi: String,
        /** 课程页地址上的 enc，手工拼地址时要用作 stuenc */
        stuenc: String = ""
    ): String? {
        // ① 作业 tab 的 iframe。
        //    注意必须再校验一次 src 含 work/list：`frame_content-zy` 这个 id 是
        //    「当前选中的页签」的容器，切到「资料」页签时它装的是 pdf/doc 模块，
        //    拿它当作业地址会去请求一个文档预览页，然后解析出 0 条。
        val candidates = ArrayList<String>()
        runCatching {
            val doc = Jsoup.parse(html)
            doc.select("iframe#frame_content-zy[src]").forEach { addCandidate(candidates, it.attr("src")) }
            doc.select("iframe[src]").forEach { addCandidate(candidates, it.attr("src")) }
        }
        candidates.firstOrNull()?.let { return normalize(it) }

        // ② 扫引号里的地址（有的课程页把 url 写在脚本变量里）。
        //    `data-url="https://mooc1.chaoxing.com/mooc2/work/list"` 这类**导航模板**
        //    也长这样，但它一个参数都没有 —— v1.16.3 就是被它骗了：请求裸地址拿到
        //    一个空壳页，解析 0 条，再被当成「这门课没作业」，23 门课全军覆没。
        //    所以这里必须要求带 courseId 之类能定位到课程的参数。
        WORK_URL_RE.findAll(html).forEach { m ->
            if (addCandidate(candidates, m.groupValues[1])) return@forEach
        }
        candidates.firstOrNull()?.let { return normalize(it) }

        // ③ 只有 workEnc：自己拼（参数顺序按抓包里的真实地址）
        val enc = WORK_ENC_RE.find(html)?.groupValues?.get(1) ?: return null
        if (enc.isBlank()) return null
        val se = stuenc.ifBlank { STU_ENC_RE.find(html)?.groupValues?.get(1).orEmpty() }
        AppLog.w("Chaoxing", "作业页没找到 iframe，用 workEnc 手工拼地址")
        return buildString {
            append("https://mooc1.chaoxing.com/mooc2/work/list")
            append("?courseId=").append(courseId)
            append("&classId=").append(clazzid)
            append("&cpi=").append(cpi)
            append("&ut=s&enc=").append(enc)
            if (se.isNotBlank()) append("&stuenc=").append(se)
            append("&isdisplaytable=2&pageNum=1&t=").append(System.currentTimeMillis())
        }
    }

    /**
     * 从课程页 HTML 里取**作业模块令牌** `workEnc`。
     *
     * 这是 v1.16.7 的关键修正。之前的版本一直在课程页里找 `iframe#frame_content-zy`，
     * 找得到就用它的 src 当作业地址 —— 实测（2026-11-26，真实账号 23 门课）发现：
     *
     * > **服务端返回的课程页 HTML 里根本没有那个 iframe。**
     *
     * `pageHeader=8` 只是让前端 JS 知道该往哪插，iframe 是脚本动态 createElement
     * 出来的。所以纯 HTTP 抓取永远看不见它，[extractWorkUrl] 每次都返回 null，
     * 每门课都被判成「没有作业入口」——界面上就是那句「作业列表没读出来」。
     *
     * 真正稳定存在的是这个隐藏域：
     *
     * ```html
     * <input type="hidden" id="workEnc" name="workEnc" value="87198f35…">
     * ```
     *
     * 拿到它就能自己拼作业地址，完全不必依赖 DOM 里的 iframe。
     */
    fun extractWorkEnc(html: String): String =
        WORK_ENC_RE.find(html)?.groupValues?.get(1).orEmpty()

    /**
     * 作业列表一共几页。
     *
     * 列表页底部用 jQuery 分页插件渲染：`$("#page").paging({ nowPage:1, pageNum:2, … })`，
     * 每页 12 条。一页装不下时**剩下的作业只存在于第 2 页**，不翻页就会漏
     * （实测高数：第 1 页 12 条 + 第 2 页 9 条 = 21 条，顶部进度条写的也是 18/21）。
     */
    fun pageCount(html: String): Int {
        val m = Regex("""pageNum\s*:\s*(\d+)\s*,""").find(html) ?: return 1
        return m.groupValues[1].toIntOrNull()?.coerceIn(1, 50) ?: 1
    }

    /**
     * 第 [page] 页的地址。
     *
     * 翻页按钮的 onclick 里写死了拼接规则，照抄即可 —— 注意两个细节：
     * 1. 路径带 `/mooc-ans/` 前缀，和首屏的 `/mooc2/work/list` 不一样；
     * 2. `enc` 用的是页面隐藏域里的 **workEnc**（不是课程页的 stuenc）。
     */
    fun nextPageUrl(
        html: String,
        courseId: String,
        clazzid: String,
        cpi: String,
        page: Int,
        /** 第 1 页的地址：给了就沿用它（同一网关、同一套参数），只改 pageNum */
        baseUrl: String = ""
    ): String {
        if (baseUrl.isNotBlank()) {
            return if (baseUrl.contains("pageNum=")) {
                Regex("pageNum=\\d+").replace(baseUrl) { "pageNum=$page" }
            } else {
                baseUrl + (if (baseUrl.contains("?")) "&" else "?") + "pageNum=$page"
            }
        }
        val workEnc = Regex("""id="enc"\s+value="([a-fA-F0-9]{16,})"""")
            .find(html)?.groupValues?.get(1)
            .orEmpty()
            .ifBlank { extractWorkEnc(html) }
        return buildString {
            append("https://mooc1.chaoxing.com/mooc-ans/mooc2/work/list")
            append("?courseId=").append(courseId)
            append("&classId=").append(clazzid)
            append("&cpi=").append(cpi)
            if (workEnc.isNotBlank()) append("&enc=").append(workEnc)
            append("&status=0&pageNum=").append(page)
            append("&topicId=0")
        }
    }

    /** 把一个疑似作业地址塞进候选；不合格的（模板地址、脚本拼接）直接丢掉 */
    private fun addCandidate(out: MutableList<String>, raw: String): Boolean {        if (raw.isBlank()) return false
        if (raw.contains("\${") || raw.contains("'+") || raw.contains("\"+")) return false
        if (!looksLikeWorkList(raw)) return false
        if (out.any { it == raw }) return false
        out.add(raw)
        return true
    }

    /**
     * 是不是**能直接用**的作业列表地址。
     *
     * 只认带课程标识的：`courseId=123`、或者 32 位 `enc=…`。
     * 裸的 `…/mooc2/work/list` 是导航模板，请求它只会拿到空壳。
     */
    private fun looksLikeWorkList(raw: String): Boolean {
        if (!raw.contains("work/list") && !raw.contains("workList")) return false
        val hasCourse = Regex("[?&]courseId=\\d+").containsMatchIn(raw)
        val hasEnc = Regex("[?&](?:stu)?enc=[a-fA-F0-9]{16,}").containsMatchIn(raw)
        return hasCourse || hasEnc
    }

    /** 把相对地址补成绝对地址（iframe src 有时是 `/mooc2/work/list?…`） */
    private fun normalize(raw: String): String {
        var u = raw.replace("&amp;", "&").trim()
        u = when {
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> "https://mooc1.chaoxing.com$u"
            !u.startsWith("http") -> "https://mooc1.chaoxing.com/$u"
            else -> u
        }
        return u
    }

    /**
     * 解析作业列表 HTML。
     *
     * @param now 抓取时刻，用来把「剩余 90 小时」反推成绝对截止时间
     */
    fun parseList(
        html: String,
        courseId: String,
        courseName: String,
        now: Long
    ): Parsed {
        // 无权限时服务端返回很短的错误页，正文里带「无权限」
        val denied = DENY_RE.containsMatchIn(html.take(6000))

        val doc = Jsoup.parse(html)
        val rows = LinkedHashSet<Element>()
        doc.select("li[data]").forEach { rows.add(it) }
        doc.select("li[data-workid]").forEach { rows.add(it) }
        doc.select("div.workList li, ul.workList li, #workList li, .work-list li, .ulDiv li")
            .forEach { rows.add(it) }
        doc.select("a[href*=workId], a[href*=doHomeWorkNew], a[href*=work/dowork]")
            .forEach { a -> (a.closest("li") ?: a.parent())?.let { rows.add(it) } }

        val out = ArrayList<WorkTask>()
        val seen = HashSet<String>()
        rows.forEach { li ->
            val t = toTask(li, courseId, courseName, now) ?: return@forEach
            val key = t.workId.ifBlank { "${t.title}@${t.statusText}" }
            if (seen.add(key)) out.add(t)
        }

        // 三路 li 全落空 → 页面大概率是**移动版**（App 内打开作业页看到的就是那种
        // 卡片布局：标题一行、状态和「剩余 111 小时 4 分钟」一行），DOM 里既没有
        // li[data] 也没有 workId 链接。这时候靠「剩余 N 小时」这个业务特征锚定。
        if (out.isEmpty()) {
            parseMobileCards(doc, courseId, courseName, now).forEach { t ->
                val key = t.workId.ifBlank { "${t.title}@${t.statusText}" }
                if (seen.add(key)) out.add(t)
            }
        }

        if (out.isEmpty() && !denied) {
            // 结构对不上时留证据：下次看日志就知道服务端返回了什么
            val probe = html.replace(Regex("\\s+"), " ").take(1200)
            AppLog.w("Chaoxing", "作业页解析出 0 条（$courseName），正文开头：$probe")
        }
        // 0 条 + 页面没明说「没有作业」→ 交给上层判成读取失败，不能谎报「没作业」
        val emptyHint = out.isEmpty() && !denied && EMPTY_RE.containsMatchIn(
            Jsoup.parse(html).text().take(3000)
        )
        return Parsed(out, denied, emptyHint)
    }

    /**
     * 移动版作业卡的解析（v1.16.6）。
     *
     * 用户在 App 里点开作业页看到的长这样：
     *
     * ```
     * [作业]  "一课一品"作业提交平台
     *         待批阅                     剩余111小时4分钟
     * ```
     *
     * 这种页面上没有 `li[data]`，也没有 `workId` 链接，前三路全都抓瞎。
     * 唯一稳定的是「剩余 N 小时 M 分钟」这句 —— 作业列表里只有已开放的作业带它，
     * 导航栏、表头、按钮都不会有。拿它当锚点，往上找那个同时含状态词的容器。
     */
    private fun parseMobileCards(
        doc: org.jsoup.nodes.Document,
        courseId: String,
        courseName: String,
        now: Long
    ): List<WorkTask> {
        val out = ArrayList<WorkTask>()
        // 只看自己文本里带「剩余 N」的元素，避免每层祖先都命中
        val anchors = doc.select("body *").filter { el ->
            val own = el.ownText()
            own.isNotBlank() && REMAIN_ANCHOR.containsMatchIn(own)
        }
        anchors.forEach { anchor ->
            val remainText = clean(anchor.ownText()).ifBlank { clean(anchor.text()) }
            var box: Element? = anchor
            var hops = 0
            // 往上爬，直到文本长到足以同时容纳标题 + 状态，且确实含状态词
            while (box != null && hops < 5) {
                val txt = clean(box.text())
                if (box !== anchor && txt.length >= 4 + remainText.length &&
                    STATUS_WORDS.any { txt.contains(it) } && txt.length <= 300
                ) {
                    break
                }
                box = box.parent()
                hops++
            }
            val container = box ?: return@forEach
            val txt = clean(container.text())
            if (txt.length > 300) return@forEach

            val statusText = STATUS_WORDS.firstOrNull { txt.contains(it) } ?: return@forEach
            // 标题 = 去掉状态词与「剩余…」之前的那段，再剥掉行首的「作业」角标
            val cut = listOf(txt.indexOf(statusText), txt.indexOf(remainText))
                .filter { it > 0 }
                .minOrNull() ?: return@forEach
            var title = txt.take(cut).trim()
                .removePrefix("作业 ").removePrefix("作業 ").trim()
            if (title.length < 2) return@forEach

            val href = container.selectFirst("a[href]")?.attr("href").orEmpty()
            val workId = pickParam(href, "workId").ifBlank { pickParam(container.attr("data"), "workId") }
            val rem = remainMs(remainText)
            val deadline = if (rem > 0) now + rem else 0L
            val expired = EXPIRED_RE.containsMatchIn(remainText) || (deadline in 1..now)

            out.add(
                WorkTask(
                    courseId = courseId,
                    courseName = courseName,
                    workId = workId,
                    answerId = pickParam(href, "answerId"),
                    title = title.take(80),
                    status = WorkTask.classify(statusText),
                    statusText = statusText,
                    peerReview = statusText.contains("互评") || statusText.contains("互評"),
                    remainText = remainText,
                    deadlineMs = deadline.takeIf { it > 0 },
                    expired = expired,
                    detailUrl = absolute(href)
                )
            )
        }
        return out
    }

    private fun toTask(
        li: Element,
        courseId: String,
        courseName: String,
        now: Long
    ): WorkTask? {
        val dataAttr = li.attr("data").ifBlank { li.attr("data-workid") }
        val href = li.selectFirst("a[href]")?.attr("href").orEmpty()
        val workId = pickParam(dataAttr, "workId")
            .ifBlank { pickParam(href, "workId") }
            .ifBlank { li.attr("data-workid") }
        val answerId = pickParam(dataAttr, "answerId")
            .ifBlank { pickParam(href, "answerId") }

        // 标题：先专有类名，再从整块文本里剥掉状态词
        val titleEl = li.selectFirst(
            ".overHidden2, .right-content p, .work-title, .tit, .title, .name, a"
        )
        var title = clean(titleEl?.text())
        if (title.isBlank()) {
            val full = clean(li.text())
            val cut = STATUS_WORDS.map { full.indexOf(it) }.filter { it > 0 }.minOrNull()
            title = if (cut != null) full.take(cut).trim() else full
        }
        if (title.length < 2) return null

        // 状态：先专有类名，再整块文本里第一个状态词
        var statusText = clean(
            li.selectFirst(".status, .state, .work-status, .statusText")?.text()
        )
        if (statusText.isBlank()) {
            val full = clean(li.text())
            statusText = STATUS_WORDS.firstOrNull { full.contains(it) }.orEmpty()
        }

        // 既没有 workId、又识别不出状态 → 表头/装饰元素，丢掉
        if (workId.isBlank() && statusText.isBlank()) return null

        // 互评标记有三种写法：单独的小标签、.label 里的文字、或者干脆只写进状态里
        val peer = li.selectFirst(".icon-hp-gy") != null ||
            li.selectFirst(".label")?.text()
                ?.let { it.contains("互评") || it.contains("互評") } == true ||
            statusText.contains("互评") || statusText.contains("互評")

        val timeEl = li.selectFirst(".time, .remain, .deadline, .timeText")
        val remainText = clean(timeEl?.text())
        val rem = remainMs(remainText)
        val byText = EXPIRED_RE.containsMatchIn(remainText)
        val noTime = timeEl == null && remainText.isBlank()
        val deadline = if (!byText && rem > 0) now + rem else 0L
        val expired = byText || noTime || (deadline in 1..now)

        // li 里可能没有 <a>（整块可点），这时 data 属性本身就是详情直链；
        // 但 data-workid 这种纯参数不能当路径拼，否则会变成 https://mooc1.chaoxing.com/workId=1001
        val rawDetail = href.ifBlank {
            dataAttr.takeIf { it.startsWith("/") || it.startsWith("http") }.orEmpty()
        }

        return WorkTask(
            courseId = courseId,
            courseName = courseName,
            workId = workId,
            answerId = answerId,
            title = title.take(80),
            status = WorkTask.classify(statusText),
            statusText = statusText,
            peerReview = peer,
            remainText = remainText,
            deadlineMs = deadline.takeIf { it > 0 },
            expired = expired,
            detailUrl = absolute(rawDetail)
        )
    }

    private fun absolute(href: String): String {
        if (href.isBlank()) return ""
        val h = href.replace("&amp;", "&")
        return when {
            h.startsWith("http") -> h
            h.startsWith("//") -> "https:$h"
            h.startsWith("/") -> "https://mooc1.chaoxing.com$h"
            else -> "https://mooc1.chaoxing.com/$h"
        }
    }

    internal fun clean(s: String?): String =
        s.orEmpty().replace(Regex("\\s+"), " ").trim()

    private fun pickParam(src: String, key: String): String {
        if (src.isBlank()) return ""
        val m = Regex("[?&]${Regex.escape(key)}=([^&#]*)").find(src) ?: return ""
        return runCatching {
            java.net.URLDecoder.decode(m.groupValues[1], "UTF-8")
        }.getOrDefault(m.groupValues[1])
    }

    /** 「剩余 90 小时 37 分钟」→ 毫秒 */
    internal fun remainMs(text: String): Long {
        if (text.isBlank()) return 0
        var ms = 0L
        Regex("(\\d+)\\s*天").find(text)?.let { ms += it.groupValues[1].toLong() * 86_400_000 }
        Regex("(\\d+)\\s*(?:小时|小時|时|時)").find(text)?.let {
            ms += it.groupValues[1].toLong() * 3_600_000
        }
        Regex("(\\d+)\\s*分").find(text)?.let { ms += it.groupValues[1].toLong() * 60_000 }
        return ms
    }

    /** 按「越长越具体」排序：先试「已提交」再试「已交」，避免误判 */
    private val STATUS_WORDS = listOf(
        "待互评", "待互評", "待批阅", "待批閱", "待批改",
        "未提交", "未交", "待交", "已提交", "已交",
        "已完成", "已批改", "已批阅", "已批閱", "已互评", "已互評",
        // 英文模板（Accept-Language 命中 en 时服务端会下发这套词）
        "To be Submitted", "Not Submitted", "To be marked", "To be graded",
        "Submitted", "Completed"
    )

    /** 移动版作业卡的唯一稳定特征：「剩余 111 小时 4 分钟」 */
    private val REMAIN_ANCHOR = Regex("剩余\\s*\\d+")

    private val DENY_RE = Regex("无权限|沒有權限|没有权限|权限不足|非法访问")
    private val EXPIRED_RE = Regex("已结束|已截止|已过期|已過期|已关闭")
    /** 服务端自己说的空态。注意别把「提交后可见」这类说明文案吃进来 */
    private val EMPTY_RE = Regex(
        "暂无作业|暂无作業|没有作业|沒有作業|尚无作业|尚无作業|还没有作业|未发布作业|无作业数据|作业列表为空"
    )
    private val WORK_URL_RE = Regex("""["']([^"']{0,900}?work/list[^"']*)["']""")
    private val WORK_ENC_RE = Regex(
        """(?:id=["']workEnc["'][^>]*value=["']|workEnc["']?\s*[:=]\s*["'])([a-fA-F0-9]{32})""",
        RegexOption.IGNORE_CASE
    )
    private val STU_ENC_RE = Regex("""[?&]stuenc=([a-fA-F0-9]{32})""", RegexOption.IGNORE_CASE)
}
