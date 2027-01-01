package com.dmw.chaoxinginbox.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 章节里的一个「小节 / 任务点组」。
 *
 * 实测（2026-11-08）章节页 https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse
 * 的 .chapter_item > .catalog_task 有两种形态：
 *  - .catalog_state.icon_yiwanc "Completed"：该节任务点全部完成（status=completed）
 *  - input.knowledgeJobCount[N] + .catalog_points_yi[M] "Munfinished"：该节共 N 个任务点、M 个未完成
 *  - 仅 .catalog_points_yi[0]：该节无待办（status=done）
 */
data class TaskSection(
    val num: String,
    val name: String,
    val status: String,
    val jobTotal: Int,
    val unfinished: Int,
    /**
     * 截止时间（epoch 毫秒）；null = 这一节没有截止时间。
     *
     * 学习通把截止时间写在任务点条目上（`data-endtime` 属性或「截止时间：…」文本），
     * 教师没设置就没有。见 `ChapterJs` 的 `deadlineOf`。
     */
    val deadlineMs: Long? = null
) {
    val isPending: Boolean get() = status == "unfinished" || unfinished > 0
    val statusText: String
        get() = when {
            unfinished > 0 -> "待完成 $unfinished"
            status == "completed" || status == "done" -> "已完成"
            else -> "无任务点"
        }

    /** 剩余时间；无截止时间或已完成返回 null（已完成的不该再催） */
    fun remaining(now: Long = System.currentTimeMillis()): Deadline.Remain? =
        if (isPending) Deadline.of(deadlineMs, now) else null

    companion object {
        fun parse(o: JSONObject): TaskSection {
            val dl = o.optLong("deadlineMs", 0L)
            return TaskSection(
                num = o.optString("num"),
                name = o.optString("name"),
                status = o.optString("status"),
                jobTotal = o.optInt("jobTotal", 0),
                unfinished = o.optInt("unfinished", 0),
                deadlineMs = if (dl > 0L) dl else null
            )
        }
    }
}

/** 一级章（如「第 2 章 C/C++基础」），下辖若干小节 */
data class TaskChapter(
    val num: String,
    val name: String,
    val items: List<TaskSection>,
    val unfinished: Int,
    val jobTotal: Int,
    val completedSections: Int
) {
    val sectionCount: Int get() = items.size
    val pendingSections: Int get() = items.count { it.isPending }
    /** 该章完成度：按小节完成情况估算（已完成节 / 总节） */
    val percent: Int get() = if (items.isEmpty()) 0 else (items.size - pendingSections) * 100 / items.size

    /** 本章未完成小节中最近的一个截止时间（未过期的排在已过期之前） */
    fun nearestPending(now: Long = System.currentTimeMillis()): TaskSection? =
        items.filter { it.isPending && it.deadlineMs != null }
            .minWithOrNull(
                compareBy<TaskSection> { (Deadline.of(it.deadlineMs, now)?.expired ?: true) }
                    .thenBy { it.deadlineMs }
            )

    companion object {
        fun parse(o: JSONObject): TaskChapter {
            val arr = o.optJSONArray("items") ?: JSONArray()
            val items = ArrayList<TaskSection>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { items.add(TaskSection.parse(it)) }
            }
            return TaskChapter(
                num = o.optString("num"),
                name = o.optString("name"),
                items = items,
                unfinished = o.optInt("unfinished", 0),
                jobTotal = o.optInt("jobTotal", 0),
                completedSections = o.optInt("completedSections", 0)
            )
        }
    }
}

/**
 * 一门课程的章节任务点完成情况。
 * completed/total 来自章节页顶部权威统计 "Tasks Completed: X/Y"，
 * 实测该值比课程列表卡片的 Progress 更完整（12 门有任务点 vs 列表只显示 5 门）。
 */
