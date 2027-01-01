package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.ClassEntry
import cn.aufe.campus.data.model.KbLesson
import cn.aufe.campus.data.model.KbOption
import cn.aufe.campus.data.model.KbTerm
import cn.aufe.campus.data.model.TeacherEntry
import cn.aufe.campus.data.net.AufeClient
import cn.aufe.campus.data.net.Endpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/**
 * 教学资源里的「教师课表」「班级课表」查询（v1.25.0）。
 *
 * 这两个页面都是老式 JSP + jQuery，查询分两步：
 * 1. `search` 返回符合条件的教师/班级列表（带分页）；
 * 2. `searchCurriculumInfo/callback` 按 `planCode` + `teacherNum|classCode` 返回课表。
 *
 * 页面本身的下拉（学年学期、学院）是服务端直出的 `<option>`，没有单独的字典接口，
 * 所以先抓一次 HTML 再解析。学校 ID（`param_value`）也在这份 HTML 的隐藏域里。
 */
class CurriculumApi(private val client: AufeClient) {

    /** 页面表单里带出来的公共信息 */
    data class PageForm(
        val terms: List<KbTerm> = emptyList(),
        val depts: List<KbOption> = emptyList(),
        val schoolId: String = "",
        val schoolName: String = ""
    )

    private val ajaxHeaders = mapOf(
        "X-Requested-With" to "XMLHttpRequest",
        "Accept" to "application/json, text/plain, */*"
    )

    // ---------------- 页面与字典 ----------------

    fun loadTeacherPage(): PageForm = loadPage(Endpoints.JW_TEACHER_KB_PAGE, "executiveEducationPlanNumber")

    fun loadClassPage(): PageForm = loadPage(Endpoints.JW_CLASS_KB_PAGE, "executiveEducationPlanNum")

    private fun loadPage(url: String, termSelect: String): PageForm {
        val html = client.get(url).use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        if (html.contains("userPassword") || html.contains("por/login")) {
            throw java.io.IOException("登录已失效，请重新登录")
        }
        return PageForm(
            terms = CurriculumHtml.selectOptions(html, termSelect)
                .map { KbTerm(it.code, it.name) },
            depts = CurriculumHtml.selectOptions(html, "departmentNum"),
            schoolId = CurriculumHtml.hiddenValue(html, "param_value"),
            schoolName = CurriculumHtml.hiddenValue(html, "schoolName")
        )
    }

    // ---------------- 教师 ----------------

    fun searchTeachers(
        form: PageForm,
        term: String,
        keyword: String,
        dept: String = "",
        page: Int = 1,
        pageSize: Int = 30
    ): Pair<List<TeacherEntry>, Int> {
        val params = mapOf(
            "param_value" to form.schoolId,
            "schoolName" to form.schoolName,
            "executiveEducationPlanNumber" to term,
            "departmentNum" to dept,
            "teacherName" to keyword.trim(),
            "pageNum" to page.toString(),
            "pageSize" to pageSize.toString()
        )
        val text = client.postFormText(Endpoints.JW_TEACHER_KB_SEARCH, params, ajaxHeaders)
        val arr = JSONArray(text)
        val first = arr.optJSONObject(0) ?: return emptyList<TeacherEntry>() to 0
        val total = first.optJSONObject("pageContext")?.optInt("totalCount", 0) ?: 0
        val records = first.optJSONArray("records") ?: JSONArray()
        val out = ArrayList<TeacherEntry>(records.length())
        for (i in 0 until records.length()) {
            val o = records.optJSONObject(i) ?: continue
            val id = o.optJSONObject("id")
            val name = o.optString("teacherName").trim()
            val number = id?.optString("teacherNumber").orEmpty().trim()
            if (name.isBlank() && number.isBlank()) continue
            out.add(
                TeacherEntry(
                    name = name,
                    number = number,
                    dept = o.optString("departmentName").trim(),
                    title = o.optString("professionalTitle").trim()
                )
            )
        }
        return out to total
    }

    fun teacherSchedule(planCode: String, teacherNum: String): List<KbLesson> {
        val text = client.get(
            Endpoints.JW_TEACHER_KB_INFO + "?planCode=${enc(planCode)}&teacherNum=${enc(teacherNum)}",
            ajaxHeaders
        ).use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        return KbParser.parseKb(text)
    }

    // ---------------- 班级 ----------------

    /**
     * 班级列表一次拉全量（2026 秋约 470 条，`pageSize=600` 实测可取回）。
     *
     * 页面的「年级 → 学院 → 专业 → 班级」是四级联动，逐个接口摸级联太脆；
     * 全量拉回来在本地按关键字过滤，交互反而更直接。
     */
    fun searchClasses(form: PageForm, term: String, pageSize: Int = 600): List<ClassEntry> =
        searchClassPage(form, term, 1, pageSize).first

