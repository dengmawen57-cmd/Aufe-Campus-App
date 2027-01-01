package cn.aufe.campus.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 课表数据源（v1.14.0）。
 *
 * 学校有两份课表：
 * - **教务系统**（本科综合教务，`yxkclist`）—— 学分/课程性质/考试方式齐全，是原来唯一的来源；
 * - **学习通**（超星，`kb.chaoxing.com/pc/curriculum/getMyLessons`）—— 只有课程名、教师、
 *   教室、节次、周次，但这才是**老师实际排课用的那份**，调课、停课、临时加课常常只在这里更新。
 *
 * 两份的周次口径一致（都是教学周），所以只切数据、不动 [cn.aufe.campus.util.WeekProvider]，
 * 周次推算仍然全校统一。
 *
 * 桌面小卡片和上课提醒都从 [cn.aufe.campus.widget.WidgetDataStore.load] 取数据，
 * 那里按这个偏好挑对应的一份缓存，因此切换后三处（课表格子 / 小卡片 / 提醒）自动一致。
 */
object ScheduleSourcePrefs {

    const val PREFS = "aufe_schedule_source"
    private const val KEY_SOURCE = "source"

    /** 教务系统（默认） */
    const val SOURCE_JW = "jw"

    /** 学习通（超星） */
    const val SOURCE_CHX = "chaoxing"

    /** 变更信号：写入后 +1，页面靠它触发重组 */
    val version = MutableStateFlow(0)

    fun source(context: Context): String {
        val v = sp(context).getString(KEY_SOURCE, SOURCE_JW).orEmpty()
        return if (v == SOURCE_CHX) SOURCE_CHX else SOURCE_JW
    }

    fun isChaoxing(context: Context): Boolean = source(context) == SOURCE_CHX

    fun setSource(context: Context, source: String) {
        val v = if (source == SOURCE_CHX) SOURCE_CHX else SOURCE_JW
        sp(context).edit().putString(KEY_SOURCE, v).apply()
        version.value += 1
    }

    /** 界面上显示的名字 */
    fun label(context: Context): String =
        if (isChaoxing(context)) "学习通课表" else "教务系统课表"

    private fun sp(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
