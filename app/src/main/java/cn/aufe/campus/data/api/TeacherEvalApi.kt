package cn.aufe.campus.data.api

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** 教师评价里的一个学生标签 */
data class TeacherTag(
    val name: String,
    val sentiment: String, // positive / negative
    val count: Int
) {
    val isNegative: Boolean get() = sentiment == "negative"
}

/** 教师教过的课程引用 */
data class TeacherCourseRef(val name: String, val code: String)

/** 一位教师（同名教师可能有多位，按院系 / 评价条数区分） */
data class TeacherEvalInfo(
    val id: String = "",
    val name: String = "",
    val department: String = "",
    val ratingOverall: Double = 0.0,
    val ratingTeaching: Double = 0.0,
    val ratingAttendance: Double = 0.0,
    val ratingGrading: Double = 0.0,
    val ratingCount: Int = 0,
    val tags: List<TeacherTag> = emptyList(),
    val courses: List<TeacherCourseRef> = emptyList()
)

/** 一次教师评价查询结果（对齐网页版 v1.4.5 teacher-eval.js） */
data class TeacherEvalResult(
    val name: String = "",
    val found: List<TeacherEvalInfo> = emptyList(),
    /** live=在线接口 / snapshot=在线失败退回内置快照 / mixed=在线没查到、快照有 / none=都没有 */
    val source: String = "none",
    val liveError: String = "",
    val snapshotFetchedAt: String = "",
    val snapshotCount: Int = 0
)

/** 清理教师姓名：去掉教务脱敏星号、全角空格、多余空白，限 24 字 */
internal fun cleanTeacherName(raw: String?): String =
    raw.orEmpty()
        .replace(Regex("[*＊]"), "")
        .replace('\u3000', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(24)

private fun round2(v: Double): Double =
    if (v.isNaN() || v.isInfinite()) 0.0 else Math.round(v * 100) / 100.0

/**
 * 解析教师评价 JSON 数组（既用于在线接口的 data.items，也用于内置快照的 teachers）。
 * [filterName] 非空时只保留姓名完全一致的教师（在线接口会模糊匹配带出别人）。
 */
internal fun parseTeacherItems(arr: JSONArray, filterName: String? = null): List<TeacherEvalInfo> {
    val out = mutableListOf<TeacherEvalInfo>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val name = cleanTeacherName(o.optString("name", ""))
        if (name.isBlank()) continue
        if (filterName != null && name != filterName) continue

        val tags = mutableListOf<TeacherTag>()
        val tagArr = o.optJSONArray("tags")
        if (tagArr != null) {
            for (k in 0 until tagArr.length()) {
                val g = tagArr.optJSONObject(k) ?: continue
                val tagName = g.optString("name", "").trim()
                if (tagName.isBlank()) continue
                tags.add(
                    TeacherTag(
                        name = tagName,
                        sentiment = if (g.optString("sentiment", "") == "negative") "negative" else "positive",
                        count = g.optInt("count", 0).coerceAtLeast(0)
                    )
                )
            }
        }

        val courses = mutableListOf<TeacherCourseRef>()
        val courseArr = o.optJSONArray("courses")
        if (courseArr != null) {
            for (k in 0 until courseArr.length()) {
                val c = courseArr.optJSONObject(k) ?: continue
                val cn = c.optString("name", "").trim()
                val code = c.optString("code", "").trim()
                if (cn.isNotBlank() || code.isNotBlank()) courses.add(TeacherCourseRef(cn, code))
            }
        }

        out.add(
            TeacherEvalInfo(
                id = o.optString("id", "").trim(),
                name = name,
                department = o.optString("department", "").trim(),
                ratingOverall = round2(o.optDouble("ratingOverall", 0.0)),
                ratingTeaching = round2(o.optDouble("ratingTeaching", 0.0)),
                ratingAttendance = round2(o.optDouble("ratingAttendance", 0.0)),
                ratingGrading = round2(o.optDouble("ratingGrading", 0.0)),
                ratingCount = o.optInt("ratingCount", 0).coerceAtLeast(0),
                tags = tags,
                courses = courses
            )
        )
    }
    return out
}

/** 去重（id 或 姓名|院系）后按评价条数、总分降序 */
internal fun sortTeachers(list: List<TeacherEvalInfo>): List<TeacherEvalInfo> {
    val seen = HashSet<String>()
    return list
        .filter { t ->
            val key = t.id.ifBlank { "${t.name}|${t.department}" }
            seen.add(key)
        }
        .sortedWith(
            compareByDescending<TeacherEvalInfo> { it.ratingCount }
                .thenByDescending { it.ratingOverall }
        )
}

