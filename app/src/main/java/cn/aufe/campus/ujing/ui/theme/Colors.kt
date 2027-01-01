package cn.aufe.campus.ujing.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color

// ---------------- 动态主题状态（TimetableTheme 按 system dark 更新，全部组合期读取） ----------------
private var themeDark by mutableStateOf(false)

/** 当前是否深色模式 */
val IsDark: Boolean get() = themeDark

fun updateThemeDark(dark: Boolean) {
    themeDark = dark
}

// ══════════════════════════════════════════════════════════════════
// CDS 结构适配层（按 Claude Design System 的真实取值）
//
// 改造原则：令牌名保持不变，只把取值换成 CDS 的微对比阶梯。
// 这样全 App 1058 处引用无需改动，视觉结构性升级。
//
// ── 对比度校订（2026-11-27 手机实机反馈）─────────────────────
// 首版照抄 CDS 的 #f9f9f7，明度差只有 6.1 点 —— 手机上几乎看不出边界，
// 反馈是「灰色背景和白色框分界不明显，可读性差」。
//
// 原因：CDS 是桌面大屏 + 视网膜，6 点差在 27 吋上有余量；
// 手机 6.5 吋 + 户外光线下，这个差值被完全吃掉。
//
// 四次校订（两端收敛 + 边框定界）：
//   明 #ededf1 画布 / #fbfbfd 卡片 → 明度差 14
//   暗 #0b0b0b 画布 / #242426 卡片 → 明度差 26
//
// ── 为什么不再拉大色差 ────────────────────────────────────────
// 上一版画布 #e5e5e7（明度 229）+ 卡片 #ffffff（255），是「两端都到极值」：
//   画布灰得发闷，卡片白得刺眼，中间 26 点全靠色差硬撑。
// 实测反馈「背景灰、白的地方太显眼」就是这两端同时出问题。
//
// 现在的做法是**两端都往中间收**：
//   画布 229 → 237（退灰）
//   卡片 255 → 251（退白）
//   差值 26 → 14
// 边界不再靠色差硬撑，改由「0.5dp 发丝边 + 双层阴影」共同定义。
// 这也是 CDS 原本的思路：微对比 + 边界线，而不是大色差。
//
// ── 色温：从偏黄改成微冷 ──────────────────────────────────────
// CDS 原版的 #f9f9f7 是暖调（B 比 R 低 2），这是「陶土橙」品牌色系的延伸。
// 但本 App 的 brand 是深蓝 #174B8E，暖灰底配冷蓝主色会发脏，
// 实测反馈是「背景太黄」。
//
// 改成 #e5e5e7：R=G=229、B=231，B 比 R 高 2 的微冷中性。
// 与项目原本的 #F5F5F7（R245 G245 B247）同一色相，只是明度压低拿到对比度。
//
// ── 对比度：仍保持 26 点 ─────────────────────────────────────
// 不走回旧的 #F5F5F7（差 8 点太弱），也不回到硬对比。
// ══════════════════════════════════════════════════════════════════

/** 页面画布 = CDS Surface 0：明 #f9f9f7 / 暗 #0b0b0b */
val SageBg: Color get() = if (themeDark) Color(0xFF0B0B0B) else Color(0xFFEDEDF1)  // ux:ignore

/** 卡片 = CDS Surface 2：明 #ffffff / 暗 #1A1A19 */
val CardWhite: Color get() = when {
    themeDark -> Color(0xFF242426)  // ux:ignore
    StylePreference.texture -> Color(0xFFF8F9FD)  // ux:ignore
    else -> Color(0xFFFBFBFD)  // ux:ignore
}  // ux:ignore

/** 发丝边 = CDS hairline：高分屏 0.5dp 补偿，比原来淡得多 */
val Hairline: Color get() = when {
    themeDark -> if (StylePreference.texture) Color(0x38FFFFFF) else Color(0x2BFFFFFF)  // ux:ignore
    StylePreference.minimal -> Color(0x1F000000)  // ux:ignore
    StylePreference.texture -> Color(0x33000000)  // ux:ignore
    else -> Color(0x28000000)  // ux:ignore
}  // ux:ignore

// ── 文字三档：明色指深灰、暗色指浅灰（反相别名机制）──

/** 正文 = neutral-900：明 #0b0b0b / 暗 #f0efec */
val InkDark: Color get() = if (themeDark) Color(0xFFEFEFF2) else Color(0xFF0B0B0B)  // ux:ignore

/** 次级 = neutral-600：明 #52514e / 暗 #c3c2b7 */
val InkMid: Color get() = if (themeDark) Color(0xFFC2C2C8) else Color(0xFF525259)  // ux:ignore

/** 三级 = gray-400：明暗同值 #898781（CDS 刻意钉死的中性占位色） */
val InkGray: Color get() = Color(0xFF8A8A92)  // ux:ignore

