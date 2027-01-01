package cn.aufe.campus

import cn.aufe.campus.zx.SseParser
import cn.aufe.campus.zx.ZxApi
import cn.aufe.campus.zx.ZxIds
import cn.aufe.campus.zx.ZxPrefs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 小智逻辑层单测（v1.16.0）。
 *
 * 只测不依赖 Android 的部分：SSE 帧解析、请求体组装、shareId 提取、ID 格式。
 * 这三样是"发了消息却什么都不显示 / 报登录错"的高发地带，先在这里钉死。
 */
class ZhixinTest {

    // ---------------------------------------------------------------- SSE

    @Test
    fun `answer 帧被解析成增量文本`() {
        val got = StringBuilder()
        val events = mutableListOf<String>()
        val p = SseParser { ev, data -> events.add(ev); if (ev == "answer") got.append(extract(data)) }

        p.feed("event: answer")
        p.feed("""data: {"choices":[{"delta":{"content":"你"}}]}""")
        p.feed("")
        p.feed("event: answer")
        p.feed("""data: {"choices":[{"delta":{"content":"好"}}]}""")
        p.feed("")

        assertEquals("你好", got.toString())
        assertEquals(2, events.size)
    }

    @Test
    fun `心跳注释被忽略且不产生事件`() {
        var count = 0
        val p = SseParser { _, _ -> count++ }
        p.feed(": keep-alive")
        p.feed("")
        assertEquals(0, count)
    }

    @Test
    fun `多行 data 会被合并`() {
        var payload = ""
        val p = SseParser { _, data -> payload = data }
        p.feed("event: answer")
        p.feed("data: {\"a\":1,")
        p.feed("data: \"b\":2}")
        p.feed("")
        assertEquals("{\"a\":1,\n\"b\":2}", payload)
    }

    @Test
    fun `DONE 终止符让调用方停止读取`() {
        val p = SseParser { _, _ -> }
        assertFalse(p.feed("data: [DONE]"))
    }

    @Test
    fun `流结束补齐最后一个未以空行收尾的事件`() {
        var payload = ""
        val p = SseParser { _, data -> payload = data }
        p.feed("event: answer")
        p.feed("data: {\"x\":1}")
        p.end()
        assertEquals("{\"x\":1}", payload)
    }

    // ---------------------------------------------------------------- 请求体

    @Test
    fun `请求体字段与网页端一致`() {
        val body = ZxApi.buildPayload(
            chatId = "c".repeat(24),
            history = listOf("user" to "第一问", "assistant" to "第一答"),
            prompt = "第二问",
            shareId = "SHARE",
            uid = "shareChat-1-abc"
        )

        assertEquals(true, body.getBoolean("detail"))
        assertEquals(true, body.getBoolean("stream"))
        assertEquals("SHARE", body.getString("shareId"))
        assertEquals("shareChat-1-abc", body.getString("outLinkUid"))
        assertTrue(body.has("responseChatItemId"))
        assertTrue(body.getJSONObject("variables").has("cTime"))

        val msgs = body.getJSONArray("messages")
        // 历史 2 条 + 本轮提问 1 条
        assertEquals(3, msgs.length())
        val last = msgs.getJSONObject(2)
        assertEquals("user", last.getString("role"))
        assertEquals("第二问", last.getString("content"))
        assertEquals(24, last.getString("dataId").length)
        assertEquals(false, last.getBoolean("hideInUI"))
    }

    // ---------------------------------------------------------------- shareId

    @Test
    fun `整条分享链接能抽出 shareId`() {
        val url = "https://acxz.aufe.edu.cn:8080/chat/share?shareId=t69YXaoP17kyVtkotMPCj7CU"
        assertEquals("t69YXaoP17kyVtkotMPCj7CU", ZxPrefs.normalizeShareId(url))
    }

    @Test
    fun `shareId 后面带其它参数也能截干净`() {
        assertEquals(
            "abc123",
            ZxPrefs.normalizeShareId("x?shareId=abc123&from=timeline#frag")
        )
    }

    @Test
    fun `纯 shareId 原样保留`() {
        assertEquals("pQAptaIF7q6jvqzuG9o3Ni37", ZxPrefs.normalizeShareId("  pQAptaIF7q6jvqzuG9o3Ni37 "))
    }

    // ---------------------------------------------------------------- ID

    @Test
    fun `访客标识格式与网页端相同`() {
        val uid = ZxIds.newUid()
        assertTrue("格式不符：$uid", uid.matches(Regex("shareChat-\\d{13}-.{24}")))
    }

    @Test
    fun `chatId 是 24 位且只含安全字符`() {
        val id = ZxIds.nano(24)
        assertEquals(24, id.length)
        assertTrue(id.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    /** 从 answer 帧里取正文字段，和服务端下发的结构保持一致 */
    private fun extract(data: String): String {
        val o = JSONObject(data)
        return o.getJSONArray("choices").getJSONObject(0)
            .getJSONObject("delta").optString("content")
    }
}
