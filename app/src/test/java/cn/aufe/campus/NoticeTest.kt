package cn.aufe.campus

import com.dmw.chaoxinginbox.data.Notice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知分页解析自检（v1.16.5）。
 *
 * 这一版把「点击加载更多」改成了自动翻页，JS 的返回值也从数组换成了
 * `{items, hasMore, total}`。解析层是整条链路里**唯一能离线验证**的一环，
 * 所以把三种真实可能出现的返回都摊开测：
 *
 *  1. 新格式，且还有下一页 → 必须继续翻；
 *  2. 新格式，已经到底 → 必须停手（否则会死循环点「加载更多」）；
 *  3. 老格式（纯数组）→ 当作最后一页，不能让页面整个空掉。
 */
class NoticeTest {

    /** 一条 li 的最小字段集，模拟 JS `collect()` 的输出 */
    private fun item(id: String, title: String, deadline: Long = 0L) = """
        {"id":"$id","title":"$title","time":"2026-11-26 07:10","sender":"张老师",
         "receiverText":"From：张老师 Read：12/40","unread":true,
         "detailUrl":"/pc/notice/1234/detail?sendTag=0",
         "deadlineMs":$deadline,"deadlineRaw":""}
    """.trimIndent().replace("\n", "")

    @Test
    fun parsesNewFormatWithMorePages() {
        val json = """{"items":[${item("1", "《高数》作业一", 1795647600000)},
            ${item("2", "《英语》Unit 6")}],"hasMore":1,"total":20}"""
        val p = Notice.parsePage(json)

        assertEquals(2, p.notices.size)
        assertTrue("底部还有「加载更多」时必须标记 hasMore", p.hasMore)
        assertEquals(20, p.total)
        assertEquals("《高数》作业一", p.notices[0].title)
        assertEquals(1795647600000L, p.notices[0].deadlineMs)
        assertNull("没解析出时间的条目 deadlineMs 必须是 null，不能是 0", p.notices[1].deadlineMs)
        assertTrue(p.notices[0].unread)
    }

    @Test
    fun parsesLastPage() {
        val json = """{"items":[${item("9", "最后一页的作业")}],"hasMore":0,"total":26}"""
        val p = Notice.parsePage(json)

        assertEquals(1, p.notices.size)
        assertFalse("hasMore=0 说明已经到底，自动翻页必须停", p.hasMore)
    }

    @Test
    fun parsesLegacyArrayAsLastPage() {
        // 老版本 JS（或某次注入没成功、缓存里还是旧脚本）回传的是裸数组，
        // 这里必须兜住，否则用户会看到「暂无通知」
        val legacy = """[${item("7", "旧格式的一条")}]"""
        val p = Notice.parsePage(legacy)

        assertEquals(1, p.notices.size)
        assertFalse(p.hasMore)
    }

    @Test
    fun emptyItemsIsNotAnError() {
        // 收件箱真的是空的：hasMore 也是 0，界面走「暂无通知」
        val p = Notice.parsePage("""{"items":[],"hasMore":0,"total":0}""")
        assertTrue(p.notices.isEmpty())
        assertFalse(p.hasMore)
    }

    @Test
    fun missingFieldsFallBackToEmptyStrings() {
        // 服务端字段缺失时不能让整页崩：id 空、title 空也要能构造出对象
        val p = Notice.parsePage("""{"items":[{"title":"只有标题"}],"hasMore":1,"total":1}""")
        assertEquals(1, p.notices.size)
        assertEquals("", p.notices[0].id)
        assertEquals("只有标题", p.notices[0].title)
        assertEquals("", p.notices[0].detailUrl)
    }

    @Test
    fun keyFallsBackToTitleAndTimeWhenIdMissing() {
        // 去重键：没有 data-id 的条目用「标题|时间」顶上，否则翻页时
        // 同一个 li 会被反复并进列表里
        val p = Notice.parsePage(
            """{"items":[{"id":"","title":"重复的一条","time":"2026-11-26 07:00"}],"hasMore":0,"total":1}"""
        )
        assertEquals("重复的一条|2026-11-26 07:00", p.notices[0].key)
    }
}