// ---------------- Tgu 主强调色：RGB 23 / 75 / 142 ----------------
val BrandGreen: Color get() = Color(0xFF174B8E)  // ux:ignore
val BrandGreenSoft: Color get() = if (themeDark) Color(0xFF132C4F) else Color(0xFFE8EDF4)  // ux:ignore

// ---------------- 玻璃材质分层（亮：白系；暗：深灰 tile 系） ----------------
val GlassSurfaceColor: Color get() = if (themeDark) Color(0xC21A1A19) else Color.White.copy(alpha = 0.72f)  // ux:ignore
val GlassControlColor: Color get() = if (themeDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.44f)
val GlassElevatedColor: Color get() = if (themeDark) Color(0xF020201F) else Color.White.copy(alpha = 0.88f)  // ux:ignore
val GlassSelectedColor: Color get() = if (themeDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.84f)
val GlassEdge: Color get() = if (themeDark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.55f)
val SheetColor: Color get() = if (themeDark) Color(0xF61A1A19) else Color.White.copy(alpha = 0.97f)  // ux:ignore

// 底栏遮罩（亮：白 42%；暗：黑 30%，滚动联动由 GlassBarState 再加深）
val BarScrim: Color get() = if (themeDark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.42f)
val BarCenterVeil: Color get() = if (themeDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)

/** 底栏顶缘高光条颜色（1~2dp，白 15%） */
val BarTopGlint: Color get() = if (themeDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.15f)

/** 玻璃高光描边（三段：顶亮 / 中弱 / 底亮） */
fun glassRim(): Brush = if (themeDark)
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.22f),
        )
    )
else
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.95f),
            Color.White.copy(alpha = 0.25f),
            Color.White.copy(alpha = 0.55f),
        )
    )

/**
 * 应用画布 = CDS Surface 0：明 #f9f9f7 / 暗 #0b0b0b。
 *
 * 原来明色用 #F7F7F9（偏冷灰）、暗色 #08080B（近纯黑），
 * CDS 的 #f9f9f7 带一点暖调（R>B），#0b0b0b 略抬底。
 * 这 1-2 点的暖度差就是「人文质感」与「冷科技」的分界。
 */
fun appBackground(): Brush = if (themeDark)
    SolidColor(Color(0xFF0B0B0B))  // ux:ignore
else
    SolidColor(Color(0xFFEDEDF1))  // ux:ignore

/** Shared icon surfaces use the same solid brand color as the SVG. */
fun brandGradient(): Brush = SolidColor(BrandGreen)

// ---------------- 课程色（Apple 系统色降饱和 50%，明暗通用） ----------------
data class CoursePalette(
    val container: Color,
    val title: Color,
    val body: Color,
    val dot: Color,
)

/**
 * 课程卡配色：明暗各一套。
 *
 * ── 深色模式为什么必须另做一套 ────────────────────────────────
 * 原来只有浅色一套：container 亮度 0.90（很淡的马卡龙色）。
 * 放在深色画布（#0b0b0b）上，这个亮度会刺眼 —— 实测反馈是「课程有点亮」。
 *
 * 深色的正解不是把浅色压暗，而是**反过来**：
 *   浅色：淡底（L .90）+ 深字（L .36）
 *   深色：暗底（L .22）+ 亮字（L .75）
 * 用高饱和度补偿低亮度，色相辨识度才保得住。
 *
 * 饱和度也做了区分：深色底用 0.42（比浅色的 0.68 低），
 * 因为深色下高饱和会「发光」。
 */
private fun macaronLight(h: Float) = CoursePalette(
    container = Color.hsl(h, StylePreference.pick(0.64f, 0.30f, 0.64f, 0.80f), StylePreference.pick(0.86f, 0.97f, 0.86f, 0.87f)),
    title = Color.hsl(h, StylePreference.pick(0.54f, 0.66f, 0.54f, 0.70f), StylePreference.pick(0.34f, 0.38f, 0.34f, 0.36f)),
    body = Color.hsl(h, StylePreference.pick(0.48f, 0.30f, 0.48f, 0.62f), StylePreference.pick(0.40f, 0.44f, 0.40f, 0.42f)),
    dot = Color.hsl(h, StylePreference.pick(0.54f, 0.72f, 0.54f, 0.70f), StylePreference.pick(0.34f, 0.45f, 0.34f, 0.36f)),
)

private fun macaronDark(h: Float) = CoursePalette(
    container = Color.hsl(h, StylePreference.pick(0.42f, 0.24f, 0.42f, 0.52f), StylePreference.pick(0.22f, 0.16f, 0.22f, 0.24f)),
    title = Color.hsl(h, StylePreference.pick(0.62f, 0.60f, 0.62f, 0.72f), StylePreference.pick(0.76f, 0.74f, 0.76f, 0.78f)),
    body = Color.hsl(h, StylePreference.pick(0.48f, 0.30f, 0.48f, 0.58f), StylePreference.pick(0.62f, 0.60f, 0.62f, 0.66f)),
    dot = Color.hsl(h, StylePreference.pick(0.62f, 0.66f, 0.62f, 0.72f), StylePreference.pick(0.70f, 0.68f, 0.70f, 0.72f)),
)

