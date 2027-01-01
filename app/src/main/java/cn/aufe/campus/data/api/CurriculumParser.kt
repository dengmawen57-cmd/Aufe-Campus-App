package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.SelectedCourse
import org.json.JSONObject

/**
 * 教务「我的课表」接口的响应解析（v1.24.0）。
 *
 * 抽成纯函数是为了能脱离 Android 单测：这份 JSON 的形状很"活"——
 * 课程既可能在 `dateList[].selectCourseList` 里，也可能在 `xkxx[]` 里
 * （以「课程号_课序号」为 key 的对象），两处都要认。
 */
internal object CurriculumParser {

    fun parse(json: JSONObject): List<SelectedCourse> {
        val result = LinkedHashMap<String, SelectedCourse>()
        fun add(course: SelectedCourse) {
            val key = "${course.courseNo}@${course.classSeq}"
            val old = result[key]
            // 同一门课可能被两处各报一次，留带时间地点的那条
            if (old == null) result[key] = course
            else if (old.slots.isEmpty() && course.slots.isNotEmpty()) result[key] = course
        }

        json.optJSONArray("dateList")?.let { list ->
            for (i in 0 until list.length()) {
                val courses = list.optJSONObject(i)?.optJSONArray("selectCourseList") ?: continue
                for (j in 0 until courses.length()) {
                    courses.optJSONObject(j)?.let { add(parseCourse(it)) }
                }
            }
        }
        json.optJSONArray("xkxx")?.let { groups ->
            for (i in 0 until groups.length()) {
                val group = groups.optJSONObject(i) ?: continue
                val keys = group.keys()
                while (keys.hasNext()) {
                    group.optJSONObject(keys.next())?.let { add(parseCourse(it)) }
                }
            }
        }
        return result.values.toList()
    }

    fun parseCourse(o: JSONObject): SelectedCourse {
        val id = o.optJSONObject("id") ?: JSONObject()
        val slots = mutableListOf<CourseSlot>()
        o.optJSONArray("timeAndPlaceList")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                slots.add(
                    CourseSlot(
                        // 新接口叫 weekDescription，旧字段叫 zcsm，两个都认
                        weekDesc = t.optString("weekDescription").ifBlank { t.optString("zcsm") },
                        day = t.optInt("classDay"),
                        startSession = t.optInt("classSessions"),
                        sessionCount = t.optInt("continuingSession", 1).coerceAtLeast(1),
                        campus = t.optString("campusName"),
                        building = t.optString("teachingBuildingName"),
                        room = t.optString("classroomName"),
                        weekBits = t.optString("classWeek").ifBlank { t.optString("skzc") }.trim()
                    )
                )
            }
        }
        return SelectedCourse(
            courseNo = id.optString("coureNumber"),
            classSeq = id.optString("coureSequenceNumber"),
            termCode = id.optString("executiveEducationPlanNumber"),
            courseName = o.optString("courseName"),
            credit = o.optDouble("unit", 0.0),
            category = o.optString("courseCategoryName"),
            examType = o.optString("examTypeName"),
            // 教务用 * 标记主讲教师、用全角空格分隔多人，直接展示会很脏
            teacher = o.optString("attendClassTeacher")
                .replace("*", "")
                .replace('\u3000', ' ')
                .replace(Regex("\\s+"), " ")
                .trim(),
            selectStatus = o.optString("selectCourseStatusName"),
            studyMode = o.optString("studyModeName"),
            slots = slots,
            courseProperty = o.optString("coursePropertiesName").trim()
        )
    }
}
