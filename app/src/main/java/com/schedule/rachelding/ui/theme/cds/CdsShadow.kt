package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.IsDark

/**
 * CDS 阴影与发丝边。
 *
 * ── 双层阴影（原版的关键做法）────────────────────────────────────
 * 不是说「一层大阴影」，而是**近场硬边 + 远场弥散**两层叠加：
 *   shadow-md: 0 2px 4px 7%  +  0 6px 16px 8%
 * 近场给边界，远场给体积。只有一层时，要么发虚要么发脏。
 *
 * ── 暗色补偿 ────────────────────────────────────────────────────
 * 暗色下把 shadow-color 从 8% 提到 24%。
 * 因为黑底上黑阴影几乎不可见，不提就完全失去层次。
 */
object CdsShadow {

    /** 暗色下阴影强度的补偿系数 */
    private val darkBoost: Float get() = if (IsDark) 0.24f else 0.08f

    /**
     * 小阴影：0 1px 2px 6% + 0 2px 8px
     * 用于按钮、输入框这类贴身控件。
     */
    fun sm(shape: Shape = RoundedCornerShape(CdsRadius.lg)): Modifier =
        Modifier.shadow(
            elevation = com.schedule.rachelding.ui.theme.StylePreference.pick(2.dp, 1.dp, 4.dp, 4.dp),
            shape = shape,
            ambientColor = Color.Black.copy(alpha = darkBoost * 0.6f),
            spotColor = Color.Black.copy(alpha = darkBoost),
        )

    /**
     * 中阴影：0 2px 4px 7% + 0 6px 16px
     * 用于卡片、悬浮按钮。
     */
    fun md(shape: Shape = RoundedCornerShape(CdsRadius.panel)): Modifier =
        Modifier.shadow(
            elevation = com.schedule.rachelding.ui.theme.StylePreference.pick(6.dp, 2.dp, 10.dp, 10.dp),
            shape = shape,
            ambientColor = Color.Black.copy(alpha = darkBoost * 0.7f),
            spotColor = Color.Black.copy(alpha = darkBoost),
        )

    /**
     * 大阴影：0 4px 8px 8% + 0 12px 28px -2px
     * 用于面板、抽屉。
     */
    fun lg(shape: Shape = RoundedCornerShape(CdsRadius.xl)): Modifier =
        Modifier.shadow(
            elevation = com.schedule.rachelding.ui.theme.StylePreference.pick(12.dp, 6.dp, 16.dp, 16.dp),
            shape = shape,
            ambientColor = Color.Black.copy(alpha = darkBoost * 0.8f),
            spotColor = Color.Black.copy(alpha = darkBoost),
        )

    /**
     * 弹层阴影：0 8px 24px 12% + 0 2px 6px 8%
     * 用于 popover、菜单、对话框。
     */
    fun popover(shape: Shape = RoundedCornerShape(CdsRadius.xxl)): Modifier =
        Modifier.shadow(
            elevation = com.schedule.rachelding.ui.theme.StylePreference.pick(24.dp, 16.dp, 28.dp, 28.dp),
            shape = shape,
            ambientColor = Color.Black.copy(alpha = darkBoost * 1.2f),
            spotColor = Color.Black.copy(alpha = darkBoost * 1.5f),
        )

    /**
     * 面板阴影：0 0 0 1px border + 小阴影（原版 panel-shadow）
     * 边框代替阴影定边界，视觉上更「薄」。
     */
    fun panel(shape: Shape = RoundedCornerShape(CdsRadius.panel)): Modifier = Modifier
}

/**
 * 发丝边：高分屏上 1dp 太粗，用 0.5dp 补偿。
 *
 * 原版 ring-hairline 是 1px（CSS 物理像素），
 * 在 3x 屏上等于 0.33dp，所以这里取 0.5dp 近似。
 */
fun Modifier.hairlineBorder(
    shape: Shape = RoundedCornerShape(CdsRadius.lg),
    color: Color = CdsBorder.hairline,
    width: Dp = 0.5.dp,
): Modifier = composed {
    border(width, color, shape)
}
