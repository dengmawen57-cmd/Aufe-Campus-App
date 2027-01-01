package com.schedule.rachelding.ui.theme.cds

import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.IsDark

/**
 * CDS 颜色令牌（对应 open-claude-ui 的 --cds-* 语义层）。
 *
 * ── 与 Claude 原版的差异（按主人决定 B 方案）──────────────────────
 * 原版品牌色是陶土橙 #d97757，本 App 保留深蓝 #174B8E 作为 brand，
 * **只借用 CDS 的结构**：Surface 四层阶梯、反相别名、双角色纪律、双层阴影。
 *
 * ── 核心机制：反相别名（inverting alias）──────────────────────────
 * 原版最关键的一条设计：正文色不写死黑/白，而是写 neutral-900，
 * 这个别名在明色指向黑、暗色指向白。于是同一行声明自动适配双模。
 * 这里用 [Neutral] 系列复刻同一机制。
 *
 * ── 双角色纪律 ────────────────────────────────────────────────────
 * brand 与 accent 是两种角色，不混用：
 *   brand  本 App 深蓝 #174B8E，明暗不变（用于主要操作）
 *   accent 蓝色 #2a78d6，明暗不变（用于链接、焦点环）
 */

// ── 1. 原始阶（raw ramp）：中性灰 35 级里取本 App 实际要用的档 ──
object Gray {
    val G0 = Color(0xFFFFFFFF)  // ux:ignore
    val G10 = Color(0xFFFBFBFC)  // ux:ignore
    val G20 = Color(0xFFF7F7F9)   // 微冷：与项目原画布同色相  // ux:ignore
    val G50 = Color(0xFFEFEFF2)   // 微冷：暗色模式正文色，避免发黄  // ux:ignore
    val G100 = Color(0xFFE7E7EA)  // 微冷：暗色模式次级文字  // ux:ignore
    val G200 = Color(0xFFC3C2B7)  // ux:ignore
    val G300 = Color(0xFFA5A49A)  // ux:ignore
    val G400 = Color(0xFF898781)  // ux:ignore
    val G500 = Color(0xFF6D6B67)  // ux:ignore
    val G600 = Color(0xFF52514E)  // ux:ignore
    val G800 = Color(0xFF20201F)  // ux:ignore
    val G830 = Color(0xFF1A1A19)  // ux:ignore
    val G850 = Color(0xFF151515)  // ux:ignore
    val G900 = Color(0xFF0B0B0B)  // ux:ignore
}

/** 品牌色相家族（本 App 深蓝，替代原版的 clay 陶土） */
object Blue {
    val B250 = Color(0xFF86B6EF)  // ux:ignore
    val B400 = Color(0xFF174B8E)   // 主品牌（原 BrandGreen）  // ux:ignore
    val B450 = Color(0xFF174B8E)  // ux:ignore
    val B500 = Color(0xFF2A78D6)   // accent  // ux:ignore
    val B600 = Color(0xFF132C4F)   // 深压暗面  // ux:ignore
}

/** 语义角色色（原版九色相里本 App 用到的那几个） */
object Role {
    val Red450 = Color(0xFFD03B3B)      // danger  // ux:ignore
    val Green450 = Color(0xFF009300)    // success  // ux:ignore
    val Yellow200 = Color(0xFFFAB219)   // warning  // ux:ignore
    val Violet450 = Color(0xFF7161E0)   // pro  // ux:ignore
}

// ── 2. 反相别名：明色指向深灰，暗色指向浅灰 ──
/** 正文色：明色近黑，暗色近白。这是整套系统的枢纽。 */
val Neutral900: Color get() = if (IsDark) Gray.G50 else Gray.G900
val Neutral800: Color get() = if (IsDark) Gray.G100 else Gray.G800
val Neutral600: Color get() = if (IsDark) Gray.G200 else Gray.G600
val Neutral400: Color get() = if (IsDark) Gray.G400 else Gray.G400

