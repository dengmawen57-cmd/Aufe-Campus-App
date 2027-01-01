package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.PlanCourse
import cn.aufe.campus.data.model.PlanCourseStatus
import cn.aufe.campus.data.model.PlanGroup
import cn.aufe.campus.data.model.PlanOverview
import org.json.JSONArray

/**
 * 培养方案页面解析（v1.27.1 从 JwApi 抽出来，方便单测）。
 *
 * 页面是「方案名称 + 三个总数字 + 一棵 zTree」，树是**扁平的数组**，
 * 靠 `id / pId` 串起来，节点分两类：
 * - `flagType = 001 / 002`：课组（模块 → 一级课组 → 二级课组）
 * - `flagType = kch`：课程
 *
 * 每个节点的 `name` 字段都夹着 HTML，统计信息藏在括号里：
 * ```
 * 通识通修(最低修读学分:75.4,通过学分:0.0,已修课程门数:0,已及格课程门数:0,未及格课程门数:0,必修课缺修门数:17)
 * <i class='fa-smile-o fa-1x green'></i> [MATH1001]高等数学（上）[5学分](必修,88,20260110)
 * ```
 */
object PlanParser {

    fun parse(html: String): Pair<PlanOverview, List<PlanGroup>> {
        val plain = html.replace(Regex("<script[\\s\\S]*?</script>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
        val planName = Regex("(\\d{4}级[^\\s(]{2,30}?培养方案)").find(plain)?.groupValues?.get(1)
            ?: "培养方案"
        val totalCourses = Regex("(\\d+)\\s*总门数").find(plain)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val totalCredits = Regex("([\\d.]+)\\s*总学分").find(plain)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val totalHours = Regex("([\\d.]+)\\s*总课时").find(plain)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val overview = PlanOverview(planName, totalCourses, totalCredits, totalHours)

        val groups = mutableListOf<PlanGroup>()
        try {
            val m = Regex("\\$\\.fn\\.zTree\\.init\\([^,]+,\\s*setting,\\s*(\\[[\\s\\S]*?\\])\\s*\\)")
                .find(html)
                ?: Regex("zTree\\.init\\([^,]+,\\s*setting,\\s*(\\[[\\s\\S]*?\\])\\s*\\)").find(html)
            groups.addAll(buildTree(JSONArray(m?.groupValues?.get(1) ?: "[]")))
        } catch (_: Exception) {
        }
        return Pair(overview, groups)
    }

    /** 从 zTree 扁平数组建树（不含 HTML 页面壳，单测直接喂这个） */
    fun buildTree(arr: JSONArray): List<PlanGroup> {
        data class Node(
            val id: String,
            val pId: String,
            val flagType: String,
            val name: String,
            val raw: String,
            val minCredit: Double,
            val passedCredit: Double,
            val missing: Int,
            val takenCourses: Int,
            val passedCourses: Int,
            val failedCourses: Int
        )

        val nodes = mutableListOf<Node>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val raw = o.optString("name")
            val text = raw.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()
            nodes.add(
                Node(
                    id = o.optString("id"),
                    pId = o.optString("pId"),
                    flagType = o.optString("flagType"),
                    name = text.substringBefore("(最低修读学分").trim(),
                    raw = raw,
                    minCredit = numAfter(text, "最低修读学分:"),
                    passedCredit = numAfter(text, "通过学分:"),
                    missing = intAfter(text, "必修课缺修门数:"),
                    takenCourses = intAfter(text, "已修课程门数:"),
                    passedCourses = intAfter(text, "已及格课程门数:"),
                    failedCourses = intAfter(text, "未及格课程门数:")
                )
            )
        }

        val groupNodes = nodes.filter { it.flagType != "kch" }
        val courseNodes = nodes.filter { it.flagType == "kch" }

        fun build(parentId: String): List<PlanGroup> =
            groupNodes.filter { it.pId == parentId }.map { n ->
                PlanGroup(
                    name = n.name,
                    minCredit = n.minCredit,
                    passedCredit = n.passedCredit,
                    requiredMissing = n.missing,
                    takenCourses = n.takenCourses,
                    passedCourses = n.passedCourses,
                    failedCourses = n.failedCourses,
                    children = build(n.id),
                    courses = courseNodes.filter { it.pId == n.id }.map { parseCourse(it.raw) }
                )
            }
        return build("-1")
    }

    private fun numAfter(text: String, key: String): Double =
        Regex(Regex.escape(key) + "([\\d.]+)").find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private fun intAfter(text: String, key: String): Int =
        Regex(Regex.escape(key) + "(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /**
     * 解析一门课。
     *
     * 方括号依次是课程代码、学分；圆括号是「类型,成绩,日期」，未修读的课这三段都没有。
     * 状态靠图标判断：绿笑脸已通过、红哭脸未通过、灰平脸未修读。
     */
    fun parseCourse(raw: String): PlanCourse {
        val status = when {
            raw.contains("fa-smile-o") -> PlanCourseStatus.PASSED
            raw.contains("fa-frown-o") -> PlanCourseStatus.FAILED
            else -> PlanCourseStatus.NOT_TAKEN
        }
        var text = raw.replace(Regex("<[^>]+>"), "").replace("&nbsp;", " ").trim()

        var code = ""
        Regex("^\\[([^\\]]+)]").find(text)?.let {
            code = it.groupValues[1].trim()
            text = text.substring(it.range.last + 1).trim()
        }

        var credits = 0.0
        Regex("\\[([\\d.]+)\\s*学分]").find(text)?.let {
            credits = it.groupValues[1].toDoubleOrNull() ?: 0.0
            text = text.replace(it.value, "").trim()
        }

        var score = ""
        var date = ""
        var type = ""
        Regex("\\(([^)]*)\\)").find(text)?.let { mm ->
            val inner = mm.groupValues[1]
            text = text.substring(0, mm.range.first).trim()

            var rest = inner
            // 先摘掉 8 位日期，否则会被当成成绩
            Regex("(20\\d{6})").find(rest)?.let { d ->
                date = d.value
                rest = rest.replace(d.value, " ")
            }
            Regex("(\\d+(?:\\.\\d+)?)").find(rest)?.let { score = it.value }

            val first = inner.split(",", "，").firstOrNull()?.trim().orEmpty()
            if (first.isNotEmpty() && first.length <= 8 && !first.any { it.isDigit() }) type = first
        }

        return PlanCourse(
            code = code,
            name = text.trim(),
            credits = credits,
            score = score,
            examDate = date,
            courseType = type,
            status = status
        )
    }
}
