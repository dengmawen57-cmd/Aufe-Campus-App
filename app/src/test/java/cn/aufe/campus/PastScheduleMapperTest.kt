package cn.aufe.campus

import cn.aufe.campus.data.api.CurriculumParser
import cn.aufe.campus.data.api.PastScheduleMapper
import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.data.model.TermItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 历年学期课表（个人课表）解析与转换测试 */
class PastScheduleMapperTest {

    /** 真实 `past/callback` 返回片段（高等数学（上），周一/周二 3-4 节，5-18 周） */
    private val realCourseJson = """
        {
          "id": {"coureNumber":"SMG1151216","coureSequenceNumber":"03","executiveEducationPlanNumber":"2026-2027-1-1"},
          "courseName": "高等数学（上）",
          "unit": 4,
          "attendClassTeacher": "朱家明* ",
          "coursePropertiesName": "必修",
          "timeAndPlaceList": [
            {"campusName":"东校","classDay":1,"classSessions":3,"continuingSession":2,
             "classWeek":"000011111111111111000000","weekDescription":"5-18周",
             "teachingBuildingName":"明德楼","classroomName":"DJMD1-206"},
            {"campusName":"东校","classDay":2,"classSessions":3,"continuingSession":2,
             "classWeek":"000011111111111111000000","weekDescription":"5-18周",
             "teachingBuildingName":"明德楼","classroomName":"DJMD1-206"}
          ]
        }
    """.trimIndent()

    @Test
    fun curriculumParserKeepsClassWeekBits() {
        val courses = CurriculumParser.parse(JSONObject("""{"xkxx":[{"k":$realCourseJson}]}"""))
        assertEquals(1, courses.size)
        val slots = courses[0].slots
        assertEquals(2, slots.size)
        assertEquals("000011111111111111000000", slots[0].weekBits)
        assertEquals(2, slots[0].sessionCount)
        assertEquals("朱家明", courses[0].teacher)
    }

    @Test
    fun toLessonsExpandsSlotsDeduplicatesAndSupportsWeekFilter() {
        val c = CurriculumParser.parseCourse(JSONObject(realCourseJson))
        // 同一课程传两次也不重复
        val lessons = PastScheduleMapper.toLessons(listOf(c, c))
        assertEquals(2, lessons.size)
        val l = lessons.first()
        assertEquals("高等数学（上）", l.courseName)
        assertEquals("SMG1151216", l.courseNo)
        assertEquals("朱家明", l.teacher)
        assertEquals("4", l.credit)
        assertEquals(2, l.span)
        assertEquals("东校 · 明德楼 · DJMD1-206", l.placeText)
        // 5-18 周上课
        assertFalse(l.inWeek(4))
        assertTrue(l.inWeek(5))
        assertTrue(l.inWeek(18))
        assertFalse(l.inWeek(19))
    }

    @Test
    fun weekBitsFallbackFromDescription() {
        val s = CourseSlot(weekDesc = "1-9周", day = 3, startSession = 1, sessionCount = 2)
        val l = PastScheduleMapper.toLessons(
            listOf(SelectedCourse(courseNo = "A", courseName = "测试", slots = listOf(s)))
        ).single()
        assertTrue(l.inWeek(1))
        assertTrue(l.inWeek(9))
        assertFalse(l.inWeek(10))
    }

    @Test
    fun termLabelUsesOfficialSeasonNaming() {
        assertEquals(
            "2026-2027学年秋",
            PastScheduleMapper.termLabel(TermItem("2026-2027-1-1", "2026-2027 上学期", isCurrent = true))
        )
        assertEquals(
            "2026-2027学年春（当前）",
            PastScheduleMapper.termLabel(TermItem("2026-2027-2-1", "2026-2027 下学期", isCurrent = true), true)
        )
    }
}
