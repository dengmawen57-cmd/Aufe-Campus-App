package cn.aufe.campus

import cn.aufe.campus.data.api.parseQuitFajhh
import cn.aufe.campus.data.api.parseSelectableSlot
import cn.aufe.campus.data.api.weekDescFromMask
import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.SelectableCourse
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.ui.select.checkSelectable
import cn.aufe.campus.ui.select.cleanRuleText
import cn.aufe.campus.ui.select.formatCredit
import cn.aufe.campus.ui.select.remainingBadge
import cn.aufe.campus.ui.select.remainingText
import cn.aufe.campus.ui.select.ruleItems
import cn.aufe.campus.ui.select.slotClash
import cn.aufe.campus.ui.select.slotLine
import cn.aufe.campus.ui.select.weeksOf
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 选课卡片状态（可选/冲突/已选/已满）、"；；"清理与退课页解析的单测（v1.28.11）。
 */
class CourseAvailabilityTest {

    private fun slot(day: Int, start: Int, count: Int = 2, week: String = "1-16周") =
        CourseSlot(weekDesc = week, day = day, startSession = start, sessionCount = count)

    private fun selected(
        no: String = "A1",
        seq: String = "01",
        name: String = "高等数学",
        slots: List<CourseSlot> = listOf(slot(1, 1))
    ) = SelectedCourse(courseNo = no, classSeq = seq, courseName = name, slots = slots)

    private fun selectable(
        no: String = "B1",
        seq: String = "01",
        name: String = "线性代数",
        slots: List<CourseSlot> = listOf(slot(2, 3)),
        remaining: Int? = 10
    ) = SelectableCourse(
        courseNo = no, classSeq = seq, courseName = name,
        slots = slots, remaining = remaining
    )

    @Test
    fun `无冲突且有余量时显示可选`() {
        val r = checkSelectable(selectable(), listOf(selected()))
        assertTrue(r.selectable)
        assertEquals("可选", r.statusLabel)
        assertFalse(r.hasConflict)
        assertTrue(r.conflictTexts.isEmpty())
    }

    @Test
    fun `同一天节次重叠且周次有交集算时间冲突`() {
        val c = selectable(slots = listOf(slot(1, 2, 2, "1-16周")))
        val r = checkSelectable(c, listOf(selected(slots = listOf(slot(1, 1, 2, "1-16周")))))
        assertFalse(r.selectable)
        assertEquals("冲突", r.statusLabel)
        assertEquals(1, r.timeClashes.size)
        val hit = r.timeClashes[0]
        assertEquals(2, hit.from)
        assertEquals(2, hit.to)
        assertEquals(16, hit.overlapWeeks)
        assertTrue(hit.summary.contains("高等数学"))
        assertTrue(hit.summary.contains("周一"))
        assertTrue(hit.summary.contains("第2节"))
    }

    @Test
    fun `周次不重叠不算冲突`() {
        val c = selectable(slots = listOf(slot(1, 1, 2, "9-16周")))
        val r = checkSelectable(c, listOf(selected(slots = listOf(slot(1, 1, 2, "1-8周")))))
        assertTrue(r.selectable)
        assertTrue(r.timeClashes.isEmpty())
    }

    @Test
    fun `单双周只重叠同奇偶周`() {
        val odd = weeksOf("1-16周(单)")
        assertEquals(8, odd.size)
        assertTrue(odd.all { it % 2 == 1 })
        val hit = slotClash(slot(1, 1, 2, "1-16周(单)"), slot(1, 2, 2, "1-16周"))
        assertNotNull(hit)
        assertEquals(8, hit!!.third)
        assertNull(slotClash(slot(1, 1, 2, "1-16周(单)"), slot(1, 2, 2, "2-16周(双)")))
    }

    @Test
    fun `同课程已选其他教学班时显示冲突并给出原因`() {
        val c = selectable(no = "A1", seq = "02", slots = listOf(slot(3, 5)))
        val r = checkSelectable(c, listOf(selected(no = "A1", seq = "01")))
        assertFalse(r.selectable)
        assertEquals("冲突", r.statusLabel)
        assertEquals(listOf("01"), r.otherClassSeqs)
        assertTrue(r.conflictTexts[0].contains("其他教学班"))
        assertTrue(r.conflictTexts[0].contains("01"))
    }

