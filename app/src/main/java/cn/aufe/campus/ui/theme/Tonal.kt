package cn.aufe.campus.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/**
 * 色调引擎（移植自第二课堂 App 的 M3E 配色体系）。
 *
 * 思路：不给每套主题手写十几个色值，而是只给「一个色相 + 一个彩度」，
 * 由 [tonal] 生成整套 M3 色调表（primary / container / surface 各层级 / outline）。
 * 好处：
 * 1. 12 套主题只要维护 12 对数字，改色不会漏掉某个槽位；
 * 2. 深色模式自动正确 —— 不用再拿 lerp 硬推，mixing 出来的暗色经常「糊成一片」；
 * 3. 容器层级（surfaceContainerLow → Highest）是同一色相下的明度阶梯，
 *    卡片「浮起来」的感觉自然就有，不需要靠阴影。
 */
internal fun tonal(hue: Float, chroma: Float, tone: Int): Color {
    val l = (tone / 100f).coerceIn(0f, 1f)
    // 饱和度随明度收敛：越靠近两端越灰，否则 tone 90 的容器色艳得刺眼
    val damp = when {
        tone >= 96 -> 0.34f
        tone >= 88 -> 0.72f
        tone >= 70 -> 0.90f
        tone >= 45 -> 1f
        tone >= 26 -> 0.95f
        tone >= 12 -> 0.86f
        else -> 0.78f
    }
    return hsl(hue, (chroma / 100f * damp).coerceIn(0f, 1f), l)
}

private fun hsl(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = (((h % 360f) + 360f) % 360f) / 60f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r1, g1, b1) = when (hp.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return Color(r1 + m, g1 + m, b1 + m)
}

/**
 * 由「色相 + 彩度」生成完整 ColorScheme。
 *
 * [translucent] 用于「用户设了背景图」的场景：只把最底层的 background / surface
 * 调成半透明，让背景图透上来；容器层级保持不透明，卡片才不会被底图糊掉。
 */
internal fun schemeFor(palette: ThemePalette, dark: Boolean, translucent: Boolean = false): ColorScheme {
    val h = palette.hue
    val c = palette.chroma
    // 二级色近中性、三级色是反差色，避免整屏一个味道
    val h2 = h + 6f
    val c2 = (c * 0.42f).coerceAtMost(16f)
    val h3 = h + 58f
    val c3 = (c * 0.78f).coerceAtMost(26f)
    val hN = h + 4f
    val hV = h + 5f

    fun p(t: Int) = tonal(h, c, t)
    fun s(t: Int) = tonal(h2, c2, t)
    fun te(t: Int) = tonal(h3, c3, t)
    fun n(t: Int) = tonal(hN, 5f, t)
    fun nv(t: Int) = tonal(hV, 9f, t)
    fun e(t: Int) = tonal(10f, 78f, t)

    return if (dark) {
        darkColorScheme(
            primary = p(80), onPrimary = p(20), primaryContainer = p(30), onPrimaryContainer = p(92),
            inversePrimary = p(42),
            secondary = s(80), onSecondary = s(20), secondaryContainer = s(30), onSecondaryContainer = s(90),
            tertiary = te(80), onTertiary = te(20), tertiaryContainer = te(30), onTertiaryContainer = te(90),
            error = e(80), onError = e(20), errorContainer = e(30), onErrorContainer = e(90),
            background = if (translucent) n(8).copy(alpha = 0.42f) else n(6),
            onBackground = n(92),
            surface = if (translucent) n(10).copy(alpha = 0.80f) else n(6),
            onSurface = n(92),
            surfaceVariant = nv(30), onSurfaceVariant = nv(80),
            surfaceDim = n(4), surfaceBright = n(24),
            surfaceContainerLowest = n(3), surfaceContainerLow = n(9),
            surfaceContainer = n(12), surfaceContainerHigh = n(16), surfaceContainerHighest = n(21),
            outline = nv(60), outlineVariant = nv(30),
            inverseSurface = n(92), inverseOnSurface = n(20),
            scrim = Color.Black
        )
    } else {
        lightColorScheme(
            primary = p(40), onPrimary = p(100), primaryContainer = p(90), onPrimaryContainer = p(10),
            inversePrimary = p(80),
            secondary = s(40), onSecondary = s(100), secondaryContainer = s(90), onSecondaryContainer = s(10),
            tertiary = te(40), onTertiary = te(100), tertiaryContainer = te(90), onTertiaryContainer = te(10),
            error = e(40), onError = e(100), errorContainer = e(90), onErrorContainer = e(10),
            background = if (translucent) n(96).copy(alpha = 0.30f) else n(96),
            onBackground = n(12),
            surface = if (translucent) n(100).copy(alpha = 0.86f) else n(100),
            onSurface = n(12),
            surfaceVariant = nv(92), onSurfaceVariant = nv(32),
            surfaceDim = n(90), surfaceBright = n(100),
            surfaceContainerLowest = n(100), surfaceContainerLow = n(100),
            surfaceContainer = n(97), surfaceContainerHigh = n(93), surfaceContainerHighest = n(90),
            outline = nv(52), outlineVariant = nv(84),
            inverseSurface = n(20), inverseOnSurface = n(95),
            scrim = Color.Black
        )
    }
}
