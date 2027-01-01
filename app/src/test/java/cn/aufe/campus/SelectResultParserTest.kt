package cn.aufe.campus

import cn.aufe.campus.data.api.SelectResultParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 选课结果解析单测（v1.32.0）。
 *
 * 样本结构对齐教务「选课结果」页背后的
 * `/student/courseSelect/thisSemesterCurriculum/callback` 真实响应：
 * - `allUnits` 总学分
 * - `dateList[]` 按培养方案分组的课程清单（selectCourseList）
 * - `xkxx[]` 已排课课程（键为「课程号_课序号」）
 */
class SelectResultParserTest {

    private val sample = JSONObject(
        """
        {
          "allUnits": 22.5,
          "showSite": true,
          "xkxx": [{
            "18FL0180_31": {
              "id": {"coureNumber": "18FL0180", "coureSequenceNumber": "31",
                     "executiveEducationPlanNumber": "2026-2027-2-1"},
              "courseName": "写作与沟通",
              "unit": 2.0,
              "attendClassTeacher": "刘柯* ",
              "courseCategoryName": "本科",
              "coursePropertiesName": "必修",
              "examTypeName": "考查",
              "selectCourseStatusName": "置入",
              "studyModeName": "正常",
              "timeAndPlaceList": [{
                "weekDescription": "1-18周", "classDay": 2, "classSessions": 3,
                "continuingSession": 2, "campusName": "东校",
                "teachingBuildingName": "明德楼", "classroomName": "DJMD1-302"
              }]
            },
            "18MT0283_01": {
              "id": {"coureNumber": "18MT0283", "coureSequenceNumber": "01"},
              "courseName": "电路分析",
              "unit": 3.0,
              "attendClassTeacher": "周鲜鲜*",
              "coursePropertiesName": "必修",
              "selectCourseStatusName": "置入",
              "timeAndPlaceList": [
                {"weekDescription": "1-9周", "classDay": 4, "classSessions": 1,
                 "continuingSession": 2, "campusName": "东校",
                 "teachingBuildingName": "明德楼", "classroomName": "DJMD1-409"},
                {"weekDescription": "1-18周", "classDay": 4, "classSessions": 5,
                 "continuingSession": 2, "campusName": "东校",
                 "teachingBuildingName": "明德楼", "classroomName": "DJMD1-409"}
              ]
            }
          }],
          "dateList": [{
            "programPlanCode": "8431",
            "programPlanName": "2026级电子信息工程本科培养方案",
            "totalUnits": 22.5,
            "selectCourseList": [
              {
                "id": {"coureNumber": "18FL0180", "coureSequenceNumber": "31"},
                "courseName": "写作与沟通", "unit": 2.0,
                "attendClassTeacher": "刘柯* ", "courseCategoryName": "本科",
                "coursePropertiesName": "必修", "examTypeName": "考查",
                "selectCourseStatusName": "置入", "studyModeName": "正常",
                "timeAndPlaceList": [{
                  "weekDescription": "1-18周", "classDay": 2, "classSessions": 3,
                  "continuingSession": 2, "campusName": "东校",
                  "teachingBuildingName": "明德楼", "classroomName": "DJMD1-302"
                }]
              },
              {
                "id": {"coureNumber": "18MT0283", "coureSequenceNumber": "01"},
                "courseName": "电路分析", "unit": 3.0,
                "attendClassTeacher": "周鲜鲜*", "courseCategoryName": "本科",
                "coursePropertiesName": "必修", "examTypeName": "考试",
                "selectCourseStatusName": "置入", "studyModeName": "正常",
                "timeAndPlaceList": [
                  {"weekDescription": "1-9周", "classDay": 4, "classSessions": 1,
                   "continuingSession": 2, "campusName": "东校",
                   "teachingBuildingName": "明德楼", "classroomName": "DJMD1-409"},
                  {"weekDescription": "1-18周", "classDay": 4, "classSessions": 5,
                   "continuingSession": 2, "campusName": "东校",
                   "teachingBuildingName": "明德楼", "classroomName": "DJMD1-409"}
                ]
              },
              {
                "id": {"coureNumber": "PTA2113002", "coureSequenceNumber": "23"},
                "courseName": "体育2", "unit": 1.0,
                "attendClassTeacher": "朱礼才*", "courseCategoryName": "通识必修课",
                "coursePropertiesName": "必修", "examTypeName": "考查",
                "selectCourseStatusName": "选中", "studyModeName": "正常",
                "timeAndPlaceList": []
              }
            ]
          }]
        }
        """.trimIndent()
    )

    @Test
    fun `解析总学分与培养方案分组`() {
        val r = SelectResultParser.parse(sample)
        assertEquals(22.5, r.allUnits, 0.001)
        assertEquals(1, r.groups.size)
        val g = r.groups[0]
        assertEquals("8431", g.programPlanCode)
        assertEquals("2026级电子信息工程本科培养方案", g.programPlanName)
        assertEquals(22.5, g.totalUnits, 0.001)
        assertEquals(3, g.courses.size)
        // 扁平列表去重后同样是 3 门（写作与沟通 / 电路分析 在 xkxx 与 dateList 各出现一次）
        assertEquals(3, r.courseCount)
    }

    @Test
    fun `课程字段完整解析`() {
        val r = SelectResultParser.parse(sample)
        val writing = r.courses.first { it.courseNo == "18FL0180" }
        assertEquals("31", writing.classSeq)
        assertEquals("写作与沟通", writing.courseName)
        assertEquals(2.0, writing.credit, 0.001)
        assertEquals("刘柯", writing.teacher)
        assertEquals("必修", writing.courseProperty)
        assertEquals("置入", writing.selectStatus)
        assertEquals("正常", writing.studyMode)
        assertEquals(1, writing.slots.size)
        assertEquals("1-18周", writing.slots[0].weekDesc)
        assertEquals(2, writing.slots[0].day)
        assertEquals(3, writing.slots[0].startSession)
        assertEquals(2, writing.slots[0].sessionCount)
        assertEquals("东校 · 明德楼 · DJMD1-302", writing.slots[0].placeText)
    }

    @Test
    fun `多时间段与未排时间课程都能解析`() {
        val r = SelectResultParser.parse(sample)
        val circuit = r.courses.first { it.courseNo == "18MT0283" }
        assertEquals(2, circuit.slots.size)
        assertEquals(1, circuit.slots[0].startSession)
        assertEquals(5, circuit.slots[1].startSession)
        assertEquals("1-9周", circuit.slots[0].weekDesc)
        assertEquals("1-18周", circuit.slots[1].weekDesc)

        val pe = r.courses.first { it.courseNo == "PTA2113002" }
        assertTrue(pe.slots.isEmpty())
        assertEquals("选中", pe.selectStatus)
        assertEquals("通识必修课", pe.category)
        assertEquals("必修", pe.courseProperty)
    }
}
