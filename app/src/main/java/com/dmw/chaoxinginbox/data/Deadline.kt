package com.dmw.chaoxinginbox.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 任务点截止时间与倒计时（v1.14.2）。
 *
 * 口径参照 ChaoxingInbox v1.3.0 给通知做的那套：
 * - 不足 24 小时算「紧急」，不足 3 天算「临近」，其余「正常」，过期单独一档；
 * - 文案只保留两个量级（「剩 2 天 3 小时」而不是「剩 2 天 3 小时 17 分」），
 *   课表页/明细里一行放得下。
 *
 * 时区一律按北京时间（GMT+8）解释和展示：学习通返回的是本地时间文本，
 * 手机时区若是 UTC 会把"今晚 23:59 截止"算成第二天早上。
 */
object Deadline {

    /** 剩余时间；无截止时间返回 null */
    data class Remain(
        val days: Int,
        val hours: Int,
        val minutes: Int,
        val expired: Boolean,
        val millis: Long
    )

    /** 紧急程度：0 不足 24 小时，1 不足 3 天，2 正常，3 已过期 */
    enum class Level { URGENT, SOON, NORMAL, EXPIRED }

    private val DATE_FMT = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).apply {
        timeZone = TimeZone.getTimeZone("GMT+8")
    }

    private val FULL_FMT = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).apply {
        timeZone = TimeZone.getTimeZone("GMT+8")
    }

    fun of(deadlineMs: Long?, now: Long = System.currentTimeMillis()): Remain? {
        val d = deadlineMs ?: return null
        if (d <= 0L) return null
        val diff = d - now
        if (diff <= 0L) return Remain(0, 0, 0, true, 0L)
        val totalMin = diff / 60_000L
        return Remain(
            days = (totalMin / 1440).toInt(),
            hours = ((totalMin % 1440) / 60).toInt(),
            minutes = (totalMin % 60).toInt(),
            expired = false,
            millis = diff
        )
    }

    fun level(r: Remain): Level = when {
        r.expired -> Level.EXPIRED
        r.millis < 24L * 3600_000L -> Level.URGENT
        r.millis < 3L * 24 * 3600_000L -> Level.SOON
        else -> Level.NORMAL
    }

    /**
     * 徽标文案：「已截止」「剩 2 天 3 小时」「剩 5 小时」「剩 12 分钟」「即将截止」。
     *
     * [prefix] 可换成「剩余」（通知列表用），任务点用默认的「剩」更紧凑。
     */
    fun remainText(r: Remain?, prefix: String = "剩"): String {
        if (r == null) return ""
        if (r.expired) return "已截止"
        return when {
            r.days > 0 && r.hours > 0 -> "$prefix ${r.days} 天 ${r.hours} 小时"
            r.days > 0 -> "$prefix ${r.days} 天"
            r.hours > 0 -> "$prefix ${r.hours} 小时"
            r.minutes > 0 -> "$prefix ${r.minutes} 分钟"
            else -> "即将截止"
        }
    }

    /** 紧凑版，给窄处用：「2天3小时」「5小时」「12分钟」 */
    fun compactText(r: Remain?): String {
        if (r == null) return ""
        if (r.expired) return "已截止"
        return when {
            r.days > 0 && r.hours > 0 -> "${r.days}天${r.hours}小时"
            r.days > 0 -> "${r.days}天"
            r.hours > 0 -> "${r.hours}小时"
            r.minutes > 0 -> "${r.minutes}分钟"
            else -> "即将截止"
        }
    }

    fun atText(deadlineMs: Long?): String = deadlineMs?.let { DATE_FMT.format(Date(it)) }.orEmpty()

    fun fullText(deadlineMs: Long?): String = deadlineMs?.let { FULL_FMT.format(Date(it)) }.orEmpty()

    /**
     * 解析学习通页面上的时间文本为 epoch 毫秒（按北京时间）。
     *
     * 支持 `2026-11-20 23:59`、`2026/11/20 23:59`、`2026年11月20日 23:59`，
     * 以及只有日期没有时间的写法（按当天 23:59 处理，宁可多给几分钟也不提前判死）。
     */
    fun parseText(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        val m = Regex(
            "(\\d{4})\\s*[-/年.]\\s*(\\d{1,2})\\s*[-/月.]\\s*(\\d{1,2})\\s*日?" +
                "(?:\\s*(\\d{1,2})\\s*[:：]\\s*(\\d{2}))?"
        ).find(s) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        if (mo !in 1..12 || d !in 1..31) return null
        val h = m.groupValues[4].toIntOrNull() ?: 23
        val mi = m.groupValues[5].toIntOrNull() ?: 59
        if (h !in 0..23 || mi !in 0..59) return null
        return runCatching {
            val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("GMT+8"), Locale.CHINA)
            cal.clear()
            cal.set(y, mo - 1, d, h, mi, 0)
            cal.timeInMillis
        }.getOrNull()
    }
}
