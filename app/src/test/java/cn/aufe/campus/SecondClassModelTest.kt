package cn.aufe.campus

import cn.aufe.campus.data.model.SecondClassActivity
import cn.aufe.campus.data.model.SecondClassDetail
import cn.aufe.campus.data.model.SecondClassField
import cn.aufe.campus.data.model.SecondClassPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二课堂板块的纯逻辑单测（v1.18.0）。
 *
 * 平台返回的字段有几个坑，全都在模型层兜：
 * 1. `formData` 的「活动内容」是带 `<p>` / `<br>` 的 HTML，直接渲染会露出尖括号；
 * 2. `pageInfo.TotalItemCount` 在个别分类下是 0，不能拿它当唯一翻页依据；
 * 3. `PeopleNum = -1` 表示不限人数，不是"负一人"。
 */
class SecondClassModelTest {

    @Test
    fun `活动内容去掉网页标签并保留换行`() {
        val f = SecondClassField(
            name = "活动内容",
            value = "<p>第一段</p><p>第二段<br/>换行后</p>&nbsp;结束",
            fieldType = 2
        )
        val text = f.plainValue
        assertFalse("不能残留尖括号: $text", text.contains("<"))
        assertFalse("不能残留 &nbsp;: $text", text.contains("&nbsp;"))
        assertTrue("段落之间要保留换行: $text", text.contains("第一段"))
        assertTrue("br 应变成换行: $text", text.contains("换行后"))
        // 连续空行最多留两个
        assertFalse("空行应收敛: $text", text.contains("\n\n\n"))
    }

    @Test
    fun `总数字段缺失时按本页条数判断能否翻页`() {
        // 满页 + total=0 → 认为可能还有下一页
        val full = SecondClassPage(
            items = (1..10).map { SecondClassActivity(id = "$it", title = "活动$it") },
            total = 0, pageIndex = 1, pageSize = 10
        )
        assertTrue(full.hasMore)

        // 不满一页 → 到底了
        val partial = full.copy(items = full.items.take(4))
        assertFalse(partial.hasMore)
    }

    @Test
    fun `有 total 时以 total 为准`() {
        val page = SecondClassPage(
            items = (1..10).map { SecondClassActivity(id = "$it", title = "活动$it") },
            total = 23, pageIndex = 2, pageSize = 10
        )
        // 第 2 页读完 20 条，总数 23 → 还有 3 条
        assertTrue(page.hasMore)
        assertFalse(page.copy(pageIndex = 3).hasMore)
    }

    @Test
    fun `学时整数不带小数点`() {
        assertEquals("2", SecondClassActivity(hourNum = 2.0).hours)
        assertEquals("1.5", SecondClassActivity(hourNum = 1.5).hours)
        assertEquals("", SecondClassActivity(hourNum = 0.0).hours)
    }

    @Test
    fun `没有 stateName 时按 state 兜状态文案`() {
        assertEquals("已完结", SecondClassActivity(state = 5).statusText)
        assertEquals("已通过", SecondClassActivity(state = 3).statusText)
        assertEquals("待审核", SecondClassActivity(state = 1).statusText)
        // 接口给了就用接口的
        assertEquals("名单已满", SecondClassActivity(state = 3, stateName = "名单已满").statusText)
    }

    @Test
    fun `人数为负一表示不限`() {
        assertEquals("不限", SecondClassDetail(peopleNum = -1).peopleText)
        assertEquals("50 人", SecondClassDetail(peopleNum = 50).peopleText)
    }

    @Test
    fun `报名按钮只在需要报名且未参加时出现`() {
        val base = SecondClassDetail(isNeedApply = true, isMember = false, state = 3)
        assertTrue(base.canApply)
        assertFalse("已报名就不能再报", base.copy(isMember = true).canApply)
        assertFalse("已完结的活动不能报名", base.copy(state = 5).canApply)
        assertFalse("无需报名的活动不显示按钮", base.copy(isNeedApply = false).canApply)
    }

    @Test
    fun `详情字段按类型分到信息行与段落`() {
        val d = SecondClassDetail(
            fields = listOf(
                SecondClassField("活动地点", "东校区体育馆", 1),
                SecondClassField("活动内容", "<p>签到后参加讲座</p>", 2),
                SecondClassField("活动对象", "全体本科生", 1),
                SecondClassField("空字段", "", 1)
            )
        )
        assertEquals(2, d.infoFields.size)
        assertEquals(1, d.paragraphs.size)
        assertEquals("活动内容", d.paragraphs.first().name)
    }
}

/**
 * v1.19.0 新增入口的纯逻辑单测：公告正文去标签、团队/申请状态兜底、分页判断。
 * 这些都是"接口字段没给全"时的兜底路径，最容易悄悄回归。
 */
class SecondClassExtraModelTest {

    @Test
    fun `公告正文去掉网页标签且压缩空行`() {
        val d = cn.aufe.campus.data.model.SecondClassNewsDetail(
            content = "<div><p>第一段&nbsp;文字</p><p></p><p></p><br>第二段 &amp; 符号</div>"
        )
        val t = d.plainContent
        assertFalse("不能残留尖括号: $t", t.contains("<"))
        assertTrue("段落要保留换行: $t", t.contains("第一段"))
        assertFalse("不能出现三个以上连续换行: $t", t.contains("\n\n\n"))
        assertTrue("实体要还原: $t", t.contains("&"))
    }

    @Test
    fun `公告日期只要年月日`() {
        val n = cn.aufe.campus.data.model.SecondClassNews(addTime = "2021-12-18 11:05")
        assertEquals("2021-12-18", n.date)
        assertEquals("—", cn.aufe.campus.data.model.SecondClassNews().date)
    }

    @Test
    fun `实践团队状态兜底`() {
        assertEquals("待审核", cn.aufe.campus.data.model.SecondClassTeam(state = 0).statusText)
        assertEquals("已通过", cn.aufe.campus.data.model.SecondClassTeam(state = 1).statusText)
        assertEquals("已驳回", cn.aufe.campus.data.model.SecondClassTeam(state = 2).statusText)
        // 平台给了名字就照用，不要被 state 覆盖
        assertEquals("学院已推荐", cn.aufe.campus.data.model.SecondClassTeam(state = 0, stateName = "学院已推荐").statusText)
        assertTrue(cn.aufe.campus.data.model.SecondClassTeam(state = 1).approved)
    }

    @Test
    fun `报名申请状态与待审判断`() {
        val a = cn.aufe.campus.data.model.SecondClassApply(id = "x", isAgree = 0)
        assertEquals("待审核", a.statusText)
        assertTrue(a.pending)
        assertFalse(a.copy(isAgree = 1).pending)
        assertEquals("已通过", a.copy(isAgree = 1).statusText)
        assertEquals("已拒绝", a.copy(isAgree = 2).statusText)
    }

    @Test
    fun `通用分页用总数判断还有没有下一页`() {
        val p = cn.aufe.campus.data.model.SecondClassPaged(items = List(10) { it }, total = 23, pageIndex = 2, pageSize = 10)
        assertTrue("第 2 页还有第 3 页", p.hasMore)
        assertFalse(
            "最后一页不再有下一页",
            p.copy(pageIndex = 3).hasMore
        )
        // 总数缺失时退回「本页是否满」
        val noTotal = cn.aufe.campus.data.model.SecondClassPaged(items = List(10) { it }, total = 0, pageIndex = 1, pageSize = 10)
        assertTrue(noTotal.hasMore)
        assertFalse(noTotal.copy(items = List(4) { it }).hasMore)
    }
}