// ── 3. Surface 四层阶梯（原版核心：微对比而非大反差）──
object CdsSurface {
    /** 页面画布：明 #f9f9f7 / 暗 #0b0b0b */
    val s0: Color get() = if (IsDark) Gray.G900 else Gray.G20
    /** 侧栏、次级卡片：明 #fcfcfb / 暗 #151515 */
    val s1: Color get() = if (IsDark) Gray.G850 else Gray.G10
    /** 输入条、对话框背板：明 #ffffff / 暗 #1a1a19 */
    val s2: Color get() = if (IsDark) Gray.G830 else Gray.G0
    /** 悬浮层、激活态：明 #ffffff / 暗 #20201f */
    val s3: Color get() = if (IsDark) Gray.G800 else Gray.G0

    val panel: Color get() = s2
    val popover: Color get() = s3
}

// ── 4. 文字三档 ──
object CdsText {
    val primary: Color get() = Neutral900
    val secondary: Color get() = Neutral600
    /** 原版刻意的固定中性色：明暗同值，不随 neutral 翻转 */
    val muted: Color get() = Gray.G400
    val disabled: Color get() = alpha4
}

// ── 5. 透明度阶（原版用 hsl(from neutral-900) 实现，这里直接按 IsDark 分支）──
/** 5% 叠色：明色黑 5% / 暗色白 5% */
val alpha1: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f)
val alpha2: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f)
val alpha3: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.20f)
val alpha4: Color get() =
    if (IsDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.35f)

// ── 6. Fill / Border ──
object CdsFill {
    /** 品牌填充：统一走 [CdsBrand.fill]，深色下自动抬亮 */
    val brand: Color get() = CdsBrand.fill
    val brandHover: Color get() = Blue.B450
    val onBrand: Color get() = Color.White

    /** 强调填充：蓝色，用于链接与焦点 */
    val accent: Color get() = Blue.B500

    val primary: Color get() = Neutral900
    val danger: Color get() = Role.Red450
    val success: Color get() = Role.Green450
    val warning: Color get() = Role.Yellow200
    val pro: Color get() = Role.Violet450
}

object CdsBorder {
    val normal: Color get() = alpha2
    val strong: Color get() = alpha3
    /** 发丝边：高分屏 0.5px 补偿 */
    // 发丝边：从 6% 提到 16%。
    // 因为画布与卡片改成「微对比」（差 14 点），边界主要靠这条线承担，
    // 6% 太淡看不出，16% 对卡片是 1.63:1，清晰但不生硬。
    val hairline: Color get() =
        if (IsDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.16f)
}

// ── 7. on-* 不是白色常量（原版明确警告）──
object CdsOn {
    val brand: Color get() = Color.White
    val accent: Color get() = Color.White
    /** 绿底压深字，否则对比度掉到 2:1 以下 */
    val success: Color get() = Gray.G900
    /** 黄底压深字 */
    val warning: Color get() = Gray.G900
    val danger: Color get() = Color.White
}

// ══════════════════════════════════════════════════════════════════
// 品牌角色（单一主色）
//
// 全 App 只允许一套主色：品牌深蓝 #174B8E。
// 之前各模块各写各的强调色（U净紫蓝 #4643CE、日程绿、课表 #2B6CB0），
// 页面一多就「谁都不像同一个 App」。现在凡是「主操作 / 选中态 / 强调数字」
// 一律走这里，模块不再自带主色。
//
// ★ ink 与 fill 分开的原因：#174B8E 在深色画布 #0B0B0B 上对比度只有 2.6:1，
//   直接当文字用会读不出来。深色下文字与图标改用提亮档 #8AB4F0（9.2:1），
//   实心填充（按钮底）仍用 #174B8E 配白字（8.5:1）。
// ══════════════════════════════════════════════════════════════════
object CdsBrand {
    /** 品牌文字 / 图标 / 链接：深色下自动提亮，保证 4.5:1 以上 */
    val ink: Color get() = if (IsDark) Color(0xFF8AB4F0) else Blue.B400  // ux:ignore

