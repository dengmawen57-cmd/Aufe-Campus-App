package cn.aufe.campus.ui.chaoxing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 圆环进度指示器。
 *
 * 用 Canvas 手画而不是 CircularProgressIndicator：后者在 Material3 里
 * 只有"无限旋转"和"固定值"两种语义，画环宽/缺口起点都不好控，
 * 而这里的环上还要叠百分比文字，直接画最省事。
 */
@Composable
fun ProgressRing(
    percent: Int,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit = {}
) {
    val p = percent.coerceIn(0, 100)
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (p > 0) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * p / 100f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/**
 * 课表页顶部那枚「全部任务点完成进度」徽章（v1.13.0）。
 *
 * 位置在标题栏右侧原本的空白处 —— 那块空白除了刷新按钮之外什么都没放，
 * 而任务点进度是"每天想看但每天都要点进去才看得到"的信息，
 * 直接摊在课表首屏最合适。
 *
 * 三种形态：
 * - 有数据：环形 + 百分比 + 已完成/总数
 * - 统计中：环形 + 进度文字
 * - 未登录/失败：环形 0% + 一句提示，点了去登录/重试
 */
@Composable
fun TaskProgressBadge(
    percent: Int,
    done: Int,
    total: Int,
    loading: Boolean,
    loggedIn: Boolean,
    inited: Boolean = true,
    hasError: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPrimary: Boolean = true
) {
    val tint = if (onPrimary) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurface
    val track = tint.copy(alpha = 0.25f)

    val title: String
    val value: String
    when {
        // 还没同步过（冷启动第一帧）时不要急着喊"未登录"，
        // 那时候 Cookie 检查结果还没出来
        !inited -> {
            title = "任务点"
            value = "未同步"
        }
        !loggedIn -> {
            title = "任务点"
            value = "登录"
        }
        hasError && total == 0 -> {
            title = "任务点"
            value = "重试"
        }
        loading && total == 0 -> {
            title = "任务点"
            value = "统计中"
        }
        total == 0 -> {
            title = "任务点"
            value = "暂无"
        }
        else -> {
            title = "任务点"
            value = "$done/$total"
        }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        ProgressRing(
            percent = if (total > 0) percent else 0,
            size = 34.dp,
            strokeWidth = 3.5.dp,
            trackColor = track,
            progressColor = tint
        ) {
            Text(
                if (total > 0) "$percent%" else "--",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = tint
            )
        }
        Column {
            Text(title, fontSize = 10.sp, color = tint.copy(alpha = 0.85f))
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tint)
        }
    }
}
