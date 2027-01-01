package cn.aufe.campus

import com.dmw.chaoxinginbox.data.Notice
import com.dmw.chaoxinginbox.data.WorkFallback
import com.dmw.chaoxinginbox.data.WorkParser
import com.dmw.chaoxinginbox.data.WorkTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 作业模块自检（v1.16.3）。
 *
 * 抓取改成纯 HTTP 之后，能离线验证的东西变多了：HTML 解析不再依赖 WebView，
 * 直接喂字符串给 [WorkParser] 就行。这里用几种**结构差异很大**的页面覆盖
 * 「学习通又改版了」的情况 —— 只要有一条用例挂了，就说明那版结构吃不下了。
 *
 * 网络部分（真实账号能不能通）无法在沙箱验证，只能靠日志里的 outcome 定位。
 */
class WorkTest {

    // ---------------------------------------------------------------- 解析

    private val courseId = "266148045"
    private val courseName = "数据结构"

    /** 最理想的一版：详情直链塞在 li[data] 里，类名齐全 */
    private val standardHtml = """
        <html><body>
        <div class="workList">
          <ul>
            <li data="/mooc2/work/dowork?courseId=266148045&amp;classId=152110160&amp;workId=1001&amp;answerId=&amp;enc=abc">
              <div class="right-content"><p>第一章 绪论作业</p></div>
              <div class="status">未交</div>
              <div class="time">剩余 90 小时 37 分钟</div>
            </li>
            <li data="/mooc2/work/dowork?courseId=266148045&amp;classId=152110160&amp;workId=1002&amp;answerId=77&amp;enc=def">
              <div class="right-content"><p>第二章 线性表作业</p></div>
              <div class="status">待批阅</div>
              <div class="time">剩余 2 天 3 小时</div>
            </li>
            <li data="/mooc2/work/dowork?courseId=266148045&amp;workId=1003&amp;answerId=88&amp;enc=ghi">
              <div class="right-content"><p>第三章 栈与队列</p></div>
              <div class="status">已完成</div>
            </li>
          </ul>
          <div id="page"><ul><li>1</li><li>2</li><li>下一页</li></ul></div>
        </div>
        </body></html>
    """.trimIndent()

    /** 只给链接、没有 data 属性的一版 */
    private val linkOnlyHtml = """
        <html><body>
        <ul class="list">
          <li>
            <a href="/mooc2/work/dowork?workId=2002&amp;answerId=&amp;enc=x">第四章 树与二叉树</a>
            <span class="status">待互评</span>
            <span class="time">剩余 5 小时</span>
          </li>
        </ul>
        </body></html>
    """.trimIndent()

    @Test
    fun parseStandardStructure() {
        val now = 1_700_000_000_000L
        val p = WorkParser.parseList(standardHtml, courseId, courseName, now)

        assertEquals("三条作业都应解析出来", 3, p.tasks.size)
        assertTrue("正常页面不该判无权限", !p.denied)

        val a = p.tasks[0]
        assertEquals("1001", a.workId)
        assertEquals("第一章 绪论作业", a.title)
        assertEquals(WorkTask.STATUS_PENDING, a.status)
        // 90h37m = 90*3600000 + 37*60000
        assertEquals(now + 90 * 3_600_000L + 37 * 60_000L, a.deadlineMs)
        assertTrue("有剩余时间就不该判过期", !a.expired)
        assertTrue("详情链接应补成绝对地址", a.detailUrl.startsWith("https://mooc1.chaoxing.com/"))

        val b = p.tasks[1]
        assertEquals("77", b.answerId)
        assertEquals(WorkTask.STATUS_GRADING, b.status)
        assertEquals(now + 2 * 86_400_000L + 3 * 3_600_000L, b.deadlineMs)

        // 服务端对已截止/已完成的处理是把 .time 删掉
        val c = p.tasks[2]
        assertEquals(WorkTask.STATUS_DONE, c.status)
        assertTrue("没有 .time 视为已截止", c.expired)
        assertNull("没有剩余时间就不该编一个出来", c.deadlineMs)
    }

    @Test
    fun parseLinkOnlyStructure() {
        val now = 1_700_000_000_000L
        val p = WorkParser.parseList(linkOnlyHtml, courseId, courseName, now)
        assertEquals(1, p.tasks.size)
        val t = p.tasks[0]
        assertEquals("2002", t.workId)
        assertEquals("第四章 树与二叉树", t.title)
        assertEquals(WorkTask.STATUS_PEER, t.status)
        assertTrue("互评作业要标出来", t.peerReview)
        assertEquals(now + 5 * 3_600_000L, t.deadlineMs)
    }

