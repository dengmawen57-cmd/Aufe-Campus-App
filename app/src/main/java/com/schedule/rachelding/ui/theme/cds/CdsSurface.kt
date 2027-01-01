package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Surface 层级（对应原版 --cds-surface-0..3） */
enum class CdsElevation { S0, S1, S2, S3 }

/**
 * CDS 表面容器。
 *
 * ── 四层阶梯的意义 ──────────────────────────────────────────────
 * 不是「阴影越深层级越高」，而是**底色明度微差**：
 *   明色 s0 #f9f9f7 → s1 #fcfcfb → s2 #ffffff → s3 #ffffff
 *   暗色 s0 #0b0b0b → s1 #151515 → s2 #1a1a19 → s3 #20201f
 * 每层只差 3-5 个明度点。人眼几乎看不出单层差，
 * 但叠在一起就有纵深——这是「微对比」而非「大反差」。
 *
 * ── 发丝边代替边框 ────────────────────────────────────────────
 * 默认带 0.5dp 发丝边而不是 1dp 实线。
 * 1dp 在 3x 屏上等于 3 物理像素，会显得「糊了一圈」；
 * 0.5dp 才是原版在高分屏上的真实观感。
 */
@Composable
fun CdsSurface(
    modifier: Modifier = Modifier,
    elevation: CdsElevation = CdsElevation.S2,
    radius: Dp = CdsRadius.panel,
    /** 是否叠阴影。贴身的卡片用 false，浮层用 true */
    shadow: Boolean = false,
    hairline: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = when (elevation) {
        CdsElevation.S0 -> CdsSurface.s0
        CdsElevation.S1 -> CdsSurface.s1
        CdsElevation.S2 -> CdsSurface.s2
        CdsElevation.S3 -> CdsSurface.s3
    }
    val shape = RoundedCornerShape(radius)
    var m = modifier.clip(shape).background(bg)
    if (shadow) {
        m = when (elevation) {
            CdsElevation.S0, CdsElevation.S1 -> m
            CdsElevation.S2 -> m.then(CdsShadow.sm(shape))
            CdsElevation.S3 -> m.then(CdsShadow.md(shape))
        }
    }
    if (hairline) m = m.border(0.5.dp, CdsBorder.hairline, shape)
    Box(m.padding(contentPadding), content = content)
}
