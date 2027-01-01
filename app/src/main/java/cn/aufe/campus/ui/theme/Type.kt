package cn.aufe.campus.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体尺度（对齐第二课堂 App 的 M3E 排版）。
 *
 * 关键差异：
 * - 标题层级用负字距（-0.5 ~ -1.2sp）。中文大字不加负字距会显得松散，
 *   加上之后「成绩单」「课表」这类大标题才有 M3E 那种紧凑感；
 * - 标题字重统一 SemiBold（600）而不是 Bold，粗黑在手机上偏闷；
 * - 正文行高 20~22sp，比默认更松，长时间看课表/成绩不累。
 */
val CampusTypography = Typography(
    displayLarge = TextStyle(fontSize = 52.sp, fontWeight = FontWeight(800), lineHeight = 56.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontSize = 42.sp, fontWeight = FontWeight(800), lineHeight = 46.sp, letterSpacing = (-0.8).sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight(800), lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontSize = 23.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp, letterSpacing = 0.3.sp)
)

/**
 * M3E 重数字样式：GPA、学分、成绩、金额一律用它。
 * 小注释用 [Caption]，别直接拿 bodySmall 顶，观感差一截。
 */
object NumericText {
    val XL = TextStyle(fontSize = 46.sp, fontWeight = FontWeight(800), lineHeight = 48.sp, letterSpacing = (-1.2).sp)
    val Large = TextStyle(fontSize = 32.sp, fontWeight = FontWeight(800), lineHeight = 36.sp, letterSpacing = (-0.8).sp)
    val Medium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight(800), lineHeight = 26.sp, letterSpacing = (-0.4).sp)
    val Small = TextStyle(fontSize = 16.sp, fontWeight = FontWeight(700), lineHeight = 20.sp)
    val Caption = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight(700), lineHeight = 14.sp, letterSpacing = 0.6.sp)
}