data class CourseTasks(
    val id: String,
    val name: String,
    val courseid: String,
    val clazzid: String,
    val cpi: String,
    val completed: Int,
    val total: Int,
    val percent: Int,
    val chapters: List<TaskChapter>,
    val ok: Boolean,
    val raw: String
) {
    val hasTasks: Boolean get() = ok && total > 0
    val chapterCount: Int get() = chapters.size
    val sectionCount: Int get() = chapters.sumOf { it.items.size }
    val pendingSections: Int get() = chapters.sumOf { it.pendingSections }
    val pendingChapters: Int get() = chapters.count { it.pendingSections > 0 }
    val chapterUrl: String
        get() = "${SessionManager.CHAPTER_URL}?courseid=$courseid&clazzid=$clazzid&cpi=$cpi"

    /** 全课程未完成小节里最近的一个截止时间；没有任何截止时间返回 null */
    fun nearestDeadline(now: Long = System.currentTimeMillis()): PendingDeadline? {
        var best: PendingDeadline? = null
        chapters.forEach { ch ->
            ch.items.forEach item@{ s ->
                val dl = s.deadlineMs ?: return@item
                if (!s.isPending) return@item
                val rem = Deadline.of(dl, now) ?: return@item
                val cand = PendingDeadline(name, ch.num, ch.name, s.num, s.name, dl, rem)
                val cur = best
                if (cur == null) {
                    best = cand
                } else {
                    // 未过期的优先，其次按时间从近到远
                    val curExpired = cur.remain.expired
                    if (curExpired && !rem.expired) best = cand
                    else if (curExpired == rem.expired && dl < cur.deadlineMs) best = cand
                }
            }
        }
        return best
    }

    companion object {
        fun parse(json: String): List<CourseTasks> {
            if (json.isBlank() || json == "null") return emptyList()
            val arr = JSONArray(json)
            val out = ArrayList<CourseTasks>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val chArr = o.optJSONArray("chapters") ?: JSONArray()
                val chapters = ArrayList<TaskChapter>(chArr.length())
                for (j in 0 until chArr.length()) {
                    chArr.optJSONObject(j)?.let { chapters.add(TaskChapter.parse(it)) }
                }
                out.add(
                    CourseTasks(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        courseid = o.optString("courseid"),
                        clazzid = o.optString("clazzid"),
                        cpi = o.optString("cpi"),
                        completed = o.optInt("completed", 0),
                        total = o.optInt("total", 0),
                        percent = o.optInt("percent", 0),
                        chapters = chapters,
                        ok = o.optBoolean("ok", true),
                        raw = o.toString()
                    )
                )
            }
            // 有任务点的在前，按完成度从低到高（最需要补的在最上面）
            return out.sortedWith(
                compareByDescending<CourseTasks> { it.hasTasks }
                    .thenBy { it.percent }
                    .thenByDescending { it.total }
            )
        }

        fun parseOne(json: String?): CourseTasks? =
            if (json.isNullOrBlank()) null
            else try {
                parse(JSONArray().put(JSONObject(json)).toString()).firstOrNull()
            } catch (e: Exception) {
                null
            }

        fun summary(list: List<CourseTasks>): TaskSummary {
            val withTasks = list.filter { it.hasTasks }
            val completed = withTasks.sumOf { it.completed }
            val total = withTasks.sumOf { it.total }
            return TaskSummary(
                completed = completed,
                total = total,
                percent = if (total > 0) completed * 100 / total else 0,
                coursesWithTasks = withTasks.size,
                totalCourses = list.size,
                chapterCount = withTasks.sumOf { it.chapterCount },
                sectionCount = withTasks.sumOf { it.sectionCount }
            )
        }
    }
}

data class TaskSummary(
    val completed: Int,
    val total: Int,
    val percent: Int,
    val coursesWithTasks: Int,
    val totalCourses: Int,
    val chapterCount: Int,
    val sectionCount: Int
) {
    val remain: Int get() = (total - completed).coerceAtLeast(0)
}

/** 某个未完成小节的截止信息（用于首页「最近截止」一行） */
data class PendingDeadline(
    val courseName: String,
    val chapterNum: String,
    val chapterName: String,
    val sectionNum: String,
    val sectionName: String,
    val deadlineMs: Long,
    val remain: Deadline.Remain
) {
    /** 「1.3 线性表」这种短标题，超长截断交给 UI */
    val sectionTitle: String
        get() = listOf(sectionNum, sectionName).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { chapterName }
}