    @Test
    fun parseDeniedPage() {
        val html = "<html><body><div class='tip'>无权限访问该页面，请重新进入课程</div></body></html>"
        val p = WorkParser.parseList(html, courseId, courseName, System.currentTimeMillis())
        assertEquals(0, p.tasks.size)
        assertTrue("这是「无权限」，不是「没作业」", p.denied)
    }

    @Test
    fun parseEmptyListPage() {
        val html = "<html><body><div class='workList'><ul></ul></div></body></html>"
        val p = WorkParser.parseList(html, courseId, courseName, System.currentTimeMillis())
        assertEquals(0, p.tasks.size)
        assertTrue("空列表不等于无权限", !p.denied)
    }

    @Test
    fun ignoreHeaderRows() {
        // 表头 / 空占位既没有 workId 也识别不出状态，必须被丢掉
        val html = """
        <html><body><ul>
          <li><span>作业标题</span><span>状态</span><span>剩余时间</span></li>
          <li><div class="empty">暂无作业</div></li>
          <li data="/mooc2/work/dowork?workId=3003"><p>真作业</p><span class="status">未交</span></li>
        </ul></body></html>
        """.trimIndent()
        val p = WorkParser.parseList(html, courseId, courseName, 1_700_000_000_000L)
        assertEquals(1, p.tasks.size)
        assertEquals("3003", p.tasks[0].workId)
    }

    // ---------------------------------------------------------------- 地址提取

    @Test
    fun extractFromIframe() {
        val html = """
        <html><body>
        <iframe id="frame_content-zy"
          src="https://mooc1.chaoxing.com/mooc2/work/list?courseId=1&amp;classId=2&amp;cpi=3&amp;ut=s&amp;t=99&amp;stuenc=aaa&amp;enc=bbb"></iframe>
        </body></html>
        """.trimIndent()
        val url = WorkParser.extractWorkUrl(html, "1", "2", "3")
        assertNotNull(url)
        assertTrue("HTML 实体的 &amp; 必须还原", url!!.contains("&classId=2"))
        assertTrue("令牌要保留", url.contains("enc=bbb") && url.contains("stuenc=aaa"))
    }

    @Test
    fun extractFromScriptVariable() {
        val html = """
        <html><body><script>
          var cfg = { url: '/mooc2/work/list?courseId=1&classId=2&cpi=3&enc=abc' };
        </script></body></html>
        """.trimIndent()
        val url = WorkParser.extractWorkUrl(html, "1", "2", "3")
        assertNotNull(url)
        assertTrue("相对地址要补成绝对", url!!.startsWith("https://mooc1.chaoxing.com/mooc2/work/list"))
    }

    @Test
    fun extractReturnsNullWhenNoWorkModule() {
        // 只提供教学资源的课程页：只有资料 iframe，没有作业的
        val html = """
        <html><body>
        <iframe id="frame_content-zy" src="https://mooc1.chaoxing.com/ananas/modules/pdf/index.html"></iframe>
        </body></html>
        """.trimIndent()
        assertNull("没有作业模块就该返回 null，交给上层记成「无作业」", WorkParser.extractWorkUrl(html, "1", "2", "3"))
    }

    @Test
    fun ignoreBareNavTemplate() {
        // 真实课程页导航栏里就有这条（抓包 2026-11-25）：一个参数都没有。
        // v1.16.3 把它当作业地址去请求，拿到空壳页解析 0 条 → 谎报「没有作业」。
        val html = """
        <html><body>
        <li pageheader="8" class="curNav" dataname="zy">
          <a href="javascript:void(0);" data-url="https://mooc1.chaoxing.com/mooc2/work/list">作业</a>
        </li>
        </body></html>
        """.trimIndent()
        assertNull(
            "裸的导航模板没有 courseId/enc，不能当作业页",
            WorkParser.extractWorkUrl(html, "1", "2", "3")
        )
    }

    @Test
    fun preferRealIframeOverNavTemplate() {
        // 页面上同时存在裸模板和真 iframe，必须挑带参数的 iframe
        val html = """
        <html><body>
        <a data-url="https://mooc1.chaoxing.com/mooc2/work/list">作业</a>
        <iframe id="frame_content-zy"
          src="https://mooc1.chaoxing.com/mooc2/work/list?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;ut=s&amp;t=1&amp;stuenc=aabbccdd11223344aabbccdd11223344&amp;enc=87198f350981809adcf18c553a09d7db"></iframe>
        </body></html>
        """.trimIndent()
        val url = WorkParser.extractWorkUrl(html, "266148045", "152110160", "563912206")
        assertNotNull(url)
        assertTrue(url!!.contains("courseId=266148045"))
        assertTrue(url.contains("enc=87198f350981809adcf18c553a09d7db"))
    }

