package cn.aufe.campus

import cn.aufe.campus.data.model.OfferedCourse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 开课查询余量计算（v1.28.0）。
 *
 * 教务列表接口同时给了 bkskrl（容量）、xss（已选）和 bkskyl（余量），
 * 但不同学期/接口版本偶有缺字段，所以要有「容量 - 已选」兜底。
 */
class CourseQueryTest {

    @Test fun `uses explicit remaining from api`() {
        val c = OfferedCourse(capacity = "120", selectedCount = "103", remaining = "17")
        assertEquals(17, c.remainingCount)
        assertEquals("余量 17", c.remainingLabel)
    }

    @Test fun `falls back to capacity minus selected`() {
        val c = OfferedCourse(capacity = "120", selectedCount = "103")
        assertEquals(17, c.remainingCount)
        assertEquals("余量 17", c.remainingLabel)
    }

    @Test fun `zero remaining shows full`() {
        val c = OfferedCourse(capacity = "40", selectedCount = "40", remaining = "0")
        assertEquals(0, c.remainingCount)
        assertEquals("已满", c.remainingLabel)
    }

    @Test fun `negative fallback is clamped to zero`() {
        val c = OfferedCourse(capacity = "40", selectedCount = "45")
        assertEquals(0, c.remainingCount)
        assertEquals("已满", c.remainingLabel)
    }

    @Test fun `non numeric remaining still has a label`() {
        val c = OfferedCourse(remaining = "充足")
        assertNull(c.remainingCount)
        assertEquals("余量 充足", c.remainingLabel)
    }

    @Test fun `no data gives empty label`() {
        val c = OfferedCourse()
        assertNull(c.remainingCount)
        assertEquals("", c.remainingLabel)
    }
}