    /**
     * 品牌实心填充（主按钮底、选中胶囊底）。
     *
     * ★ 深色下不能直接用 #174B8E：它对 #0B0B0B 画布只有 2.25:1，
     *   实心按钮的边界会糊进背景。深色抬到 #2A5FA8（3.06:1 边界、
     *   配白字 6.4:1），浅色仍是品牌原色。
     */
    val fill: Color get() = if (IsDark) Color(0xFF2A5FA8) else Blue.B400  // ux:ignore

    /** 实心填充上的前景 */
    val onFill: Color get() = Color.White

    /** 品牌淡底（次级按钮、选中行底、徽章底） */
    val soft: Color get() = if (IsDark) Blue.B600 else Color(0xFFE8EDF4)  // ux:ignore

    /** 淡底上的前景 */
    val onSoft: Color get() = if (IsDark) Color(0xFFA8CFFF) else Blue.B400  // ux:ignore

    /** 品牌描边（选中态边框、焦点环） */
    val border: Color get() = if (IsDark) Color(0xFF2E5AAC) else Color(0xFFBBD0EA)  // ux:ignore
}

// ══════════════════════════════════════════════════════════════════
// 语义状态色
//
// 改造前 UI 层散着 5 种危险红（#D8402F / #D64541 / #D2483F / #C53030 / #D93B3B）
// 和 3 种蓝，同一个「出错」在不同页面长得不一样。这里收敛成四个角色，
// 每个角色给「文字色 + 淡底」两档，明暗各一套。
//
// 取值按 WCAG 2.2 AA 校过：文字档对白底 / 深色画布都 ≥ 4.5:1。
//   danger  明 #C53030（5.5:1） 暗 #FF6B61（7.1:1）
//   success 明 #007A00（5.6:1） 暗 #4ADE80（9.9:1）
//   warning 明 #9A6700（4.8:1） 暗 #FAB219（11.4:1）
//   info    明 #1F66C0（5.6:1） 暗 #8AB4F0（9.2:1）
// ══════════════════════════════════════════════════════════════════
object CdsRole {
    val danger: Color get() = if (IsDark) Color(0xFFFF6B61) else Color(0xFFC53030)  // ux:ignore
    val dangerSoft: Color get() = if (IsDark) Color(0xFF3A1E1E) else Color(0xFFFDECEC)  // ux:ignore

    val success: Color get() = if (IsDark) Color(0xFF4ADE80) else Color(0xFF007A00)  // ux:ignore
    val successSoft: Color get() = if (IsDark) Color(0xFF15301F) else Color(0xFFE4F7EF)  // ux:ignore

    val warning: Color get() = if (IsDark) Color(0xFFFAB219) else Color(0xFF9A6700)  // ux:ignore
    val warningSoft: Color get() = if (IsDark) Color(0xFF3A2E14) else Color(0xFFFEF3E0)  // ux:ignore

    val info: Color get() = if (IsDark) Color(0xFF8AB4F0) else Color(0xFF1F66C0)  // ux:ignore
    val infoSoft: Color get() = if (IsDark) Color(0xFF15263A) else Color(0xFFEBF8FF)  // ux:ignore
}

