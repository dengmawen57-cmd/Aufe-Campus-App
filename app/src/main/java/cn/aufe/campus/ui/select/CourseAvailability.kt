package cn.aufe.campus.ui.select

import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.SelectableCourse
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.util.ScheduleUtils

/** 与已选课程的一次时间冲突 */
data class TimeClash(
    val otherCourseName: String,
    val otherClassSeq: String,
    val day: Int,
    val from: Int,
    val to: Int,
    val overlapWeeks: Int
) {
    val dayText: String get() = "周" + "一二三四五六日".let { if (day in 1..7) it[day - 1].toString() else "?" }
    val sessionText: String get() = if (from == to) "第${from}节" else "第${from}-${to}节"
    val summary: String
        get() = buildString {
            append("与《").append(otherCourseName.ifBlank { "未命名课程" }).append("》")
            if (otherClassSeq.isNotBlank()) append("（课序号 ").append(otherClassSeq).append("）")
            append(" ").append(dayText).append(" ").append(sessionText)
            append(" 冲突，重叠 ").append(overlapWeeks).append(" 周")
        }
}

/** 一门可选课程相对「已选课程」的选课状态判定结果 */
data class SelectCheck(
    val isSelected: Boolean = false,
    /** 同一门课（同课程号）已选了别的教学班（课序号） */
    val otherClassSeqs: List<String> = emptyList(),
    val timeClashes: List<TimeClash> = emptyList(),
    val isFull: Boolean = false
) {
    val hasConflict: Boolean get() = otherClassSeqs.isNotEmpty() || timeClashes.isNotEmpty()
    val selectable: Boolean get() = !isSelected && !hasConflict && !isFull

    /** 卡片标签上的主状态（同一门课已选其他教学班也算「冲突」，具体原因看 conflictTexts） */
    val statusLabel: String
        get() = when {
            isSelected -> "已选"
            hasConflict -> "冲突"
            isFull -> "已满"
            else -> "可选"
        }

    /** 冲突明细（红字提示） */
    val conflictTexts: List<String>
        get() = buildList {
            if (otherClassSeqs.isNotEmpty()) {
                add("同一门课已选其他教学班（课序号 ${otherClassSeqs.joinToString("、")}）")
            }
            timeClashes.forEach { add(it.summary) }
        }.distinct()
}

/**
 * 判断一门可选课程能不能选（v1.28.11）。
 *
 * 规则对齐网页版智能排课的冲突判定：
 * - 已选里同一课程号 + 同一课序号 → 已选（不再算冲突）；
 * - 已选里同一课程号但课序号不同 → 同课程已选（冲突）；
 * - 否则逐时间段比对已选课程：同一天 + 节次区间重叠 + 周次有交集 → 时间冲突；
 * - 余量已知且 ≤ 0 → 已满。
 */
fun checkSelectable(course: SelectableCourse, selected: List<SelectedCourse>): SelectCheck {
    val sameCourse = selected.filter { it.courseNo.isNotBlank() && it.courseNo == course.courseNo }
    val isSelected = sameCourse.any { it.classSeq == course.classSeq }
    val otherClassSeqs = if (isSelected) emptyList()
    else sameCourse.map { it.classSeq }.filter { it.isNotBlank() }.distinct()

    val clashes = if (isSelected || otherClassSeqs.isNotEmpty()) emptyList()
    else buildList {
        for (s in selected) {
            if (s.slots.isEmpty() || course.slots.isEmpty()) continue
            val seen = mutableSetOf<String>()
            for (ss in s.slots) {
                for (cs in course.slots) {
                    val hit = slotClash(cs, ss) ?: continue
                    // 同一门已选课的同一冲突时段只报一条，避免重复刷屏
                    val key = "${s.courseNo}#${s.classSeq}|${cs.day}|${hit.first}|${hit.second}"
                    if (!seen.add(key)) continue
                    add(
                        TimeClash(
                            otherCourseName = s.courseName.ifBlank { s.courseNo },
                            otherClassSeq = s.classSeq,
                            day = cs.day,
                            from = hit.first,
                            to = hit.second,
                            overlapWeeks = hit.third
                        )
                    )
                }
            }
        }
    }

    val isFull = course.remaining != null && course.remaining <= 0
    return SelectCheck(
        isSelected = isSelected,
        otherClassSeqs = otherClassSeqs,
        timeClashes = clashes,
        isFull = isFull
    )
}

