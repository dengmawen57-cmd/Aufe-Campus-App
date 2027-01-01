package com.schedule.rachelding.ui.theme.cds

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * CDS 状态指示灯。
 *
 * 三种节奏（原版 2.3 节实测）：
 *   Breathing  2.4s 明度呼吸 —— 空闲/在线
 *   Pulse      1.2s 缩放脉冲 —— 实时活动
 *   Static     不动          —— 确定态
 *
 * 用「明度呼吸」而不是「闪烁」：闪烁像警报，呼吸像待机。
 */
enum class CdsDotMode { Breathing, Pulse, Static }

@Composable
fun CdsStatusDot(
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    mode: CdsDotMode = CdsDotMode.Breathing,
) {
    val transition = rememberInfiniteTransition(label = "cds-dot")
    val v by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (mode == CdsDotMode.Breathing) 0.45f else 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (mode == CdsDotMode.Breathing) 1200 else 600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cds-dot-v",
    )
    val off = !CdsReduceMotion.enabled || mode == CdsDotMode.Static
    Box(
        modifier
            .size(size)
            .scale(if (!off && mode == CdsDotMode.Pulse) v else 1f)
            .alpha(if (!off && mode == CdsDotMode.Breathing) v else 1f)
            .background(color, CircleShape),
    )
}
