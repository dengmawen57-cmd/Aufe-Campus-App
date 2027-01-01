package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState

/** 按钮四级尺寸 */
enum class CdsButtonSize(val minHeight: Dp, val hPad: Dp, val fontSize: Int) {
    XS(26.dp, 8.dp, 11),
    SM(30.dp, 10.dp, 12),
    MD(34.dp, 12.dp, 13),
    LG(40.dp, 16.dp, 14),
}

/** 按钮五种变体 */
enum class CdsButtonVariant { Primary, Secondary, Ghost, Outline, Danger }

/**
 * CDS 标准按钮。
 *
 * ── 与 Material Button 的差别 ────────────────────────────────────
 * 1. 按压时整体缩到 0.98（`active:scale-[0.98]` 的物理触觉），
 *    不是 Material 的涟漪。原版明确用缩放表达按压。
 * 2. 圆角按尺寸走矩阵：XS 用 6px，SM/MD/LG 用 8px。
 * 3. 高度比 Material 紧凑（30dp 而非 40dp），这是 CDS 密度特征。
 *
 * ── 为什么用 scale 而非 ripple ──────────────────────────────────
 * 涟漪是「水面扩散」隐喻，缩放是「按下去」隐喻。
 * CDS 全站后者，混用会显得两个系统拼在一起。
 */
@Composable
fun CdsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: CdsButtonSize = CdsButtonSize.MD,
    variant: CdsButtonVariant = CdsButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "cds-btn-scale",
    )

    val (bg, fg, bd) = when (variant) {
        CdsButtonVariant.Primary -> Triple(CdsFill.brand, CdsOn.brand, Color.Transparent)
        CdsButtonVariant.Secondary -> Triple(alpha2, CdsText.primary, Color.Transparent)
        CdsButtonVariant.Ghost -> Triple(Color.Transparent, CdsText.secondary, Color.Transparent)
        CdsButtonVariant.Outline -> Triple(Color.Transparent, CdsText.primary, CdsBorder.strong)
        CdsButtonVariant.Danger -> Triple(CdsFill.danger, CdsOn.danger, Color.Transparent)
    }
    val radius = if (size == CdsButtonSize.XS) CdsRadius.md else CdsRadius.lg

    Box(
        modifier
            .scale(if (CdsReduceMotion.enabled) scale else 1f)
            .defaultMinSize(minHeight = size.minHeight)
            .clip(RoundedCornerShape(radius))
            .background(if (enabled) bg else alpha1)
            .then(
                if (bd != Color.Transparent) {
                    Modifier.border(1.dp, bd, RoundedCornerShape(radius))
                } else Modifier
            )
            .androidxClickable(interaction, enabled && !loading, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = size.hPad, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = fg,
                    strokeWidth = 1.6.dp,
                    modifier = Modifier.size(size.minHeight * 0.45f),
                )
            } else {
                if (icon != null) {
                    Icon(icon, null, tint = if (enabled) fg else CdsText.disabled,
                        modifier = Modifier.size(CdsSize.iconSm))
                    androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                }
                Text(
                    text,
                    fontSize = size.fontSize.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) fg else CdsText.disabled,
                )
            }
        }
    }
}

/** 统一的点击封装：无涟漪 + 启用态判断 */
private fun Modifier.androidxClickable(
    interaction: MutableInteractionSource,
    enabled: Boolean,
    onClick: () -> Unit,
): Modifier = this.then(
    Modifier.clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
)
