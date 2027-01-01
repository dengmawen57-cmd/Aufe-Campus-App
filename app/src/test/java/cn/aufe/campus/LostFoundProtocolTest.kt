package cn.aufe.campus

import cn.aufe.campus.data.api.LostFoundProtocol
import cn.aufe.campus.data.model.LostFoundStatus
import cn.aufe.campus.data.model.LostFoundType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 失物招领协议单测（v1.30.0）。
 * 样本字段取值来自 2026-12-19 真实门户响应（customid=86509 / modeId=73504 / workflowid 128027）。
 */
class LostFoundProtocolTest {

    private val rightOk = """{"hasRight":true,"hasDeleteRight":false,"hasEditRight":false,"status":"1"}"""
    private val rightDenied = """{"hasRight":false}"""

    private val linkageJson =
        """{"assignInfo_128544":{"linkageSql":"c2VsZWN0","changeValue":{"field324036":{"value":"19184512381"}},"resultOutOfLimit":false}}"""

    private val countsJson = """
        {
          "status": "1",
          "countData": [
            {"id": "0", "name": "找回中", "countnum": "76"},
            {"id": "1", "name": "已找回", "countnum": "12"}
          ]
        }
    """.trimIndent()

    /** 真实 table/datas 返回的两条记录（首条为水杯，次条无 fj / clqk 为空） */
    private val datasJson = """
        {
          "status": true,
          "datas": [
            {
              "id": "100", "idspan": "100",
              "lc": "12800982",
              "lx": "0",
              "lxspan": "<div class=\"cube-select-tag select-value-0\">丢失物品</div>",
              "wp": "水杯",
              "wpspan": "水杯",
              "dd": "可能在致远楼四楼406或图书馆108附近",
              "sj": "2026-12-14",
              "fbsj": "2026-12-14 09:56",
              "zt": "0",
              "ztspan": "<div class=\"cube-select-tag select-value-0\">找回中</div>",
              "lqdd": "西校南图书馆（老图书馆）一楼“一站式”综合服务大厅",
              "lxfs": "与一站式助理（表单接收人）企业微信联系",
              "clqk": "",
              "clqkspan": "<div class='empty-columns'></div>",
              "fj": "1452164"
            },
            {
              "id": "101", "idspan": "101",
              "lc": "12800983",
              "lx": "1",
              "wp": "",
              "wpspan": "黑色雨伞",
              "dd": "西校教学楼",
              "sj": "2026-12-15",
              "fbsj": "2026-12-15 10:02",
              "zt": "1",
              "lqdd": "西校南图书馆一楼",
              "lxfs": "企业微信联系",
              "clqk": "",
              "clqkspan": "<div class='empty-columns'></div>",
              "fj": "1452165,1452166"
            }
          ]
        }
    """.trimIndent()

    private val detailFieldsJson = """
        {
          "status": "1",
          "windowTitle": "失物招领",
          "fields": {
            "field320023": {"fieldname": "lc", "fieldlabel": "流程", "value": "12800982"},
            "field320034": {"fieldname": "zt", "fieldlabel": "状态", "value": "0"},
            "field320024": {"fieldname": "fbr", "fieldlabel": "发布人", "value": "57586"},
            "field320032": {"fieldname": "clqk", "fieldlabel": "处理情况"},
            "field320033": {"fieldname": "lqdd", "fieldlabel": "领取地点", "value": "西校南图书馆（老图书馆）一楼“一站式”综合服务大厅"},
            "field320027": {"fieldname": "sj", "fieldlabel": "时间", "value": "2026-12-14"},
            "field320028": {"fieldname": "dd", "fieldlabel": "地点", "value": "可能在致远楼四楼406或图书馆108附近"},
            "field320025": {"fieldname": "fbsj", "fieldlabel": "发布时间", "value": "2026-12-14 09:56"},
            "field320026": {"fieldname": "lx", "fieldlabel": "类型", "value": "0"},
            "field320029": {"fieldname": "wp", "fieldlabel": "物品", "value": "水杯"},
            "field320030": {"fieldname": "fj", "fieldlabel": "附件", "value": "1452164"},
            "field320031": {"fieldname": "lxfs", "fieldlabel": "领取联系方式", "value": "与一站式助理（表单接收人）企业微信联系"}
          }
        }
    """.trimIndent()

