package cn.aufe.campus

import com.dmw.chaoxinginbox.data.WorkParser
import com.dmw.chaoxinginbox.data.WorkTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 真实页面回归（v1.16.7）。
 *
 * 这里的 HTML 片段全部来自**真实账号抓下来的页面**（2026-11-26），只把课程名和
 * 令牌值换成了假数据，结构一个字符没动。之前几版一直在用"想象中的页面结构"写用例，
 * 所以单测全绿、真机全空 —— 这组用例就是为了堵这个洞。
 *
 * 它复现的是这样一个事实：
 *
 * > 带 `pageHeader=8` 的课程页 HTML 里，**没有 `iframe#frame_content-zy`**。
 *
 * 那个 iframe 是前端 JS 用 `createElement` 插进去的，纯 HTTP 抓取永远看不到。
 * 老代码靠 `extractWorkUrl` 找 iframe，于是 23 门课全部返回 null → 每门课都被
 * 判成「没有作业入口」，界面上就是那句「作业列表没读出来」。
 */
class WorkRealPageTest {

    private val courseId = "266148045"
    private val clazzId = "152110160"
    private val cpi = "563912206"
    private val now = 1_795_653_932_697L

    /**
     * 课程页正文的关键部分：导航栏的作业入口是一条**无参模板**，
     * 真正的令牌藏在 `#workEnc` 隐藏域里，页面里没有任何 iframe。
     */
    private val coursePageHtml = """
        <html><body>
        <input type="hidden" id="courseApp" name="courseApp" value="0">
        <input type="hidden" id="workEnc" name="workEnc" value="87198f350981809adcf18c553a09d7db">
        <input type="hidden" id="examEnc" name="examEnc" value="6cc193d82a674909d5d6d1e963185aea">
        <ul class="nav">
          <li openType="0" dataname="hd" pageHeader="0" class="curNav" data="28887">首页</li>
          <li openType="0" dataname="zy" pageHeader="8" data="28888">
            <a href="javascript:void(0);" title="作业" data-url="https://mooc1.chaoxing.com/mooc2/work/list">
              <i class="zy"></i><span class="tag_new">作业</span>
            </a>
          </li>
        </ul>
        </body></html>
    """.trimIndent()

    /** 作业列表：4 条，覆盖「未交 / 待批阅 / 已完成 / 已截止」四种真实形态 */
    private val listHtml = """
        <html><body>
        <input type="hidden" id="courseId" value="266148045">
        <input type="hidden" id="classId" value="152110160">
        <input type="hidden" id="cpi" value="563912206">
        <input type="hidden" id="enc" value="87198f350981809adcf18c553a09d7db">
        <div class="work-progress-box"><span class="progressing" style="width:85.7%"></span><span>18/21</span></div>
        <div class="bottomList"><ul>
          <li onclick="goTask(this);" data="https://mooc1.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58854369&amp;answerId=56040424&amp;enc=3a1b4d8508a4cdc633a1a206ea79f93b" aria-label="20261124-函数的最值 ; 未交" role="link">
            <div class="tag work-icon icon-zy_english"></div>
            <div class="right-content">
              <p class="overHidden2 fl">20261124-函数的最值</p>
              <div class="clear"></div>
              <p class="status fl">未交</p>
            </div>
            <div class="time notOver"><img class="verticalMiddle" src="//mooc1.chaoxing.com/x/endTime.png">剩余124小时3分钟</div>
            <div class="clearfix"></div>
          </li>
          <li onclick="goTask(this);" data="https://mooc1.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58677853&amp;answerId=56016958&amp;enc=ab2f56381270ae5967ee0285d22f6779" aria-label="20261119-泰勒中值定理 ; 待批阅" role="link">
            <div class="right-content">
              <p class="overHidden2 fl">20261119-泰勒中值定理</p>
              <div class="clear"></div>
              <p class="status fl">待批阅</p>
            </div>
            <div class="time notOver">剩余4小时27分钟</div>
          </li>
          <li onclick="goTask(this);" data="https://mooc1.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58123456&amp;answerId=55800001&amp;enc=11111111111111111111111111111111" aria-label="20261008第三次作业 ; 已完成" role="link">
            <div class="right-content">
              <p class="overHidden2 fl">20261008第三次作业</p>
              <div class="clear"></div>
              <p class="status fl">已完成</p>
            </div>
          </li>
          <li onclick="goTask(this);" data="https://mooc1.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58000001&amp;answerId=55700001&amp;enc=22222222222222222222222222222222" aria-label="20260928第一讲作业 ; 未交" role="link">
            <div class="right-content">
              <p class="overHidden2 fl">20260928第一讲作业</p>
              <div class="clear"></div>
              <p class="status fl">未交</p>
            </div>
          </li>
        </ul></div>
        <script>
        $("#page").paging({ nowPage : 1, pageNum : 2, buttonNum : 9,
          callback : function(num) { location.href = "/mooc-ans/mooc2/work/list?pageNum=" + num; } });
        </script>
        </body></html>
    """.trimIndent()

    // ------------------------------------------------- 课程页：iframe 不存在

    @Test
    fun `课程页没有iframe时靠workEnc兜底拼出作业地址`() {
        val url = WorkParser.extractWorkUrl(
            coursePageHtml, courseId, clazzId, cpi, "346acb04034730ecf8726eea28f40632"
        )
        // 真实课程页不含 iframe，只能靠 hidden workEnc 现拼 —— 这也是 v1.16.7
        // 把「直接拼」提为第一优先的原因：兜底路径才是唯一能走通的路
        assertTrue(url!!.contains("work/list"))
        assertTrue(url.contains("enc=87198f350981809adcf18c553a09d7db"))
    }

