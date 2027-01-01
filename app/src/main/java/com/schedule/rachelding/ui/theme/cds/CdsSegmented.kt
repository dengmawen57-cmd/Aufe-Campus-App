package com.schedule.rachelding.ui.theme.cds

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * CDS 分段滑动选择器。
 *
 * ── 原版做法 ────────────────────────────────────────────────────
 * 999px 全圆角轨道 + 2px 几何内边距，
 * 选中态是一个**绝对定位的滑块**（不是每个 tab 各自变背景）。
 * 滑动时滑块整体平移，文字颜色交叉渐变。
 *
 * ── 为什么用绝对定位而不是 layoutId ─────────────────────────────
 * 原版用 Framer Motion 的 layoutId 做共享元素。
 * Compose 里等价做法是「一个滑块的 offset 动画」，
 * 效果一致且不需要额外的 CompositionLocal。
 */
@Composable
fun CdsSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val trackH = CdsSize.control
    val inset = 2.dp

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(trackH)
            .clip(RoundedCornerShape(CdsRadius.pill))
            .background(alpha2),
    ) {
        val n = items.size
        val itemW = (maxWidth - inset * 2) / n
        // 滑块位置：纯几何计算，与原版一致
        val targetOffset = itemW * selectedIndex
        val offset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = CdsMotion.indicator(),
            label = "cds-seg-indicator",
        )

        // 滑块
        Box(
            Modifier
                .padding(inset)
                .offset(x = offset)
                .width(itemW)
                .height(trackH - inset * 2)
                .clip(RoundedCornerShape(CdsRadius.pill))
                .background(CdsSurface.s3)
                .then(CdsShadow.sm(RoundedCornerShape(CdsRadius.pill))),
        )

        // 文字层
        Row(Modifier.fillMaxWidth().height(trackH), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, label ->
                val on = i == selectedIndex
                Box(
                    Modifier
                        .width(itemW)
                        .height(trackH)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                        ) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = CdsType.bodySm,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) CdsText.primary else CdsText.secondary,
                    )
                }
            }
        }
    }
}
