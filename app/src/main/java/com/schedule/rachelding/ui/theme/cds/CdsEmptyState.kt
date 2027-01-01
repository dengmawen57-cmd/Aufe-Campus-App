package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.StylePreference

/**
 * 空态。
 *
 * 活泼校园风：柔色圆底 + 空卡片 + 三个彩色圆点的轻量插画（Canvas 绘制，不占包体积）。
 * 经典风格：只留标题与说明文字。
 *
 * 调用方不用关心当前风格，切换风格时这里自动跟着变。
 */
@Composable
fun CdsEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = CdsBrand.fill,
    action: (@Composable () -> Unit)? = null,
) {
    if (!StylePreference.lively && !StylePreference.minimal) {
        Column(
            modifier.fillMaxWidth().padding(vertical = CdsSpace.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, fontSize = CdsType.body, color = CdsText.secondary, textAlign = TextAlign.Center)
            if (subtitle != null) {
                Spacer(Modifier.height(CdsSpace.xs))
                Text(subtitle, fontSize = CdsType.bodySm, color = CdsText.muted, textAlign = TextAlign.Center)
            }
            if (action != null) {
                Spacer(Modifier.height(CdsSpace.lg))
                action()
            }
        }
        return
    }

    Column(
        modifier.fillMaxWidth().padding(vertical = CdsSpace.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(112.dp)) {
            val w = size.width
            val h = size.height
            if (StylePreference.minimal) {
                // 克制极简：只有一圈细线 + 一个色点，不抢内容
                drawCircle(
                    color = accent.copy(alpha = 0.55f),
                    radius = w * 0.34f,
                    center = Offset(w / 2f, h / 2f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                )
                drawCircle(accent, radius = w * 0.06f, center = Offset(w / 2f, h / 2f))
                return@Canvas
            }
            drawCircle(accent.copy(alpha = 0.10f), radius = w * 0.46f, center = Offset(w / 2f, h / 2f))
            drawCircle(accent.copy(alpha = 0.16f), radius = w * 0.30f, center = Offset(w / 2f, h / 2f))
            drawRoundRect(
                color = CdsSurface.s2,
                topLeft = Offset(w * 0.26f, h * 0.34f),
                size = Size(w * 0.48f, h * 0.32f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.32f, h * 0.42f),
                size = Size(w * 0.24f, h * 0.05f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.30f),
                topLeft = Offset(w * 0.32f, h * 0.52f),
                size = Size(w * 0.32f, h * 0.05f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
            )
            drawCircle(CdsRole.warning, radius = w * 0.045f, center = Offset(w * 0.30f, h * 0.30f))
            drawCircle(CdsRole.success, radius = w * 0.035f, center = Offset(w * 0.70f, h * 0.28f))
            drawCircle(accent, radius = w * 0.03f, center = Offset(w * 0.76f, h * 0.66f))
        }
        Spacer(Modifier.height(CdsSpace.md))
        Text(title, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold,
            color = CdsText.primary, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(subtitle, fontSize = CdsType.bodySm, color = CdsText.secondary,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = CdsSpace.xl))
        }
        if (action != null) {
            Spacer(Modifier.height(CdsSpace.lg))
            action()
        }
    }
}
