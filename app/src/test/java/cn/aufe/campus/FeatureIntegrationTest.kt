package cn.aufe.campus

import cn.aufe.campus.data.local.FeaturePrefs
import cn.aufe.campus.ujing.ui.ujing.UJingTab
import cn.aufe.campus.ujing.ui.ujing.UJingUiState
import cn.aufe.campus.ujing.ui.ujing.defaultWasherPayMethod
import cn.aufe.campus.ujing.ui.ujing.parseWasherOrderId
import org.json.JSONObject
import com.aggapp.core.model.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.31.0：U净洗衣（仅洗衣）与快递助手接入的基础回归。 */
class FeatureIntegrationTest {

    @Test
    fun ujingDefaultsToWasherOnly() {
        val s = UJingUiState()
        assertEquals(UJingTab.Washer, s.tab)
        assertEquals(UJingTab.Washer, s.ordersTab)
    }

    @Test
    fun expressWidgetPlatformKeysMatchRegisteredPlatforms() {
        val keys = listOf("PDD", "TAOBAO", "JD", "SF")
        val found = keys.map { k -> Platform.entries.firstOrNull { it.name == k } }
        assertTrue(found.all { it != null && it.enabled })
        assertEquals(listOf("拼多多", "淘宝", "京东", "顺丰"), found.map { it!!.label })
    }

    @Test
    fun featureMenuReplacesParcelWithExpressAndAddsUJing() {
        assertTrue(FeaturePrefs.EXPRESS in FeaturePrefs.toggleable)
        assertTrue(FeaturePrefs.UJING in FeaturePrefs.toggleable)
        assertFalse("parcel" in FeaturePrefs.toggleable)
        assertEquals("express", FeaturePrefs.EXPRESS)
        assertEquals("ujing", FeaturePrefs.UJING)
    }

    @Test
    fun washerOrderIdParsedFromObjectStringOrNumber() {
        assertEquals("123", parseWasherOrderId(JSONObject().put("orderId", "123")))
        assertEquals("456", parseWasherOrderId(JSONObject().put("id", 456)))
        assertEquals("789", parseWasherOrderId("789"))
        assertEquals("321", parseWasherOrderId(321))
        assertEquals("", parseWasherOrderId(null))
    }

    @Test
    fun washerPayMethodPrefersTicketBalanceWhenEnough() {
        assertEquals("ticket", defaultWasherPayMethod(500, 400))
        assertEquals("alipay", defaultWasherPayMethod(200, 400))
        assertEquals("alipay", defaultWasherPayMethod(0, 0))
        assertEquals("ticket", defaultWasherPayMethod(100, null))
    }
}
