package cn.aufe.campus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * 一站式界面从 LoveACE 搬过来时用到的两个主题符号。
 *
 * 原来的项目有一套「Expressive」设计语言，形状枚举有十八种，
 * 这里只保留名字让参数签名对得上 —— 实际渲染统一走圆角卡片，
 * 不给校园通再引入一套视觉体系。
 */
enum class ExpressiveShapeKind {
    CIRCLE, SQUARE, SLANTED, ARCH, PILL, OVAL,
    COOKIE_4, COOKIE_6, COOKIE_7, COOKIE_9, COOKIE_12,
    CLOVER_4, CLOVER_8, FLOWER, SOFT_BURST, SUNNY, PUFFY, BUN, HEART
}

/** 数字专用样式（原项目用的是带 tabular 数字的字体族） */
object RibbonNumeric {
    val Medium: TextStyle
        @Composable get() = MaterialTheme.typography.headlineSmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum"
        )
}
