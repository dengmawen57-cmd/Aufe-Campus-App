package cn.aufe.campus.data.model

/**
 * 教务课表里的一节课，教师课表与班级课表共用。
 *
 * 数据来自 URP `searchCurriculumInfo/callback` 返回的 `kbInfo[0]`，字段是教务内部短名：
 * `skxq` 星期、`skjc` 起始节、`cxjc` 连上几节、`skzc` 周次位串（第 n 位为 1 表示第 n 周上）。
 */
data class KbLesson(
    val courseName: String = "",
    val courseNo: String = "",
    val teacher: String = "",
    /** 周次位串，如 `000000000111111111000000` */
    val weekBits: String = "",
    /** 周次文字，如 `10-18周` */
    val weekText: String = "",
    /** 星期 1~7 */
    val day: Int = 0,
    /** 起始节次 1~11 */
    val start: Int = 0,
    /** 连续节数 */
    val span: Int = 1,
    val campus: String = "",
    val building: String = "",
    val room: String = "",
    /** 上课班级，多个用逗号分隔 */
    val classes: String = "",
    val credit: String = ""
) {
    val weekCount: Int get() = weekBits.length

    /** 这一节是否在第 [week] 周上课；没有周次信息时按每周处理 */
    fun inWeek(week: Int): Boolean {
        if (weekBits.isBlank()) return true
        if (week < 1 || week > weekBits.length) return false
        return weekBits[week - 1] == '1'
    }

    val placeText: String
        get() = listOf(campus, building, room)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")

    val timeText: String
        get() {
            if (day !in 1..7 || start <= 0) return weekText
            val sb = StringBuilder(weekText.ifBlank { "每周" })
            sb.append(" 周").append("一二三四五六日"[day - 1])
            sb.append(" 第").append(start)
            if (span > 1) sb.append("~").append(start + span - 1)
            sb.append("节")
            return sb.toString()
        }
}

/** 学年学期选项 */
data class KbTerm(val code: String, val name: String)

/** 通用下拉选项（学院 / 专业 / 班级） */
data class KbOption(val code: String, val name: String)

/** 教师课表查询结果里的一位教师 */
data class TeacherEntry(
    val name: String = "",
    val number: String = "",
    val dept: String = "",
    val title: String = ""
) {
    val label: String get() = name.ifBlank { number }
    val subtitle: String
        get() = listOf(dept, title, number).filter { it.isNotBlank() }.joinToString(" · ")
}

/** 班级课表查询结果里的一个班级（含所属专业与培养方案） */
data class ClassEntry(
    val classNum: String = "",
    val className: String = "",
    val dept: String = "",
    val subject: String = "",
    val planCode: String = "",
    val planName: String = "",
    val grade: String = ""
) {
    val subtitle: String
        get() = listOf(dept, subject, grade.takeIf { it.isNotBlank() }?.let { "${it}级" })
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString(" · ")
}
