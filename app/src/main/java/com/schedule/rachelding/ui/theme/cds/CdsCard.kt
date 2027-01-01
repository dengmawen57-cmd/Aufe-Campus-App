package com.schedule.rachelding.ui.theme.cds

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.StylePreference

/**
 * 触控目标下限。
 *
 * WCAG 2.5.8 与 Material 都要求可点区域 ≥ 48dp。改造前项目里大量文字按钮
 * 靠 padding(horizontal = 9.dp, vertical = 5.dp) 撑出来，实际高度只有 26dp 左右。
 * 视觉上可以保持小，但命中区域必须撑到这个下限。
 */
fun Modifier.cdsTouchTarget(): Modifier = this.sizeIn(
    minWidth = CdsLayout.touchMin,
    minHeight = CdsLayout.touchMin,
)

/**
 * 标准卡片容器。
 *
 * 全 App 的卡片都走这一个：同一套圆角（16dp）、内边距（16dp）、发丝边与阴影，
 * 内容列左缘因此在相邻页面之间天然对齐 —— 这是「视觉对齐」的地基，
 * 而不是每个页面各写一遍 RoundedCornerShape(20.dp) + padding(20.dp)。
 *
 * @param onClick 传了就整卡可点，并带按压缩放反馈（CDS 用缩放而非涟漪）
 */
@Composable
fun CdsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = CdsLayout.cardPadding,
    radius: Dp = CdsRadius.xxl,
    elevation: CdsElevation = CdsElevation.S2,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.985f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "cds-card-scale",
    )
    val bg = when (elevation) {
        CdsElevation.S0 -> CdsSurface.s0
        CdsElevation.S1 -> CdsSurface.s1
        CdsElevation.S2 -> CdsSurface.s2
        CdsElevation.S3 -> CdsSurface.s3
    }
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (elevation == CdsElevation.S3) CdsShadow.md(shape) else CdsShadow.sm(shape))
            .clip(shape)
            .background(bg)
            .border(0.5.dp, CdsBorder.hairline, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(padding),
        content = content,
    )
}

/**
 * 区块标题行：左侧标题 + 右侧可选操作。
 *
 * 统一字重与字号，避免同一层级标题在不同页面大小不一。
 */
@Composable
fun CdsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = CdsType.titleLg,
            fontWeight = FontWeight.SemiBold,
            color = CdsText.primary,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

/** 标签语气：与 CdsRole 一一对应，标签一律走这里，不再各写各的底色。 */
enum class CdsTagTone { Neutral, Brand, Danger, Success, Warning, Info }

/** 纯展示小标签（不可点）。可点的用 [CdsChip]。 */
@Composable
fun CdsTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: CdsTagTone = CdsTagTone.Neutral,
) {
    val bg: Color
    val fg: Color
    when (tone) {
        CdsTagTone.Neutral -> { bg = alpha2; fg = CdsText.secondary }
        CdsTagTone.Brand -> { bg = CdsBrand.soft; fg = CdsBrand.onSoft }
        CdsTagTone.Danger -> { bg = CdsRole.dangerSoft; fg = CdsRole.danger }
        CdsTagTone.Success -> { bg = CdsRole.successSoft; fg = CdsRole.success }
        CdsTagTone.Warning -> { bg = CdsRole.warningSoft; fg = CdsRole.warning }
        CdsTagTone.Info -> { bg = CdsRole.infoSoft; fg = CdsRole.info }
    }
    Box(
        modifier
            .heightIn(min = CdsLayout.tagHeight)
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(bg)
            .padding(horizontal = CdsSpace.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = CdsType.caption, color = fg, maxLines = 1)
    }
}

/**
 * 可点胶囊。
 *
 * 视觉高度保持紧凑，命中区域由外层撑到 48dp —— 小而难按是改造前最常见的反馈。
 */
@Composable
fun CdsChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = CdsMotion.fast(),
        label = "cds-chip-scale",
    )
    Box(
        modifier
            .cdsTouchTarget()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .heightIn(min = CdsSize.btnMd)
                .clip(RoundedCornerShape(CdsRadius.pill))
                .background(if (selected) CdsBrand.fill else alpha2)
                .padding(horizontal = CdsSpace.md),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                fontSize = CdsType.label,
                color = when {
                    !enabled -> CdsText.disabled
                    selected -> CdsBrand.onFill
                    else -> CdsText.primary
                },
                maxLines = 1,
            )
        }
    }
}

/**
 * 质感强化：卡片顶缘一条高光。
 *
 * 只在「质感强化」风格下生效；其余风格返回原 Modifier，零开销。
 * 画在内容之上、裁剪之内 —— 所以高光会顺着卡片的圆角走，不会溢出到圆角外。
 */
fun Modifier.cdsTopHighlight(): Modifier = this.drawWithContent {
    drawContent()
    if (StylePreference.texture) {
        val y = 0.5.dp.toPx()
        drawLine(
            color = Color.White,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
        )
    }
}