    @Test
    fun `754字节空壳页拼不出作业地址`() {
        // 这是 App 之前真正拿到的东西：用章节页 enc + 自造 t 请求课程页，
        // 服务端只回一个 754 字节的空壳，里面既无 workEnc 也无 iframe
        val shell = """
            <!DOCTYPE html><html><head><title></title>
            <link href="/mooc2-ans/style/common.css" rel="stylesheet"></head>
            <body style="background:#fff"><div class=""></div></body></html>
        """.trimIndent()
        assertNull(WorkParser.extractWorkUrl(shell, courseId, clazzId, cpi, "7540806775abb698bf7c0d575bcf1054"))
        assertEquals("", WorkParser.extractWorkEnc(shell))
    }

    @Test
    fun `课程页里的workEnc能取出来`() {
        val enc = WorkParser.extractWorkEnc(coursePageHtml)
        assertEquals("87198f350981809adcf18c553a09d7db", enc)
    }

    @Test
    fun `没有workEnc时返回空串而不是异常`() {
        assertEquals("", WorkParser.extractWorkEnc("<html><body>nothing</body></html>"))
    }

    // ------------------------------------------------- 列表页：真实结构解析

    @Test
    fun `真实列表能解析出四条`() {
        val p = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        assertEquals(4, p.tasks.size)
        assertTrue(p.tasks.none { it.title.isBlank() })
    }

    @Test
    fun `状态按页面原文归类_未交是pending_待批阅是grading`() {
        val p = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val byTitle = p.tasks.associateBy { it.title }
        assertEquals(WorkTask.STATUS_PENDING, byTitle["20261124-函数的最值"]!!.status)
        assertEquals(WorkTask.STATUS_GRADING, byTitle["20261119-泰勒中值定理"]!!.status)
        assertEquals(WorkTask.STATUS_DONE, byTitle["20261008第三次作业"]!!.status)
        assertEquals(WorkTask.STATUS_PENDING, byTitle["20260928第一讲作业"]!!.status)
    }

    @Test
    fun `待批阅的作业不算待办`() {
        val p = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val t = p.tasks.first { it.title == "20261119-泰勒中值定理" }
        assertTrue("待批阅说明已交、等老师批，不该进待办", !t.needsAction)
    }

    @Test
    fun `剩余时间能反推截止时刻`() {
        val p = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val t = p.tasks.first { it.title == "20261124-函数的最值" }
        assertEquals(now + 124L * 3_600_000 + 3 * 60_000, t.deadlineMs)
        assertTrue(t.remainText.contains("124"))
    }

    @Test
    fun `workId与answerId从data属性里取到`() {
        val p = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val t = p.tasks.first { it.title == "20261124-函数的最值" }
        assertEquals("58854369", t.workId)
        assertEquals("56040424", t.answerId)
        assertTrue(t.detailUrl.contains("workId=58854369"))
    }

    // ------------------------------------------------- 分页

    @Test
    fun `分页页数从脚本里读出来`() {
        assertEquals(2, WorkParser.pageCount(listHtml))
    }

    @Test
    fun `没有分页脚本时按一页算`() {
        assertEquals(1, WorkParser.pageCount("<html><body>no paging</body></html>"))
    }

    @Test
    fun `第二页地址用workEnc并带pageNum`() {
        val u = WorkParser.nextPageUrl(listHtml, courseId, clazzId, cpi, 2)
        assertTrue(u.contains("/mooc-ans/mooc2/work/list"))
        assertTrue(u.contains("courseId=266148045"))
        assertTrue(u.contains("classId=152110160"))
        assertTrue(u.contains("enc=87198f350981809adcf18c553a09d7db"))
        assertTrue(u.contains("pageNum=2"))
    }

    // ------------------------------------------------- 英文模板

    @Test
    fun `英文状态词不会把未交判成已交`() {
        // "To be Submitted" 里含 "Submitted"，只要匹配顺序错了就会误判成已完成
        assertEquals(WorkTask.STATUS_PENDING, WorkTask.classify("To be Submitted"))
        assertEquals(WorkTask.STATUS_PENDING, WorkTask.classify("Not Submitted"))
        assertEquals(WorkTask.STATUS_GRADING, WorkTask.classify("To be marked"))
        assertEquals(WorkTask.STATUS_DONE, WorkTask.classify("Completed"))
        assertEquals(WorkTask.STATUS_DONE, WorkTask.classify("Submitted"))
    }

    @Test
    fun `中文状态词照旧`() {
        assertEquals(WorkTask.STATUS_PENDING, WorkTask.classify("未交"))
        assertEquals(WorkTask.STATUS_GRADING, WorkTask.classify("待批阅"))
        assertEquals(WorkTask.STATUS_DONE, WorkTask.classify("已完成"))
        assertEquals(WorkTask.STATUS_PEER, WorkTask.classify("待互评"))
    }

    // ------------------------------------------------- 兜底：空页 ≠ 没作业

    @Test
    fun `空壳页不会被当成没有作业`() {
        val emptyShell = "<html><body><div class=''></div></body></html>"
        val p = WorkParser.parseList(emptyShell, courseId, "某课", now)
        assertTrue(p.tasks.isEmpty())
        assertTrue("页面没明说「暂无作业」时不许报空态", !p.emptyHint)
    }
}