    /** 单页班级查询：同时返回总条数，供「全部学期」分页拉全量 */
    fun searchClassPage(
        form: PageForm,
        term: String,
        page: Int,
        pageSize: Int = 600
    ): Pair<List<ClassEntry>, Int> {
        val params = mapOf(
            "param_value" to form.schoolId,
            "schoolName" to form.schoolName,
            "executiveEducationPlanNum" to term,
            "yearNum" to "",
            "departmentNum" to "",
            "subjectNum" to "",
            "classNum" to "",
            "pageNum" to page.toString(),
            "pageSize" to pageSize.toString()
        )
        val text = client.postFormText(Endpoints.JW_CLASS_KB_SEARCH, params, ajaxHeaders)
        val arr = JSONArray(text)
        val list = KbParser.parseClasses(arr)
        val total = arr.optJSONObject(0)
            ?.optJSONObject("pageContext")
            ?.optInt("totalCount", 0) ?: 0
        return list to maxOf(total, list.size)
    }

    /**
     * 「全部学期」下拉全量班级（v1.28.2）。
     *
     * 学期传空串时教务返回建校以来所有班级-学期记录（约 1.5 万条）。
     * 实测服务端响应超过约 90KB 会被截断成半截 JSON（pageSize=600 必炸），
     * 所以每页只取 200 条（约 62KB），6 路并发翻页，单页失败重试一次。
     * 注意不做去重：同一班级在不同学期各有一条记录，planCode 不同，
     * 对应的就是那个学期的课表，保留下来用户才能在「全部学期」里查到任意学期。
     * 通过 [onProgress] 把「已拉多少 / 总共多少」回传给界面显示进度。
     */
    suspend fun searchAllClasses(
        form: PageForm,
        onProgress: (loaded: Int, total: Int) -> Unit = { _, _ -> }
    ): List<ClassEntry> = coroutineScope {
        val pageSize = 200
        val first = searchClassPage(form, "", 1, pageSize)
        val total = first.second
        val all = ArrayList<ClassEntry>(total.coerceAtMost(20000))
        all.addAll(first.first)
        onProgress(all.size.coerceAtMost(total), total)
        if (total > all.size && first.first.isNotEmpty()) {
            val actualPage = first.first.size
            val pageCount = ((total + actualPage - 1) / actualPage).coerceAtMost(500)
            val pages = (2..pageCount).toList()
            for (batch in pages.chunked(6)) {
                val results = batch.map { p ->
                    async(Dispatchers.IO) {
                        runCatching { searchClassPage(form, "", p, pageSize) }
                            .recoverCatching { searchClassPage(form, "", p, pageSize) }
                            .getOrThrow()
                    }
                }.awaitAll()
                for (r in results) {
                    all.addAll(r.first)
                    onProgress(all.size.coerceAtMost(total), total)
                }
            }
        }
        all
    }


    fun classSchedule(planCode: String, classNum: String): List<KbLesson> {
        val text = client.get(
            Endpoints.JW_CLASS_KB_INFO + "?planCode=${enc(planCode)}&classCode=${enc(classNum)}",
            ajaxHeaders
        ).use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        return KbParser.parseKb(text)
    }

    // ---------------- 课表 JSON ----------------


    private fun enc(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8")
}

/** 老式 JSP 页面的 HTML 解析（无 Jsoup，正则足够） */
internal object CurriculumHtml {

    /** 取 `select[name=X]` 里的全部 option */
    fun selectOptions(html: String, selectName: String): List<KbOption> {
        val open = Regex(
            "<select[^>]*name=[\"']" + Regex.escape(selectName) + "[\"'][^>]*>",
            RegexOption.IGNORE_CASE
        ).find(html) ?: return emptyList()
        val end = html.indexOf("</select>", open.range.last)
        if (end < 0) return emptyList()
        val block = html.substring(open.range.last + 1, end)
        val out = ArrayList<KbOption>()
        Regex("<option[^>]*value=[\"']([^\"']*)[\"'][^>]*>(.*?)</option>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(block)
            .forEach { m ->
                val code = m.groupValues[1].trim()
                val name = clean(m.groupValues[2])
                if (name.isBlank() || name == "全部") return@forEach
                out.add(KbOption(code, name))
            }
        return out
    }

    /** 取隐藏域的值 */
    fun hiddenValue(html: String, name: String): String {
        val m = Regex(
            "<input[^>]*name=[\"']" + Regex.escape(name) + "[\"'][^>]*value=[\"']([^\"']*)[\"']",
            RegexOption.IGNORE_CASE
        ).find(html) ?: return ""
        return m.groupValues[1].trim()
    }

    private fun clean(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
