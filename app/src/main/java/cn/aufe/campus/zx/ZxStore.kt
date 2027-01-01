package cn.aufe.campus.zx

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val ZX_ROLE_USER = "user"
const val ZX_ROLE_AI = "assistant"

/** 一条消息。纯数据，不依赖 Compose —— 界面用不可变副本驱动重组 */
data class ZxMsg(
    val id: String = ZxIds.nano(10),
    val role: String = ZX_ROLE_USER,
    val text: String = "",
    val ts: Long = System.currentTimeMillis(),
    val error: String? = null
) {
    val isUser: Boolean get() = role == ZX_ROLE_USER
}

/** 一个会话：小智的 `chatId` 就是这里的 [id]，同一会话的多轮提问靠它串起来 */
data class ZxChat(
    val id: String = ZxIds.nano(24),
    val title: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val msgs: List<ZxMsg> = emptyList()
) {
    val displayTitle: String
        get() = title.ifBlank {
            msgs.firstOrNull { it.isUser }?.text?.replace('\n', ' ')?.take(18) ?: "新对话"
        }

    val preview: String
        get() = msgs.lastOrNull { it.text.isNotBlank() }?.text?.replace('\n', ' ')?.take(42).orEmpty()
}

/**
 * 会话本地存储（v1.16.0）。
 *
 * 聊天记录只落在本机私有目录，不上传任何第三方；[MAX_CHATS] 上限是为了防止
 * 文件无限增长 —— 纯文本量很小，60 条对话也就几十 KB。
 */
object ZxStore {

    private const val FILE_NAME = "zhixin_sessions.json"
    private const val MAX_CHATS = 60

    private val lock = Any()
    private var loaded = false

    private val _chats = mutableListOf<ZxChat>()
    val chats: List<ZxChat> get() = synchronized(lock) { _chats.toList() }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun ensure(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            load(context)
            loaded = true
        }
    }

    private fun load(context: Context) {
        val f = file(context)
        if (!f.exists()) return
        runCatching {
            val root = JSONObject(f.readText())
            val arr = root.optJSONArray("chats") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                val msgs = mutableListOf<ZxMsg>()
                val ma = o.optJSONArray("msgs") ?: JSONArray()
                for (j in 0 until ma.length()) {
                    val m = ma.optJSONObject(j) ?: continue
                    msgs.add(
                        ZxMsg(
                            role = m.optString("r", ZX_ROLE_USER),
                            text = m.optString("t", ""),
                            ts = m.optLong("ts", 0L),
                            error = if (m.has("e")) m.optString("e") else null
                        )
                    )
                }
                _chats.add(
                    ZxChat(
                        id = id,
                        title = o.optString("title"),
                        updatedAt = o.optLong("ts", 0L),
                        msgs = msgs
                    )
                )
            }
            _chats.sortByDescending { it.updatedAt }
        }
    }

    /** 只保留有内容的会话，按时间倒序，最多 [MAX_CHATS] 条 */
    fun save(context: Context, list: List<ZxChat>) {
        synchronized(lock) {
            val kept = list.filter { it.msgs.isNotEmpty() }
                .sortedByDescending { it.updatedAt }
                .take(MAX_CHATS)
            _chats.clear()
            _chats.addAll(kept)
            loaded = true
            runCatching {
                val arr = JSONArray()
                kept.forEach { c ->
                    val o = JSONObject()
                        .put("id", c.id)
                        .put("title", c.title)
                        .put("ts", c.updatedAt)
                    val ma = JSONArray()
                    c.msgs.forEach { m ->
                        val mo = JSONObject()
                            .put("r", m.role)
                            .put("t", m.text)
                            .put("ts", m.ts)
                        m.error?.let { mo.put("e", it) }
                        ma.put(mo)
                    }
                    o.put("msgs", ma)
                    arr.put(o)
                }
                file(context).writeText(JSONObject().put("chats", arr).toString())
            }
        }
    }

    fun loadAll(context: Context): List<ZxChat> {
        ensure(context)
        return chats
    }

    fun clear(context: Context) {
        synchronized(lock) {
            _chats.clear()
            loaded = true
            runCatching { file(context).delete() }
        }
    }
}
