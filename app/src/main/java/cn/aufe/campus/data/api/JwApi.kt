package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.AcademicInfo
import cn.aufe.campus.data.model.CourseSlot
import cn.aufe.campus.data.model.PlanCourse
import cn.aufe.campus.data.model.PlanCourseStatus
import cn.aufe.campus.data.model.PlanGroup
import cn.aufe.campus.data.model.PlanOverview
import cn.aufe.campus.data.model.ScoreDetailItem
import cn.aufe.campus.data.model.ScoreRecord
import cn.aufe.campus.data.model.SelectResult
import cn.aufe.campus.data.model.SelectableCourse
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.data.model.TermItem
import cn.aufe.campus.data.net.AufeClient
import cn.aufe.campus.data.net.Endpoints
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** 本科综合教务系统（URP）API */
class JwApi(private val client: AufeClient) {

    data class CourseListResult(
        val selected: List<SelectedCourse> = emptyList(),
        val planCourses: List<SelectableCourse> = emptyList(),
        val inSelectionPhase: Boolean = false,
        val message: String = ""
    )

    /** 查询课程表 / 方案内选课列表 */
    fun fetchCourseList(
        courseNo: String = "",
        courseName: String = "",
        categoryCode: String = "",
        propertyCode: String = ""
    ): CourseListResult {
        val params = buildMap {
            put("fajhh", "")
            put("jhxn", "")
            put("kcsxdm", propertyCode)
            put("kch", courseNo)
            put("kcm", courseName)
            put("kclbdm", categoryCode)
            put("xqh", "")
            put("xq", "0")
            put("jc", "0")
        }
        val text = postWithSessionRetry(Endpoints.JW_COURSE_LIST, params)
        return parseCourseList(text, fromPlan = true)
    }

    /**
     * 首次请求偶发 HTTP 500（会话刚重建 / JSESSIONID 失效）时，
     * 先访问一次教务入口页刷新会话，再重试一次。
     */
    private fun postWithSessionRetry(url: String, params: Map<String, String>): String = try {
        client.postFormText(url, params)
    } catch (e: Exception) {
        runCatching { client.get(Endpoints.JW_SCHEDULE_PAGE).close() }
        client.postFormText(url, params)
    }

    /** 自由选课（通识选修课等）列表 */
    fun fetchFreeCourseList(
        courseNo: String = "",
        courseName: String = "",
        teacher: String = "",
        categoryCode: String = "",
        deptCode: String = ""
    ): CourseListResult {
        val params = buildMap {
            put("kkxsh", deptCode)
            put("kch", courseNo)
            put("kcm", courseName)
            put("skjs", teacher)
            put("xq", "0")
            put("jc", "0")
            put("kclbdm", categoryCode)
        }
        val text = postWithSessionRetry(Endpoints.JW_FREE_COURSE_LIST, params)
        return parseCourseList(text, fromPlan = false)
    }

