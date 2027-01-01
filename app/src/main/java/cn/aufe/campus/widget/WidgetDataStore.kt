package cn.aufe.campus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import cn.aufe.campus.MainActivity
import cn.aufe.campus.data.local.ScheduleSourcePrefs
import cn.aufe.campus.data.model.SelectedCourse
import org.json.JSONArray
import org.json.JSONObject

/**
 * 桌面小卡片数据存储：
 * - 课表加载成功后由 ViewModel 写入，供 ScheduleWidgetProvider 读取
 * - 课表变化 / 定时更新时广播刷新小卡片
 *
 * ## v1.14.0：两份课表分开存，读的时候按「课表数据源」挑一份
 *
 * 教务课表写在 [KEY_COURSES_JW]，学习通课表写在 [KEY_COURSES_CHX]，
 * [load] 只看 [ScheduleSourcePrefs] 当前选的是哪个。
 *
 * 这样做的原因：小卡片和上课提醒都只调 [load]，切换数据源时**不需要改它们的代码**，
 * 也不会出现"切回教务后小卡片还显示学习通那版"的错配；两份缓存同时保留，
 * 来回切换不用重新联网。
 */
object WidgetDataStore {

    private const val PREFS = "aufe_widget"

    /** 教务系统课表缓存（历史键名保持不变，升级后旧缓存继续可用） */
    private const val KEY_COURSES_JW = "courses_json"

    /** 学习通课表缓存（v1.14.0） */
    private const val KEY_COURSES_CHX = "courses_json_chx"
    private const val KEY_UPDATED_AT = "updated_at"
    private const val KEY_BALANCE = "ykt_balance"
    private const val KEY_BALANCE_AT = "ykt_balance_at"
    private const val KEY_BALANCE_ERR = "ykt_balance_err_at"

    data class WidgetSlot(
        val day: Int,
        val startSession: Int,
        val sessionCount: Int,
        val weekDesc: String,
        val place: String
    )

    data class WidgetCourse(
        val courseNo: String,
        val courseName: String,
        val credit: Double,
        val slots: List<WidgetSlot>,
        val teacher: String = ""
    )

    /** 教务系统课表加载成功后调用 */
    fun save(context: Context, courses: List<SelectedCourse>) = saveTo(context, KEY_COURSES_JW, courses)

    /** 学习通课表抓取成功后调用（v1.14.0） */
    fun saveChaoxing(context: Context, courses: List<SelectedCourse>) =
        saveTo(context, KEY_COURSES_CHX, courses)

