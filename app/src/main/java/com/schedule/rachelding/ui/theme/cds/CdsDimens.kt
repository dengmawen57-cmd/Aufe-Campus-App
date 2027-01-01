package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.StylePreference

/**
 * 圆角。四个候选依次是：经典 / 克制极简 / 质感强化 / 活泼校园风。
 *
 * 克制极简刻意保持和经典一样的克制圆角（靠留白和字号取胜）；
 * 质感强化只放大一档（材质层次才是主角）；活泼风放到最大。
 */
object CdsRadius {
    val xs: Dp get() = StylePreference.pick(2.dp, 2.dp, 3.dp, 4.dp)
    val sm: Dp get() = StylePreference.pick(4.dp, 4.dp, 6.dp, 6.dp)
    val md: Dp get() = StylePreference.pick(6.dp, 6.dp, 8.dp, 10.dp)
    val lg: Dp get() = StylePreference.pick(8.dp, 8.dp, 10.dp, 14.dp)
    val panel: Dp get() = StylePreference.pick(10.dp, 10.dp, 14.dp, 16.dp)
    val xl: Dp get() = StylePreference.pick(12.dp, 12.dp, 16.dp, 20.dp)
    val xxl: Dp get() = StylePreference.pick(16.dp, 16.dp, 20.dp, 24.dp)
    val bubble: Dp get() = StylePreference.pick(18.dp, 18.dp, 22.dp, 26.dp)
    val composer: Dp get() = StylePreference.pick(20.dp, 20.dp, 24.dp, 28.dp)
    val pill: Dp = 999.dp

    /** 课表课程卡片：密集网格，单独一档，任何风格都不超过 12 */
    val courseCell: Dp get() = StylePreference.pick(10.dp, 10.dp, 12.dp, 12.dp)

    /** 卡片自适应同心圆角：外层比内层大 4dp */
    fun card(inner: Dp = md): Dp = inner + 4.dp

    val shapeXs get() = RoundedCornerShape(xs)
    val shapeSm get() = RoundedCornerShape(sm)
    val shapeMd get() = RoundedCornerShape(md)
    val shapeLg get() = RoundedCornerShape(lg)
    val shapePanel get() = RoundedCornerShape(panel)
    val shapeXl get() = RoundedCornerShape(xl)
    val shapeXxl get() = RoundedCornerShape(xxl)
    val shapeBubble get() = RoundedCornerShape(bubble)
    val shapeComposer get() = RoundedCornerShape(composer)
    val shapePill get() = RoundedCornerShape(pill)
}

/** 控件高度阶梯 */
object CdsSize {
    val control: Dp get() = StylePreference.pick(30.dp, 32.dp, 30.dp, 34.dp)
    val controlNested: Dp get() = StylePreference.pick(21.dp, 22.dp, 21.dp, 24.dp)
    val icon: Dp get() = StylePreference.pick(19.dp, 20.dp, 19.dp, 20.dp)
    val iconSm: Dp get() = StylePreference.pick(16.dp, 17.dp, 16.dp, 18.dp)
    val iconLg: Dp get() = StylePreference.pick(24.dp, 26.dp, 24.dp, 26.dp)

    val btnXs: Dp get() = StylePreference.pick(26.dp, 28.dp, 26.dp, 28.dp)
    val btnSm: Dp get() = StylePreference.pick(30.dp, 32.dp, 30.dp, 32.dp)
    val btnMd: Dp get() = StylePreference.pick(34.dp, 36.dp, 34.dp, 36.dp)
    val btnLg: Dp get() = StylePreference.pick(40.dp, 44.dp, 40.dp, 44.dp)
}

/**
 * 字号。
 *
 * 克制极简整体上调一档（正文 13 -> 14）；活泼风只放大标题与最小字号
 * （正文保持 13，避免信息密的页面被撑开）；质感强化不改字号，专注材质。
 */
object CdsType {
    // 四种风格字号一致（统一用经典档），风格差异只体现在圆角、留白、颜色与材质上。
    val body: TextUnit = 13.sp
    val bodySm: TextUnit = 12.sp
    val caption: TextUnit = 11.sp
    val label: TextUnit = 12.sp
    val title: TextUnit = 15.sp
    val titleLg: TextUnit = 17.sp
    val display: TextUnit = 22.sp
    val numLg: TextUnit = 26.sp

    /** 页面唯一的主数字（电费余额），全 App 只允许一处用这个尺寸 */
    val numXl: TextUnit = 62.sp

    /** 正文阅读区 */
    val prose: TextUnit = 16.sp
    val proseLeading: TextUnit = 24.sp
}

/** 间距阶梯：4 的倍数，任何风格都不动（栅格是地基） */
object CdsSpace {
    val hairline = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val huge = 48.dp
}

/**
 * 页面布局常量。
 *
 * 克制极简与活泼风都拉开留白；质感强化保持经典间距，避免材质 + 留白叠加后显空。
 */
object CdsLayout {
    val gutter = 16.dp
    val cardPadding = 16.dp
    val cardPaddingLg: Dp get() = StylePreference.pick(20.dp, 24.dp, 20.dp, 24.dp)
    val sectionGap: Dp get() = StylePreference.pick(24.dp, 32.dp, 24.dp, 32.dp)
    val itemGap: Dp get() = StylePreference.pick(12.dp, 16.dp, 12.dp, 16.dp)
    val rowMinHeight: Dp get() = StylePreference.pick(56.dp, 64.dp, 56.dp, 64.dp)
    val touchMin = 48.dp
    val tagHeight = 24.dp
}

/** Z 轴层级 */
object CdsZ {
    const val coachmark = 35f
    const val modal = 40f
    const val popover = 50f
    const val tooltip = 50f
    const val toast = 60f
}