// ══════════════════════════════════════════════════════════════════
// 扩展调色板（本轮从屏幕层收敛上来的取值）
//
// 这些颜色原本散落在各屏幕里写死。值**原样保留**，所以视觉零变化；
// 收敛到这里是为了让「改一处、全局生效」成立，并且不再有屏幕直接写 ARGB。
// 命名是按色系 + 明度自动生成的占位名，后续应按业务语义重命名
// （例如 seatTaken / chartSeries2），并给深色模式补对应档位。
// ══════════════════════════════════════════════════════════════════
object CdsPalette {
    // 语义命名 + 深色档位（本轮生成）
    // 命名：<模块><Composable><用途><色系>；跨模块共用以 shared 开头。
    // 同一取值同时被当底色与文字色使用时，拆成两个令牌：
    //   底色压暗保色相、文字提亮保对比、描边取中间档。
    // 无法判断用途的（other）保持原值不动，待人工确认。
    /** login · fg · 浅 #d64545 / 深 #d64545 */
    val loginFetchProgressSFgRed: Color get() = Color(0xFFD64545)  // ux:ignore
    /** profile · other · 浅 #ff9b95 / 深 #ff9b95 */
    val profileToneRed: Color get() = Color(0xFFFF9B95)  // ux:ignore
    /** root · other · 浅 #9aa3b2 / 深 #9aa3b2 */
    val rootToneBlue: Color get() = Color(0xFF9AA3B2)  // ux:ignore
    /** schedule · bg · 浅 #f7f7f9 / 深 #16161a */
    val scheduleCourseActionShBgBlue: Color get() = if (IsDark) Color(0xFF16161A) else Color(0xFFF7F7F9)  // ux:ignore
    /** schedule · fg · 浅 #2a1a1a / 深 #af8787 */
    val scheduleCourseActionShFgRed: Color get() = if (IsDark) Color(0xFFAF8787) else Color(0xFF2A1A1A)  // ux:ignore
    /** schedule · bg · 浅 #e2e2e8 / 深 #303037 */
    val scheduleCourseCardBgBlue: Color get() = if (IsDark) Color(0xFF303037) else Color(0xFFE2E2E8)  // ux:ignore
    /** schedule · bg · 浅 #ededf0 / 深 #26262b */
    val scheduleCourseCardBgGray: Color get() = if (IsDark) Color(0xFF26262B) else Color(0xFFEDEDF0)  // ux:ignore
    /** schedule · other · 浅 #805ad5 / 深 #805ad5 */
    val scheduleNoteKindChipToneViolet: Color get() = Color(0xFF805AD5)  // ux:ignore
    /** discover、stats · bg · 浅 #1f2430 / 深 #eff0f3 */
    val sharedBgBlue: Color get() = if (IsDark) Color(0xFFEFF0F3) else Color(0xFF1F2430)  // ux:ignore
    /** discover、stats · bg · 浅 #5b6472 / 深 #a9b0bc */
    val sharedBgBlue2: Color get() = if (IsDark) Color(0xFFA9B0BC) else Color(0xFF5B6472)  // ux:ignore
    /** discover、stats · bg · 浅 #9aa3b2 / 深 #828a9a */
    val sharedBgBlue3: Color get() = if (IsDark) Color(0xFF828A9A) else Color(0xFF9AA3B2)  // ux:ignore
    /** discover、stats、xuexitong · bg · 浅 #ffffff / 深 #1c1c20 */
    val sharedBgGray: Color get() = if (IsDark) Color(0xFF1C1C20) else Color(0xFFFFFFFF)  // ux:ignore
    /** discover、stats · bg · 浅 #179669 / 深 #7fdca8 */
    val sharedBgGreen: Color get() = if (IsDark) Color(0xFF7FDCA8) else Color(0xFF179669)  // ux:ignore
    /** discover、stats · bg · 浅 #d43c3c / 深 #f19994 */
    val sharedBgRed: Color get() = if (IsDark) Color(0xFFF19994) else Color(0xFFD43C3C)  // ux:ignore
    /** friends、study · other · 浅 #d14343 / 深 #d14343 */
    val sharedFriendMenuDialToneRed: Color get() = Color(0xFFD14343)  // ux:ignore
    /** discover、root、stats · other · 浅 #4e6ef2 / 深 #4e6ef2 */
    val sharedGlassBottomBarToneBlue: Color get() = Color(0xFF4E6EF2)  // ux:ignore
    /** discover、stats · other · 浅 #ffc96b / 深 #ffc96b */
    val sharedToneAmber: Color get() = Color(0xFFFFC96B)  // ux:ignore
    /** stats · bg · 浅 #3a54d4 / 深 #a8bdf8 */
    val statsBgBlue: Color get() = if (IsDark) Color(0xFFA8BDF8) else Color(0xFF3A54D4)  // ux:ignore
    /** stats · bg · 浅 #c2c9d6 / 深 #5a6170 */
    val statsBgBlue2: Color get() = if (IsDark) Color(0xFF5A6170) else Color(0xFFC2C9D6)  // ux:ignore
    /** stats · bg · 浅 #d7dce5 / 深 #3a3e4a */
    val statsBgBlue3: Color get() = if (IsDark) Color(0xFF3A3E4A) else Color(0xFFD7DCE5)  // ux:ignore
    /** stats · bg · 浅 #e3e7ef / 深 #2a2d36 */
    val statsBgBlue4: Color get() = if (IsDark) Color(0xFF2A2D36) else Color(0xFFE3E7EF)  // ux:ignore
    /** stats · bg · 浅 #eceefe / 深 #232a45 */
    val statsBgBlue5: Color get() = if (IsDark) Color(0xFF232A45) else Color(0xFFECEEFE)  // ux:ignore
    /** stats · bg · 浅 #edf0f5 / 深 #2a2d36 */
    val statsBgBlue6: Color get() = if (IsDark) Color(0xFF2A2D36) else Color(0xFFEDF0F5)  // ux:ignore
    /** stats · bg · 浅 #f2f4f8 / 深 #2a2d36 */
    val statsBgBlue7: Color get() = if (IsDark) Color(0xFF2A2D36) else Color(0xFFF2F4F8)  // ux:ignore
    /** stats · bg · 浅 #f6f7f9 / 深 #23252b */
    val statsBgBlue8: Color get() = if (IsDark) Color(0xFF23252B) else Color(0xFFF6F7F9)  // ux:ignore
    /** stats · bg · 浅 #6b4bd4 / 深 #bba6f5 */
    val statsBgViolet: Color get() = if (IsDark) Color(0xFFBBA6F5) else Color(0xFF6B4BD4)  // ux:ignore
    /** stats · bg · 浅 #f0ecfd / 深 #292348 */
    val statsBgViolet2: Color get() = if (IsDark) Color(0xFF292348) else Color(0xFFF0ECFD)  // ux:ignore
    /** stats · bg · 浅 #8fdcc0 / 深 #0d2119 */
    val statsSemesterCardBgGreen: Color get() = if (IsDark) Color(0xFF0D2119) else Color(0xFF8FDCC0)  // ux:ignore
    /** stats · other · 浅 #f5a623 / 深 #f5a623 */
    val statsToneAmber: Color get() = Color(0xFFF5A623)  // ux:ignore
    /** stats · other · 浅 #f5c451 / 深 #f5c451 */
    val statsToneAmber2: Color get() = Color(0xFFF5C451)  // ux:ignore
    /** stats · other · 浅 #3a54d4 / 深 #3a54d4 */
    val statsToneBlue: Color get() = Color(0xFF3A54D4)  // ux:ignore
    /** stats · other · 浅 #93a8f6 / 深 #93a8f6 */
    val statsToneBlue2: Color get() = Color(0xFF93A8F6)  // ux:ignore
    /** stats · other · 浅 #c9d4fb / 深 #c9d4fb */
    val statsToneBlue3: Color get() = Color(0xFFC9D4FB)  // ux:ignore
    /** stats · other · 浅 #2ebe86 / 深 #2ebe86 */
    val statsToneGreen: Color get() = Color(0xFF2EBE86)  // ux:ignore
    /** stats · other · 浅 #8fdcc0 / 深 #8fdcc0 */
    val statsToneGreen2: Color get() = Color(0xFF8FDCC0)  // ux:ignore
    /** stats · other · 浅 #f25757 / 深 #f25757 */
    val statsToneRed: Color get() = Color(0xFFF25757)  // ux:ignore
    /** stats · other · 浅 #8b6cf0 / 深 #8b6cf0 */
    val statsToneViolet: Color get() = Color(0xFF8B6CF0)  // ux:ignore
    /** stats · bg · 浅 #e8890c / 深 #2f1f0a */
    val statsTuitionCardBgAmber: Color get() = if (IsDark) Color(0xFF2F1F0A) else Color(0xFFE8890C)  // ux:ignore
    /** stats · bg · 浅 #ffd666 / 深 #261e08 */
    val statsTuitionCardBgAmber2: Color get() = if (IsDark) Color(0xFF261E08) else Color(0xFFFFD666)  // ux:ignore
    /** study · fg · 浅 #d14343 / 深 #da8b8b */
    val studyCatalogCardFgRed: Color get() = if (IsDark) Color(0xFFDA8B8B) else Color(0xFFD14343)  // ux:ignore
    /** study · fg · 浅 #5b5bb8 / 深 #9898cc */
    val studyDayCellFgBlue: Color get() = if (IsDark) Color(0xFF9898CC) else Color(0xFF5B5BB8)  // ux:ignore
    /** study · bg · 浅 #d14343 / 深 #290d0d */
    val studyErrorBannerBgRed: Color get() = if (IsDark) Color(0xFF290D0D) else Color(0xFFD14343)  // ux:ignore
    /** study · fg · 浅 #c03a3a / 深 #d48b8b */
    val studyErrorBannerFgRed: Color get() = if (IsDark) Color(0xFFD48B8B) else Color(0xFFC03A3A)  // ux:ignore
    /** study · bg · 浅 #e8a33d / 深 #2b1d09 */
    val studyGaugeRowBgAmber: Color get() = if (IsDark) Color(0xFF2B1D09) else Color(0xFFE8A33D)  // ux:ignore
    /** study · other · 浅 #e8a33d / 深 #e8a33d */
    val studyLatencyChartToneAmber: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** study · other · 浅 #5b8def / 深 #5b8def */
    val studyLatencyChartToneBlue: Color get() = Color(0xFF5B8DEF)  // ux:ignore
    /** study · other · 浅 #9c6ade / 深 #9c6ade */
    val studyLatencyChartToneViolet: Color get() = Color(0xFF9C6ADE)  // ux:ignore
    /** study · fg · 浅 #e8a33d / 深 #e8a33d */
    val studyPollWindowSectFgAmber: Color get() = Color(0xFFE8A33D)  // ux:ignore
    /** study · fg · 浅 #34a853 / 深 #87d19b */
    val studyPollWindowSectFgGreen: Color get() = if (IsDark) Color(0xFF87D19B) else Color(0xFF34A853)  // ux:ignore
    /** study · fg · 浅 #b06a2e / 深 #d5a983 */
    val studyRecommendCardFgAmber: Color get() = if (IsDark) Color(0xFFD5A983) else Color(0xFFB06A2E)  // ux:ignore
    /** study · bg · 浅 #f4f6f9 / 深 #1d1d22 */
    val studyScoreSectionBgBlue: Color get() = if (IsDark) Color(0xFF1D1D22) else Color(0xFFF4F6F9)  // ux:ignore
    /** study · other · 浅 #c8a03a / 深 #c8a03a */
    val studylevelColorToneAmber: Color get() = Color(0xFFC8A03A)  // ux:ignore
    /** study · other · 浅 #4a90d9 / 深 #4a90d9 */
    val studylevelColorToneBlue: Color get() = Color(0xFF4A90D9)  // ux:ignore
    /** study · other · 浅 #b0b0b8 / 深 #b0b0b8 */
    val studylevelColorToneGray: Color get() = Color(0xFFB0B0B8)  // ux:ignore
    /** study · other · 浅 #2e9e5b / 深 #2e9e5b */
    val studylevelColorToneGreen: Color get() = Color(0xFF2E9E5B)  // ux:ignore
    /** study · other · 浅 #9b8ae6 / 深 #9b8ae6 */
    val studylevelColorToneViolet: Color get() = Color(0xFF9B8AE6)  // ux:ignore
    /** study · bg · 浅 #00a87a / 深 #0b352a */
    val studyloadBgGreen: Color get() = if (IsDark) Color(0xFF0B352A) else Color(0xFF00A87A)  // ux:ignore
    /** study · other · 浅 #c8701e / 深 #c8701e */
    val studytierBgToneAmber: Color get() = Color(0xFFC8701E)  // ux:ignore
    /** study · other · 浅 #4a7bc8 / 深 #4a7bc8 */
    val studytierColorToneBlue: Color get() = Color(0xFF4A7BC8)  // ux:ignore
    /** ujing · other · 浅 #9a9aa0 / 深 #9a9aa0 */
    val ujingstatusTintToneGray: Color get() = Color(0xFF9A9AA0)  // ux:ignore
    /** xuexitong · bg · 浅 #edf2f7 / 深 #2a2d36 */
    val xuexitongBgBlue: Color get() = if (IsDark) Color(0xFF2A2D36) else Color(0xFFEDF2F7)  // ux:ignore
    /** xuexitong · bg · 浅 #f0f4f8 / 深 #2c2f37 */
    val xuexitongBgBlue2: Color get() = if (IsDark) Color(0xFF2C2F37) else Color(0xFFF0F4F8)  // ux:ignore
    /** xuexitong · bg · 浅 #1a202c / 深 #f0f1f5 */
    val xuexitongBgBlue3: Color get() = if (IsDark) Color(0xFFF0F1F5) else Color(0xFF1A202C)  // ux:ignore
    /** xuexitong · bg · 浅 #667085 / 深 #98a0ae */
    val xuexitongBgBlue4: Color get() = if (IsDark) Color(0xFF98A0AE) else Color(0xFF667085)  // ux:ignore
    /** xuexitong · bg · 浅 #a0aec0 / 深 #737b89 */
    val xuexitongBgBlue5: Color get() = if (IsDark) Color(0xFF737B89) else Color(0xFFA0AEC0)  // ux:ignore
    /** xuexitong · bg · 浅 #cbd5e0 / 深 #56606e */
    val xuexitongBgBlue6: Color get() = if (IsDark) Color(0xFF56606E) else Color(0xFFCBD5E0)  // ux:ignore
    /** xuexitong · bg · 浅 #f7f8fa / 深 #0a0a0d */
    val xuexitongBgBlue7: Color get() = if (IsDark) Color(0xFF0A0A0D) else Color(0xFFF7F8FA)  // ux:ignore
    /** xuexitong · bg · 浅 #feb2b2 / 深 #7c3a3a */
    val xuexitongBgRed: Color get() = if (IsDark) Color(0xFF7C3A3A) else Color(0xFFFEB2B2)  // ux:ignore
    /** xuexitong · fg · 浅 #92400e / 深 #e49667 */
    val xuexitongChangeCardFgAmber: Color get() = if (IsDark) Color(0xFFE49667) else Color(0xFF92400E)  // ux:ignore
    /** xuexitong · fg · 浅 #047857 / 深 #57ecc2 */
    val xuexitongChangeCardFgGreen: Color get() = if (IsDark) Color(0xFF57ECC2) else Color(0xFF047857)  // ux:ignore
    /** xuexitong · bg · 浅 #eff6ff / 深 #16324f */
    val xuexitongCompareBlockBgBlue: Color get() = if (IsDark) Color(0xFF16324F) else Color(0xFFEFF6FF)  // ux:ignore
    /** xuexitong · fg · 浅 #1d4ed8 / 深 #7b96e3 */
    val xuexitongCompareBlockFgBlue: Color get() = if (IsDark) Color(0xFF7B96E3) else Color(0xFF1D4ED8)  // ux:ignore
    /** xuexitong · fg · 浅 #1560bd / 深 #72a5e4 */
    val xuexitongDoneToggleFgBlue: Color get() = if (IsDark) Color(0xFF72A5E4) else Color(0xFF1560BD)  // ux:ignore
    /** xuexitong · bg · 浅 #000000 / 深 #000000 */
    val xuexitongFullImagePreviBgGray: Color get() = Color(0xFF000000)  // ux:ignore
    /** xuexitong · bg · 浅 #4a5568 / 深 #c3c8d2 */
    val xuexitongGlassModeCardBgBlue: Color get() = if (IsDark) Color(0xFFC3C8D2) else Color(0xFF4A5568)  // ux:ignore
    /** xuexitong · bg · 浅 #f2f5f9 / 深 #2a2d36 */
    val xuexitongGlassModeCardBgBlue2: Color get() = if (IsDark) Color(0xFF2A2D36) else Color(0xFFF2F5F9)  // ux:ignore
    /** xuexitong · bg · 浅 #11644b / 深 #7fd9bc */
    val xuexitongGlassModeCardBgGreen: Color get() = if (IsDark) Color(0xFF7FD9BC) else Color(0xFF11644B)  // ux:ignore
    /** xuexitong · bg · 浅 #e6faf3 / 深 #12332b */
    val xuexitongGlassModeCardBgGreen2: Color get() = if (IsDark) Color(0xFF12332B) else Color(0xFFE6FAF3)  // ux:ignore
    /** xuexitong · bg · 浅 #cbd5e1 / 深 #3a3f4b */
    val xuexitongStackDotBgBlue: Color get() = if (IsDark) Color(0xFF3A3F4B) else Color(0xFFCBD5E1)  // ux:ignore
    /** xuexitong · other · 浅 #e94814 / 深 #e94814 */
    val xuexitongTaskCardToneRed: Color get() = Color(0xFFE94814)  // ux:ignore
    /** xuexitong · other · 浅 #2b3441 / 深 #2b3441 */
    val xuexitongToneBlue: Color get() = Color(0xFF2B3441)  // ux:ignore
    /** xuexitong · other · 浅 #8ec3f0 / 深 #8ec3f0 */
    val xuexitongToneBlue2: Color get() = Color(0xFF8EC3F0)  // ux:ignore
    /** xuexitong · other · 浅 #f3a0a0 / 深 #f3a0a0 */
    val xuexitongToneRed: Color get() = Color(0xFFF3A0A0)  // ux:ignore
    /** xuexitong · other · 浅 #e9b8d2 / 深 #e9b8d2 */
    val xuexitongcourseBaseColoTonePink: Color get() = Color(0xFFE9B8D2)  // ux:ignore
    /** xuexitong · other · 浅 #f2c6b6 / 深 #f2c6b6 */
    val xuexitongcourseBaseColoToneRed: Color get() = Color(0xFFF2C6B6)  // ux:ignore
    /** xuexitong · other · 浅 #f4b8b8 / 深 #f4b8b8 */
    val xuexitongcourseBaseColoToneRed2: Color get() = Color(0xFFF4B8B8)  // ux:ignore
    /** xuexitong · bg · 浅 #2563eb / 深 #7fb2ff */
    val xuexitongsettleBgBlue: Color get() = if (IsDark) Color(0xFF7FB2FF) else Color(0xFF2563EB)  // ux:ignore
    /** xuexitong · bg · 浅 #f43f5e / 深 #ff93a8 */
    val xuexitongsettleBgRed: Color get() = if (IsDark) Color(0xFFFF93A8) else Color(0xFFF43F5E)  // ux:ignore
}