    /** 真实 loadForm 响应裁剪版：保留 params / submitParams / maindata / tableInfo / detailNum */
    private fun sampleFormJson(
        gateOpenDataVerify: String = "0",
        attachmentMaxMb: Int = 200,
    ): String {
        return """
            {
              "params": {
                "workflowname": "失物招领",
                "requestid": "-1",
                "workflowid": 132026,
                "nodeid": 149566,
                "formid": -917,
                "docCategory": ",,3041",
                "f_weaver_belongto_userid": "58121",
                "f_weaver_belongto_usertype": "0",
                "openDataVerify": "$gateOpenDataVerify",
                "selectNextFlow": "0",
                "needconfirm": "0",
                "isFree": "0",
                "linkageUUID": "25400ED13F65405C93EA015B481C67DC",
                "signatureSecretKey": "63a239fec469230693e062d25167c013"
              },
              "submitParams": {
                "formid": -917,
                "f_weaver_belongto_userid": "58121",
                "f_weaver_belongto_usertype": "0",
                "nodetype": "0",
                "workflowtype": "44",
                "iscreate": "1",
                "58121_132026_addrequest_submit_token": 1797672385826,
                "requestid": "-1",
                "linkageUUID": "25400ED13F65405C93EA015B481C67DC",
                "nodeid": 149566,
                "workflowid": 132026,
                "isbill": "1"
              },
              "detailNum": 0,
              "maindata": {
                "field319522": {"value": "58121"},
                "field-1": {"value": "失物招领-邓马文-2026-12-19"},
                "field319523": {"value": "2026-12-19 17:26"},
                "field-2": {"value": "0"},
                "field319524": {"value": ""},
                "field319525": {"value": "2026-12-19"},
                "field319526": {"value": ""},
                "field324035": {"value": "58121"},
                "field320040": {"value": ""}
              },
              "tableInfo": {
                "main": {
                  "fieldinfomap": {
                    "319528": {
                      "fieldid": 319528,
                      "fieldname": "fj",
                      "fieldlabel": "附件",
                      "fileattr": {
                        "docCategory": ",,3041",
                        "maxUploadSize": $attachmentMaxMb
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
    }

    // ==================== 查询列表 ====================

    @Test
    fun buildsQueryAndDetailFormsMatchingPortal() {
        val q = LostFoundProtocol.buildQueryForm("58121")
        assertEquals("86509", q["customid"])
        assertEquals("58121", q["hrmResourceID"])
        assertEquals("-40,-867", q["menuIds"])
        assertEquals("-40,-1007,-12,-867", q["menuPathIds"])
        assertEquals("search", q["guid"])
        assertEquals("1", q["canIsQuickSearch"])
        assertEquals("1", q["isNewTableSearch"])

        val d = LostFoundProtocol.detailQuery("100")
        assertEquals("73504", d["modeId"])
        assertEquals("-918", d["formId"])
        assertEquals("100", d["billid"])
        assertEquals("86509", d["customid"])
        assertEquals("fromsearchlist", d["viewfrom"])
    }

    @Test
    fun parsesCountsByName() {
        val counts = LostFoundProtocol.parseCounts(JSONObject(countsJson))
        assertEquals(76, counts.searching)
        assertEquals(12, counts.recovered)
        assertEquals(88, counts.total)
    }

    @Test
    fun parsesRowsFromRealDatasSample() {
        val rows = LostFoundProtocol.parseRows(JSONObject(datasJson))
        assertEquals(2, rows.size)

        val first = rows[0]
        assertEquals("100", first.id)
        assertEquals("12800982", first.serial)
        assertEquals("水杯", first.item)
        assertEquals(LostFoundType.LOST, first.type)
        assertEquals("丢失物品", first.typeText)
        assertEquals("可能在致远楼四楼406或图书馆108附近", first.place)
        assertEquals("2026-12-14", first.eventDate)
        assertEquals("2026-12-14 09:56", first.publishTime)
        assertEquals(LostFoundStatus.SEARCHING, first.status)
        assertEquals("找回中", first.statusText)
        assertEquals("西校南图书馆（老图书馆）一楼“一站式”综合服务大厅", first.claimPlace)
        assertEquals("与一站式助理（表单接收人）企业微信联系", first.claimContact)
        assertEquals("", first.handling)
        assertEquals("1452164", first.attachmentIds)
        assertEquals(1, first.attachmentCount)

        // 原字段 wp 为空时回退 *span 文本；SPAN 里的 HTML 由数据行原文提供
        val second = rows[1]
        assertEquals("12800983", second.serial)
        assertEquals("黑色雨伞", second.item)
        assertEquals(LostFoundType.FOUND, second.type)
        assertEquals("拾取物品", second.typeText)
        assertEquals(LostFoundStatus.RECOVERED, second.status)
        assertEquals("已找回", second.statusText)
        assertEquals(2, second.attachmentCount)
    }

    @Test
    fun rowFallsBackToSpanTextWhenRawFieldsAreBlank() {
        val json = JSONObject(
            """
            {"datas":[{"id":"7","lcspan":"12801111","lx":"","lxspan":"拾取物品",
            "wp":"","wpspan":"校园卡","dd":"","ddspan":"东校食堂","zt":"","ztspan":"已找回"}]}
            """.trimIndent(),
        )
        val row = LostFoundProtocol.parseRows(json).single()
        assertEquals("12801111", row.serial)
        assertEquals("校园卡", row.item)
        assertEquals(LostFoundType.FOUND, row.type)
        assertEquals("拾取物品", row.typeText)
        assertEquals("东校食堂", row.place)
        assertEquals(LostFoundStatus.RECOVERED, row.status)
        assertEquals("已找回", row.statusText)
    }

    // ==================== 详情 ====================

    @Test
    fun parsesDetailFromMainFieldsSample() {
        val detail = LostFoundProtocol.parseDetail(
            billId = "100",
            rightJson = JSONObject(rightOk),
            fieldsJson = JSONObject(detailFieldsJson),
        )
        assertEquals("100", detail.billId)
        assertEquals("12800982", detail.serial)
        assertEquals("水杯", detail.item)
        assertEquals(LostFoundType.LOST, detail.type)
        assertEquals("丢失物品", detail.typeText)
        assertEquals("可能在致远楼四楼406或图书馆108附近", detail.place)
        assertEquals("2026-12-14", detail.eventDate)
        assertEquals("2026-12-14 09:56", detail.publishTime)
        assertEquals(LostFoundStatus.SEARCHING, detail.status)
        assertEquals("找回中", detail.statusText)
        assertEquals("西校南图书馆（老图书馆）一楼“一站式”综合服务大厅", detail.claimPlace)
        assertEquals("与一站式助理（表单接收人）企业微信联系", detail.claimContact)
        assertEquals("", detail.handling)
        assertEquals(1, detail.attachmentCount)
        assertEquals("57586", detail.publisher)
    }

    @Test
    fun detailRejectsWhenNoRight() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            LostFoundProtocol.parseDetail("100", JSONObject(rightDenied), JSONObject(detailFieldsJson))
        }
        assertTrue(e.message!!.contains("无权查看"))
    }

    @Test
    fun detailSupportsArrayFieldsAndMultipleAttachments() {
        val fields = JSONObject(
            """
            {"fields":[
              {"fieldname":"lc","value":"12800990"},
              {"fieldname":"lx","value":"1"},
              {"fieldname":"wp","value":"钥匙"},
              {"fieldname":"zt","value":"1"},
              {"fieldname":"fj","value":"1452165,1452166"}
            ]}
            """.trimIndent(),
        )
        val detail = LostFoundProtocol.parseDetail("102", JSONObject(rightOk), fields)
        assertEquals("钥匙", detail.item)
        assertEquals("拾取物品", detail.typeText)
        assertEquals("已找回", detail.statusText)
        assertEquals(2, detail.attachmentCount)
    }

    // ==================== 登记表单 ====================

    @Test
    fun parsesFormSessionAndMergesLinkageContact() {
        val changes = LostFoundProtocol.extractLinkageChanges(JSONObject(linkageJson))
        val session = LostFoundProtocol.parseFormSession(sampleFormJson(), changes)

        assertEquals("失物招领", session.workflowName)
        assertEquals("-1", session.requestId)
        assertFalse(session.isEditMode)
        assertEquals("132026", session.internalWorkflowId)
        assertEquals("149566", session.nodeId)
        assertEquals("-917", session.formId)
        assertEquals(",,3041", session.docCategory)
        assertEquals(200, session.maxUploadSizeMb)
        assertEquals("58121", session.userId)
        assertEquals("0", session.userType)
        assertEquals("2026-12-19", session.initialDate)
        assertEquals("19184512381", session.publisherContact)
    }

    @Test
    fun formSessionFallsBackToDefaultDocCategoryAndMaxSize() {
        val raw = """
            {
              "params": {"workflowid": 132026, "nodeid": 149566, "formid": -917, "requestid": "-1"},
              "submitParams": {"workflowid": 132026, "requestid": "-1"},
              "maindata": {}
            }
        """.trimIndent()
        val session = LostFoundProtocol.parseFormSession(raw)
        assertEquals(",,3041", session.docCategory)
        assertEquals(200, session.maxUploadSizeMb)
        assertTrue(session.publisherContact.isEmpty())
    }

    @Test
    fun formSessionRejectsMissingSubmitParams() {
        val raw = """{"params":{"workflowid":132026},"maindata":{},"submitParams":{}}"""
        val e = assertThrows(IllegalArgumentException::class.java) {
            LostFoundProtocol.parseFormSession(raw)
        }
        assertTrue(e.message!!.contains("缺少提交参数"))
    }

    @Test
    fun extractLinkageSkipsBlankValuesAndKeepsRealContact() {
        val json = JSONObject(
            """
            {"assignInfo_128544":{"changeValue":{
              "field324036":{"value":"19184512381"},
              "field324035":{"value":""}
            }}}
            """.trimIndent(),
        )
        val merged = LostFoundProtocol.extractLinkageChanges(json)
        assertNotNull(merged.optJSONObject("field324036"))
        assertEquals("19184512381", merged.optJSONObject("field324036")!!.optString("value"))
        assertNull(merged.opt("field324035"))

        val missing = JSONObject("""{"assignInfo_128544":{"resultOutOfLimit":false}}""")
        val e = assertThrows(IllegalArgumentException::class.java) {
            LostFoundProtocol.extractLinkageChanges(missing)
        }
        assertTrue(e.message!!.contains("联动结果"))
    }

    @Test
    fun buildLinkageBodyCarriesPublisherAndCommonKeys() {
        val body = LostFoundProtocol.buildLinkageBody(sampleFormJson())
        assertEquals("2", body["triSource"])
        assertEquals("128544", body["linkageid"])
        assertEquals("319522", body["triFieldid_128544"])
        assertEquals("-1", body["rowIndexStr_128544"])
        assertEquals("main", body["triTableMark_128544"])
        assertEquals("58121", body["field319522"])
        assertEquals("132026", body["workflowid"])
        assertEquals("149566", body["nodeid"])
        assertEquals("-917", body["formid"])
        assertEquals("25400ED13F65405C93EA015B481C67DC", body["linkageUUID"])
    }

    @Test
    fun buildSubmitBodyCarriesGateFieldsAndInjectedValues() {
        val changes = LostFoundProtocol.extractLinkageChanges(JSONObject(linkageJson))
        val session = LostFoundProtocol.parseFormSession(sampleFormJson(), changes)
        val body = LostFoundProtocol.buildSubmitBody(
            session = session,
            type = LostFoundType.FOUND,
            item = "  校园卡  ",
            place = " 东校食堂 ",
            date = " 2026-12-20 ",
            attachmentIds = listOf("1452164", " ", "1452165"),
        )

        assertEquals("requestOperation", body["actiontype"])
        assertEquals("submit", body["src"])
        assertEquals("1", body["iscreate"])
        assertEquals("-1", body["requestid"])
        assertEquals("132026", body["workflowid"])
        assertEquals("149566", body["nodeid"])
        assertEquals("-917", body["formid"])
        assertEquals("field-9999,field319524,field319527,", body["verifyRequiredRange"])
        assertEquals("1", body["field319524"])
        assertEquals("2026-12-20", body["field319525"])
        assertEquals("东校食堂", body["field319526"])
        assertEquals("校园卡", body["field319527"])
        assertEquals("1452164,1452165", body["field319528"])
        assertEquals("19184512381", body["field324036"])
        assertEquals("58121", body["field319522"])
        assertEquals("0", body["field324035groupnum"])
        assertEquals("0", body["detailFieldUnEmptyCount"])

        // 只有被改动的字段进入 existChangeRange
        val changed = body["existChangeRange"]!!.split(",").toSet()
        assertTrue(changed.containsAll(setOf("field319524", "field319525", "field319526", "field319527", "field319528")))
        assertFalse(changed.contains("field319522"))
        assertFalse(changed.contains("field324036"))
        // 非空主表字段计数：319522/319523/319524/319525/319526/319527/319528/324035/324036 = 9
        // （field-1 / field-2 不计，field320040 为空）
        assertEquals("9", body["mainFieldUnEmptyCount"])
        assertEquals("1797672385826", body["58121_132026_addrequest_submit_token"])
    }

    @Test
    fun submitBodyWithoutAttachmentsCountsEight() {
        val changes = LostFoundProtocol.extractLinkageChanges(JSONObject(linkageJson))
        val session = LostFoundProtocol.parseFormSession(sampleFormJson(), changes)
        val body = LostFoundProtocol.buildSubmitBody(
            session = session,
            type = LostFoundType.LOST,
            item = "水杯",
            place = "",
            date = "",
            attachmentIds = emptyList(),
        )
        assertEquals("0", body["field319524"])
        assertEquals("2026-12-19", body["field319525"])
        assertEquals("", body["field319528"])
        // 计数：319522/319523/319524/319525/319527/324035/324036 共 7 个非空主表字段
        assertEquals("7", body["mainFieldUnEmptyCount"])
    }

    @Test
    fun submitBodyValidatesRequiredFields() {
        val session = LostFoundProtocol.parseFormSession(sampleFormJson())
        val blankItem = assertThrows(IllegalArgumentException::class.java) {
            LostFoundProtocol.buildSubmitBody(session, LostFoundType.LOST, " ", "东校", "2026-12-19", emptyList())
        }
        assertTrue(blankItem.message!!.contains("物品名称"))

        // date 为空时回退 maindata 预填的 2026-12-19，不会报错
        val ok = LostFoundProtocol.buildSubmitBody(session, LostFoundType.LOST, "水杯", "东校", "", emptyList())
        assertEquals("2026-12-19", ok["field319525"])
    }

    @Test
    fun submitBodyRejectsWhenFlowGateFails() {
        val session = LostFoundProtocol.parseFormSession(sampleFormJson(gateOpenDataVerify = "1"))
        val e = assertThrows(IllegalArgumentException::class.java) {
            LostFoundProtocol.buildSubmitBody(session, LostFoundType.LOST, "水杯", "东校", "2026-12-19", emptyList())
        }
        assertTrue(e.message!!.contains("学校网页中完成"))
    }
}
