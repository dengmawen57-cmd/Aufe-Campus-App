package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.foundation.background
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import cn.aufe.campus.ujing.ui.theme.cds.CdsLayout
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import cn.aufe.campus.ujing.ui.theme.cds.CdsRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ujing.ui.common.emilTap
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.Hairline
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.theme.appBackground

/**
 * 洗衣房详情 / 预约洗衣页。
 *
 * 版式照官方那张「预约洗衣」页：店名 + 设备类型胶囊 + 套餐卡（含洗衣液/除菌液加购）
 * + 温馨提示 + 底部「立即下单」。数据来自三个接口：
 *   app/washer/store/info            店铺与设备类型、提示
 *   app/washer/devices/program/info  套餐 + 加购（价格单位：分）
 *   orders/create                    下单（点按钮才发）
 */
@Composable
internal fun UJingWasherStoreScreen(s: UJingUiState, model: UJingViewModel) {
    // 系统返回键 = 退回洗衣列表
    androidx.activity.compose.BackHandler(enabled = true) { model.closeWasherStore() }

    val store = s.washerStore
    val sel = s.washerPrograms.firstOrNull { it.id == s.washerSelProgram }
        ?: s.washerPrograms.firstOrNull()
    val addonSum = sel?.addons?.sumOf { a ->
        val picked = s.washerSelAddons[a.key] ?: 0
        a.options.firstOrNull { it.id == picked }?.priceFen ?: 0
    } ?: 0
    // 烘干按每 10 分钟一份 basePrice 计（官方文案「每10分钟 ¥X」）
    val dryExtra = if (s.washerDryMinutes > 0) (s.washerDryMinutes / 10) * (sel?.basePriceFen ?: 0) else 0
    val totalFen = (sel?.basePriceFen ?: 0) + addonSum + dryExtra

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 顶栏
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).emilTap(onTap = model::closeWasherStore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CdsIcons.ArrowBack, "返回", tint = InkDark, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(CdsSpace.xs))
            Text(
                "预约洗衣",
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                modifier = Modifier.weight(1f),
            )
            if (s.washerBusy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = UJingInk)
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CdsLayout.gutter),
        ) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(store?.name.orEmpty(), fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = InkDark)
            if (!store?.campus.isNullOrBlank()) {
                Spacer(Modifier.height(CdsSpace.hairline))
                Text(store.campus, fontSize = CdsType.bodySm, color = InkGray)
            }

            // ── 设备类型胶囊：波轮机 闲1/共1
            if (!store?.deviceTags.isNullOrEmpty()) {
                Spacer(Modifier.height(CdsSpace.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                    store.deviceTags.forEach { d ->
                        val on = d.deviceTypeId == s.washerDeviceTypeIdSel
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(if (on) UJingFill else (if (IsDark) Color.White.copy(alpha = 0.06f) else cn.aufe.campus.ujing.ui.theme.TintNeutral))
                                .emilTap(enabled = !s.washerBusy, onTap = { model.selectWasherDeviceType(d.deviceTypeId) })
                                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                d.name,
                                fontSize = CdsType.bodySm,
                                fontWeight = FontWeight.Medium,
                                color = if (on) Color.White else InkDark,
                            )
                            Spacer(Modifier.width(CdsSpace.xs))
                            Text(
                                "闲${d.idle}/共${d.total}",
                                fontSize = CdsType.caption,
                                color = if (on) Color.White.copy(alpha = 0.85f) else if (d.idle > 0) UJingInk else cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger,
                            )
                        }
                    }
                }
            }

            if (s.washerWaitMinutes > 0) {
                Spacer(Modifier.height(CdsSpace.xs))
                Text(
                    "现在没有空机 · 预计等 ${s.washerWaitMinutes} 分钟",
                    fontSize = CdsType.caption,
                    color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger,
                )
            }

            // 有在跑的订单：给一个直达入口，别让人退出去找
            if (s.washerRunning != null) {
                Spacer(Modifier.height(CdsSpace.sm))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(UJingInk.copy(alpha = 0.10f))
                        .emilTap(onTap = model::openWasherOrder)
                        .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("有洗衣正在进行", fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = UJingInk)
                    Spacer(Modifier.weight(1f))
                    Text("查看进度 ›", fontSize = CdsType.caption, color = UJingInk)
                }
            }

            Spacer(Modifier.height(CdsSpace.md))

            if (s.washerPrograms.isEmpty() && s.washerBusy) {
                Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = UJingInk)
                }
            }

            s.washerPrograms.forEach { p ->
                val on = p.id == (sel?.id ?: -1)
                ProgramCard(
                    program = p,
                    selected = on,
                    selectedAddons = s.washerSelAddons,
                    busy = s.washerBusy,
                    selfCleanAvailable = s.washerSelfCleanId > 0,
                    selfCleanOn = s.washerSelfCleanOn,
                    dryMinutes = s.washerDryMinutes,
                    onSelect = { model.selectWasherProgram(p.id) },
                    onToggleAddon = { key, optId -> model.toggleWasherAddon(key, optId) },
                    onToggleSelfClean = { model.setWasherSelfClean(it) },
                    onPickDry = { model.setWasherDryMinutes(it) },
                )
                Spacer(Modifier.height(CdsSpace.sm))
            }

            // ── 温馨提示
            val notice = store?.notice.orEmpty().ifBlank {
                s.washerPrograms.firstOrNull()?.desc.orEmpty()
            }
            if (notice.isNotBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(cn.aufe.campus.ujing.ui.theme.cds.CdsRole.dangerSoft)
                        .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                ) {
                    Text(notice, fontSize = CdsType.caption, color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(CdsSpace.md))
            }

            if (s.message != null) {
                Text(s.message, fontSize = CdsType.caption, color = InkMid)
                Spacer(Modifier.height(CdsSpace.sm))
            }
            Spacer(Modifier.height(CdsSpace.lg))
        }

        // ── 底部下单条
        //   ★ 主界面是悬浮玻璃底栏，它画在这一页之上（无法被覆盖），
        //     所以这里留出 96dp 空档，按钮才不会被压在底栏底下。
        Column(
            Modifier
                .fillMaxWidth()
                .background(if (IsDark) cn.aufe.campus.ujing.ui.theme.FillSubtle else CardWhite),
        ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "合计 ￥%.2f".format(totalFen / 100.0),
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.Bold,
                    color = UJingInk,
                )
                Text(
                    sel?.let { "${it.name} · ${it.minutes} 分钟" }.orEmpty(),
                    fontSize = CdsType.caption,
                    color = InkGray,
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (s.washerBusy || sel == null) UJingFill.copy(alpha = 0.45f) else UJingFill)
                    .emilTap(enabled = !s.washerBusy && sel != null, onTap = { model.submitWasherStoreOrder() })
                    .padding(horizontal = 28.dp, vertical = CdsSpace.md),
            ) {
                Text(
                    if (s.washerBusy) "提交中…" else "立即下单",
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun ProgramCard(
    program: WasherProgram,
    selected: Boolean,
    selectedAddons: Map<String, Int>,
    busy: Boolean,
    selfCleanAvailable: Boolean,
    selfCleanOn: Boolean,
    dryMinutes: Int,
    onSelect: () -> Unit,
    onToggleAddon: (String, Int) -> Unit,
    onToggleSelfClean: (Boolean) -> Unit,
    onPickDry: (Int) -> Unit,
) {
    // 选中：浅紫底 + 紫描边（浅色主题下也能看清字）；
    // 未选中：白底 + 发丝边，价格弱化。
    val cardBg = when {
        selected -> UJingSoft
        IsDark -> Color.White.copy(alpha = 0.05f)
        else -> CardWhite
    }
    val titleInk = InkDark
    val subInk = InkMid

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(cardBg)
            .border(
                if (selected) 1.dp else 0.5.dp,
                if (selected) UJingInk.copy(alpha = 0.55f) else Hairline,
                RoundedCornerShape(CdsRadius.xxl),
            )
            .clickable(enabled = !busy, onClick = onSelect),
    ) {
        // 头：名称 + 时长 + 价格
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${program.name}-${program.minutes}分钟",
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.SemiBold,
                    color = titleInk,
                )
                if (program.tags.isNotEmpty()) {
                    Spacer(Modifier.height(CdsSpace.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                        program.tags.take(3).forEach { t ->
                            Text(
                                t,
                                fontSize = CdsType.caption,
                                color = subInk,
                                modifier = Modifier
                                    .border(0.5.dp, subInk.copy(alpha = 0.35f), RoundedCornerShape(CdsRadius.sm))
                                    .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
                            )
                        }
                    }
                }
            }
            Text(
                "￥%.2f".format(program.basePriceFen / 100.0),
                fontSize = CdsType.title,
                fontWeight = FontWeight.Bold,
                color = if (selected) UJingInk else subInk,
            )
        }

        // 加购：只有选中这张套餐才展开（未选中的卡不铺两行加购，省高度也更清楚）
        androidx.compose.animation.AnimatedVisibility(
            visible = selected,
            enter = androidx.compose.animation.expandVertically() +
                androidx.compose.animation.fadeIn(
                    androidx.compose.animation.core.tween(
                        cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durBase,
                    ),
                ),
            exit = androidx.compose.animation.shrinkVertically() +
                androidx.compose.animation.fadeOut(
                    androidx.compose.animation.core.tween(
                        cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durFast,
                    ),
                ),
        ) {
            Column(Modifier.padding(horizontal = CdsLayout.gutter).padding(bottom = CdsSpace.xs)) {
                // 官方给洗衣液和除菌液返回的是同一句投放说明，逐个渲染会重复两遍，
                // 这里先去重，最后统一显示一次
                val tips = program.addons.map { it.tip }.filter { it.isNotBlank() }.distinct()
                program.addons.forEach { addon ->
                    val picked = selectedAddons[addon.key] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(addon.name, fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = titleInk)
                        if (addon.tags.isNotEmpty()) {
                            Spacer(Modifier.width(CdsSpace.xs))
                            Text(
                                addon.tags.joinToString(" · "),
                                fontSize = CdsType.caption,
                                color = subInk.copy(alpha = 0.85f),
                            )
                        }
                    }
                    Spacer(Modifier.height(CdsSpace.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                        addon.options.forEach { opt ->
                            val on = picked == opt.id
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.lg))
                                    .background(if (on) UJingFill else (if (IsDark) Color.White.copy(alpha = 0.06f) else Color.White))
                                    .border(
                                        0.5.dp,
                                        if (on) UJingInk else Hairline,
                                        RoundedCornerShape(CdsRadius.lg),
                                    )
                                    .clickable(enabled = !busy) { onToggleAddon(addon.key, opt.id) }
                                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, if (on) Color.White else InkGray, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (on) {
                                        Box(
                                            Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(Color.White),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(CdsSpace.xs))
                                Text(
                                    opt.name,
                                    fontSize = CdsType.caption,
                                    color = if (on) Color.White else titleInk,
                                )
                                Spacer(Modifier.width(CdsSpace.sm))
                                Text(
                                    "￥%.2f".format(opt.priceFen / 100.0),
                                    fontSize = CdsType.caption,
                                    fontWeight = FontWeight.Medium,
                                    color = if (on) Color.White.copy(alpha = 0.92f) else CdsRole.warning,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(CdsSpace.sm))
                }
                tips.forEach { tip ->
                    Text(tip, fontSize = CdsType.caption, color = subInk.copy(alpha = 0.8f))
                    Spacer(Modifier.height(CdsSpace.hairline))
                }

                // 筒自洁：官方 feature.selfCleanId，属于下单参数而不是加购项
                if (selfCleanAvailable) {
                    Spacer(Modifier.height(CdsSpace.xs))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("筒自洁", fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = titleInk)
                        Spacer(Modifier.width(CdsSpace.xs))
                        Text("先洗机器再洗衣", fontSize = CdsType.caption, color = subInk)
                        Spacer(Modifier.weight(1f))
                        // 圆形勾选：空圈 → 选中填紫 + 白勾
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (selfCleanOn) UJingFill else Color.Transparent)
                                .border(
                                    if (selfCleanOn) 0.dp else 1.dp,
                                    if (selfCleanOn) UJingInk else InkGray.copy(alpha = 0.6f),
                                    CircleShape,
                                )
                                .clickable(enabled = !busy) { onToggleSelfClean(!selfCleanOn) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selfCleanOn) {
                                // 手绘对勾，不依赖具体图标包里的 Check
                                androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
                                    val w = size.width
                                    val h = size.height
                                    val path = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(w * 0.18f, h * 0.52f)
                                        lineTo(w * 0.42f, h * 0.76f)
                                        lineTo(w * 0.84f, h * 0.26f)
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color.White,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = w * 0.16f,
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                // 烘干机：按每 10 分钟一份计费
                if (program.dryOptions.isNotEmpty()) {
                    Spacer(Modifier.height(CdsSpace.sm))
                    Text("烘干时长（每 10 分钟 ￥%.2f）".format(program.basePriceFen / 100.0), fontSize = CdsType.caption, color = titleInk)
                    Spacer(Modifier.height(CdsSpace.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                        (listOf(0) + program.dryOptions).forEach { m ->
                            val on = dryMinutes == m
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.lg))
                                    .background(if (on) UJingInk else Color.White)
                                    .border(0.5.dp, if (on) UJingInk else Hairline, RoundedCornerShape(CdsRadius.lg))
                                    .clickable(enabled = !busy) { onPickDry(m) }
                                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                            ) {
                                Text(
                                    if (m == 0) "不烘干" else "$m 分钟",
                                    fontSize = CdsType.caption,
                                    color = if (on) Color.White else titleInk,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
