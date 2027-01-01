package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.KbLesson
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.data.model.TermItem

/**
 * 历年学期课表（教务「历年学期课表」页，`calendarSemesterCurriculum`）的转换工具。
 *
 * 数据接口与「我的课表」相同（`past/callback`，由 [JwApi.fetchCurriculumSchedule] 拉取），
 * 这里把课程列表按 `timeAndPlaceList` 展开成 [KbLesson]，与教师/班级课表共用
 * 周课表网格与 `KbExporter` 一键导出。
 */
object PastScheduleMapper {

    fun toLessons(courses: List<SelectedCourse>): List<KbLesson> {
        val out = ArrayList<KbLesson>()
        val seen = HashSet<String>()
        for (c in courses) {
            if (c.courseName.isBlank()) continue
            for (s in c.slots) {
                if (s.day !in 1..7 || s.startSession <= 0) continue
                val span = s.sessionCount.coerceIn(1, 11)
                val bits = s.weekBits.ifBlank { weekBitsFromDesc(s.weekDesc) }
                val key = "${c.courseNo}@${c.classSeq}|${s.day}|${s.startSession}|$span|$bits"
                if (!seen.add(key)) continue
                out.add(
                    KbLesson(
                        courseName = c.courseName,
                        courseNo = c.courseNo,
                        teacher = c.teacher,
                        weekBits = bits,
                        weekText = s.weekDesc,
                        day = s.day,
                        start = s.startSession,
                        span = span,
                        campus = s.campus,
                        building = s.building,
                        room = s.room,
                        credit = formatCredit(c.credit)
                    )
                )
            }
        }
        return out.sortedWith(compareBy({ it.start }, { it.day }, { it.courseName }))
    }

    /** 学期展示名：与教务下拉一致的「2026-2027学年秋 / 春」，可选附「（当前）」 */
    fun termLabel(t: TermItem, withCurrent: Boolean = false): String {
        val m = Regex("(\\d{4})\\s*[-–—]\\s*(\\d{4})\\s*[-–—]\\s*(\\d)").find(t.termCode)
        val base = if (m != null) {
            val part = when (m.groupValues[3]) {
                "1" -> "秋"
                "2" -> "春"
                else -> "短学期"
            }
            "${m.groupValues[1]}-${m.groupValues[2]}学年$part"
        } else {
            t.termName.ifBlank { t.termCode }
        }
        return if (withCurrent && t.isCurrent) "$base（当前）" else base
    }

    /** 由周次文字（如 "5-18周"、"第9周"）推位串，作为接口没给 classWeek 时的兜底 */
    internal fun weekBitsFromDesc(desc: String, totalWeeks: Int = 24): String {
        if (desc.isBlank()) return ""
        val bits = CharArray(totalWeeks) { '0' }
        val re = Regex("(\\d+)\\s*(?:[-–—~]\\s*(\\d+))?\\s*周")
        var matched = false
        for (m in re.findAll(desc)) {
            matched = true
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = (m.groupValues[2].takeIf { it.isNotBlank() }?.toIntOrNull() ?: a)
            val from = a.coerceIn(1, totalWeeks)
            val to = b.coerceIn(1, totalWeeks)
            for (w in minOf(from, to)..maxOf(from, to)) bits[w - 1] = '1'
        }
        if (!matched) {
            // 形如 "1-18" 没有「周」字的写法
            val nums = Regex("\\d+").findAll(desc).mapNotNull { it.value.toIntOrNull() }.toList()
            if (nums.isNotEmpty()) {
                val from = nums.first().coerceIn(1, totalWeeks)
                val to = (nums.getOrNull(1) ?: nums.first()).coerceIn(1, totalWeeks)
                for (w in minOf(from, to)..maxOf(from, to)) bits[w - 1] = '1'
            }
        }
        return bits.concatToString().trimEnd('0')
    }

    private fun formatCredit(v: Double): String = when {
        v <= 0.0 -> ""
        v % 1.0 == 0.0 -> v.toInt().toString()
        else -> v.toString()
    }
}
