package cn.aufe.campus

import cn.aufe.campus.data.api.CurriculumParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课表响应解析单测（v1.24.0）。
 *
 * 钉死三件事：
 * 1. `dateList[].selectCourseList` 与 `xkxx[]` 两种结构都能取到课；
 * 2. 同一门课在两处重复出现时只留一条，且优先保留带时间地点的那条；
 * 3. 没排时间地点的子课程（如「思政课实践子课程」）不能被丢掉。
 */
class CurriculumParserTest {

    private val sample = JSONObject(
        """
        {
          "allUnits": 28.8,
          "errorMessage": "",
          "dateList": [{
            "selectCourseList": [
              {
                "id": {"coureNumber": "PTA2113001", "coureSequenceNumber": "98",
                       "executiveEducationPlanNumber": "2026-2027-1-1"},
                "courseName": "体育1",
                "unit": 1.0,
                "attendClassTeacher": "王文琦* ",
                "courseCategoryName": "通识必修课",
                "examTypeName": "考查",
                "selectCourseStatusName": "抽中",
                "studyModeName": "正常",
                "timeAndPlaceList": [{
                  "weekDescription": "5-18周", "classDay": 2, "classSessions": 7,
                  "continuingSession": 2, "campusName": "东校",
                  "teachingBuildingName": "西体育场", "classroomName": "西场地19"
                }]
              },
              {
                "id": {"coureNumber": "22PD1001", "coureSequenceNumber": "20"},
                "courseName": "思政课实践子课程1",
                "unit": 0.5,
                "attendClassTeacher": "张晓婧* 李明阳",
                "timeAndPlaceList": []
              }
            ]
          }],
          "xkxx": [{
            "PTA2113001_98": {
              "id": {"coureNumber": "PTA2113001", "coureSequenceNumber": "98"},
              "courseName": "体育1",
              "unit": 1.0,
              "timeAndPlaceList": []
            }
          }]
        }
        """.trimIndent()
    )

    @Test
    fun `两处结构合并后不重复`() {
        val courses = CurriculumParser.parse(sample)
        assertEquals(2, courses.size)
        assertEquals(1.5, courses.sumOf { it.credit }, 0.001)
    }

    @Test
    fun `重复课程优先保留带时间地点的一条`() {
        val pe = CurriculumParser.parse(sample).first { it.courseNo == "PTA2113001" }
        assertEquals(1, pe.slots.size)
        assertEquals("5-18周", pe.slots[0].weekDesc)
        assertEquals(2, pe.slots[0].day)
        assertEquals(7, pe.slots[0].startSession)
        assertEquals(2, pe.slots[0].sessionCount)
        assertEquals("东校 · 西体育场 · 西场地19", pe.slots[0].placeText)
    }

    @Test
    fun `没排时间地点的子课程也要保留`() {
        val sub = CurriculumParser.parse(sample).first { it.courseNo == "22PD1001" }
        assertTrue(sub.slots.isEmpty())
        assertEquals("思政课实践子课程1", sub.courseName)
    }

    @Test
    fun `教师名里的星号与全角空格要清掉`() {
        val sub = CurriculumParser.parse(sample).first { it.courseNo == "22PD1001" }
        assertEquals("张晓婧 李明阳", sub.teacher)
    }

    @Test
    fun `接口报错时返回空列表`() {
        val empty = CurriculumParser.parse(JSONObject("""{"errorMessage":"非法请求！！！"}"""))
        assertTrue(empty.isEmpty())
    }
}
