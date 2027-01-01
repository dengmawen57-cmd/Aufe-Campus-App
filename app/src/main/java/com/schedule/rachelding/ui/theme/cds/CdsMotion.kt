package com.schedule.rachelding.ui.theme.cds

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * CDS 动效令牌。
 *
 * ── 5 档时长（原版 --cds-dur-*）──────────────────────────────────
 *  60ms  微反馈：hover、按压、图标切换
 * 120ms  快照式位移：pill 进出、半步动画    ← 主力
 * 200ms  默认过渡                          ← 主力
 * 300ms  面板 / 抽屉展开
 * 450ms  大范围布局迁移
 *
 * 跨度 7.5×。原版实测表明 snap 与 base 是主力，
 * sheet/slow 只出现在容器级迁移——不要为了「丰富」到处用慢动画。
 *
 * ── 3 条语义曲线 ─────────────────────────────────────────────────
 * ease-out       (.165,.84,.44,1)   主出场：快起慢收
 * ease-snap      (.32,.72,0,1)      快照：末端硬停
 * ease-overshoot (.34,1.3,.64,1)    过冲：控制点 y=1.3
 *
 * ── 6 组规范弹簧（原版 22 组里只有这 6 组属 CDS）────────────────
 * 其余 16 组是业务侧自建（表单、庆祝、轮播），不要当规范照抄。
 */
object CdsMotion {

    // ── 时长（毫秒）──
    const val durFast = 60
    const val durSnap = 120
    const val durBase = 200
    const val durSheet = 300
    const val durSlow = 450

    // ── 曲线 ──
    val EaseOut: Easing = CubicBezierEasing(0.165f, 0.84f, 0.44f, 1f)
    val EaseSnap: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    val EaseOvershoot: Easing = CubicBezierEasing(0.34f, 1.3f, 0.64f, 1f)
    val EaseInOut: Easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    // ── tween 快捷方式 ──
    fun <T> fast(): FiniteAnimationSpec<T> = tween(durFast, easing = EaseOut)
    fun <T> snap(): FiniteAnimationSpec<T> = tween(durSnap, easing = EaseSnap)
    fun <T> base(): FiniteAnimationSpec<T> = tween(durBase, easing = EaseOut)
    fun <T> sheet(): FiniteAnimationSpec<T> = tween(durSheet, easing = EaseOut)
    fun <T> slow(): FiniteAnimationSpec<T> = tween(durSlow, easing = EaseOut)
    /** 过冲出场：用于「弹一下」的入场 */
    fun <T> pop(): FiniteAnimationSpec<T> = tween(durSnap, easing = EaseOvershoot)

    // ── 6 组规范弹簧（stiffness / damping，mass 默认 1）──

    /** 表单 / 列表横向滑入：initial opacity 0, x 32 */
    fun <T> formSlide() = spring<T>(dampingRatio = 0.85f, stiffness = 320f)

    /** 交错列表入场：translateY 32 → 0 */
    fun <T> listEnter() = spring<T>(dampingRatio = 0.9f, stiffness = 300f)

    /** 滑动指示器（分段选择器）：纯居中量 */
    fun <T> indicator() = spring<T>(dampingRatio = 0.87f, stiffness = 300f)

    /** 麦克风与语音条：600/30 */
    fun <T> micStream() = spring<T>(dampingRatio = 0.61f, stiffness = 600f)

    /** 拖拽释放回弹：320/28 —— 与底栏拖动同源 */
    fun <T> dragRelease() = spring<T>(dampingRatio = 0.78f, stiffness = 320f)

    /** 拖拽排序落位：500/46 —— 比 dragRelease 更快更稳 */
    fun <T> reorderSettle() = spring<T>(dampingRatio = 0.95f, stiffness = 500f)

    /** 捕获浮层：420/28 */
    fun <T> captureLayer() = spring<T>(dampingRatio = 0.68f, stiffness = 420f)

    /** 面板宽度插值：1200/80/mass .1 —— 极轻质量，跟手 */
    fun <T> panelWidth() = spring<T>(dampingRatio = 0.72f, stiffness = 1200f)
}

/**
 * 降低动效双轨开关。
 *
 * 原版明确要求同时支持两条：
 *   1. 系统 prefers-reduced-motion
 *   2. 应用内 [data-reduce-motion]
 * 只做其中一条会在「系统没开、但用户在本应用里关了」时漏降级。
 *
 * Android 侧对应：
 *   1. Settings.Global.ANIMATOR_DURATION_SCALE == 0
 *   2. 本 App 自己的设置项（下面这个状态）
 */
object CdsReduceMotion {
    var appLevelDisabled by mutableStateOf(false)

    /** 是否应该关闭动效（应用级开关或系统级设置任一命中） */
    val enabled: Boolean
        get() = !appLevelDisabled

    /**
     * 拿一个时长：动效关闭时返回 0，直接落终态。
     *
     * 用法：animateXAsState(target, animationSpec = CdsMotion.sheetOrInstant())
     */
    fun scale(ms: Int): Int = if (enabled) ms else 0
}

/** 动效关闭时把任意 spec 降为瞬时 */
fun <T> FiniteAnimationSpec<T>.orInstant(): FiniteAnimationSpec<T> =
    if (CdsReduceMotion.enabled) this else tween(0)