    private fun parseCourseList(text: String, fromPlan: Boolean): CourseListResult {
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            return CourseListResult(message = "数据解析失败：${e.message}")
        }
        // 已选课程（课表）
        val selected = mutableListOf<SelectedCourse>()
        val yxkcRaw = json.optString("yxkclist", "")
        if (yxkcRaw.isNotBlank() && yxkcRaw != "null") {
            try {
                val arr = JSONArray(yxkcRaw)
                for (i in 0 until arr.length()) {
                    parseSelectedCourse(arr.getJSONObject(i))?.let { selected.add(it) }
                }
            } catch (_: Exception) {
            }
        }
        // 可选课程
        val listKey = if (fromPlan) "rwfalist" else "rwRxkZlList"
        val courses = mutableListOf<SelectableCourse>()
        val rawList = json.opt(listKey)
        if (rawList is JSONArray) {
            // 同一课程多个时间条目，按 课程号@课序号@学期 分组
            val grouped = LinkedHashMap<String, MutableList<JSONObject>>()
            for (i in 0 until rawList.length()) {
                val o = rawList.optJSONObject(i) ?: continue
                val key = if (fromPlan) {
                    "${o.optString("courseNum")}@${o.optString("classNum")}@${o.optString("termCode")}"
                } else {
                    "${o.optString("kch")}@${o.optString("kxh")}@${o.optString("zxjxjhh")}"
                }
                grouped.getOrPut(key) { mutableListOf() }.add(o)
            }
            grouped.forEach { (_, objs) ->
                parseSelectableCourse(objs, fromPlan)?.let { courses.add(it) }
            }
        }
        val inPhase = courses.isNotEmpty()
        return CourseListResult(
            selected = selected,
            planCourses = courses,
            inSelectionPhase = inPhase,
            message = if (!inPhase) "当前为非选课阶段，暂无可选课程" else ""
        )
    }

    private fun parseSelectedCourse(o: JSONObject): SelectedCourse? = try {
        val id = o.optJSONObject("id") ?: JSONObject()
        val slots = mutableListOf<CourseSlot>()
        val tap = o.optJSONArray("timeAndPlaceList")
        if (tap != null) {
            for (i in 0 until tap.length()) {
                val t = tap.optJSONObject(i) ?: continue
                slots.add(
                    CourseSlot(
                        weekDesc = t.optString("weekDescription"),
                        day = t.optInt("classDay"),
                        startSession = t.optInt("classSessions"),
                        sessionCount = t.optInt("continuingSession", 1),
                        campus = t.optString("campusName"),
                        building = t.optString("teachingBuildingName"),
                        room = t.optString("classroomName")
                    )
                )
            }
        }
        SelectedCourse(
            courseNo = id.optString("coureNumber"),
            classSeq = id.optString("coureSequenceNumber"),
            termCode = id.optString("executiveEducationPlanNumber"),
            courseName = o.optString("courseName"),
            credit = o.optDouble("unit", 0.0),
            category = o.optString("courseCategoryName"),
            examType = o.optString("examTypeName"),
            teacher = o.optString("attendClassTeacher").trim(),
            selectStatus = o.optString("selectCourseStatusName"),
            studyMode = o.optString("studyModeName"),
            slots = slots
        )
    } catch (_: Exception) {
        null
    }

    /** 取字符串字段：把 JSON null / 字面量 "null" / "undefined" 统一成空串 */
    private fun jStr(o: JSONObject, key: String): String {
        val raw = o.opt(key) ?: return ""
        if (raw == JSONObject.NULL) return ""
        val t = raw.toString().trim()
        return if (t.equals("null", true) || t.equals("undefined", true)) "" else t
    }

    private fun jInt(o: JSONObject, vararg keys: String): Int? {
        for (k in keys) {
            val t = jStr(o, k)
            if (t.isNotBlank()) t.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun parseSelectableCourse(objs: List<JSONObject>, fromPlan: Boolean): SelectableCourse? {
        if (objs.isEmpty()) return null
        val first = objs[0]
        return try {
            val slots = objs.mapNotNull { parseSelectableSlot(it) }
            SelectableCourse(
                termCode = if (fromPlan) jStr(first, "termCode") else jStr(first, "zxjxjhh"),
                courseNo = if (fromPlan) jStr(first, "courseNum") else jStr(first, "kch"),
                classSeq = if (fromPlan) jStr(first, "classNum") else jStr(first, "kxh"),
                courseName = jStr(first, "kcm"),
                credit = jStr(first, "xf").toDoubleOrNull() ?: 0.0,
                category = jStr(first, "kclbmc"),
                courseProperty = jStr(first, "kcsxmc"),
                examType = jStr(first, "kslxmc"),
                teacher = jStr(first, "skjs"),
                dept = jStr(first, "kkxsjc").ifBlank { jStr(first, "kkxqh") },
                hours = jStr(first, "xs"),
                // 教务选课列表：bkskrl=本科上课容量，bkskyl=本科上课余量，xss=已选人数（与开课查询同名字段）
                capacity = jInt(first, "bkskrl", "kkrl", "zrs") ?: 0,
                remaining = jInt(first, "bkskyl", "kyl", "syxyl"),
                selectedCount = jInt(first, "xss", "xkrs", "yxrs") ?: 0,
                selectMode = jStr(first, "xkmssm").ifBlank { jStr(first, "xkmsmc") },
                targetClass = jStr(first, "mxbj"),
                slots = slots,
                note = jStr(first, "xkbz"),
                restrict = jStr(first, "xkxzsm"),
                selectRule = jStr(first, "xkkzsm"),
                fromPlan = fromPlan
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 提交选课（v1.28.10：按网页版 v1.4.5 移植教务真实三步流程）。
     *
     * 不能直接把参数 POST 到 waitingfor（教务会 500），也不能把明文课程名放进 kcms：
     *   1. GET courseSelect/index 取 tokenValue 与培养方案号 fajhh
     *   2. POST checkInputCodeAndSubmit 校验令牌（表单字段 + inputCode + tokenValue），result=ok 才继续
     *   3. POST selectCourses/waitingfor（与选课页面 form.submit() 完全相同的字段，
     *      kcms 是「课程名(课程号@课序号)」逐字符 ASCII 码逗号串），返回排队结果页
     *   4. POST selectResult/query（kcNum + redisKey）轮询，isFinish 后拿到每门课的真实结果
     *
     * dealType 由教务自动判定：本学期方案选课列表里有的课程走方案选课(2)，其余走自由选课(5)；
     * 判定失败时退回调用方传入的 [dealType]。
     */
    fun submitSelection(courses: List<SelectableCourse>, dealType: Int): String {
        val list = courses.map {
            it.copy(
                courseNo = it.courseNo.trim(),
                classSeq = it.classSeq.trim(),
                termCode = it.termCode.trim(),
                courseName = it.courseName.trim()
            )
        }.filter { it.courseNo.isNotBlank() && it.classSeq.isNotBlank() }
        if (list.isEmpty()) return "没有可提交的课程（缺少课程号或课序号）"

        val planSet = runCatching { fetchPlanCourseCodes(list.first().termCode) }.getOrNull()
        val types = list.map { c ->
            if (planSet != null) {
                if (planSet.contains(c.courseNo)) 2 else 5
            } else {
                dealType
            }
        }
        val groups = LinkedHashMap<Int, MutableList<Int>>()
        types.forEachIndexed { idx, type ->
            groups.getOrPut(type) { mutableListOf() }.add(idx)
        }
        val results = arrayOfNulls<SelectSubmitItem>(list.size)
        for ((type, idxs) in groups) {
            val group = idxs.map { list[it] }
            val groupRes = try {
                submitAddGroup(group, type)
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "提交失败"
                group.map {
                    SelectSubmitItem(it.courseNo, it.classSeq, it.courseName, ok = false, message = msg)
                }
            }
            idxs.forEachIndexed { k, idx ->
                results[idx] = groupRes.getOrNull(k)
                    ?: SelectSubmitItem(
                        list[idx].courseNo, list[idx].classSeq, list[idx].courseName,
                        ok = false, message = "教务未返回该课程结果"
                    )
            }
        }
        return summarizeSubmit(results.filterNotNull())
    }

    private fun submitAddGroup(courses: List<SelectableCourse>, dealType: Int): List<SelectSubmitItem> {
        val cs = fetchSelectPage()
        val fajhh = cs.fajhh
        val failAll: (String) -> List<SelectSubmitItem> = { msg ->
            courses.map {
                SelectSubmitItem(it.courseNo, it.classSeq, it.courseName, ok = false, message = msg)
            }
        }
        if (fajhh.isBlank()) return failAll("未能从教务选课页解析培养方案号，请重新登录后再试")

        val kcIds = courses.joinToString(",") { "${it.courseNo}@${it.classSeq}@${it.termCode}" }
        val names = courses.joinToString(",") {
            "${it.courseName.ifBlank { it.courseNo }}(${it.courseNo}@${it.classSeq})"
        }
        val kcms = encodeKcms(names)
        val form = linkedMapOf(
            "dealType" to dealType.toString(),
            "kcIds" to kcIds,
            "kcms" to kcms,
            "fajhh" to fajhh,
            "sj" to "0_0",
            "kkxsh" to "",
            "kclbdm" to ""
        )
        val ajax = mapOf(
            "X-Requested-With" to "XMLHttpRequest",
            "Accept" to "application/json, text/javascript, */*; q=0.01"
        )

        // 第 1 步：校验令牌 / 验证码
        val checkText = try {
            client.postFormText(
                Endpoints.JW_SELECT_CHECK,
                form + mapOf("inputCode" to "", "tokenValue" to cs.token),
                ajax + mapOf("Referer" to cs.pageUrl)
            )
        } catch (e: Exception) {
            val raw = e.message?.takeIf { it.isNotBlank() } ?: "请求失败"
            return failAll("$raw（选课校验未通过）")
        }
        val cj = runCatching { JSONObject(checkText) }.getOrNull()
            ?: return failAll(
                extractHtmlMessage(checkText).ifBlank {
                    "选课校验返回格式异常（可能登录已失效或选课系统改版）"
                }
            )
        val verdict = cj.optString("result", "").trim()
        if (verdict != "ok") {
            if (verdict.startsWith("/")) return failAll("教务登录会话已失效，请重新登录后再提交")
            return failAll(verdict.ifBlank { "选课校验未通过" })
        }

        // 第 2 步：提交到等待处理页（普通表单 POST，和浏览器 form.submit() 一致）
        val pageUrl = Endpoints.JW_BASE + "/student/courseSelect/" +
            (if (dealType == 5) "freeCourse" else "planCourse") + "/index?fajhh=" +
            URLEncoder.encode(fajhh, "UTF-8")
        val wfText = try {
            client.postFormText(
                Endpoints.JW_SELECT_SUBMIT,
                form,
                mapOf(
                    "Referer" to pageUrl,
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
            )
        } catch (e: Exception) {
            val raw = e.message?.takeIf { it.isNotBlank() } ?: "请求失败"
            val extra = if (raw.contains("HTTP 500")) "（选课系统可能正在维护或当前不在选课时间）" else ""
            return failAll(raw + extra)
        }
        val kcNum = extractJsStringVar(wfText, "kcNum")
        val redisKey = extractJsStringVar(wfText, "redisKey")
        if (kcNum.isBlank() || redisKey.isBlank()) {
            return failAll(
                extractHtmlMessage(wfText).ifBlank {
                    "选课提交后教务未返回排队结果页（可能不在选课时间或课程信息被拒绝）"
                }
            )
        }

        // 第 3 步：轮询选课结果（教务排队处理，通常几秒内返回）
        val maxTries = 25
        var lastErr = ""
        for (i in 0 until maxTries) {
            try {
                Thread.sleep(if (i == 0) 900L else 1800L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
            val qrText = try {
                client.postFormText(
                    Endpoints.JW_SELECT_RESULT_QUERY,
                    mapOf("kcNum" to kcNum, "redisKey" to redisKey),
                    ajax + mapOf("Referer" to Endpoints.JW_SELECT_RESULT_PAGE)
                )
            } catch (e: Exception) {
                lastErr = e.message?.takeIf { it.isNotBlank() } ?: "查询选课结果失败"
                continue
            }
            val qj = runCatching { JSONObject(qrText) }.getOrNull()
            if (qj == null) {
                lastErr = "选课结果返回格式异常"
                continue
            }
            if (qj.optBoolean("isFinish", false)) {
                val arr = qj.optJSONArray("result")
                val raw = mutableListOf<String>()
                if (arr != null) {
                    for (k in 0 until arr.length()) raw.add(arr.opt(k)?.toString() ?: "")
                }
                return mapQueueResultMessages(courses, raw)
            }
            lastErr = ""
        }
        return courses.map {
            SelectSubmitItem(
                it.courseNo, it.classSeq, it.courseName,
                ok = false, pending = true,
                message = "已提交，教务仍在排队处理" +
                    (if (lastErr.isNotBlank()) "（$lastErr）" else "") +
                    "，请稍后到教务「选课结果」查看，不要立刻重复提交"
            )
        }
    }

    /**
     * 真实退课（v1.28.11：按网页版 v1.4.5 移植）。
     *
     * 教务退课不是选课接口的 dealType=5（那是「自由选课」），而是退课页自己的删除接口：
     *   1. GET /student/courseSelect/quitCourse/index 取 tokenValue 与 fajhh（quitSel('数字')）
     *   2. POST /student/courseSelect/delCourse/deleteOne { fajhh, kch, kxh, tokenValue }
     * 返回文本：空串或 "/" 开头视为成功；含「成功」且不含「不成功/失败」也视为成功。
     */
    fun dropSelection(courses: List<SelectedCourse>): String {
        val list = courses.map {
            it.copy(
                courseNo = it.courseNo.trim(),
                classSeq = it.classSeq.trim(),
                courseName = it.courseName.trim()
            )
        }.filter { it.courseNo.isNotBlank() && it.classSeq.isNotBlank() }
        if (list.isEmpty()) return "没有可退的课程（缺少课程号或课序号）"

        val quitPage = Endpoints.JW_QUIT_COURSE_PAGE
        val loadCtx = {
            val html = client.getText(quitPage)
            val token = parseSelectPageToken(html)
            val fajhh = parseQuitFajhh(html)
            SelectPageCtx(token = token, fajhh = fajhh, pageUrl = quitPage)
        }
        var ctx = try {
            loadCtx()
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "读取退课页失败"
            return list.joinToString("；") { "${it.courseName.ifBlank { it.courseNo }}：失败 - $msg" }
        }
        if (ctx.token.isBlank()) {
            return list.joinToString("；") {
                "${it.courseName.ifBlank { it.courseNo }}：失败 - 未能获取退课页面的令牌（tokenValue），请重新登录后再试"
            }
        }
        if (ctx.fajhh.isBlank()) {
            ctx = ctx.copy(fajhh = runCatching { fetchPlanDefaults().fajhh }.getOrDefault(""))
        }
        if (ctx.fajhh.isBlank()) {
            return list.joinToString("；") {
                "${it.courseName.ifBlank { it.courseNo }}：失败 - 未能获取培养方案号（fajhh），无法提交退课"
            }
        }

        val items = mutableListOf<SelectSubmitItem>()
        for (c in list) {
            var item: SelectSubmitItem? = null
            for (attempt in 0..1) {
                val text = try {
                    client.postFormText(
                        Endpoints.JW_DROP_COURSE,
                        mapOf(
                            "fajhh" to ctx.fajhh,
                            "kch" to c.courseNo,
                            "kxh" to c.classSeq,
                            "tokenValue" to ctx.token
                        ),
                        mapOf(
                            "Referer" to quitPage,
                            "X-Requested-With" to "XMLHttpRequest",
                            "Accept" to "text/plain, */*; q=0.01"
                        )
                    )
                } catch (e: Exception) {
                    item = SelectSubmitItem(
                        c.courseNo, c.classSeq, c.courseName, ok = false,
                        message = e.message?.takeIf { it.isNotBlank() } ?: "退课请求失败"
                    )
                    break
                }
                if (text.trimStart().startsWith("<")) {
                    val m = extractHtmlMessage(text)
                    if (attempt == 0 && Regex("登录|过期|失效").containsMatchIn(m)) {
                        val c2 = runCatching { loadCtx() }.getOrNull()
                        if (c2 != null && c2.token.isNotBlank()) {
                            ctx = c2.copy(fajhh = c2.fajhh.ifBlank { ctx.fajhh })
                            continue
                        }
                    }
                    item = SelectSubmitItem(
                        c.courseNo, c.classSeq, c.courseName, ok = false,
                        message = m.ifBlank { "退课失败：教务返回了异常页面" }
                    )
                    break
                }
                val t = text.trim()
                if (attempt == 0 && Regex("token|令牌|失效|重新登录|请先登录", RegexOption.IGNORE_CASE).containsMatchIn(t)) {
                    val c2 = runCatching { loadCtx() }.getOrNull()
                    if (c2 != null && c2.token.isNotBlank()) {
                        ctx = c2.copy(fajhh = c2.fajhh.ifBlank { ctx.fajhh })
                        continue
                    }
                }
                item = when {
                    t.isBlank() || t.startsWith("/") ->
                        SelectSubmitItem(c.courseNo, c.classSeq, c.courseName, ok = true, message = "退课成功")
                    t.contains("成功") && !t.contains("不成功") && !t.contains("失败") ->
                        SelectSubmitItem(c.courseNo, c.classSeq, c.courseName, ok = true, message = t)
                    else ->
                        SelectSubmitItem(c.courseNo, c.classSeq, c.courseName, ok = false, message = t)
                }
                break
            }
            items.add(item ?: SelectSubmitItem(c.courseNo, c.classSeq, c.courseName, ok = false, message = "退课失败"))
        }
        return summarizeSubmit(items)
    }

    private fun fetchSelectPage(): SelectPageCtx {
        val pageUrl = Endpoints.JW_SELECT_PAGE
        val html = client.getText(pageUrl)
        return SelectPageCtx(
            token = parseSelectPageToken(html),
            fajhh = parseSelectFajhh(html),
            pageUrl = pageUrl
        )
    }

    /** 培养方案号 fajhh 与计划学年学期 jhxn（5 分钟内缓存，和网页版一致） */
    private fun fetchPlanDefaults(force: Boolean = false): PlanDefaults {
        val now = System.currentTimeMillis()
        planDefCache?.let { c ->
            if (!force && now - c.at < 5 * 60 * 1000L) return c.def
        }
        val ctx = fetchSelectPage()
        if (ctx.fajhh.isBlank()) {
            throw IOException("未能从教务选课页解析培养方案号（fajhh），教务可能已改版或当前无法访问选课系统")
        }
        val jhxn = try {
            val html = client.getText(
                Endpoints.JW_PLAN_COURSE_PAGE + "?fajhh=" + URLEncoder.encode(ctx.fajhh, "UTF-8")
            )
            parseJhxn(html)
        } catch (_: Exception) {
            ""
        }
        val def = PlanDefaults(ctx.fajhh, jhxn, ctx.token)
        planDefCache = TimedPlanDefaults(now, def)
        return def
    }

    /**
     * 本学期「方案选课」可选的课程号集合（用于判定一门课该走方案选课 dealType=2 还是自由选课 dealType=5）
     * 10 分钟内缓存。
     */
    private fun fetchPlanCourseCodes(termCode: String = "", force: Boolean = false): Set<String> {
        val termKey = termCode.trim()
        val now = System.currentTimeMillis()
        planCodeCache?.let { c ->
            if (!force && c.term == termKey && now - c.at < 10 * 60 * 1000L) return c.codes
        }
        val def = fetchPlanDefaults()
        val jhxn = termKey.ifBlank { def.jhxn }
        val params = linkedMapOf(
            "fajhh" to def.fajhh,
            "jhxn" to jhxn,
            "kcsxdm" to "",
            "kch" to "",
            "kcm" to "",
            "kclbdm" to "",
            "xqh" to "",
            "xq" to "0",
            "jc" to "0"
        )
        val text = client.postFormText(
            Endpoints.JW_COURSE_LIST,
            params,
            mapOf(
                "Referer" to Endpoints.JW_PLAN_COURSE_PAGE +
                    "?fajhh=" + URLEncoder.encode(def.fajhh, "UTF-8"),
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            )
        )
        val arr = JSONObject(text).optJSONArray("rwfalist") ?: JSONArray()
        val set = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val no = o.optString("courseNum").ifBlank { o.optString("kch") }.trim()
            if (no.isNotBlank()) set.add(no)
        }
        planCodeCache = TimedPlanCodes(now, termKey, set)
        return set
    }

    private data class SelectPageCtx(val token: String, val fajhh: String, val pageUrl: String)
    private data class PlanDefaults(val fajhh: String, val jhxn: String, val token: String)
    private data class TimedPlanDefaults(val at: Long, val def: PlanDefaults)
    private data class TimedPlanCodes(val at: Long, val term: String, val codes: Set<String>)

    @Volatile
    private var planDefCache: TimedPlanDefaults? = null

    @Volatile
    private var planCodeCache: TimedPlanCodes? = null

    /**
     * 从教务「本学期课表」页读取当前教学周。
     *
     * URP 页面上通常写着「当前教学周：第 N 周」或有一个默认选中的周次下拉框。
     * 只认这两种明确标记——课表里到处是「1-16周」这类课程周次描述，
     * 无脑匹配「第N周」会把它们误当成当前周，宁可返回 null 交给本地推算。
     */
    fun fetchTeachingWeek(): Int? = runCatching {
        val html = client.getText(Endpoints.JW_SCHEDULE_PAGE)
        parseTeachingWeek(html)
    }.getOrNull()

    private fun parseTeachingWeek(html: String): Int? {
        val plain = html
            .replace(Regex("<script[\\s\\S]*?</script>"), " ")
            .replace(Regex("<style[\\s\\S]*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")

        // 1) 显式的"当前周"
        Regex("当前(?:教学)?周[次]?\\s*[:：]?\\s*第?\\s*(\\d{1,2})\\s*周?")
            .find(plain)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { if (it in 1..30) return it }

        // 2) "周次"字样附近紧跟的 第N周
        val idx = plain.indexOf("周次")
        if (idx >= 0) {
            val window = plain.substring(idx, (idx + 200).coerceAtMost(plain.length))
            Regex("第?\\s*(\\d{1,2})\\s*周").find(window)?.groupValues?.get(1)?.toIntOrNull()
                ?.let { if (it in 1..30) return it }
        }
        return null
    }

    // ---------- 课表（教务本周课表页接口） ----------

    /**
     * 读取课表。
     *
     * ## 为什么换数据源
     *
     * 旧实现拿 [fetchCourseList] 里的 `yxkclist`——那是**选课**接口，
     * 只在选课阶段返回已选课程；选课一关，`yxkclist` 就是 `"[]"`，
     * 于是课表页常年显示「本学期 0 门课程 · 0 学分」。
     *
     * 教务「我的课表」页面本身就是另一套接口在供数（页面里的 `searchSemester()`
     * 直接 `$.ajax` 拉），与选课阶段无关，任何时候都能拿到本学期全部课程。
     * 这里就按页面的真实调用方式取数：
     *
     * - 本学期：GET `thisSemesterCurriculum/index` → 提取动态路径 →
     *   POST `…/{dyn}/ajaxStudentSchedule/curr/callback`（**空请求体**）
     * - 指定学期：GET `calendarSemesterCurriculum/index` → 提取动态路径 →
     *   POST `…/{dyn}/ajaxStudentSchedule/past/callback`，请求体必须写成
     *   裸串 `&planCode=…`（带前导 &，表单编码会被判「非法请求」）
     *
     * 动态路径每次登录都会变，取不到或接口报错时刷新页面再来一次。
     */
    fun fetchCurriculumSchedule(termCode: String? = null): List<SelectedCourse> {
        var lastError = ""
        repeat(2) { attempt ->
            val pageUrl = if (termCode.isNullOrBlank()) Endpoints.JW_SCHEDULE_PAGE else Endpoints.JW_TERM_LIST
            val page = client.getText(pageUrl)
            val dyn = Regex("thisSemesterCurriculum/([A-Za-z0-9]+)/ajaxStudentSchedule")
                .find(page)?.groupValues?.get(1)
                ?: throw java.io.IOException("未能从课表页提取动态路径，请重新登录后再试")

            val (path, body) = if (termCode.isNullOrBlank()) {
                "curr/callback" to ""
            } else {
                "past/callback" to "&planCode=$termCode"
            }
            val url = "${Endpoints.JW_BASE}/student/courseSelect/thisSemesterCurriculum/$dyn/ajaxStudentSchedule/$path"
            val text = client.postRawText(
                url, body,
                mapOf(
                    "Referer" to pageUrl,
                    "Accept" to "application/json, text/javascript, */*; q=0.01",
                    "X-Requested-With" to "XMLHttpRequest"
                )
            )
            val json = try {
                JSONObject(text)
            } catch (_: Exception) {
                lastError = "课表数据解析失败"
                return@repeat
            }
            val err = json.optString("errorMessage", "").trim()
            if (err.isNotEmpty()) {
                // 动态路径过期（换会话）→ 下一轮重新取页面；仍失败就把原因抛给用户
                lastError = err
                return@repeat
            }
            return CurriculumParser.parse(json)
        }
        throw java.io.IOException(lastError.ifBlank { "获取课表失败，请稍后重试" })
    }

    /**
     * 选课结果（v1.32.0）：教务「选课结果」页的完整数据 ——
     * 已安排课程的周课表 + 按培养方案分组的全部课程清单（含选课状态）。
     *
     * 页面里的 `searchSemester()` 直接 GET `thisSemesterCurriculum/callback`，
     * 不需要动态路径，任何时候都能取（选课结束后 `yxkclist` 为空时它仍有数据）。
     */
    fun fetchSelectResult(): SelectResult {
        val text = client.getText(
            Endpoints.JW_SELECT_RESULT_CALLBACK,
            mapOf(
                "Referer" to Endpoints.JW_SELECT_RESULT_PAGE,
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            )
        )
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw java.io.IOException("选课结果数据解析失败")
        }
        val err = json.optString("errorMessage", "").trim()
        if (err.isNotEmpty()) throw java.io.IOException(err)
        return SelectResultParser.parse(json)
    }

    /** 解析见 [CurriculumParser]（抽成纯函数以便单测） */
    /** 培养方案 */
    fun fetchPlan(): Pair<PlanOverview, List<PlanGroup>> {
        val html = client.getText(Endpoints.JW_PLAN)
        return parsePlan(html)
    }

    // ---------- 成绩查询（本科综合教务系统·全部成绩） ----------

    data class ScorePage(
        val records: List<ScoreRecord> = emptyList(),
        val totalCount: Int = 0
    )

    /**
     * 查询全部成绩。
     * 流程：先 GET 页面提取动态 token，再 POST 数据接口（sf_request_type=ajax）。
     */
    fun fetchTermScores(
        termPlanNo: String = "",
        courseNo: String = "",
        courseName: String = "",
        pageNum: Int = 1,
        pageSize: Int = 100
    ): ScorePage {
        // 1. 获取页面并提取动态 token
        val page = client.getText(Endpoints.JW_SCORE_PAGE)
        val token = Regex("scoreQuery/([A-Za-z0-9]+)/allTermScores/data")
            .find(page)?.groupValues?.get(1)
            ?: throw java.io.IOException("未能获取成绩查询令牌，请重新登录后再试")
        // 2. POST 数据接口
        val url = "${Endpoints.JW_BASE}/student/integratedQuery/scoreQuery/$token/allTermScores/data?sf_request_type=ajax"
        val params = buildMap {
            put("zxjxjhh", termPlanNo)
            put("kch", courseNo)
            put("kcm", courseName)
            put("pageNum", pageNum.toString())
            put("pageSize", pageSize.toString())
        }
        val text = client.postFormText(url, params)
        return parseTermScores(text)
    }

    /** 解析成绩数据：records 为二维数组，字段位置由页面渲染脚本确定 */
    private fun parseTermScores(text: String): ScorePage {
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            return ScorePage()
        }
        val list = json.optJSONObject("list") ?: return ScorePage()
        val records = list.optJSONArray("records") ?: return ScorePage()
        val totalCount = list.optJSONObject("pageContext")?.optInt("totalCount", 0) ?: 0
        val result = mutableListOf<ScoreRecord>()
        for (i in 0 until records.length()) {
            val row = records.optJSONArray(i) ?: continue
            fun s(idx: Int): String = row.optString(idx, "").trim()
            result.add(
                ScoreRecord(
                    term = extractTerm(s(0), s(1)),
                    courseNo = s(2),
                    classSeq = s(3),
                    courseName = s(4),
                    enName = s(5),
                    credit = s(6).toDoubleOrNull() ?: 0.0,
                    hours = s(7).toDoubleOrNull() ?: 0.0,
                    property = s(8),
                    examType = s(9),
                    score = s(10),
                    gpa = s(11),
                    failReason = s(12)
                )
            )
        }
        return ScorePage(result, totalCount)
    }

    /** v[0]/v[1] 含学期信息：v[0] 通常为学年（2026-2027），v[1] 为学期号（1/2） */
    private fun extractTerm(v0: String, v1: String): String {
        if (v0.matches(Regex("\\d{4}-\\d{4}")) && v1.matches(Regex("[123]"))) return "$v0-$v1"
        if (v0.isNotBlank()) return v0
        return v1
    }

    // ---------- 学业概览 / 学期列表 / 本学期成绩 / 成绩明细 ----------

    private val ajaxHeaders = mapOf(
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "X-Requested-With" to "XMLHttpRequest"
    )

    /**
     * 学业概览：教务首页那张「平均学分绩点 / 排名 / 已修学分」卡片背后的接口。
     *
     * 这是**学校口径**：学校按培养方案折算，和本地按成绩单逐门加权算的绩点会有差异，
     * 因此界面上两者并列展示，不做合并。
     */
    fun fetchAcademicInfo(): AcademicInfo {
        val text = client.postFormText(
            "${Endpoints.JW_ACADEMIC_INFO}?sf_request_type=ajax",
            mapOf("flag" to ""),
            ajaxHeaders
        )
        val arr = JSONArray(text)
        if (arr.length() == 0) throw java.io.IOException("学业信息为空，可能尚未产生成绩")
        val o = arr.getJSONObject(0)
        return AcademicInfo(
            completedCourses = o.num("courseNum"),
            failedCourses = o.num("coursePas"),
            gpa = o.dbl("gpa"),
            averageScorePoint = o.dbl("sspjf_jd"),
            averageRank = o.num("sspjf_pm"),
            averageRankTotal = o.num("sspjf_rs"),
            pendingCourses = o.num("courseNum_bxqyxd"),
            currentTerm = o.optString("zxjxjhh", "").trim()
        )
    }

    /** 兼容"数字被写成字符串"的情形：optInt 遇到 "6" 也会正常解析，遇到空串返回默认值 */
    private fun JSONObject.num(key: String): Int = optString(key, "").trim().toIntOrNull() ?: 0

    private fun JSONObject.dbl(key: String): Double =
        optString(key, "").trim().toDoubleOrNull() ?: 0.0

    /**
     * 学期列表：教务「学期课表」页顶部有个 select#planCode，
     * 选项就是历届学期（value 为学期计划号）。这里把它读出来做学期切换。
     *
     * 名称里的"春/秋"统一改写成"下/上"——学生口语就是"上学期/下学期"。
     */
    fun fetchTerms(): List<TermItem> {
        // 优先用"学期课表"页（学期下拉框在页面顶部，解析最稳）；
        // 该页若改版拿不到，再退到"本学期课表"页试一次。
        val candidates = listOf(Endpoints.JW_TERM_LIST, Endpoints.JW_SCHEDULE_PAGE)
        for (url in candidates) {
            val list = runCatching { parseTerms(client.getText(url)) }.getOrNull()
            if (!list.isNullOrEmpty()) return list
        }
        // 两条路都拿不到学期下拉框时的兜底：按当前日期推算本学期。
        // 宁可给一个"可能猜错但格式正确"的学期，也不要因为解析失败
        // 让成绩页彻底空着——用户至少还能点进去试。
        return listOf(guessCurrentTerm())
    }

    /**
     * 从 HTML 里解析学期下拉框。
     *
     * ## 为什么返回的名称一律由学期号生成（v1.8.2）
     *
     * v1.8.1 直接把 `<option>` 的文本当学期名，结果在真机上显示成
     * `#438EB9` `#222A2D` 这类**十六进制颜色值**——说明页面上那段 DOM
     * 并不是干净的可视文本（教务前端把 option 的内容用脚本或样式拼过），
     * 抓到的 innerText 根本不是学期名。
     *
     * 学期号（option 的 value）才是接口真正需要的参数，而它有稳定的格式
     * `2026-2027-1`。所以改成：
     * 1. 只认 value 里符合 `四位年-四位年-序号` 的选项，其余一律丢弃；
     * 2. 展示名**完全**由学期号推导（`2026-2027-1` → `2026-2027 上学期`），
     *    不再信任页面文本，只会用文本判断"是否为当前学期"。
     */
    private fun parseTerms(html: String): List<TermItem> {
        val block = selectBlock(html, "planCode") ?: return emptyList()

        val optionRe = Regex("<option([^>]*)>([\\s\\S]*?)</option>", RegexOption.IGNORE_CASE)
        val valueRe = Regex("value\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        val list = optionRe.findAll(block).mapNotNull { m ->
            val attrs = m.groupValues[1]
            val code = valueRe.find(attrs)?.groupValues?.get(1)?.trim().orEmpty()
            if (code.isEmpty()) return@mapNotNull null
            val text = m.groupValues[2]
                .replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ")
                .trim()
            // 学期号不合格（颜色值、纯数字、空）→ 直接丢掉
            val name = termNameFromCode(code) ?: return@mapNotNull null
            TermItem(
                termCode = code,
                termName = name,
                isCurrent = attrs.contains("selected", true) || text.contains("当前")
            )
        }.toList()

        if (list.isEmpty()) return emptyList()
        return if (list.any { it.isCurrent }) list
        else list.mapIndexed { i, t -> if (i == 0) t.copy(isCurrent = true) else t }
    }

    /**
     * 取出 `id`/`name` 为指定值的 `<select>` 内部 HTML。
     *
     * 先走严格匹配（带 id/name 属性），失败再退到"从关键字往前找最近的
     * `<select`，往后找最近的 `</select>`"。v1.8.1 直接从关键字切到第一个
     * `</select>`，如果 `planCode` 出现在脚本或样式里就会切错区域，
     * 把别的下拉框的选项当成了学期。
     */
    private fun selectBlock(html: String, id: String): String? {
        val strict = Regex(
            "<select[^>]*(?:id|name)\\s*=\\s*[\"']?" + Regex.escape(id) + "[\"']?[^>]*>" +
                "([\\s\\S]*?)</select>",
            RegexOption.IGNORE_CASE
        )
        strict.find(html)?.let { return it.groupValues[1] }

        val hit = html.indexOf(id)
        if (hit < 0) return null
        val end = html.indexOf("</select>", hit)
        if (end < 0) return null
        val open = html.lastIndexOf("<select", hit)
        val from = if (open in 0 until hit) open else hit
        return html.substring(from, end)
    }

    /** `2026-2027-1` → `2026-2027 上学期`；不合格返回 null */
    private fun termNameFromCode(code: String): String? {
        val m = TERM_CODE_RE.find(code) ?: return null
        val y1 = m.groupValues[1]
        val y2 = m.groupValues[2]
        val part = m.groupValues.getOrNull(3).orEmpty()
        val suffix = when (part) {
            "1" -> " 上学期"
            "2" -> " 下学期"
            "3" -> " 短学期"
            else -> ""
        }
        return "$y1-$y2$suffix"
    }

    /**
     * 拿不到学期下拉框时按日期推算当前学期。
     *
     * 安财的学期划分：8 月～次年 1 月为秋季（`-1`），2 月～7 月为春季（`-2`）。
     * 这里只用于兜底展示与尝试请求，猜错时用户切到别的学期即可。
     */
    private fun guessCurrentTerm(): TermItem {
        val cal = java.util.Calendar.getInstance()
        val year = cal.get(java.util.Calendar.YEAR)
        val month = cal.get(java.util.Calendar.MONTH) + 1
        val (startYear, part) = when {
            month >= 8 -> year to 1
            month == 1 -> (year - 1) to 1
            else -> (year - 1) to 2
        }
        val code = "$startYear-${startYear + 1}-$part"
        return TermItem(
            termCode = code,
            termName = termNameFromCode(code) ?: code,
            isCurrent = true
        )
    }

    /**
     * 本学期成绩。
     *
     * 为什么不用 allTermScores 过滤本学期：thisTermScores 的每条记录多带一个
     * `examtime`，而查「成绩明细（平时/期中/期末）」必须把它作为 kssj 传回去。
     */
    fun fetchThisTermScores(): List<ScoreRecord> {
        val html = client.getText(Endpoints.JW_THIS_TERM_SCORES_PAGE)
        val token = Regex("/([A-Za-z0-9]+)/thisTermScores/data")
            .find(html)?.groupValues?.get(1)
            ?: throw java.io.IOException("未能获取本学期成绩令牌，请重新登录后再试")
        val url = "${Endpoints.JW_BASE}/student/integratedQuery/scoreQuery/$token/thisTermScores/data?sf_request_type=ajax"
        val text = client.getText(url, ajaxHeaders + mapOf("Referer" to Endpoints.JW_THIS_TERM_SCORES_PAGE))
        val root = JSONArray(text)
        val list = root.optJSONObject(0)?.optJSONArray("list") ?: return emptyList()
        val result = mutableListOf<ScoreRecord>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optJSONObject("id") ?: JSONObject()
            result.add(
                ScoreRecord(
                    term = id.optString("executiveEducationPlanNumber", "").trim(),
                    courseNo = id.optString("courseNumber", "").trim(),
                    classSeq = item.optString("coureSequenceNumber", "").trim(),
                    courseName = item.optString("courseName", "").trim(),
                    enName = item.optString("englishCourseName", "").trim(),
                    credit = item.optString("credit", "").trim().toDoubleOrNull() ?: 0.0,
                    hours = item.optString("studyHour", "").trim().toDoubleOrNull() ?: 0.0,
                    property = item.optString("coursePropertyName", "").trim(),
                    examType = item.optString("examTypeName", "").trim(),
                    score = item.optString("courseScore", "").trim(),
                    // 本学期接口不一定下发绩点，取不到就留空，由 GpaCalc 按分数换算
                    gpa = item.optString("gradePoint", "").trim()
                        .ifEmpty { item.optString("gardePoint", "").trim() },
                    examTime = id.optString("examtime", "").trim()
                )
            )
        }
        return result
    }

    /**
     * 成绩明细：一门课的平时 / 期中 / 期末 / 总评构成。
     * 只对本学期、且已有成绩的课程有效（教务只在当学期页面开放这个入口）。
     */
    fun fetchScoreDetail(record: ScoreRecord): List<ScoreDetailItem> {
        val html = client.getText(Endpoints.JW_THIS_TERM_SCORES_PAGE)
        val token = Regex("/([A-Za-z0-9]+)/thisterm/coursePropertyScores/serchScoreDetail")
            .find(html)?.groupValues?.get(1)
            ?: throw java.io.IOException("未能获取成绩明细入口，教务可能未开放")
        val url = "${Endpoints.JW_BASE}/student/integratedQuery/scoreQuery/" +
            "$token/thisterm/coursePropertyScores/serchScoreDetail?sf_request_type=ajax"
        val text = client.postFormText(
            url,
            mapOf(
                "zxjxjhh" to record.term,
                "kch" to record.courseNo,
                "kssj" to record.examTime,
                "kxh" to record.classSeq
            ),
            ajaxHeaders + mapOf("Referer" to Endpoints.JW_THIS_TERM_SCORES_PAGE)
        )
        val mx = JSONObject(text).optJSONArray("mx") ?: return emptyList()
        val result = mutableListOf<ScoreDetailItem>()
        for (i in 0 until mx.length()) {
            val o = mx.optJSONObject(i) ?: continue
            val typeCode = o.optJSONObject("id")?.optString("scoreTypeCode", "").orEmpty()
            result.add(
                ScoreDetailItem(
                    scoreType = scoreTypeName(typeCode),
                    usualScore = o.optString("pscj", "").trim(),
                    midtermScore = o.optString("qzcj", "").trim(),
                    finalScore = o.optString("qmcj", "").trim(),
                    categoryScore = o.optString("zcj", "").trim(),
                    remark = o.optString("remark", "").trim()
                )
            )
        }
        return result
    }

    private fun scoreTypeName(code: String): String = when (code) {
        "001" -> "课堂成绩"
        "002" -> "实验成绩"
        "003" -> "实践成绩"
        else -> "成绩构成"
    }

    private fun parsePlan(html: String): Pair<PlanOverview, List<PlanGroup>> = PlanParser.parse(html)

    private companion object {
        /**
         * 学期号匹配：`2026-2027-1`、`2026-2027`、`2026–2027–2`（全角破折号）都能识别。
         * 第三段是学期序号：1=秋季/上学期，2=春季/下学期，3=短学期。
         */
        val TERM_CODE_RE = Regex("(\\d{4})\\s*[-–—]\\s*(\\d{4})(?:\\s*[-–—]\\s*(\\d))?")
    }
}

/** 选课单门结果（内部汇总用） */
internal data class SelectSubmitItem(
    val courseNo: String,
    val classSeq: String,
    val courseName: String,
    val ok: Boolean = false,
    val pending: Boolean = false,
    val message: String = ""
)

/**
 * 教务 waitingfor 的 kcms 字段：把「课程名(课程号@课序号),课程名2(...)」逐字符转成
 * ASCII 码并用逗号连接（末尾也带逗号），和教务选课页 JS 的编码方式一致。
 */
internal fun encodeKcms(names: String): String = buildString {
    names.forEach { append(it.code).append(',') }
}

/** 取页面脚本里的字符串变量：var xxx = "..." */
internal fun extractJsStringVar(html: String, name: String): String {
    val re = Regex("var\\s+" + Regex.escape(name) + "\\s*=\\s*[\"']([^\"']*)[\"']")
    return re.find(html)?.groupValues?.get(1).orEmpty()
}

private fun attrValue(tag: String, name: String): String {
    val re = Regex("\\b" + Regex.escape(name) + "\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
    return re.find(tag)?.groupValues?.get(1).orEmpty()
}

/** 选课页里的 tokenValue（input id/name=tokenValue 的 value） */
internal fun parseSelectPageToken(html: String): String {
    val re = Regex(
        "<input[^>]*(?:id|name)\\s*=\\s*[\"']tokenValue[\"'][^>]*>",
        RegexOption.IGNORE_CASE
    )
    val tag = re.find(html)?.value ?: return ""
    return attrValue(tag, "value")
}

/** 选课页里的培养方案号 fajhh */
internal fun parseSelectFajhh(html: String): String {
    Regex("/student/courseSelect/\\w+/index\\?fajhh=(\\d+)").find(html)
        ?.groupValues?.get(1)?.let { return it }
    val re = Regex(
        "<input[^>]*name\\s*=\\s*[\"']fajhh[\"'][^>]*>",
        RegexOption.IGNORE_CASE
    )
    val tag = re.find(html)?.value ?: return ""
    return attrValue(tag, "value")
}

/** 培养方案页 select#jhxn 的选中项（没有 selected 就取第一个非空项） */
internal fun parseJhxn(html: String): String {
    val block = Regex(
        "<select[^>]*\\bid\\s*=\\s*[\"']jhxn[\"'][^>]*>([\\s\\S]*?)</select>",
        RegexOption.IGNORE_CASE
    ).find(html)?.groupValues?.get(1) ?: return ""
    var first = ""
    val re = Regex("<option([^>]*)>([\\s\\S]*?)</option>", RegexOption.IGNORE_CASE)
    for (m in re.findAll(block)) {
        val attrs = m.groupValues[1]
        val v = attrValue(attrs, "value")
        if (v.isBlank()) continue
        if (first.isBlank()) first = v
        if (Regex("\\bselected\\b", RegexOption.IGNORE_CASE).containsMatchIn(attrs)) return v
    }
    return first
}

private fun stripHtmlText(html: String): String = html
    .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("<[^>]+>"), " ")
    .replace("&nbsp;", " ")
    .replace(Regex("\\s+"), " ")
    .trim()

/** 从教务返回的 HTML（提示页 / 错误页）里提取一句可读的提示 */
internal fun extractHtmlMessage(html: String): String {
    val title = Regex("<title>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
        .find(html)?.groupValues?.get(1).orEmpty()
    val body = Regex("<body[^>]*>([\\s\\S]*?)</body>", RegexOption.IGNORE_CASE)
        .find(html)?.groupValues?.get(1) ?: html
    val plain = stripHtmlText(body)
    val keys = Regex("失败|错误|不能|无法|不在|未|限制|冲突|提示|验证码|抱歉|对不起|已满|不足|重复|超过|不允许")
    val sents = plain.split(Regex("[。；;]")).map { it.trim() }.filter { it.length in 3..160 }
    sents.firstOrNull { keys.containsMatchIn(it) }?.let { return it.take(200) }
    val t = stripHtmlText(title)
    if (t.isNotBlank() && !Regex("选课结果|URP|教务").containsMatchIn(t)) return t.take(120)
    return ""
}

/**
 * 把教务排队结果数组（形如 "课程号_课序号:选课成功" 或 "课程号@课序号:..."）
 * 映射回每门课程的成功/失败状态。
 */
internal fun mapQueueResultMessages(
    courses: List<SelectableCourse>,
    rawResults: List<String>
): List<SelectSubmitItem> {
    val byKey = HashMap<String, String>()
    rawResults.forEach { s ->
        val idx = s.indexOf(':')
        if (idx > 0) byKey[s.substring(0, idx).trim()] = s.substring(idx + 1).trim()
    }
    return courses.map { c ->
        var msg = byKey["${c.courseNo}_${c.classSeq}"]
            ?: byKey["${c.courseNo}@${c.classSeq}"]
            ?: ""
        if (msg.isBlank() && courses.size == 1 && rawResults.size == 1) {
            val s = rawResults[0]
            val idx = s.indexOf(':')
            msg = (if (idx >= 0) s.substring(idx + 1) else s).trim()
        }
        if (msg.isBlank()) {
            SelectSubmitItem(
                c.courseNo, c.classSeq, c.courseName, ok = false,
                message = "教务未返回该课程的结果，请到教务「选课结果」查看"
            )
        } else {
            val ok = msg.contains("选课成功") &&
                !Regex("失败|未选中|未中签").containsMatchIn(msg)
            SelectSubmitItem(c.courseNo, c.classSeq, c.courseName, ok = ok, message = msg)
        }
    }
}

/** 汇总成 UI 弹窗展示的一段文字 */
internal fun summarizeSubmit(results: List<SelectSubmitItem>): String {
    val text = results.joinToString("；") { r ->
        val name = r.courseName.ifBlank { r.courseNo }
        val state = when {
            r.pending -> "处理中（待确认）"
            r.ok -> "成功"
            else -> "失败"
        }
        "$name：$state - ${r.message}"
    }
    return text.ifBlank { "操作已完成" }
}

/** 退课页里的培养方案号：脚本 quitSel('数字') 的第一个参数 */
internal fun parseQuitFajhh(html: String): String {
    Regex("quitSel\\(\\s*['\"](\\d+)['\"]").find(html)
        ?.groupValues?.get(1)?.let { return it }
    return parseSelectFajhh(html)
}

/**
 * 选课列表单条时间记录 → [CourseSlot]（v1.29.0）。
 *
 * 教务选课列表（自由选课 rwRxkZlList / 方案内 rwfalist）真实字段是
 * `skxq`（星期 1-7）、`skjc`（开始节次）、`cxjc`（连上几节）、`zcsm`（周次说明）、
 * `skzc`（24 位周次 0/1 串）；而网页版 parser 写的是 `weekNum` / `courseStartNum`。
 * 两边都兼容，否则 slots 为空会导致卡片不显示上课时间、冲突检测整个被跳过
 * （v1.28.x 选完提交才被教务告知「时间冲突」的根因）。
 */
internal fun parseSelectableSlot(o: JSONObject): CourseSlot? {
    fun str(vararg keys: String): String {
        for (k in keys) {
            val raw = o.opt(k) ?: continue
            if (raw == JSONObject.NULL) continue
            val t = raw.toString().trim()
            if (t.isNotEmpty() && !t.equals("null", true) && !t.equals("undefined", true)) return t
        }
        return ""
    }
    val day = str("weekNum", "skxq", "classDay")
    val start = str("courseStartNum", "skjc", "classSessions")
    if (day.isBlank() || start.isBlank()) return null
    val weekDesc = str("zcsm", "weekDescription").ifBlank { weekDescFromMask(str("skzc", "classWeek")) }
    val count = (str("cxjc", "continuingSession").toIntOrNull() ?: 1).coerceIn(1, 11)
    return CourseSlot(
        weekDesc = weekDesc,
        day = day.toIntOrNull() ?: 0,
        startSession = start.toIntOrNull() ?: 0,
        sessionCount = count,
        campus = str("xqm", "campusName"),
        building = str("jxlm", "teachingBuildingName"),
        room = str("jasm", "classroomName")
    )
}

/** 把 24 位周次 0/1 串（第 1 周在下标 0）转成 "1-9周" 形式的描述；非 0/1 串返回空 */
internal fun weekDescFromMask(mask: String): String {
    if (mask.isBlank() || mask.any { it != '0' && it != '1' }) return ""
    val weeks = mask.indices.filter { mask[it] == '1' }.map { it + 1 }
    if (weeks.isEmpty()) return ""
    val parts = ArrayList<String>()
    var s = weeks[0]
    var p = weeks[0]
    for (w in weeks.drop(1)) {
        if (w == p + 1) p = w
        else {
            parts.add(if (s == p) "$s" else "$s-$p")
            s = w
            p = w
        }
    }
    parts.add(if (s == p) "$s" else "$s-$p")
    return parts.joinToString(",") { "${it}周" }
}