    private fun saveTo(context: Context, key: String, courses: List<SelectedCourse>) {
        val arr = JSONArray()
        courses.forEach { c ->
            val o = JSONObject()
            o.put("courseNo", c.courseNo)
            o.put("courseName", c.courseName)
            o.put("credit", c.credit)
            o.put("teacher", c.teacher)
            val slots = JSONArray()
            c.slots.forEach { s ->
                val so = JSONObject()
                so.put("day", s.day)
                so.put("startSession", s.startSession)
                so.put("sessionCount", s.sessionCount)
                so.put("weekDesc", s.weekDesc)
                so.put("place", s.placeText)
                slots.put(so)
            }
            o.put("slots", slots)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key, arr.toString())
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * 读当前数据源的课表缓存。
     *
     * 切到学习通但还没成功抓过一次时返回空 —— 小卡片会显示「先打开 App 同步」，
     * 而不是偷偷拿教务那版顶上（两份课表的调课情况可能不一样，混用会误事）。
     */
    fun load(context: Context): List<WidgetCourse> =
        loadFrom(context, if (ScheduleSourcePrefs.isChaoxing(context)) KEY_COURSES_CHX else KEY_COURSES_JW)

    /** 某一份缓存在不在（设置页用来提示"还没同步过"） */
    fun hasChaoxingCache(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_COURSES_CHX, null).orEmpty().length > 2

    private fun loadFrom(context: Context, key: String): List<WidgetCourse> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<WidgetCourse>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val slots = mutableListOf<WidgetSlot>()
                val sa = o.optJSONArray("slots") ?: JSONArray()
                for (j in 0 until sa.length()) {
                    val so = sa.optJSONObject(j) ?: continue
                    slots.add(
                        WidgetSlot(
                            day = so.optInt("day"),
                            startSession = so.optInt("startSession"),
                            sessionCount = so.optInt("sessionCount", 1),
                            weekDesc = so.optString("weekDesc"),
                            place = so.optString("place")
                        )
                    )
                }
                result.add(
                    WidgetCourse(
                        courseNo = o.optString("courseNo"),
                        courseName = o.optString("courseName"),
                        credit = o.optDouble("credit"),
                        slots = slots,
                        teacher = o.optString("teacher")
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---------- 一卡通余额（供余额桌面小卡片使用） ----------

    /** 保存余额及更新时间 */
    fun saveBalance(context: Context, balance: Double) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_BALANCE, balance.toFloat())
            .putLong(KEY_BALANCE_AT, System.currentTimeMillis())
            .apply()
    }

    /** 读取缓存余额：返回 (余额, 更新时间戳)，无缓存时余额为 null */
    fun loadBalance(context: Context): Pair<Double?, Long> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_BALANCE)) return null to 0L
        return prefs.getFloat(KEY_BALANCE, 0f).toDouble() to prefs.getLong(KEY_BALANCE_AT, 0L)
    }

    /**
     * 记一次"刷新失败"的时间戳（v1.9.1）。
     *
     * 为什么需要它：以前小卡片刷新失败是全静默的 —— 用户反复点「刷新」，
     * 界面一点变化都没有，看起来就是"按钮坏了"。现在失败会写一个时间戳，
     * 卡片上会显示「刷新失败 · 点重试」，至少让用户知道是网络/会话问题。
     */
    fun markBalanceError(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_BALANCE_ERR, System.currentTimeMillis())
            .apply()
    }

    /** 最近一次刷新失败的时间戳（0 表示没有失败记录） */
    fun balanceErrorAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_BALANCE_ERR, 0L)

    /** 清除失败标记（刷新成功后调用） */
    fun clearBalanceError(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_BALANCE_ERR)
            .apply()
    }

    /**
     * 缓存余额是否需要重新拉取。
     * 判定：无缓存，或缓存已超过 [STALE_MS]（默认 30 分钟，与小卡片更新周期一致）。
     * 这样即使余额缓存非空但很久没更新（长时间未登录），小卡片也会主动刷新。
     */
    fun isBalanceStale(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val (balance, at) = loadBalance(context)
        if (balance == null || at <= 0L) return true
        return now - at > STALE_MS
    }

    /** 余额缓存有效期（毫秒） */
    private const val STALE_MS = 30 * 60 * 1000L

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_COURSES_JW)
            .remove(KEY_COURSES_CHX)
            .remove(KEY_BALANCE)
            .remove(KEY_BALANCE_AT)
            .apply()
        // 背景位图缓存（v1.9.6）也一起清掉：切号后不该再留着上一张图
        ScheduleWidgetSync.cancelPending()
        WidgetBitmap.clearCache()
    }

    /** 刷新课表小组件（Glance：今日课程 + 一周课表） */
    fun refreshWidgets(context: Context) = ScheduleWidgetSync.requestUpdate(context)

    /** 广播通知一卡通余额小卡片刷新 */
    fun refreshYktWidgets(context: Context) = broadcast(context, YktWidgetProvider::class.java)

    /** 刷新全部小卡片 */
    fun refreshAll(context: Context) {
        refreshWidgets(context)
        refreshYktWidgets(context)
    }

    private fun broadcast(context: Context, provider: Class<*>) {
        val ids = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, provider))
        if (ids.isEmpty()) return
        val intent = Intent(context, provider).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        context.sendBroadcast(intent)
    }

    /** 点击小卡片打开 App 的 Intent */
    fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