/** 内置离线快照（网页版 lib/data/fulian-teachers.json 原样放进 assets） */
internal data class TeacherSnapshot(
    val source: String = "",
    val fetchedAt: String = "",
    val count: Int = 0,
    val byName: Map<String, List<TeacherEvalInfo>> = emptyMap()
)

internal fun parseTeacherSnapshot(jsonText: String): TeacherSnapshot {
    val root = JSONObject(jsonText)
    val arr = root.optJSONArray("teachers") ?: JSONArray()
    val grouped = LinkedHashMap<String, MutableList<TeacherEvalInfo>>()
    parseTeacherItems(arr).forEach { t ->
        grouped.getOrPut(t.name) { mutableListOf() }.add(t)
    }
    return TeacherSnapshot(
        source = root.optString("source", ""),
        fetchedAt = root.optString("fetchedAt", ""),
        count = root.optInt("count", 0),
        byName = grouped.mapValues { (_, v) -> sortTeachers(v) }
    )
}

/**
 * 教师评价查询（v1.28.11，移植自网页版 v1.4.5 lib/teacher-eval.js）。
 *
 * 数据来源：复联课程备忘录公开接口 https://fulian.linota.cn/api/teachers?keyword=姓名
 * - 公开接口无需登录，实时按姓名精确匹配（同名教师全部返回，由界面切换查看）；
 * - 失败 / 查不到时退回内置快照 assets/fulian-teachers.json（2026-12-17 抓取的 247 位教师）；
 * - 内存缓存：在线成功 10 分钟，失败（含退回快照 / 未收录）60 秒。
 */
class TeacherEvalApi(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private data class CacheEntry(val at: Long, val ttl: Long, val data: TeacherEvalResult)

    private val cache = LinkedHashMap<String, CacheEntry>()

    @Volatile
    private var snapshotCache: TeacherSnapshot? = null

    @Synchronized
    private fun cached(name: String): TeacherEvalResult? {
        val hit = cache[name] ?: return null
        return if (System.currentTimeMillis() - hit.at < hit.ttl) hit.data else null
    }

    @Synchronized
    private fun putCache(name: String, ttl: Long, data: TeacherEvalResult) {
        cache[name] = CacheEntry(System.currentTimeMillis(), ttl, data)
        if (cache.size > 200) {
            val it = cache.keys.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }

    private fun snapshot(): TeacherSnapshot {
        snapshotCache?.let { return it }
        synchronized(this) {
            snapshotCache?.let { return it }
            val data = try {
                val text = context.assets.open("fulian-teachers.json").bufferedReader().use { it.readText() }
                parseTeacherSnapshot(text)
            } catch (_: Exception) {
                TeacherSnapshot()
            }
            snapshotCache = data
            return data
        }
    }

    private fun fetchLive(name: String): List<TeacherEvalInfo> {
        val url = "$API_BASE/api/teachers?keyword=" + URLEncoder.encode(name, "UTF-8") + "&limit=20"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (AncaiCampusApp teacher-eval)")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("评价接口返回 HTTP ${resp.code}")
            val text = resp.body?.string() ?: ""
            val j = JSONObject(text)
            if (j.has("success") && !j.optBoolean("success", true)) return emptyList()
            val data = j.optJSONObject("data") ?: return emptyList()
            val items = data.optJSONArray("items") ?: return emptyList()
            return sortTeachers(parseTeacherItems(items, filterName = name))
        }
    }

    fun lookup(rawName: String): TeacherEvalResult {
        val name = cleanTeacherName(rawName)
        if (name.isBlank()) return TeacherEvalResult(name = "", source = "none")
        cached(name)?.let { return it }

        val snapAll = snapshot()
        val snap = snapAll.byName[name].orEmpty()
        var live: List<TeacherEvalInfo> = emptyList()
        var liveErr = ""
        try {
            live = fetchLive(name)
        } catch (e: Exception) {
            liveErr = e.message?.takeIf { it.isNotBlank() } ?: "网络异常"
        }

        val found: List<TeacherEvalInfo>
        val source: String
        when {
            live.isNotEmpty() -> {
                found = live
                source = "live"
            }
            snap.isNotEmpty() -> {
                found = snap
                source = if (liveErr.isNotBlank()) "snapshot" else "mixed"
            }
            else -> {
                found = emptyList()
                source = "none"
            }
        }
        val data = TeacherEvalResult(
            name = name,
            found = found,
            source = source,
            liveError = liveErr,
            snapshotFetchedAt = if (source != "live") snapAll.fetchedAt else "",
            snapshotCount = snapAll.count
        )
        putCache(name, if (liveErr.isNotBlank()) 60_000L else 10 * 60_000L, data)
        return data
    }

    private companion object {
        const val API_BASE = "https://fulian.linota.cn"
    }
}
