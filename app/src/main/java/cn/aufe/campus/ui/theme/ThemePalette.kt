package cn.aufe.campus.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 主题配色表。
 *
 * v1.15.0 起改用「色相 + 彩度」驱动（与第二课堂 App 同一套 M3E 体系）：
 * 每套主题只声明两个数，其余十几个槽位由 [tonal] 自动生成（见 Tonal.kt）。
 *
 * 为什么值得改：
 * - 以前每套主题只有 primary / container / secondary 三个色，`outline`、`surfaceVariant`
 *   这些全是写死的灰，深色模式下经常出现「卡片和背景同色」「分隔线看不见」；
 * - 现在容器层级是同一色相下的明度阶梯，卡片靠明度浮起来而不是靠 1dp 阴影，
 *   观感更接近 Material 3 Expressive；
 * - 12 套主题的名字和 id 全部保留，用户已经选好的配色不会丢。
 */
data class ThemePalette(
    val id: String,
    val name: String,
    /** 给人看的一句话描述，设置页会显示 */
    val desc: String,
    /** 主色色相 0..360 */
    val hue: Float,
    /** 主色彩度 0..100（0 = 纯灰） */
    val chroma: Float
) {
    /** 主色（tone 40）：顶栏、强调文字、进度条 */
    val primary: Color get() = tonal(hue, chroma, 40)

    /** 主色浅底（tone 90）：标签底、选中态底色 */
    val primaryContainer: Color get() = tonal(hue, chroma, 90)

    /** 辅助色：与主色同色系但偏中性，用于渐变与装饰块 */
    val secondary: Color get() =
        tonal(hue + 6f, (chroma * 0.42f).coerceAtMost(16f), 40)
}

/**
 * 12 套主题：前 3 套是学校向的稳重色，中间 5 套偏年轻，后 4 套偏柔和/个性。
 * chroma 大致等于原十六进制色的 HSB 饱和度，色相沿用原值，所以换算法后
 * 每套主题「还是那个颜色」，只是整屏的中间色调跟着一起对了。
 */
val ThemePalettes: List<ThemePalette> = listOf(
    ThemePalette("aufe_blue", "安财蓝", "校徽同色系，最稳的一张脸", 220f, 70f),
    ThemePalette("celadon", "青瓷", "青绿如玉，长时间看最不累眼", 168f, 63f),
    ThemePalette("dusk", "暮山紫", "黄昏天色的紫，安静但不沉闷", 253f, 40f),
    ThemePalette("coral", "珊瑚橙", "暖调高饱和，阴天里也提神", 15f, 68f),
    ThemePalette("rose", "玫瑰粉", "玫红偏冷，不俗气的那种粉", 338f, 51f),
    ThemePalette("indigo", "深海靛", "比安财蓝更深一档，夜里更耐看", 222f, 51f),
    ThemePalette("pine", "松石墨", "接近墨绿的灰调，极简风", 171f, 18f),
    ThemePalette("amber", "琥珀金", "暖金偏棕，秋冬季很搭", 36f, 64f),
    ThemePalette("aurora", "极光青", "青蓝过渡，像极光下半段", 188f, 72f),
    ThemePalette("dawn", "晨曦橙", "浅橙配奶油白，最温柔的一套", 16f, 65f),
    ThemePalette("sakura", "樱花奶油", "粉白调，配樱花壁纸最佳", 337f, 45f),
    ThemePalette("midnight", "午夜蓝紫", "深蓝转紫，深色模式下的首选", 230f, 55f)
)

fun paletteById(id: String?): ThemePalette =
    ThemePalettes.firstOrNull { it.id == id } ?: ThemePalettes[0]

/**
 * 由配色生成 Light ColorScheme。
 *
 * [translucent] 为 true 时（用户设置了背景图），把 background / surface 换成半透明，
 * 让底层背景图透出来；容器层级保持不透明，卡片才是「一块块边界清楚的圆角毛玻璃」，
 * 而不是糊在背景图上的一片白膜。
 */
fun ThemePalette.toLightScheme(translucent: Boolean = false): ColorScheme =
    schemeFor(this, dark = false, translucent = translucent)

fun ThemePalette.toDarkScheme(translucent: Boolean = false): ColorScheme =
    schemeFor(this, dark = true, translucent = translucent)
