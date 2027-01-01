package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.ClassEntry
import cn.aufe.campus.data.model.KbLesson
import org.json.JSONArray
import org.json.JSONObject

/**
 * 教师课表 / 班级课表的 JSON 解析。
 *
 * 抽成纯函数是为了能脱离 OkHttp 单测：教务返回的 `kbInfo` 是「一个元素、元素本身是课程数组」
 * 的双层结构，字段名又都是拼音缩写，解析错了很难在界面上一眼看出来。
 */
internal object KbParser {

    fun parseClasses(arr: JSONArray): List<ClassEntry> {
    val first = arr.optJSONObject(0) ?: return emptyList()
    val records = first.optJSONArray("records") ?: JSONArray()
    val out = ArrayList<ClassEntry>(records.length())
    for (i in 0 until records.length()) {
        val o = records.optJSONObject(i) ?: continue
        val id = o.optJSONObject("id")
        val classNum = id?.optString("classNum").orEmpty().trim()
        if (classNum.isBlank()) continue
        out.add(
            ClassEntry(
                classNum = classNum,
                className = o.optString("className").trim(),
                dept = o.optString("departmentName").trim(),
                subject = o.optString("subjectName").trim(),
                planCode = id?.optString("executiveEducationPlanNumber").orEmpty().trim(),
                planName = o.optString("executiveEducationPlanName").trim(),
                grade = o.optString("admissionGrade").trim()
            )
        )
    }
    return out
}

    fun parseKb(text: String): List<KbLesson> {
    val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
    val data = root.optJSONObject("data") ?: return emptyList()
    val kb = data.optJSONArray("kbInfo") ?: return emptyList()
    // kbInfo 是「一个元素、元素本身是课程数组」的数组
    val list = kb.optJSONArray(0) ?: return emptyList()
    val out = ArrayList<KbLesson>(list.length())
    for (i in 0 until list.length()) {
        val o = list.optJSONObject(i) ?: continue
        val id = o.optJSONObject("id")
        val name = o.optString("kcm").trim()
        if (name.isBlank()) continue
        // skxq / skjc / skzc 都塞在 id 对象里，外层没有；个别学期会冗余到外层，两个位置都认
        val start = id?.optInt("skjc", 0)?.takeIf { it > 0 } ?: o.optInt("skjc", 0)
        val day = id?.optInt("skxq", 0)?.takeIf { it > 0 } ?: o.optInt("skxq", 0)
        val span = o.optInt("cxjc", 1).coerceIn(1, 11)
        out.add(
            KbLesson(
                courseName = name,
                courseNo = id?.optString("kch").orEmpty(),
                teacher = o.optString("jsm").trim(),
                weekBits = id?.optString("skzc").orEmpty().trim(),
                weekText = o.optString("zcsm").trim(),
                day = day,
                start = start,
                span = span,
                campus = o.optString("xqm").trim(),
                building = o.optString("jxlm").trim(),
                room = o.optString("jasm").trim(),
                classes = o.optString("bjh").trim(),
                credit = o.optString("xf").trim()
            )
        )
    }
    return out
}
}
