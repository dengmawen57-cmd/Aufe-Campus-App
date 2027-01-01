package com.aggapp.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsFill
import com.schedule.rachelding.ui.theme.cds.CdsRole

/**
 * 品牌令牌 —— 已并入 SchedR 的 CDS 体系。
 *
 * 保留原有的成员名（Indigo / Violet / Amber / Blue / Cyan / Gradient），
 * 但取值全部指向 CDS：主色深蓝、accent 蓝、警示黄，明暗自动翻转。
 * 三页里几十处 `Brand.Indigo` 这类引用因此一次到位，不用逐个改。
 * 平台品牌色（拼多多红 / 淘宝橙 / 京东红 / 顺丰蓝）不动，只做点缀。
 */
object Brand {
    /** 主操作色（CDS brand fill） */
    val Indigo: Color get() = CdsBrand.fill

    /** 次级强调（CDS accent） */
    val Violet: Color get() = CdsFill.accent

    /** 提示 / 警示 */
    val Amber: Color get() = CdsRole.warning

    /** 深一档的品牌文字色 */
    val IndigoDeep: Color get() = CdsBrand.ink

    /** 辅助蓝 */
    val Blue: Color get() = CdsFill.accent

    /** 浅品牌底 */
    val Cyan: Color get() = CdsBrand.soft

    /** 品牌渐变（主 → accent），头部与主按钮共用 */
    val Gradient: Brush get() = Brush.horizontalGradient(listOf(CdsBrand.fill, CdsFill.accent))
    val GradientVertical: Brush get() = Brush.verticalGradient(listOf(CdsBrand.fill, CdsFill.accent))

    /** 各平台品牌色（胶囊选中底色、登录态标识）—— 保持原样，只做点缀 */
    val PlatformColor = mapOf(
        com.aggapp.core.model.Platform.PDD to Color(0xFFE02E24),
        com.aggapp.core.model.Platform.TAOBAO to Color(0xFFFF6A00),
        com.aggapp.core.model.Platform.JD to Color(0xFFE1251B),
        com.aggapp.core.model.Platform.SF to Color(0xFF00396F),
        com.aggapp.core.model.Platform.RYLL to Color(0xFF00A0E9),
    )
}
