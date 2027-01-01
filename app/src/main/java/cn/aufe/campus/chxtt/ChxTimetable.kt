package cn.aufe.campus.chxtt

import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.util.ScheduleUtils
import org.json.JSONArray
import org.json.JSONObject

/**
 * 学习通课表数据（v1.14.0，移植自 ChaoxingTimetable）。
 *
 * ## 口径（2026-11-08 实测）
 *
 * `https://kb.chaoxing.com/pc/curriculum/getMyLessons?curTime=<ts>` 返回：
 * - `data.curriculum`：学年、学期、当前周、最大周、第 1 周周一（`firstWeekDate`）、节次时间表；
 * - `data.lessonArray`：每门课的每次上课安排（课程名、教师、教室、`dayOfWeek`、
 *   `beginNumber`、`length`、`weeks`=上课周次）。
 *
 * `curTime` 只是缓存破坏参数，服务端固定返回"当前周"，但 `lessonArray` 里每门课都带
 * 完整 `weeks` 规则，因此任意周课表都能在本地推算，不用反复请求。
 *
 * 只靠 `.chaoxing.com` 域 Cookie 鉴权，不需要 `s=` 签名（这个接口就是课表页自己用的那个）。
 */
data class ChxCurriculum(
    val schoolYear: String,
    val semester: Int,
    val currentWeek: Int,
    val maxWeek: Int,
    val userName: String,
    val firstWeekDate: Long
) {
    /** "2026-2027 学年 第 1 学期" */
    val termText: String
        get() {
            val year = schoolYear.ifBlank { "本学期" }
            val sem = when (semester) {
                1 -> "第 1 学期"
                2 -> "第 2 学期"
                3 -> "第 3 学期"
                else -> ""
            }
            return listOf(year, if (schoolYear.isBlank()) "" else "学年", sem)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
}

/** 一门课的一次上课安排 */
data class ChxLesson(
    val name: String,
    val teacher: String,
    val location: String,
    val dayOfWeek: Int,
    val beginNumber: Int,
    val length: Int,
    val weeks: Set<Int>,
    val courseNo: String,
    val className: String
)

data class ChxTimetable(val info: ChxCurriculum, val lessons: List<ChxLesson>) {

    /**
     * 转成 App 内部统一的 [SelectedCourse]，这样课表格子、课程明细、桌面小卡片
     * 全部沿用原有实现，不用为学习通单开一套 UI。
     *
     * 分组键用「课程号 → 课程名+教师」：学习通里同一门课的多个时间段是独立的
     * lesson 条目，没有可靠的课程分组字段，只能按这两级兜底。
     *
     * 学分/课程性质/考试方式学习通没有，留空 —— 明细里这几项会自己隐藏。
     */
    fun toSelectedCourses(): List<SelectedCourse> {
        val grouped = LinkedHashMap<String, MutableList<ChxLesson>>()
        lessons.forEach { l ->
            if (l.name.isBlank()) return@forEach
            val key = l.courseNo.ifBlank { l.name + "|" + l.teacher }
            grouped.getOrPut(key) { mutableListOf() }.add(l)
        }
        return grouped.map { (_, list) ->
            val first = list.first()
            val slots = list.mapNotNull { l ->
                val start = l.beginNumber.coerceIn(1, ScheduleUtils.MAX_SESSION)
                val count = l.length.coerceIn(1, ScheduleUtils.MAX_SESSION - start + 1)
                if (l.dayOfWeek !in 1..7) return@mapNotNull null
                CourseSlot(
                    weekDesc = weeksDesc(l.weeks),
                    day = l.dayOfWeek,
                    startSession = start,
                    sessionCount = count,
                    room = l.location
                )
            }.distinctBy { "${it.day}-${it.startSession}-${it.sessionCount}-${it.weekDesc}-${it.room}" }

            SelectedCourse(
                courseNo = first.courseNo,
                classSeq = "",
                termCode = "",
                courseName = first.name,
                credit = 0.0,
                category = "",
                examType = "",
                teacher = first.teacher,
                selectStatus = "",
                // 学习通只有"教学班名"（className），没有"学习模式"这个字段，
                // 塞进去会在明细里显示成「学习模式：2026xx班」，不如留空
                studyMode = "",
                slots = slots
            )
        }.filter { it.slots.isNotEmpty() }
            .sortedBy { it.courseName }
    }

    companion object {

        /**
         * 把上课周次集合写成 [ScheduleUtils.parseWeeks] 认识的描述。
         *
         * 该解析器只认「N-M周」和「第N周」两种写法，逗号分隔的多段必须每段都带"周"字，
         * 所以单周也写成 `3-3周`（解析成 3..3，等价），只有"整段就是一个单周"时才简写成 `3周`。
         */
        fun weeksDesc(weeks: Set<Int>): String {
            if (weeks.isEmpty()) return ""
            val sorted = weeks.sorted()
            val runs = mutableListOf<IntRange>()
            var start = sorted[0]
            var prev = sorted[0]
            for (w in sorted.drop(1)) {
                if (w == prev + 1) {
                    prev = w
                } else {
                    runs.add(start..prev)
                    start = w
                    prev = w
                }
            }
            runs.add(start..prev)
            if (runs.size == 1 && runs[0].first == runs[0].last) return "${runs[0].first}周"
            return runs.joinToString(",") { "${it.first}-${it.last}周" }
        }

        /**
         * 按顺序取第一个非空字段。
         *
         * 超星各端字段名不统一（教室有 `location` / `place` / `classroom` 几种写法），
         * 只认一个的话，接口一改版整列就变空 —— 而空值又会退化成"没有地点"，
         * 看起来就像是没同步到。
         */
        private fun optText(o: JSONObject, vararg keys: String): String {
            keys.forEach { k ->
                val v = o.optString(k).trim()
                if (v.isNotEmpty() && v != "null" && v != "[]") return v
            }
            return ""
        }

        /**
         * 解析上课周次，兼容三种写法：
         * - `"1,2,3"`（超星课表页当前格式，逗号分隔）；
         * - `[1,2,3]`（少数端返回数组）；
         * - `"1-16"` / `"1-8,10-16"`（区间写法）。
         *
         * 以前只 `split(",").toIntOrNull()`，遇到区间或数组会解析成空集合，
         * 而空集合在 [weeksDesc] 里等同"每周"——于是所有周都显示这门课，
         * 格子互相覆盖，看到的就是别的时段（以及别的教室）。
         */
        private fun parseWeeks(o: JSONObject): Set<Int> {
            val out = linkedSetOf<Int>()
            val arr = o.optJSONArray("weeks")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val n = arr.optInt(i, 0)
                    if (n > 0) out.add(n)
                }
                if (out.isNotEmpty()) return out
            }
            val raw = o.optString("weeks").trim()
            if (raw.isEmpty() || raw == "null") return out
            raw.split(",", "，", ";", "；", " ").forEach { seg ->
                val s = seg.trim()
                if (s.isEmpty()) return@forEach
                val range = Regex("(\\d+)\\s*[-~至]\\s*(\\d+)").find(s)
                if (range != null) {
                    val a = range.groupValues[1].toIntOrNull()
                    val b = range.groupValues[2].toIntOrNull()
                    if (a != null && b != null && b >= a && b - a <= 40) out.addAll(a..b)
                } else {
                    val n = s.filter { it.isDigit() }.toIntOrNull()
                    if (n != null && n > 0) out.add(n)
                }
            }
            return out
        }

        fun parse(json: String): ChxTimetable {
            val root = JSONObject(json)
            if (root.optInt("result", 0) != 1) {
                throw IllegalArgumentException(root.optString("msg").ifBlank { "学习通课表接口返回异常" })
            }
            val data = root.optJSONObject("data") ?: throw IllegalArgumentException("缺少 data 字段")
            val c = data.optJSONObject("curriculum") ?: throw IllegalArgumentException("缺少 curriculum 字段")

            val cw = c.optInt("currentWeek", 1)
            val info = ChxCurriculum(
                schoolYear = c.optString("schoolYear"),
                semester = c.optInt("semester", 1),
                currentWeek = cw,
                maxWeek = c.optInt("maxWeek", 18).coerceAtLeast(1),
                userName = c.optString("userName"),
                firstWeekDate = c.optLong("firstWeekDate")
            )

            val lessons = mutableListOf<ChxLesson>()
            val arr = data.optJSONArray("lessonArray") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                lessons.add(
                    ChxLesson(
                        name = optText(o, "name"),
                        teacher = optText(o, "teacherName", "teacher"),
                        // 教室字段名各版本不一（location / place / classroom / room…），
                        // 挨个试第一个非空的。以前只认 location，超星一改版地点就整列空了。
                        location = optText(o, "location", "place", "classroom", "classRoom", "room", "address"),
                        dayOfWeek = o.optInt("dayOfWeek", 1).coerceIn(1, 7),
                        beginNumber = o.optInt("beginNumber", 1).coerceAtLeast(1),
                        length = o.optInt("length", 1).coerceAtLeast(1),
                        weeks = parseWeeks(o),
                        courseNo = optText(o, "courseNo", "courseId"),
                        className = optText(o, "className", "clazzName")
                    )
                )
            }
            return ChxTimetable(info, lessons)
        }
    }
}