    @Test
    fun `时间冲突且已满时状态优先显示冲突`() {
        // 卡片状态应为「冲突」，冲突明细里带对方课序号与具体时段
        val c = selectable(no = "B1", seq = "01", slots = listOf(slot(1, 2, 2)), remaining = 0)
        val r = checkSelectable(c, listOf(selected(no = "A1", seq = "07", name = "高等数学", slots = listOf(slot(1, 1, 2)))))
        assertEquals("冲突", r.statusLabel)
        assertTrue(r.isFull)
        assertFalse(r.selectable)
        assertEquals(1, r.timeClashes.size)
        assertTrue(r.conflictTexts[0].contains("高等数学"))
        assertTrue(r.conflictTexts[0].contains("课序号 07"))
        assertTrue(r.conflictTexts[0].contains("周一"))
        assertTrue(r.conflictTexts[0].contains("第2节"))
    }

    @Test
    fun `余量徽章在状态已是已满时不再重复显示`() {
        val full = selectable(remaining = 0)
        // 主状态「已满」→ 抑制余量徽章，卡片只出现一枚「已满」
        assertNull(remainingBadge(full, suppressFull = true))
        // 主状态「冲突」但满员 → 仍保留一枚「已满」徽章
        val badge = remainingBadge(full, suppressFull = false)
        assertNotNull(badge)
        assertEquals("已满", badge!!.text)
        assertTrue(badge.isWarn)
        // 有余量 / 超额
        val ok = remainingBadge(selectable(remaining = 12), suppressFull = true)
        assertEquals("余量 12", ok!!.text)
        assertFalse(ok.isWarn)
        val over = remainingBadge(selectable(remaining = -2), suppressFull = true)
        assertEquals("超额 2", over!!.text)
        assertTrue(over.isWarn)
        assertNull(remainingBadge(selectable(remaining = null)))
    }

    @Test
    fun `已选同一课程同一课序号显示已选`() {
        val r = checkSelectable(selectable(no = "A1", seq = "01"), listOf(selected(no = "A1", seq = "01")))
        assertTrue(r.isSelected)
        assertEquals("已选", r.statusLabel)
        assertFalse(r.hasConflict)
        assertFalse(r.selectable)
    }

    @Test
    fun `余量为零显示已满`() {
        val c = selectable(remaining = 0)
        assertEquals("已满", remainingText(c))
        val r = checkSelectable(c, emptyList())
        assertTrue(r.isFull)
        assertEquals("已满", r.statusLabel)
        assertFalse(r.selectable)
        assertNull(remainingText(selectable(remaining = null)))
        assertEquals("余量 52", remainingText(selectable(remaining = 52)))
    }

    @Test
    fun `cleanRuleText 去掉重复分号与首尾分号`() {
        assertEquals("允许修读类型 主修；可选可退", cleanRuleText("允许修读类型 主修；；可选可退"))
        assertEquals("允许修读类型 主修；可选可退", cleanRuleText("；; 允许修读类型 主修 ;; 可选可退;；"))
        assertEquals("选课备注", cleanRuleText("  选课备注  \n"))
        assertEquals("", cleanRuleText("；; ;"))
        assertEquals("A；B；C", cleanRuleText("A;B；;C;;"))
    }

    @Test
    fun `ruleItems 按标签拆分且忽略空项`() {
        val c = SelectableCourse(
            note = "周次以教务为准；；",
            restrict = "；允许修读类型 主修",
            selectRule = ""
        )
        val items = ruleItems(c)
        assertEquals(2, items.size)
        assertEquals("课程备注", items[0].first)
        assertEquals("周次以教务为准", items[0].second)
        assertEquals("限制说明", items[1].first)
        assertEquals("允许修读类型 主修", items[1].second)
    }

    @Test
    fun `退课页解析 fajhh 优先 quitSel 再退回 input`() {
        assertEquals("202617", parseQuitFajhh("<a href=\"javascript:quitSel('202617','')%\">x</a>"))
        assertEquals("998877", parseQuitFajhh("<input name=\"fajhh\" value=\"998877\">"))
        assertEquals("", parseQuitFajhh("<html></html>"))
    }

