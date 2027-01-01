package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * U净 底栏图标。
 *
 * 形状取自官方 App（com.midea.vm.washer）launcher 图标：
 *   · 一个 U 形，**右侧上端缺一段**（不是完整的矩形收口）
 *   · 缺口处放一个圆点，圆点中心与 U 左侧顶端**同高**
 *
 * 之前的版本把圆点画在 U 上方、右侧直接封到顶，两点都不对，主人指出后重画。
 *
 * 几何基准（viewport 24×24）：
 *   左竖柱   x ∈ [5.2, 8.3]   顶端 y = 4.0
 *   右竖柱   x ∈ [15.7, 18.8] 顶端 y = 8.6   ← 比左侧低，形成缺口
 *   圆点     圆心 (17.25, 5.0)  半径 2.0       ← 圆心与左柱顶端 y=4.0 附近齐平
 *
 * 用 ImageVector 构建而非 R.drawable，
 * 因为底部导航的 TabDefs 需要 ImageVector 才能随选中态统一 tint。
 */
val UJingIcon: ImageVector = buildUJingIcon()

private fun buildUJingIcon(): ImageVector =
    ImageVector.Builder(
        name = "UJing",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // ── U 形主体：右侧上端短一段，留出圆点位置
        path(fill = SolidColor(Color.Black)) {
            // 左竖柱顶 → 沿左侧下行
            moveTo(5.2f, 4.0f)
            lineTo(8.3f, 4.0f)
            lineTo(8.3f, 12.2f)
            // 底部圆弧
            curveTo(8.3f, 14.1f, 9.8f, 15.6f, 12f, 15.6f)
            curveTo(14.2f, 15.6f, 15.7f, 14.1f, 15.7f, 12.2f)
            // 右竖柱：从底部上行，但只到 y=8.6（不给到 4.0）
            lineTo(15.7f, 8.6f)
            lineTo(18.8f, 8.6f)
            // 右柱外沿下行回到底部弧线起点高度，再闭合
            lineTo(18.8f, 12.3f)
            curveTo(18.8f, 15.9f, 15.9f, 18.6f, 12f, 18.6f)
            curveTo(8.1f, 18.6f, 5.2f, 15.9f, 5.2f, 12.3f)
            close()
        }
        // ── 圆点：嵌在右侧缺口里，圆心与左柱顶端同高
        path(fill = SolidColor(Color.Black)) {
            moveTo(17.25f, 3.0f)
            curveTo(18.35f, 3.0f, 19.25f, 3.9f, 19.25f, 5.0f)
            curveTo(19.25f, 6.1f, 18.35f, 7.0f, 17.25f, 7.0f)
            curveTo(16.15f, 7.0f, 15.25f, 6.1f, 15.25f, 5.0f)
            curveTo(15.25f, 3.9f, 16.15f, 3.0f, 17.25f, 3.0f)
            close()
        }
    }.build()
