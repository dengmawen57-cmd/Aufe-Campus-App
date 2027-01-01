package cn.aufe.campus

import cn.aufe.campus.data.api.SelectSubmitItem
import cn.aufe.campus.data.api.encodeKcms
import cn.aufe.campus.data.api.extractHtmlMessage
import cn.aufe.campus.data.api.extractJsStringVar
import cn.aufe.campus.data.api.mapQueueResultMessages
import cn.aufe.campus.data.api.parseJhxn
import cn.aufe.campus.data.api.parseSelectFajhh
import cn.aufe.campus.data.api.parseSelectPageToken
import cn.aufe.campus.data.api.summarizeSubmit
import cn.aufe.campus.data.model.SelectableCourse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 选课提交（v1.28.10，对齐网页版 v1.4.5 的三步流程）纯逻辑单测：
 * kcms 字符码编码、选课页 token/fajhh 解析、排队结果映射。
 */
class SelectionSubmitTest {

    @Test
    fun `kcms 为逐字符 ASCII 码加逗号`() {
        // 教务选课页 JS：for (i=0;i<names.length;i++) kcms += names.charCodeAt(i) + ',';
        assertEquals("65,40,49,64,50,41,", encodeKcms("A(1@2)"))
        assertEquals("", encodeKcms(""))
        val s = encodeKcms("体育1(PTA1@98)")
        assertTrue(s.endsWith(","))
        assertEquals("20307,32946,49,", encodeKcms("体育1"))
    }

    @Test
    fun `选课页解析 tokenValue 与 fajhh`() {
        val html = """
            <script>window.location.href='/student/courseSelect/freeCourse/index?fajhh=202617';</script>
            <input type="hidden" id="tokenValue" name="tokenValue" value="abc123"/>
            <a href="/student/courseSelect/planCourse/index?fajhh=202617">方案选课</a>
        """.trimIndent()
        assertEquals("abc123", parseSelectPageToken(html))
        assertEquals("202617", parseSelectFajhh(html))
    }

    @Test
    fun `fajhh 回退到 name=fajhh 的 input`() {
        val html = """<input name="fajhh" type="hidden" value="998877">"""
        assertEquals("998877", parseSelectFajhh(html))
    }

    @Test
    fun `培养方案页 jhxn 取选中项`() {
        val html = """
            <select id="jhxn" name="jhxn" class="form-control">
              <option value="">请选择</option>
              <option value="2025-2026-2">2025-2026-2</option>
              <option value="2026-2027-1" selected="selected">2026-2027-1</option>
            </select>
        """.trimIndent()
        assertEquals("2026-2027-1", parseJhxn(html))
    }

    @Test
    fun `等待结果页提取 kcNum 与 redisKey`() {
        val html = """
            <script>
              var kcNum = "123@456";
              var redisKey = 'rk_9988';
            </script>
        """.trimIndent()
        assertEquals("123@456", extractJsStringVar(html, "kcNum"))
        assertEquals("rk_9988", extractJsStringVar(html, "redisKey"))
        assertEquals("", extractJsStringVar(html, "missing"))
    }

    @Test
    fun `HTML 提示页提取失败原因`() {
        val html = """
            <html><head><title>提示</title></head>
            <body><div>抱歉，您的课余量不足，无法选课。</div></body></html>
        """.trimIndent()
        val msg = extractHtmlMessage(html)
        assertTrue(msg.contains("课余量不足"))
    }

    @Test
    fun `排队结果按下划线或 at 键映射到每门课`() {
        val courses = listOf(
            SelectableCourse(courseNo = "PTA1", classSeq = "98", courseName = "体育1"),
            SelectableCourse(courseNo = "ABC2", classSeq = "01", courseName = "数学")
        )
        val res = mapQueueResultMessages(
            courses,
            listOf(
                "PTA1_98:选课成功",
                "ABC2@01:选课失败：与已选课程时间冲突"
            )
        )
        assertEquals(2, res.size)
        assertTrue(res[0].ok)
        assertEquals("选课成功", res[0].message)
        assertFalse(res[1].ok)
        assertTrue(res[1].message.contains("时间冲突"))
    }

    @Test
    fun `单门课只有一条无键结果时直接取冒号后的内容`() {
        val courses = listOf(
            SelectableCourse(courseNo = "X1", classSeq = "1", courseName = "课A")
        )
        val res = mapQueueResultMessages(courses, listOf("选课成功，已加入课表"))
        assertEquals(1, res.size)
        assertTrue(res[0].ok)
    }

    @Test
    fun `未返回结果时提示去教务查看`() {
        val courses = listOf(
            SelectableCourse(courseNo = "X1", classSeq = "1", courseName = "课A")
        )
        val res = mapQueueResultMessages(
            courses,
            listOf("Y2_2:选课成功", "Z3_3:选课失败")
        )
        assertFalse(res[0].ok)
        assertTrue(res[0].message.contains("选课结果"))
    }

    @Test
    fun `汇总文案含成功失败与处理中`() {
        val text = summarizeSubmit(
            listOf(
                SelectSubmitItem("A1", "1", "课A", ok = true, message = "选课成功"),
                SelectSubmitItem("B2", "2", "课B", pending = true, message = "排队中"),
                SelectSubmitItem("C3", "3", "课C", ok = false, message = "冲突")
            )
        )
        assertTrue(text.contains("课A：成功 - 选课成功"))
        assertTrue(text.contains("课B：处理中（待确认） - 排队中"))
        assertTrue(text.contains("课C：失败 - 冲突"))
        assertTrue(text.contains("；"))
    }
}