    @Test
    fun emptyHintOnlyWhenServerSaysSo() {
        val noHint = WorkParser.parseList(
            "<html><body><div class='workList'><ul></ul></div></body></html>",
            courseId, courseName, 1_700_000_000_000L
        )
        assertTrue("空壳页不能算「真的没作业」", !noHint.emptyHint)

        val hint = WorkParser.parseList(
            "<html><body><div class='empty'>暂无作业</div></body></html>",
            courseId, courseName, 1_700_000_000_000L
        )
        assertTrue("页面自己说暂无作业才算", hint.emptyHint)
    }

    // ---------------------------------------------------------------- 通知兜底

    @Test
    fun fallbackFromNotices() {
        val now = 1_700_000_000_000L
        val notices = listOf(
            Notice("1", "作业：《高等数学（上）》20261119-泰勒中值定理", "11-19", "s", "", true, "", now + 6 * 3_600_000L),
            // 同一份作业连发两条（差一分钟），要去重
            Notice("2", "作业：《高等数学（上）》20261119-泰勒中值定理", "11-19", "s", "", true, "", now + 6 * 3_600_000L + 60_000),
            // 已截止的不算待办
            Notice("3", "作业：《线性代数》第一章", "11-10", "s", "", true, "", now - 1000),
            // 不是作业
            Notice("4", "关于调课的通知", "11-20", "s", "", true, "", now + 3_600_000L),
            // 已批阅的不用催
            Notice("5", "作业：《大学物理》实验报告 已批阅", "11-18", "s", "", true, "", now + 3_600_000L)
        )
        val out = WorkFallback.fromNotices(notices, now)
        // v1.16.6：已批阅的那条不再被扔掉 —— 它证明「这份我已经交了」，
        // 保留下来并标「已完成」，比让它消失或者显示成「未交」都更贴近事实
        assertEquals(2, out.size)
        assertEquals("《高等数学（上）》20261119-泰勒中值定理", out[0].title)
        // 只有布置通知、没有提交凭证 → 待确认，不再谎报「未交」
        assertEquals(WorkTask.STATUS_UNDETERMINED, out[0].status)
        assertEquals(now + 6 * 3_600_000L, out[0].deadlineMs)
        assertEquals(WorkTask.STATUS_DONE, out[1].status)
    }

    // ---------------------------------------------------------------- 模型

    @Test
    fun classifyStatus() {
        assertEquals(WorkTask.STATUS_PENDING, WorkTask.classify("未交"))
        assertEquals(WorkTask.STATUS_PENDING, WorkTask.classify("未 提 交"))
        assertEquals(WorkTask.STATUS_PEER, WorkTask.classify("待互评"))
        assertEquals(WorkTask.STATUS_PEER, WorkTask.classify("待互評"))
        assertEquals(WorkTask.STATUS_GRADING, WorkTask.classify("待批阅"))
        assertEquals(WorkTask.STATUS_GRADING, WorkTask.classify("待批改"))
        assertEquals(WorkTask.STATUS_DONE, WorkTask.classify("已完成"))
        assertEquals(WorkTask.STATUS_DONE, WorkTask.classify("已批阅"))
        assertEquals(WorkTask.STATUS_UNKNOWN, WorkTask.classify("哦"))
    }

    @Test
    fun sortPutsUnfinishedFirst() {
        val now = System.currentTimeMillis()
        val a = WorkTask("1", "A", "1", "", "已完成", WorkTask.STATUS_DONE, "已完成", false, "", 0, false, "")
        val b = WorkTask("1", "A", "2", "", "快截止", WorkTask.STATUS_PENDING, "未交", false, "", now + 60_000, false, "")
        val c = WorkTask("1", "A", "3", "", "晚截止", WorkTask.STATUS_PENDING, "未交", false, "", now + 86400_000, false, "")
        val d = WorkTask("1", "A", "4", "", "待批", WorkTask.STATUS_GRADING, "待批阅", false, "", now + 1000, false, "")
        val sorted = WorkTask.sort(listOf(a, c, d, b))
        assertEquals(listOf("2", "3", "4", "1"), sorted.map { it.workId })
    }

    @Test
    fun summaryCountsSubmittedAsDone() {
        val now = System.currentTimeMillis()
        val list = listOf(
            WorkTask("1", "A", "1", "", "未交", WorkTask.STATUS_PENDING, "未交", false, "", now + 1000, false, ""),
            WorkTask("1", "A", "2", "", "待批", WorkTask.STATUS_GRADING, "待批阅", false, "", now + 1000, false, ""),
            WorkTask("1", "A", "3", "", "已完成", WorkTask.STATUS_DONE, "已完成", false, "", 0, false, "")
        )
        val s = WorkTask.summary(list, 0)
        assertEquals(3, s.total)
        assertEquals(1, s.pending)
        assertEquals(1, s.todo)
        // 待批阅 = 已经交了，等着老师批 → 计入已交
        assertEquals(2, s.submitted)
    }
}
