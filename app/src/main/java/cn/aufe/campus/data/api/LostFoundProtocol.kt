package cn.aufe.campus.data.api

import cn.aufe.campus.data.model.LostFoundCounts
import cn.aufe.campus.data.model.LostFoundDetail
import cn.aufe.campus.data.model.LostFoundFormSession
import cn.aufe.campus.data.model.LostFoundRow
import cn.aufe.campus.data.model.LostFoundStatus
import cn.aufe.campus.data.model.LostFoundType
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一站式服务大厅「失物招领」协议（v1.30.0）。
 *
 * 两个入口实测自门户菜单：
 * - 失物招领查询：cube 搜索 customid=86509，菜单 -40,-867；详情 modeId=73504 / formId=-918
 * - 失物招领登记：流程入口 workflowid=128027（内部流程 132026，表单 -917）；
 *   表单联动 config 128544 由发布人（field319522）带出发布人联系方式（field324036）
 */
internal object LostFoundProtocol {

    const val CUSTOM_ID = "86509"
    const val MODE_ID = "73504"
    const val DETAIL_FORM_ID = "-918"
    const val ENTRY_WORKFLOW_ID = "128027"
    const val ATTACHMENT_FIELD_ID = "319528"
    const val DEFAULT_MAX_UPLOAD_MB = 200

    const val FIELD_TYPE = "field319524"
    const val FIELD_DATE = "field319525"
    const val FIELD_PLACE = "field319526"
    const val FIELD_ITEM = "field319527"
    const val FIELD_ATTACHMENT = "field319528"
    const val FIELD_PUBLISHER_CONTACT = "field324036"

    private const val FIELD_PUBLISHER = "field319522"
    private const val FIELD_DUTY_STAFF = "field324035"
    private const val LINKAGE_CONFIG_ID = "128544"

    private val COMMON_SUBMIT_KEYS = listOf(
        "signatureAttributesStr",
        "signatureSecretKey",
        "wfTestStr",
        "f_weaver_belongto_userid",
        "f_weaver_belongto_usertype",
        "selectNextFlow",
        "openDataVerify",
    )

    private val LINKAGE_COMMON_KEYS = listOf(
        "requestid",
        "workflowid",
        "nodeid",
        "formid",
        "isbill",
        "linkageUUID",
        "wfTestStr",
        "f_weaver_belongto_userid",
        "f_weaver_belongto_usertype",
    )

    private val SYSTEM_FIELD_NAMES = mapOf(
        "field-1" to "requestname",
        "field-2" to "requestlevel",
    )

    private fun text(v: Any?): String = OneStopProtocol.paramText(v).orEmpty()

    /** 失物招领查询（getList / getCountData）表单体 */
    fun buildQueryForm(userId: String, windowWidth: String = "390"): Map<String, String> = linkedMapOf(
        "customid" to CUSTOM_ID,
        "hrmResourceID" to userId,
        "menuIds" to "-40,-867",
        "menuPathIds" to "-40,-1007,-12,-867",
        "guid" to "search",
        "displayType" to "",
        "isTempSearch" to "",
        "windowWidth" to windowWidth,
        "isTreeType" to "",
        "canIsQuickSearch" to "1",
        "isNewTableSearch" to "1",
    )

    /** 详情接口查询参数（checkCardRight / mainFields） */
    fun detailQuery(billId: String): Map<String, String> = linkedMapOf(
        "type" to "0",
        "modeId" to MODE_ID,
        "formId" to DETAIL_FORM_ID,
        "billid" to billId,
        "opentype" to "0",
        "customid" to CUSTOM_ID,
        "viewfrom" to "fromsearchlist",
    )