private fun macaron(h: Float) = if (themeDark) macaronDark(h) else macaronLight(h)

/**
 * 课程卡配色色相。
 *
 * ── 为什么不是均匀 12 等分 ────────────────────────────────────
 * 原来用 0/25/50/85/... 其中 0-60° 有 3 个暖色（红/橙/黄），
 * 12 门课时会有 1/4 的卡片偏黄，整体画面发暖。
 *
 * 改成冷色为主：暖色只留 30°（橙）一个，其余分布在青蓝紫绿区间。
 * 这样多门课时画面偏冷静，与深蓝 brand 同调。
 */
private val COURSE_HUES = listOf(205f, 265f, 150f, 320f, 180f, 95f, 240f, 340f, 290f, 120f, 30f, 215f)
    .sorted()

/**
 * 课程配色表。
 *
 * ★ 必须是 getter 而不是 val：
 *   原来用 val 会在首次读取时求值并缓存，之后切深浅色不会重算，
 *   深色模式会一直显示浅色的淡底 —— 这是「切深色课程还是很亮」的根因之一。
 */
val CoursePalettes: List<CoursePalette> get() = COURSE_HUES.map { macaron(it) }

/** 按索引直接取色（星期图例、环形图等固定顺序场景） */
fun paletteAt(index: Int): CoursePalette {
    val idx = ((index % CoursePalettes.size) + CoursePalettes.size) % CoursePalettes.size
    return CoursePalettes[idx]
}

/**
 * 为一批课程名分配互不相同的颜色（≤12 门时绝不撞色；超出按名排序循环）。
 * 排序保证同一门课在不同页面/周次颜色稳定。
 */
fun paletteMapFor(names: Collection<String>): Map<String, CoursePalette> =
    names.distinct().sorted().mapIndexed { i, n -> n to paletteAt(i) }.toMap()

fun paletteFor(name: String): CoursePalette {
    val idx = ((name.hashCode() % CoursePalettes.size) + CoursePalettes.size) % CoursePalettes.size
    return CoursePalettes[idx]
}


// ══════════════════════════════════════════════════════════════════
// 语义辅助色（深色模式适配用）
//
// 为什么需要：全项目有 100 处写死的浅色（#F6F6F9、#FDECEC 等），
// 这些在浅色模式下是「淡底」，在深色模式下会变成刺眼的白块。
//
// 这里给出按语义分组的双模替代，UI 侧替换硬编码即可。
// ══════════════════════════════════════════════════════════════════

/** 次级填充：列表项、输入框底、内嵌小卡片 */
val FillSubtle: Color get() = if (themeDark) Color(0xFF1A1A1C) else Color(0xFFF6F6F9)  // ux:ignore

/** 三级填充：比 FillSubtle 再浅一档，用于纯装饰的色块 */
val FillFaint: Color get() = if (themeDark) Color(0xFF151517) else Color(0xFFF2F2F7)  // ux:ignore

/** 填充凸起：在卡片内需要「更亮一点」的区域 */
val FillRaised: Color get() = if (themeDark) Color(0xFF242427) else Color(0xFFF4F4F8)  // ux:ignore

/** 危险淡底：错误提示条、撞课格 */
val TintDanger: Color get() = if (themeDark) Color(0xFF3A1E1E) else Color(0xFFFDECEC)  // ux:ignore

/** 危险淡底（更浅）：删除按钮的 hover 态 */
val TintDangerSoft: Color get() = if (themeDark) Color(0xFF301A1A) else Color(0xFFFFF1F0)  // ux:ignore

/** 成功淡底 */
val TintSuccess: Color get() = if (themeDark) Color(0xFF15301F) else Color(0xFFE4F7EF)  // ux:ignore

/** 警告淡底 */
val TintWarning: Color get() = if (themeDark) Color(0xFF3A2E14) else Color(0xFFFEF3E0)  // ux:ignore

/** 信息淡底 */
val TintInfo: Color get() = if (themeDark) Color(0xFF15263A) else Color(0xFFEBF8FF)  // ux:ignore

/** 品牌淡底 */
val TintBrand: Color get() = if (themeDark) Color(0xFF15263A) else Color(0xFFE8EDF4)  // ux:ignore

/** 中性淡底：卡片内的分隔块、图表背景 */
val TintNeutral: Color get() = if (themeDark) Color(0xFF1E1E20) else Color(0xFFEFF0F3)  // ux:ignore
