package cn.aufe.campus.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 布局偏好：选课中心横屏分屏开关（v1.28.0）。
 *
 * 横屏时把选课中心左右分成两半：左边继续选课/开课查询，右边同步显示「我的培养方案」，
 * 方便一边看开课容量一边对照自己还缺哪些课。
 *
 * 和 [FeaturePrefs] 分开：那边管的是「功能入口显不显示」，
 * 这里是纯布局开关，不参与界面自定义的隐藏计数，也不该被「恢复默认」清掉。
 */
object SplitScreenPrefs {

    const val PREFS = "aufe_layout"
    private const val KEY_SPLIT_SCREEN = "split_screen_enabled"
    private const val KEY_SPLIT_PANE = "split_pane"

    /** 默认开启：用户要求的核心交互，装上新版横屏就能用；不想要可在设置里关 */
    const val DEFAULT_ENABLED = true

    /** 分屏右侧显示「我的培养方案」 */
    const val PANE_PLAN = "plan"
    /** 分屏右侧显示「开课查询」 */
    const val PANE_QUERY = "query"
    const val DEFAULT_PANE = PANE_PLAN

    /** 写入后 +1，Compose 收集它即时重组 */
    val version = MutableStateFlow(0)

    fun isEnabled(context: Context): Boolean =
        sp(context).getBoolean(KEY_SPLIT_SCREEN, DEFAULT_ENABLED)

    fun setEnabled(context: Context, enabled: Boolean) {
        sp(context).edit().putBoolean(KEY_SPLIT_SCREEN, enabled).apply()
        version.value += 1
    }

    /** 分屏另一半显示什么：培养方案 / 开课查询 */
    fun pane(context: Context): String {
        val raw = sp(context).getString(KEY_SPLIT_PANE, DEFAULT_PANE) ?: DEFAULT_PANE
        return if (raw == PANE_QUERY) PANE_QUERY else PANE_PLAN
    }

    fun setPane(context: Context, pane: String) {
        val normalized = if (pane == PANE_QUERY) PANE_QUERY else PANE_PLAN
        sp(context).edit().putString(KEY_SPLIT_PANE, normalized).apply()
        version.value += 1
    }

    /** 是否进入横屏左右分屏：开关打开且当前确实是横屏 */
    fun shouldSplit(context: Context, landscape: Boolean): Boolean =
        landscape && isEnabled(context)

    private fun sp(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
