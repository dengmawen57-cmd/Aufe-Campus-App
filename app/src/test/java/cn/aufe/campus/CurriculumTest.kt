package cn.aufe.campus

import cn.aufe.campus.data.api.KbParser
import cn.aufe.campus.data.api.CurriculumHtml
import cn.aufe.campus.data.model.KbLesson
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 教师课表 / 班级课表解析（v1.25.0）。
 *
 * JSON 样本取自教务真实返回（班级课表 kbInfo、班级列表 records），
 * 只把长字段截断，结构原样保留。
 */
class CurriculumTest {

    private val kbJson = """
    {"status":1,"msg":"","data":{"kbInfo":[[
      {"id":{"zxjxjhh":"2026-2027-1-1","jsh":"120210061","kxh":"01","kch":"18EC0119",
             "skzc":"000000000111111111000000","skxq":5,"skjc":1},
       "kcm":"博弈论与信息经济学","zcsm":"10-18周","cxjc":2,"xqm":"东校","jxlm":"明德楼",
       "jasm":"DJMD1-218","bjh":"23财管1,23财管2","jsm":"金文翰","xf":"1"},
      {"id":{"zxjxjhh":"2026-2027-1-1","jsh":"120210061","kxh":"01","kch":"18EC0119",
             "skzc":"000000000111111111000000","skxq":3,"skjc":9},
       "kcm":"博弈论与信息经济学","zcsm":"10-18周","cxjc":3,"xqm":"东校","jxlm":"明德楼",
       "jasm":"DJMD1-218","bjh":"23财管1","jsm":"金文翰","xf":"1"}
    ]]}}
    """.trimIndent()

    @Test
    fun `解析课表字段与跨节`() {
        val list = KbParser.parseKb(kbJson)
        assertEquals(2, list.size)
        val first = list[0]
        assertEquals("博弈论与信息经济学", first.courseName)
        assertEquals("金文翰", first.teacher)
        assertEquals(5, first.day)
        assertEquals(1, first.start)
        assertEquals(2, first.span)
        assertEquals("东校 · 明德楼 · DJMD1-218", first.placeText)
        assertEquals("10-18周 周五 第1~2节", first.timeText)
        assertEquals(3, list[1].span)
    }

    @Test
    fun `周次位串按位判断`() {
        val l = KbLesson(weekBits = "000000000111111111000000")
        assertFalse(l.inWeek(1))
        assertFalse(l.inWeek(9))
        assertTrue(l.inWeek(10))
        assertTrue(l.inWeek(18))
        assertFalse(l.inWeek(19))
        // 越界不崩
        assertFalse(l.inWeek(0))
        assertFalse(l.inWeek(99))
        // 没有位串时按每周
        assertTrue(KbLesson().inWeek(5))
    }

    @Test
    fun `班级列表解析`() {
        val arr = JSONArray(
            """
            [{"pageContext":{"totalCount":471},"records":[
              {"admissionGrade":"2023","className":"23财管1","departmentName":"会计学院",
               "executiveEducationPlanName":"2026-2027学年秋",
               "id":{"classNum":"23财管1","executiveEducationPlanNumber":"2026-2027-1-1"},
               "subjectName":"财务管理"},
              {"admissionGrade":"2024","className":"24会计1","departmentName":"会计学院",
               "executiveEducationPlanName":"2026-2027学年秋",
               "id":{"classNum":"24会计1","executiveEducationPlanNumber":"2026-2027-1-1"},
               "subjectName":"会计学"}
            ]}]
            """.trimIndent()
        )
        val list = KbParser.parseClasses(arr)
        assertEquals(2, list.size)
        assertEquals("23财管1", list[0].classNum)
        assertEquals("2026-2027-1-1", list[0].planCode)
        assertEquals("会计学院 · 财务管理 · 2023级", list[0].subtitle)
    }

    @Test
    fun `班级记录带出所属学期`() {
        val arr = JSONArray(
            """
            [{"pageContext":{"totalCount":15631},"records":[
              {"admissionGrade":"2006","className":"061保险1","departmentName":"金融学院",
               "executiveEducationPlanName":"2009-2010学年秋",
               "id":{"classNum":"061保险1","executiveEducationPlanNumber":"2009-2010-1-1"},
               "subjectName":"-保险"}
            ]}]
            """.trimIndent()
        )
        val list = KbParser.parseClasses(arr)
        assertEquals(1, list.size)
        // 全部学期里同一班级每个学期一条，靠 planName 区分对应学期的课表
        assertEquals("2009-2010学年秋", list[0].planName)
        assertEquals("2009-2010-1-1", list[0].planCode)
        assertEquals("金融学院 · -保险 · 2006级", list[0].subtitle)
    }

    @Test
    fun `学年学期下拉解析`() {
        val html = """
            <select name="executiveEducationPlanNum" class="select">
              <option value="">全部</option>
              <option value="2026-2027-1-1">2026-2027学年秋</option>
              <option value="2025-2026-2-1">2025-2026学年春</option>
            </select>
        """.trimIndent()
        val list = CurriculumHtml.selectOptions(html, "executiveEducationPlanNum")
        assertEquals(2, list.size)
        assertEquals("2026-2027-1-1", list[0].code)
        assertEquals("2026-2027学年秋", list[0].name)
        assertEquals("2025-2026学年春", list[1].name)
    }

    @Test
    fun `隐藏域取学校ID`() {
        val html = """<input type="hidden" id="param_value" name="param_value" value="100016">"""
        assertEquals("100016", CurriculumHtml.hiddenValue(html, "param_value"))
        assertEquals("", CurriculumHtml.hiddenValue(html, "not_exist"))
    }
}
