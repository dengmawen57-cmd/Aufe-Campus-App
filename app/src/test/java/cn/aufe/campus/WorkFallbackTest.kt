package cn.aufe.campus

import com.dmw.chaoxinginbox.data.Notice
import com.dmw.chaoxinginbox.data.WorkFallback
import com.dmw.chaoxinginbox.data.WorkTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知兜底的状态推断（v1.16.6）。
 *
 * 这一版的起因：用户已提交、正在等批阅的「一课一品」作业被显示成「未交」。
 * 根因是 v1.16.4 的兜底把所有条目硬编码成 pending —— 通知里根本没有提交状态，
 * 断言「未交」纯属胡猜。这里的用例就是把这个假设钉死。
 */
class WorkFallbackTest {

    private val now = 1_800_000_000_000L
    private fun day(n: Int) = n * 86_400_000L

    private fun notice(title: String, deadline: Long?) = Notice(
        id = title.hashCode().toString(),
        title = title,
        time = "11-25",
        sender = "系统",
        receiverText = "",
        unread = false,
        detailUrl = "/pc/notice/x/detail?sendTag=0",
        deadlineMs = deadline,
        deadlineRaw = ""
    )

    @Test
    fun plainNoticeIsNotPending() {
        // 只有一条「布置作业」通知：只能证明有这份作业，不能证明没交
        val list = WorkFallback.fromNotices(
            listOf(notice("作业：《高等数学（上）》20261119-泰勒中值定理", now + day(4))),
            now
        )
        assertEquals(1, list.size)
        assertEquals(WorkTask.STATUS_UNDETERMINED, list[0].status)
        assertEquals("待确认", list[0].statusLabel)
        assertFalse("待确认不能被算成「未交」", list[0].isPending)
        assertFalse("待确认不该进待办红点", list[0].needsAction)
    }

    @Test
    fun gradedNoticeMarksDone() {
        // 布置通知 + 已批阅通知 → 同一份作业，状态取确定的那个
        val list = WorkFallback.fromNotices(
            listOf(
                notice("《思政课实践子课程1》一课一品作业提交平台", now + day(4)),
                notice("《思政课实践子课程1》一课一品作业提交平台 已批阅", null)
            ),
            now
        )
        assertEquals("两条通知要归成一张卡", 1, list.size)
        assertEquals(WorkTask.STATUS_DONE, list[0].status)
        assertEquals("已完成", list[0].statusLabel)
    }

    @Test
    fun gradingNoticeMarksGrading() {
        val list = WorkFallback.fromNotices(
            listOf(
                notice("《思政课实践子课程1》一课一品作业提交平台", now + day(4)),
                notice("《思政课实践子课程1》一课一品作业提交平台 待批阅", null)
            ),
            now
        )
        assertEquals(1, list.size)
        assertEquals(WorkTask.STATUS_GRADING, list[0].status)
        assertEquals("待批阅", list[0].statusLabel)
        assertFalse("待批阅说明已经交了，不该再催", list[0].needsAction)
    }

    @Test
    fun submittedKeywordCountsAsDone() {
        val list = WorkFallback.fromNotices(
            listOf(notice("《大学英语》Unit 6 写作 提交成功", now + day(1))),
            now
        )
        assertEquals(1, list.size)
        assertEquals(WorkTask.STATUS_DONE, list[0].status)
    }

    @Test
    fun differentWorksStayApart() {
        // 归一化不能让两份不同的作业粘在一起
        val list = WorkFallback.fromNotices(
            listOf(
                notice("作业：《人工智能与数智财经》第2章-大语言模型", now + day(4)),
                notice("作业：《人工智能与数智财经》第3章-生成式人工智能", now + day(6))
            ),
            now
        )
        assertEquals(2, list.size)
        assertTrue(list.all { it.isUndetermined })
    }

    @Test
    fun expiredWithoutProofIsDropped() {
        // 过期又没有提交凭证 → 服务端多半已经撤了入口，不再列进待办
        val list = WorkFallback.fromNotices(
            listOf(notice("作业：《线性代数》第三章 习题", now - day(1))),
            now
        )
        assertTrue(list.isEmpty())
    }

    @Test
    fun summaryDoesNotCountUndeterminedAsTodo() {
        val list = WorkFallback.fromNotices(
            listOf(
                notice("作业：《高等数学（上）》作业一", now + day(2)),
                notice("作业：《高等数学（上）》作业二", now + day(3))
            ),
            now
        )
        val s = WorkTask.summary(list, 0)
        assertEquals(2, s.total)
        assertEquals(2, s.unknown)
        assertEquals("待确认不能算进待办数", 0, s.todo)
    }
}
