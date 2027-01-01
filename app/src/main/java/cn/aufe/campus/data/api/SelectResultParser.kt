package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.SelectResult
import cn.aufe.campus.data.model.SelectResultGroup
import cn.aufe.campus.data.model.SelectedCourse
import org.json.JSONObject

/**
 * 教务「选课结果」页（`/student/courseSelect/courseSelectResult/index`）的数据解析。
 *
 * 页面本身是服务端渲染的空壳，真正的数据由页面里的
 * `GET /student/courseSelect/thisSemesterCurriculum/callback` 返回：
 *
 * - `allUnits`：全部已选课程总学分
 * - `dateList[]`：按培养方案分组（`programPlanName` / `totalUnits` /
 *   `selectCourseList`）的完整课程清单，含选课状态、教师、时间地点
 * - `xkxx[]`：`{ "课程号_课序号": 课程 }` 形式的已排课课程（周课表用）
 *
 * 两种结构都用 [CurriculumParser] 解析：课程对象字段一致
 * （`id.coureNumber` / `coureSequenceNumber`、`attendClassTeacher`、
 * `timeAndPlaceList[].weekDescription/classDay/classSessions/continuingSession`），
 * 这里额外保留 `dateList` 的分组信息。
 */
object SelectResultParser {

    fun parse(json: JSONObject): SelectResult {
        val allUnits = json.optDouble("allUnits", 0.0)
        val groups = mutableListOf<SelectResultGroup>()
        json.optJSONArray("dateList")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val courses = mutableListOf<SelectedCourse>()
                g.optJSONArray("selectCourseList")?.let { list ->
                    for (j in 0 until list.length()) {
                        val o = list.optJSONObject(j) ?: continue
                        courses.add(CurriculumParser.parseCourse(o))
                    }
                }
                groups.add(
                    SelectResultGroup(
                        programPlanCode = g.optString("programPlanCode"),
                        programPlanName = g.optString("programPlanName"),
                        totalUnits = g.optDouble("totalUnits", 0.0),
                        courses = courses
                    )
                )
            }
        }
        // 去重合并 dateList 与 xkxx，优先保留带时间地点的那条
        val flat = CurriculumParser.parse(json)
        return SelectResult(
            allUnits = allUnits,
            groups = groups,
            courses = flat
        )
    }
}
