package com.schedule.rachelding.ui.theme.cds

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * CDS 骨架屏。
 *
 * ── 原版规格 ────────────────────────────────────────────────────
 * 105° 倾斜扫光带，周期 1.4-2s。
 * 105° 而不是 90°：垂直扫光像「加载条」，斜扫才像「光掠过表面」。
 *
 * ── 骨架高度必须与真实内容一致（0px 高差）──────────────────────
 * 原版明确要求骨架和落地内容同高，否则加载完会「跳一下」。
 * 所以这里 height 必须显式传入，不给默认值。
 */
@Composable
fun CdsSkeleton(
    height: Dp,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    radius: Dp = CdsRadius.lg,
) {
    val transition = rememberInfiniteTransition(label = "cds-skeleton")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
        ),
        label = "cds-skeleton-phase",
    )
    // 关闭动效时停在中间态，不闪
    val p = if (CdsReduceMotion.enabled) 0.5f else phase

    val base = alpha1
    val shine = if (com.schedule.rachelding.ui.theme.IsDark) {
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f)
    } else {
        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f)
    }
    val brush = Brush.linearGradient(
        colors = listOf(base, shine, base),
        start = Offset(p * 600f - 300f, 0f),
        end = Offset(p * 600f + 60f, 200f),
    )
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(brush),
    )
}