    /** 解析 getCountData 状态统计（按名称匹配，避免 id 与检索值混淆） */
    fun parseCounts(json: JSONObject): LostFoundCounts {
        val arr = json.optJSONArray("countData") ?: return LostFoundCounts()
        var searching = 0
        var recovered = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = text(o.opt("name")).trim()
            val count = OneStopProtocol.paramInt(o.opt("countnum")) ?: 0
            when {
                name.contains("已找回") -> recovered = count
                name.contains("找回中") -> searching = count
            }
        }
        return LostFoundCounts(searching = searching, recovered = recovered)
    }

    /** 解析 table/datas 列表行（优先原始字段，空时回退 *span 文本） */
    fun parseRows(json: JSONObject): List<LostFoundRow> {
        val datas = json.optJSONArray("datas") ?: return emptyList()
        val out = ArrayList<LostFoundRow>(datas.length())
        for (i in 0 until datas.length()) {
            val row = datas.optJSONObject(i) ?: continue
            fun pick(key: String, spanKey: String): String {
                val raw = text(row.opt(key)).trim()
                if (raw.isNotEmpty()) return raw
                return OneStopProtocol.stripHtml(text(row.opt(spanKey))).trim()
            }

            val typeRaw = text(row.opt("lx")).trim()
            val typeSpan = OneStopProtocol.stripHtml(text(row.opt("lxspan"))).trim()
            val type = LostFoundType.fromCode(typeRaw) ?: LostFoundType.fromLabel(typeSpan)
            val statusRaw = text(row.opt("zt")).trim()
            val statusSpan = OneStopProtocol.stripHtml(text(row.opt("ztspan"))).trim()
            val status = LostFoundStatus.fromCode(statusRaw) ?: LostFoundStatus.fromLabel(statusSpan)

            out += LostFoundRow(
                id = pick("id", "idspan").ifBlank { "row-$i" },
                serial = pick("lc", "lcspan"),
                item = pick("wp", "wpspan").ifBlank { "未填写物品" },
                type = type,
                typeText = type?.label ?: typeSpan.ifBlank { "未知类型" },
                place = pick("dd", "ddspan"),
                eventDate = pick("sj", "sjspan"),
                publishTime = pick("fbsj", "fbsjspan"),
                status = status,
                statusText = status?.label ?: statusSpan.ifBlank { "未知状态" },
                claimPlace = pick("lqdd", "lqddspan"),
                claimContact = pick("lxfs", "lxfsspan"),
                handling = pick("clqk", "clqkspan"),
                attachmentIds = text(row.opt("fj")).trim(),
            )
        }
        return out
    }

    /** 解析失物招领详情（checkCardRight + mainFields） */
    fun parseDetail(billId: String, rightJson: JSONObject, fieldsJson: JSONObject): LostFoundDetail {
        if (!rightJson.optBoolean("hasRight", true)) {
            throw IllegalArgumentException("当前账号无权查看该失物招领详情")
        }
        val byName = mutableMapOf<String, String>()
        val fieldsRaw = fieldsJson.opt("fields") ?: fieldsJson.optJSONObject("data")?.opt("fields")
        fun ingest(obj: JSONObject) {
            val name = (text(obj.opt("fieldname")).ifBlank { text(obj.opt("fieldName")) }).trim().lowercase()
            if (name.isEmpty()) return
            val value = text(obj.opt("value")).trim()
            if (value.isEmpty()) return
            byName.putIfAbsent(name, value)
        }
        when (fieldsRaw) {
            is JSONObject -> {
                val keys = fieldsRaw.keys()
                while (keys.hasNext()) {
                    val v = fieldsRaw.optJSONObject(keys.next()) ?: continue
                    ingest(v)
                }
            }
            is JSONArray -> {
                for (i in 0 until fieldsRaw.length()) {
                    fieldsRaw.optJSONObject(i)?.let { ingest(it) }
                }
            }
        }

        val typeRaw = byName["lx"].orEmpty()
        val type = LostFoundType.fromCode(typeRaw) ?: LostFoundType.fromLabel(typeRaw)
        val statusRaw = byName["zt"].orEmpty()
        val status = LostFoundStatus.fromCode(statusRaw) ?: LostFoundStatus.fromLabel(statusRaw)
        val attachmentIds = byName["fj"].orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return LostFoundDetail(
            billId = billId,
            serial = byName["lc"].orEmpty(),
            item = byName["wp"].orEmpty().ifBlank { "未填写物品" },
            type = type,
            typeText = type?.label ?: typeRaw.ifBlank { "未知类型" },
            place = byName["dd"].orEmpty(),
            eventDate = byName["sj"].orEmpty(),
            publishTime = byName["fbsj"].orEmpty(),
            status = status,
            statusText = status?.label ?: statusRaw.ifBlank { "未知状态" },
            claimPlace = byName["lqdd"].orEmpty(),
            claimContact = byName["lxfs"].orEmpty(),
            handling = byName["clqk"].orEmpty(),
            attachmentCount = attachmentIds.size,
            publisher = byName["fbr"].orEmpty(),
        )
    }

    /** 解析 `loadForm` 响应为失物招领表单会话 */
    fun parseFormSession(rawFormJson: String, linkageChanges: JSONObject? = null): LostFoundFormSession {
        val root = JSONObject(rawFormJson)
        val params = root.optJSONObject("params")
            ?: throw IllegalArgumentException("门户响应缺少表单参数")
        val submitParams = root.optJSONObject("submitParams")
        if (submitParams == null || submitParams.length() == 0) {
            throw IllegalArgumentException("门户响应缺少提交参数，请重新打开表单")
        }
        val workflowName = text(params.opt("workflowname")).ifBlank { "失物招领" }
        val requestId = text(params.opt("requestid")).ifBlank { text(submitParams.opt("requestid")) }.ifBlank { "-1" }
        val internalWorkflowId = text(params.opt("workflowid")).ifBlank { text(submitParams.opt("workflowid")) }
        if (internalWorkflowId.isBlank()) throw IllegalArgumentException("门户响应缺少内部流程编号")
        val nodeId = text(params.opt("nodeid")).ifBlank { text(submitParams.opt("nodeid")) }
        val formId = text(params.opt("formid")).ifBlank { text(submitParams.opt("formid")) }.ifBlank { "-917" }
        val userId = text(params.opt("f_weaver_belongto_userid"))
        val userType = text(params.opt("f_weaver_belongto_usertype")).ifBlank { "0" }

        val fieldMeta = root.optJSONObject("tableInfo")
            ?.optJSONObject("main")
            ?.optJSONObject("fieldinfomap")
            ?.optJSONObject(ATTACHMENT_FIELD_ID)
        val fileAttr = fieldMeta?.optJSONObject("fileattr")
        val docCategory = text(params.opt("docCategory")).ifBlank { text(fileAttr?.opt("docCategory")) }.ifBlank { ",,3041" }
        val maxUploadSizeMb = (OneStopProtocol.paramInt(fileAttr?.opt("maxUploadSize")) ?: 0)
            .takeIf { it > 0 } ?: DEFAULT_MAX_UPLOAD_MB

        val mainData = root.optJSONObject("maindata") ?: JSONObject()
        fun fieldVal(fieldKey: String): String {
            val fromLinkage = linkageChanges?.optJSONObject(fieldKey)?.let { text(it.opt("value")) }
            if (!fromLinkage.isNullOrBlank()) return fromLinkage
            return text(mainData.optJSONObject(fieldKey)?.opt("value"))
        }

        return LostFoundFormSession(
            workflowName = workflowName,
            requestId = requestId,
            internalWorkflowId = internalWorkflowId,
            nodeId = nodeId,
            formId = formId,
            docCategory = docCategory,
            maxUploadSizeMb = maxUploadSizeMb,
            userId = userId,
            userType = userType,
            initialItem = fieldVal(FIELD_ITEM),
            initialPlace = fieldVal(FIELD_PLACE),
            initialDate = fieldVal(FIELD_DATE),
            publisherContact = fieldVal(FIELD_PUBLISHER_CONTACT),
            rawFormJson = rawFormJson,
            linkageChangesJson = linkageChanges?.toString(),
        )
    }

    /** 构造失物招领初始联动请求（发布人 → 发布人联系方式） */
    fun buildLinkageBody(rawFormJson: String): Map<String, String> {
        val root = JSONObject(rawFormJson)
        val common = root.optJSONObject("params")
            ?: throw IllegalArgumentException("学校表单缺少参数，请重新打开页面")
        val initial = root.optJSONObject("maindata")
            ?: throw IllegalArgumentException("学校表单缺少初始数据，请重新打开页面")
        val publisher = text(initial.optJSONObject(FIELD_PUBLISHER)?.opt("value"))
        val linkageUUID = text(common.opt("linkageUUID"))
        if (publisher.isBlank() || linkageUUID.isBlank()) {
            throw IllegalArgumentException("学校表单缺少联动信息，请重新打开页面")
        }
        val body = linkedMapOf(
            "triSource" to "2",
            "showAI" to "1",
            "linkageid" to LINKAGE_CONFIG_ID,
            "triFieldid_$LINKAGE_CONFIG_ID" to "319522",
            "rowIndexStr_$LINKAGE_CONFIG_ID" to "-1",
            "triTableMark_$LINKAGE_CONFIG_ID" to "main",
        )
        for (key in LINKAGE_COMMON_KEYS) {
            text(common.opt(key)).takeIf { it.isNotBlank() }?.let { body[key] = it }
        }
        body[FIELD_PUBLISHER] = publisher
        return body
    }

    /** 合并发布人联系方式联动结果（空值字段跳过，避免覆盖主表预填值） */
    fun extractLinkageChanges(linkageJson: JSONObject): JSONObject {
        val changes = linkageJson.optJSONObject("assignInfo_$LINKAGE_CONFIG_ID")?.optJSONObject("changeValue")
            ?: throw IllegalArgumentException("学校未返回失物招领联动结果，请重新打开页面后再试")
        val merged = JSONObject()
        val keys = changes.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val obj = changes.optJSONObject(k)
            if (obj != null) {
                if (text(obj.opt("value")).isBlank()) continue
                merged.put(k, obj)
            } else {
                val raw = text(changes.opt(k))
                if (raw.isNotBlank()) merged.put(k, changes.opt(k))
            }
        }
        return merged
    }

    /**
     * 构造失物招领提交（`requestOperation`）表单体。
     * 与问题上报一致：单发不自动重试，流程安全门控不通过时拒绝在客户端提交。
     */
    fun buildSubmitBody(
        session: LostFoundFormSession,
        type: LostFoundType,
        item: String,
        place: String,
        date: String,
        attachmentIds: List<String>,
    ): Map<String, String> {
        val root = JSONObject(session.rawFormJson)
        val common = root.optJSONObject("params")
            ?: throw IllegalArgumentException("当前登记流程参数不完整，请重新加载")
        val submit = root.optJSONObject("submitParams")
            ?: throw IllegalArgumentException("当前登记流程缺少提交参数，请重新加载")
        val initial = root.optJSONObject("maindata") ?: JSONObject()

        val validRequestId = session.requestId == "-1" || session.isEditMode
        val gateOk = validRequestId &&
            (OneStopProtocol.paramInt(common.opt("openDataVerify")) ?: 0) == 0 &&
            (OneStopProtocol.paramInt(common.opt("selectNextFlow")) ?: 0) == 0 &&
            (OneStopProtocol.paramInt(common.opt("needconfirm")) ?: 0) == 0 &&
            (OneStopProtocol.paramInt(common.opt("isFree")) ?: 0) == 0 &&
            (OneStopProtocol.paramInt(root.opt("detailNum")) ?: 0) == 0
        if (!gateOk) {
            throw IllegalArgumentException("当前失物招领流程需要在学校网页中完成")
        }

        val trimmedItem = item.trim()
        val trimmedPlace = place.trim()
        val trimmedDate = date.trim().ifBlank { session.initialDate.trim() }
        if (trimmedItem.isEmpty()) throw IllegalArgumentException("请填写物品名称")
        if (trimmedDate.isEmpty()) throw IllegalArgumentException("请选择时间")

        val normalizedAttachments = attachmentIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(",")

        val baseline = JSONObject()
        copyEntries(initial, baseline)
        session.linkageChangesJson?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()?.let { copyEntries(it, baseline) }
        }

        val fieldValues = linkedMapOf<String, String>()
        val baseKeys = baseline.keys()
        while (baseKeys.hasNext()) {
            val k = baseKeys.next()
            val v = baseline.optJSONObject(k)?.let { text(it.opt("value")) }
            if (v != null) fieldValues[k] = v
        }

        val input = linkedMapOf(
            FIELD_TYPE to type.code,
            FIELD_DATE to trimmedDate,
            FIELD_PLACE to trimmedPlace,
            FIELD_ITEM to trimmedItem,
            FIELD_ATTACHMENT to normalizedAttachments,
        )
        val oldValues = input.keys.associateWith { fieldValues[it].orEmpty() }
        for ((k, v) in input) fieldValues[k] = v

        val body = linkedMapOf<String, String>()
        putAllParams(submit, body)
        for ((field, value) in fieldValues) {
            body[SYSTEM_FIELD_NAMES[field] ?: field] = value
        }
        for (key in COMMON_SUBMIT_KEYS) {
            text(common.opt(key)).takeIf { it.isNotBlank() }?.let { body[key] = it }
        }
        body["requestid"] = session.requestId
        body["workflowid"] = session.internalWorkflowId
        body["nodeid"] = session.nodeId
        body["formid"] = session.formId
        body["iscreate"] = if (session.isEditMode) "0" else "1"
        body["actiontype"] = "requestOperation"
        body["needwfback"] = "1"
        body["remark"] = ""
        body["remarkquote"] = ""
        body["src"] = "submit"
        body["verifyRequiredRange"] = "field-9999,$FIELD_TYPE,$FIELD_ITEM,"
        val changed = input.entries.filter { (k, v) -> v != oldValues[k] }.map { it.key }
        body["existChangeRange"] = changed.joinToString(",")
        body["field-10"] = ""
        body["field${DUTY_GROUP_FIELD}groupnum"] = "0"
        val nonEmptyCount = fieldValues.count { (key, value) ->
            key.startsWith("field") && (key.removePrefix("field").toIntOrNull() ?: 0) > 0 && value.isNotEmpty()
        }
        body["mainFieldUnEmptyCount"] = nonEmptyCount.toString()
        body["detailFieldUnEmptyCount"] = "0"
        return body
    }

    private const val DUTY_GROUP_FIELD = "324035"

    private fun copyEntries(from: JSONObject, into: JSONObject) {
        val keys = from.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            into.put(k, from.opt(k))
        }
    }

    private fun putAllParams(source: JSONObject, target: MutableMap<String, String>) {
        val keys = source.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            OneStopProtocol.paramText(source.opt(k))?.let { target[k] = it }
        }
    }
}
