package cn.aufe.campus

import cn.aufe.campus.data.api.PlanParser
import cn.aufe.campus.data.model.PlanCourseStatus
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 培养方案解析（v1.27.1）。
 *
 * 样本取自教务真实返回的 zTree 节点（2026 级电子信息工程），
 * 只删掉了部分兄弟节点，字段与 HTML 片段原样保留。
 */
class PlanParserTest {

    private fun nodes(json: String) = PlanParser.buildTree(JSONArray(json))

    @Test
    fun buildsThreeLevelTreeWithCourses() {
        val groups = nodes(
            """
            [
             {"id":"0","pId":"-1","flagType":"001","name":"<i class='ace-icon fa fa-meh-o fa-1x light-grey' style='font-size: 17px;'></i> &nbsp;通识通修(最低修读学分:75.4,通过学分:0.0,已修课程门数:0,已及格课程门数:0,未及格课程门数:0,必修课缺修门数:17)"},
             {"id":"1","pId":"0","flagType":"002","name":"<i class='ace-icon fa fa-meh-o fa-1x light-grey' style='font-size: 17px;'></i> &nbsp;思想政治理论(最低修读学分:17,通过学分:0.0,已修课程门数:0,已及格课程门数:0,未及格课程门数:0,必修课缺修门数:17)"},
             {"id":"27","pId":"1","flagType":"kch","name":"<i class='ace-icon fa fa-meh-o fa-1x light-grey' style='font-size: 17px;'></i> &nbsp;[26PD8001]思政课实践子课程1"},
             {"id":"28","pId":"1","flagType":"kch","name":"<i class='ace-icon fa fa-meh-o fa-1x light-grey' style='font-size: 17px;'></i> &nbsp;[26PD8002]思政课实践子课程2"}
            ]
            """.trimIndent()
        )

        assertEquals(1, groups.size)
        val root = groups[0]
        assertEquals("通识通修", root.name)
        assertEquals(75.4, root.minCredit, 0.001)
        assertEquals(17, root.requiredMissing)
        assertEquals(1, root.children.size)

        val sub = root.children[0]
        assertEquals("思想政治理论", sub.name)
        assertEquals(2, sub.courses.size)
        assertEquals("26PD8001", sub.courses[0].code)
        assertEquals("思政课实践子课程1", sub.courses[0].name)
        assertEquals(PlanCourseStatus.NOT_TAKEN, sub.courses[0].status)
    }

    @Test
    fun parsesPassedCourseWithScoreAndDate() {
        val groups = nodes(
            """
            [
             {"id":"1","pId":"-1","flagType":"001","name":"<i class='fa fa-smile-o fa-1x green'></i> &nbsp;通识通修(最低修读学分:10,通过学分:5.5,已修课程门数:1,已及格课程门数:1,未及格课程门数:0,必修课缺修门数:0)"},
             {"id":"2","pId":"1","flagType":"kch","name":"<i class='ace-icon fa fa-smile-o fa-1x green' style='font-size: 17px;'></i> &nbsp;[MATH1001]高等数学（上）[5.5学分](必修,88,20260110)"}
            ]
            """.trimIndent()
        )
        val c = groups[0].courses[0]
        assertEquals("MATH1001", c.code)
        assertEquals("高等数学（上）", c.name)
        assertEquals(5.5, c.credits, 0.001)
        assertEquals("88", c.score)
        assertEquals("20260110", c.examDate)
        assertEquals("必修", c.courseType)
        assertEquals(PlanCourseStatus.PASSED, c.status)
        assertEquals("已通过", c.statusText)
    }

    @Test
    fun parsesFailedCourse() {
        val c = PlanParser.parseCourse(
            "<i class='ace-icon fa fa-frown-o fa-1x red'></i> &nbsp;[PE1001]大学体育（一）[1学分](必修,45,20260112)"
        )
        assertEquals(PlanCourseStatus.FAILED, c.status)
        assertEquals("45", c.score)
        assertEquals(1.0, c.credits, 0.001)
    }

    @Test
    fun dateIsNotTakenAsScore() {
        // 括号里只有日期、没有成绩时，不能把 20260110 当成分数
        val c = PlanParser.parseCourse(
            "<i class='ace-icon fa fa-smile-o fa-1x green'></i> &nbsp;[X1001]某课程[2学分](必修,20260110)"
        )
        assertEquals("20260110", c.examDate)
        assertTrue("score 不应是日期: " + c.score, c.score != "20260110")
    }

    @Test
    fun courseWithoutMetaKeepsCleanName() {
        val c = PlanParser.parseCourse("  [bysx]毕业实习")
        assertEquals("bysx", c.code)
        assertEquals("毕业实习", c.name)
        assertEquals(0.0, c.credits, 0.001)
        assertEquals(PlanCourseStatus.NOT_TAKEN, c.status)
    }

    @Test
    fun parsesOverviewText() {
        val html = """
            <html><body>
            <h4 class="widget-title">2026级电子信息工程本科培养方案</h4>
            <div>469 总门数</div><div>480.7 总学分</div><div>11781 总课时</div>
            </body></html>
        """.trimIndent()
        val (o, g) = PlanParser.parse(html)
        assertEquals("2026级电子信息工程本科培养方案", o.planName)
        assertEquals(469, o.totalCourses)
        assertEquals(480.7, o.totalCredits, 0.001)
        assertEquals(11781.0, o.totalHours, 0.001)
        assertTrue(g.isEmpty())
    }

    @Test
    fun countsCoursesThroughTree() {
        val groups = nodes(
            """
            [
             {"id":"0","pId":"-1","flagType":"001","name":"<i class='fa fa-meh-o fa-1x light-grey'></i> &nbsp;模块(最低修读学分:6,通过学分:4.0,已修课程门数:1,已及格课程门数:1,未及格课程门数:0,必修课缺修门数:1)"},
             {"id":"1","pId":"0","flagType":"002","name":"<i class='fa fa-meh-o fa-1x light-grey'></i> &nbsp;子组(最低修读学分:6,通过学分:4.0,已修课程门数:1,已及格课程门数:1,未及格课程门数:0,必修课缺修门数:1)"},
             {"id":"2","pId":"1","flagType":"kch","name":"<i class='fa fa-smile-o fa-1x green'></i> &nbsp;[A1]已过课程[4学分](必修,90,20260101)"},
             {"id":"3","pId":"1","flagType":"kch","name":"<i class='fa fa-meh-o fa-1x light-grey'></i> &nbsp;[A2]未修课程"}
            ]
            """.trimIndent()
        )
        val root = groups[0]
        assertEquals(0, root.courseCount)
        assertEquals(2, root.totalCoursesDeep)
        assertEquals(1, root.passedCoursesDeep)
        assertEquals(2, root.children[0].courses.size)
    }
}
