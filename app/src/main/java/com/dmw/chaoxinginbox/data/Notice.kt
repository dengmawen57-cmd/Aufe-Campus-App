package com.dmw.chaoxinginbox.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 收件箱中的一条通知，字段与 PC 版 li.dataBody_item 一一对应。
 *
 * v1.14.3：新增截止时间。列表 DOM 里没有结束时间，需要逐条请求详情接口
 * `getNoticeDetail`，解析 `msg.content` 正文里的「结束时间 / 截止时间」。
 * 注意 `msg.completeTime` / `sendTime` 是**发送时间**，不是作业截止时间，不能混用。
 */
data class Notice(
    val id: String,
    val title: String,
    val time: String,
    val sender: String,
    val receiverText: String,
    val unread: Boolean,
    val detailUrl: String,
    /** 截止时间（epoch 毫秒，已按北京时间换算）；null = 该通知没有截止时间 */
    val deadlineMs: Long? = null,
    /** 正文里解析出的原始截止时间文本，接口没给时间戳时兜底展示 */
    val deadlineRaw: String = ""
) {
    /** data-url 是 /pc/notice/.../detail?sendTag=0 形式的相对地址，补齐 host 即可直接打开 */
    val absoluteDetailUrl: String
        get() = if (detailUrl.startsWith("http", ignoreCase = true)) detailUrl
        else SessionManager.NOTICE_HOST + detailUrl

    /** 形如 "From：李明阳 Read：273/291"，提取阅读人数 */
    val readCount: String?
        get() = Regex("""Read[：:]\s*(\d+\s*/\s*\d+)""").find(receiverText)?.groupValues?.get(1)

    /** 倒计时；没有截止时间返回 null */
    fun remaining(now: Long = System.currentTimeMillis()): Deadline.Remain? =
        Deadline.of(deadlineMs, now)

    /** 去重键：「加载更多」时 JS 回传整页列表，靠这个把已存在的条目排掉 */
    val key: String
        get() = id.ifBlank { "$title|$time" }

    /** 「11-20 23:59」；接口没给可解析的时间戳时退回正文原文 */
    fun deadlineAtText(): String = Deadline.atText(deadlineMs).ifBlank { deadlineRaw }

    /**
     * JS 一次采集的结果。v1.16.5 起 `COLLECT_AND_REPORT` 回传的是
     * `{items, hasMore, total}`，把「还有没有下一页」和列表一起带回来。
     */
    data class Page(
        val notices: List<Notice>,
        /** 页面底部还有「加载更多」→ 服务端还有下一页 */
        val hasMore: Boolean,
        /** DOM 里累计的 li 条数（含之前翻出来的页），用来判断翻页有没有真的长出东西 */
        val total: Int
    )

    companion object {
        fun parse(json: String): List<Notice> {
            if (json.isBlank() || json == "null") return emptyList()
            val s = json.trim()
            // 新格式是对象，老格式是数组；两种都认，免得哪天 JS 没更新就整页空白
            if (s.startsWith("{")) {
                val o = JSONObject(s)
                return parseArray(o.optJSONArray("items"))
            }
            return parseArray(JSONArray(s))
        }

        /**
         * 解析一次采集结果。数组格式视为「最后一页」（hasMore=false），
         * 交给上层按「到底了」处理。
         */
        fun parsePage(json: String): Page {
            val s = json.trim()
            if (!s.startsWith("{")) {
                val list = parse(s)
                return Page(list, false, list.size)
            }
            val o = JSONObject(s)
            return Page(
                notices = parseArray(o.optJSONArray("items")),
                hasMore = o.optInt("hasMore", 0) == 1,
                total = o.optInt("total", 0)
            )
        }

        private fun parseArray(arr: JSONArray?): List<Notice> {
            if (arr == null) return emptyList()
            val out = ArrayList<Notice>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val dm = o.optLong("deadlineMs", 0L)
                out.add(
                    Notice(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        time = o.optString("time"),
                        sender = o.optString("sender"),
                        receiverText = o.optString("receiverText"),
                        unread = o.optBoolean("unread", false),
                        detailUrl = o.optString("detailUrl"),
                        deadlineMs = if (dm > 0L) dm else null,
                        deadlineRaw = o.optString("deadlineRaw", "")
                    )
                )
            }
            return out
        }
    }
}
