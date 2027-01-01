package cn.aufe.campus

import com.dmw.chaoxinginbox.data.WorkParser
import com.dmw.chaoxinginbox.data.WorkTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `mooc1-api.chaoxing.com` 作业列表的真实页面回归（v1.16.8）。
 *
 * 2026-11-26 用真实账号抓下来的页面，结构未改动，只截了 3 条。
 *
 * 这组用例锁定三件事：
 * 1. api 网关返回的是**中文状态**（未交 / 待批阅），不是英文模板；
 * 2. 同名作业会有两条（一条待批阅、一条未交），必须按 workId 分开，不能按标题去重；
 * 3. 翻页要沿用第一页的网关和参数，只改 pageNum。
 */
class WorkApiListTest {

    private val courseId = "266148045"
    private val clazzId = "152110160"
    private val cpi = "563912206"
    private val now = 1_795_653_932_697L

    /** 真实页面裁剪版：两个同名「泰勒中值定理」+ 一个未交的函数最值 */
    private val listHtml = """
        <html><body>
        <input type="hidden" id="enc" value="87198f350981809adcf18c553a09d7db" />
        <div class="work-list">
        <li onclick="goTask(this);" data="https://mooc1-api.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58854369&amp;answerId=56040424&amp;enc=3a1b4d8508a4cdc633a1a206ea79f93b" tabindex="0" aria-label="20261124-函数的最值 ; 未交" role="link">
            <div class="tag work-icon icon-zy"></div>
            <div class="right-content">
                <p class="overHidden2 fl">20261124-函数的最值</p>
                <div class="clear"></div>
                <p class="status fl">未交</p>
            </div>
            <div class="time notOver" tabindex="0">
                <img class="verticalMiddle" src="//mooc1-api.chaoxing.com/mooc-ans/mooc2/images/endTime.png" />剩余124小时0分钟
            </div>
            <div class="clearfix"></div>
        </li>
        <li onclick="goTask(this);" data="https://mooc1-api.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58677853&amp;answerId=56016958&amp;enc=ab2f56381270ae5967ee0285d22f6779" tabindex="0" aria-label="20261119-泰勒中值定理 ; 待批阅" role="link">
            <div class="tag work-icon icon-zy"></div>
            <div class="right-content">
                <p class="overHidden2 fl">20261119-泰勒中值定理</p>
                <div class="clear"></div>
                <p class="status fl">待批阅</p>
            </div>
            <div class="time notOver" tabindex="0">剩余3小时18分钟</div>
            <div class="clearfix"></div>
        </li>
        <li onclick="goTask(this);" data="https://mooc1-api.chaoxing.com/mooc-ans/mooc2/work/task?courseId=266148045&amp;classId=152110160&amp;cpi=563912206&amp;workId=58677819&amp;answerId=56007360&amp;enc=bfa136012a6b62d9f2f196cfaafeb8e7" tabindex="0" aria-label="20261119-泰勒中值定理 ; 未交" role="link">
            <div class="tag work-icon icon-zy"></div>
            <div class="right-content">
                <p class="overHidden2 fl">20261119-泰勒中值定理</p>
                <div class="clear"></div>
                <p class="status fl">未交</p>
            </div>
            <div class="time notOver" tabindex="0">
                <img class="verticalMiddle" src="//mooc1-api.chaoxing.com/mooc-ans/mooc2/images/endTime.png" />剩余3小时18分钟
            </div>
            <div class="clearfix"></div>
        </li>
        </div>
        <script>${'$'}("#page").paging({ nowPage:1, pageNum:2, totalNum:18 });</script>
        </body></html>
    """.trimIndent()

    @Test
    fun `api 网关的中文状态能正确归类`() {
        val parsed = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        assertEquals("三条作业都要解析出来", 3, parsed.tasks.size)

        val byId = parsed.tasks.associateBy { it.workId }
        assertEquals(WorkTask.STATUS_PENDING, byId["58854369"]?.status)
        assertEquals(WorkTask.STATUS_GRADING, byId["58677853"]?.status)
        assertEquals(WorkTask.STATUS_PENDING, byId["58677819"]?.status)
    }

    @Test
    fun `同名作业不能被合并——一条待批阅一条未交是两份作业`() {
        val parsed = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val same = parsed.tasks.filter { it.title == "20261119-泰勒中值定理" }
        assertEquals("同名也要保留两条", 2, same.size)
        assertEquals(
            "一条待批阅、一条未交",
            setOf(WorkTask.STATUS_GRADING, WorkTask.STATUS_PENDING),
            same.map { it.status }.toSet()
        )
    }

    @Test
    fun `有剩余时间就能算出截止时刻`() {
        val parsed = WorkParser.parseList(listHtml, courseId, "高等数学（上）", now)
        val t = parsed.tasks.first { it.workId == "58854369" }
        assertTrue("剩 124 小时应换算出 deadline", t.deadlineMs!! > now)
    }

    @Test
    fun `分页数取自 paging 脚本`() {
        assertEquals(2, WorkParser.pageCount(listHtml))
    }

    @Test
    fun `翻页沿用第一页网关，只改 pageNum`() {
        val first = "https://mooc1-api.chaoxing.com/mooc2/work/list" +
            "?courseId=266148045&classId=152110160&cpi=563912206&ut=s&enc=87198f35" +
            "350981809adcf18c553a09d7db"
        val next = WorkParser.nextPageUrl(listHtml, courseId, clazzId, cpi, 2, first)
        assertTrue("必须还在 api 网关", next.startsWith("https://mooc1-api.chaoxing.com/"))
        assertTrue("参数要保留", next.contains("stuenc=" ) || next.contains("enc=87198f35"))
        assertTrue("页码要换", next.contains("pageNum=2"))
    }
}