    @Test
    fun `选课列表真实字段 skxq skjc cxjc 能解析出上课时间`() {
        // v1.29.0：教务自由选课 rwRxkZlList 真实字段（网页版写的 weekNum/courseStartNum 并不存在）
        val o = JSONObject(
            """{"kch":"18AC0100","kxh":"01","kcm":"财务报表分析","skxq":"1","skjc":"7","cxjc":"2",
               "zcsm":"1-9周","xqm":"东校","jxlm":"教学楼","jasm":"101"}"""
        )
        val s = parseSelectableSlot(o)
        assertNotNull(s)
        assertEquals(1, s!!.day)
        assertEquals(7, s.startSession)
        assertEquals(2, s.sessionCount)
        assertEquals("1-9周", s.weekDesc)
        assertEquals("东校", s.campus)
        assertEquals("教学楼", s.building)
        assertEquals("101", s.room)
        assertEquals("1-9周 周一 第7-8节 · 东校 · 教学楼 · 101", slotLine(s))
    }

    @Test
    fun `方案内旧字段 weekNum courseStartNum 仍兼容`() {
        val o = JSONObject("""{"weekNum":"3","courseStartNum":"5","cxjc":"3","zcsm":"1-16周"}""")
        val s = parseSelectableSlot(o)!!
        assertEquals(3, s.day)
        assertEquals(5, s.startSession)
        assertEquals(3, s.sessionCount)
        assertEquals("1-16周", s.weekDesc)
        // 缺时间字段返回 null（卡片不显示时间行，也不参与冲突计算）
        assertNull(parseSelectableSlot(JSONObject("""{"kch":"X","kcm":"无时间课程"}""")))
    }

    @Test
    fun `skzc 周次位串可兜底生成周次描述`() {
        assertEquals("1-9周", weekDescFromMask("111111111000000000000000"))
        assertEquals("1-2周,5-6周", weekDescFromMask("110011000000000000000000"))
        assertEquals("", weekDescFromMask(""))
        assertEquals("", weekDescFromMask("000000000000000000000000"))
        val s = parseSelectableSlot(
            JSONObject("""{"skxq":"2","skjc":"5","cxjc":"2","zcsm":"","skzc":"111111111111111111000000"}""")
        )
        assertEquals("1-18周", s!!.weekDesc)
    }

    @Test
    fun `财务报表分析01与已选思想道德与法治时间冲突`() {
        // 真实数据：18AC0100@01 周一第7-8节 1-9周；已选 22PD1003@06 思想道德与法治 周一第7-8节 1-18周
        val slot = parseSelectableSlot(
            JSONObject("""{"skxq":"1","skjc":"7","cxjc":"2","zcsm":"1-9周"}""")
        )!!
        val c = SelectableCourse(
            courseNo = "18AC0100", classSeq = "01", courseName = "财务报表分析",
            slots = listOf(slot), remaining = 52
        )
        val sel = SelectedCourse(
            courseNo = "22PD1003", classSeq = "06", courseName = "思想道德与法治",
            slots = listOf(CourseSlot(weekDesc = "1-18周", day = 1, startSession = 7, sessionCount = 2))
        )
        val r = checkSelectable(c, listOf(sel))
        assertFalse(r.selectable)
        assertEquals("冲突", r.statusLabel)
        assertEquals(1, r.timeClashes.size)
        val msg = r.conflictTexts[0]
        assertTrue(msg.contains("思想道德与法治"))
        assertTrue(msg.contains("课序号 06"))
        assertTrue(msg.contains("周一"))
        assertTrue(msg.contains("第7-8节"))
        assertTrue(msg.contains("重叠 9 周"))
    }

    @Test
    fun `学分与时间段文案格式化`() {
        assertEquals("1", formatCredit(1.0))
        assertEquals("1.5", formatCredit(1.5))
        assertEquals("0", formatCredit(0.0))
        assertEquals(
            "5-18周 周一 第1-2节 · 东校 · 教学楼 · 101",
            slotLine(slot(1, 1, 2, "5-18周").copy(campus = "东校", building = "教学楼", room = "101"))
        )
        assertEquals(
            "9-10周 周三 第5节 · 地点待定",
            slotLine(slot(3, 5, 1, "9-10周"))
        )
    }
}