/** 两个上课时间段的冲突信息：(重叠开始节, 重叠结束节, 重叠周数)；不冲突返回 null */
internal fun slotClash(a: CourseSlot, b: CourseSlot): Triple<Int, Int, Int>? {
    if (a.day <= 0 || b.day <= 0 || a.day != b.day) return null
    val a1 = a.startSession
    val a2 = a1 + maxOf(1, a.sessionCount) - 1
    val b1 = b.startSession
    val b2 = b1 + maxOf(1, b.sessionCount) - 1
    if (a1 <= 0 || b1 <= 0) return null
    if (a1 > b2 || b1 > a2) return null
    val overlap = weeksOf(a.weekDesc).intersect(weeksOf(b.weekDesc)).size
    if (overlap <= 0) return null
    return Triple(maxOf(a1, b1), minOf(a2, b2), overlap)
}

/** 把周次描述变成 1..30 的周集合（空/无法解析视为每周都有课） */
internal fun weeksOf(desc: String): Set<Int> {
    val ranges = ScheduleUtils.parseWeeks(desc)
    val base = if (ranges.isEmpty()) (1..30).toSet() else ranges.flatMap { it }.toSet()
    val s = desc.replace("\u3000", " ")
    return when {
        s.contains("单") && !s.contains("双") -> base.filter { it % 2 == 1 }.toSet()
        s.contains("双") && !s.contains("单") -> base.filter { it % 2 == 0 }.toSet()
        else -> base
    }
}

/**
 * 清理教务返回的限制/备注文本（v1.28.11：修复卡片上出现「；；」的问题）。
 *
 * 教务 xkbz / xkxzsm / xkkzsm 里常带首尾分号、连续分号或多行分号，
 * 直接拼接展示就会出现「；；」。这里统一把连续分号压成一个、去掉首尾分号和空白。
 */
internal fun cleanRuleText(raw: String): String {
    if (raw.isBlank()) return ""
    var t = raw.replace('\u3000', ' ').replace("\r\n", "\n").replace('\r', '\n').trim()
    t = Regex("\\s*[；;]+\\s*").replace(t, "；")
    t = t.trim('；', ';', ' ', '\n')
    return t
}

/** 卡片/详情里按「标签 to 内容」展示的备注与限制项（空项不出现） */
internal fun ruleItems(course: SelectableCourse): List<Pair<String, String>> = buildList {
    cleanRuleText(course.note).takeIf { it.isNotBlank() }?.let { add("课程备注" to it) }
    cleanRuleText(course.restrict).takeIf { it.isNotBlank() }?.let { add("限制说明" to it) }
    cleanRuleText(course.selectRule).takeIf { it.isNotBlank() }?.let { add("选课限制" to it) }
}

/** 学分/数字展示：整数不带 .0 */
internal fun formatCredit(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

/** 余量徽章文案：>0「余量 N」，=0「已满」，<0「超额 N」 */
data class RemainingBadge(val text: String, val isWarn: Boolean)

/**
 * 卡片/详情上除主状态外的余量徽章（v1.28.12）。
 *
 * 主状态已经是「已满」时传 suppressFull=true 不再重复挂一个「已满」徽章，
 * 解决卡片上出现两个「已满」的问题；若主状态是「冲突」「已选」等且同时满员，
 * 仍保留一枚「已满」徽章，避免漏掉满员信息。
 */
fun remainingBadge(course: SelectableCourse, suppressFull: Boolean = false): RemainingBadge? {
    val r = course.remaining ?: return null
    return when {
        r > 0 -> RemainingBadge("余量 $r", false)
        r < 0 -> RemainingBadge("超额 ${-r}", true)
        suppressFull -> null
        else -> RemainingBadge("已满", true)
    }
}

/** 余量文案（null 不显示；≤0 显示已满） */
internal fun remainingText(course: SelectableCourse): String? =
    course.remaining?.let { if (it > 0) "余量 $it" else "已满" }

/** 一个上课时间段的一行可读文案，如「5-18周 周一 第1-2节 · 东校 教学楼 101」 */
internal fun slotLine(s: CourseSlot): String {
    val day = if (s.day in 1..7) "一二三四五六日"[s.day - 1].toString() else ""
    val week = s.weekDesc.ifBlank { "每周" }
    val periods = if (s.sessionCount > 1) {
        "第${s.startSession}-${s.startSession + s.sessionCount - 1}节"
    } else {
        "第${s.startSession}节"
    }
    val place = s.placeText.ifBlank { "地点待定" }
    return "$week 周$day $periods · $place"
}
