package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.foundation.background
import cn.aufe.campus.ujing.ui.theme.cds.cdsTopHighlight
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsBrand
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import cn.aufe.campus.ujing.ui.theme.cds.CdsRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.aufe.campus.ujing.ui.theme.BrandGreen
import cn.aufe.campus.ujing.ui.theme.BrandGreenSoft
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.Hairline
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.theme.appBackground

/** U净 业务主色（取自官方 App 图标 #4643CE，按 Tgu 明暗基调调整饱和度） */
/**
 * U净模块强调色。
 *
 * ★ 改造前这里是模块自带的紫蓝 #4643CE / #9E9CF0，与全 App 的品牌深蓝
 *   #174B8E 并存 —— 两个主色出现在同一个底栏里，界面立刻「不像一个 App」。
 *   现在 U净不再自带主色，统一走品牌角色。
 *
 * 拆成两个的原因：文字与底色在深色模式下的取值不同 ——
 *   [UJingInk]  文字 / 图标 / 描边：深色用提亮档，保证 4.5:1
 *   [UJingFill] 实心底（选中胶囊、主按钮）：深色用抬亮档，配白字
 */
internal val UJingInk: Color get() = cn.aufe.campus.ujing.ui.theme.cds.CdsBrand.ink
internal val UJingFill: Color get() = cn.aufe.campus.ujing.ui.theme.cds.CdsBrand.fill
internal val UJingSoft: Color get() = cn.aufe.campus.ujing.ui.theme.cds.CdsBrand.soft

@Composable
fun UJingScreen(model: UJingViewModel) {
    val s by model.state.collectAsStateWithLifecycle()

    // ── 扫码：全 App 统一的 ui/scan（CameraX + ZXing Core，自绘取景框）
    // 饮水/吹风/洗衣共用同一个启动器，由 state.scanFor 决定结果分发给谁。
    val scanner = androidx.activity.compose.rememberLauncherForActivityResult(
        cn.aufe.campus.ujing.ui.scan.ScanContract()
    ) { raw ->
        if (raw != null) model.onScanResult(raw) else model.consumeScan()
    }

    // scanFor 从 null → 非 null 时触发一次扫码。
    // 相机权限由扫码页自己申请（内部有「去授权」按钮），这里不再重复弹一次。
    androidx.compose.runtime.LaunchedEffect(s.scanFor) {
        if (s.scanFor == null) return@LaunchedEffect
        scanner.launch(
            cn.aufe.campus.ujing.ui.scan.ScanContract.Request(
                title = "扫设备码",
                hint = "对准设备的二维码",
                subHint = "对准洗衣机上的二维码",
            )
        )
    }

    // 全屏子页与主页用 when 分支，不再用「早退」。
    // 早退的后果是：末尾那几个 Dialog（登录 / 充值 / 档位）根本没被组合，
    // 在订单页点「充值」什么都不出现，退回去才看见 —— 就是这个 bug。
    // 现在它们都挂在这层 Box 之外，任何子页都能被盖住。
    Box(Modifier.fillMaxSize()) {
        when {
            s.ordersOpen -> UJingOrdersScreen(s, model)
            s.washerOrderOpen -> UJingWasherOrderScreen(s, model)
            s.washerStoreOpen -> UJingWasherStoreScreen(s, model)
            else -> Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 标题行：U净 + 右上角登录/账户
        UJingHeader(
            s,
            onLogin = model::openLogin,
            onLogout = model::logout,
            onRecharge = model::openRecharge,
            onRefreshBalance = { model.refreshBalance(showSpinner = true) },
        )
        // ── U净洗衣：只保留洗衣业务（饮水 / 洗浴 / 吹风已移除）
        // ── 内容
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CdsSpace.lg),
        ) {
            Spacer(Modifier.height(CdsSpace.md))
            UJingWasherSection(s, model)
            Spacer(Modifier.height(120.dp))
                }
            }
        }
    }

    if (s.loginDialog) {
        UJingLoginDialog(s, model)
    }

    // 充值（店铺小票）
    if (s.rechargeDialog) {
        UJingRechargeDialog(s, model)
    }

}

@Composable
private fun UJingHeader(
    s: UJingUiState,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onRecharge: () -> Unit,
    onRefreshBalance: () -> Unit,
) {
    var showAccount by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = CdsSpace.lg, end = CdsSpace.lg, top = CdsSpace.md, bottom = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 与「日程」「我的」保持 28sp 一致
        Text("U净洗衣", fontSize = CdsType.numLg, fontWeight = FontWeight.Bold, color = InkDark)
        Spacer(Modifier.weight(1f))

        if (!s.loggedIn) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(CdsRadius.composer))
                    .background(BrandGreen)
                    .clickable(onClick = onLogin)
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    CdsIcons.AccountCircle, null,
                    tint = Color.White, modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(CdsSpace.xs))
                Text("登录", fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = Color.White)
            }
        } else {
            Row(
                Modifier
                    .clip(RoundedCornerShape(CdsRadius.composer))
                    .background(CardWhite).cdsTopHighlight()
                    .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.composer))
                    .clickable { showAccount = !showAccount }
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        s.nick.ifBlank { s.mobile },
                        fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (s.balanceFen >= 0) "￥%.2f".format(s.balanceFen / 100.0) else "余额 --",
                            fontSize = CdsType.caption, color = UJingInk, fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(CdsSpace.hairline))
                        // 充：只做一个小角标，不抢余额的视线
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(CdsRadius.sm))
                                .border(0.7.dp, UJingInk.copy(alpha = 0.55f), RoundedCornerShape(CdsRadius.sm))
                                .clickable(onClick = onRecharge)
                                .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
                        ) {
                            Text(
                                "充",
                                fontSize = CdsType.caption,
                                lineHeight = 10.sp,
                                color = UJingInk.copy(alpha = 0.85f),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(CdsSpace.sm))
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(UJingSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (s.nick.ifBlank { s.mobile }).take(1).uppercase(),
                        fontSize = CdsType.body, fontWeight = FontWeight.Bold, color = UJingInk,
                    )
                }
            }
        }
    }

    // 轻量的账户抽屉：只放信息与退出，不做成新页面
    if (showAccount && s.loggedIn) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs)
                .clip(RoundedCornerShape(CdsRadius.xxl))
                .background(CardWhite).cdsTopHighlight()
                .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.xxl))
                .padding(CdsSpace.md),
            verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
        ) {
            Text("账户信息", fontSize = CdsType.bodySm, color = InkGray, fontWeight = FontWeight.Medium)
            AccountLine("手机号", s.mobile)
            AccountLine("昵称", s.nick.ifBlank { "—" })
            AccountLine("学校", s.college.ifBlank { "—" })
            // 余额行带刷新按钮：充值到账有延迟，手动刷一下比等更直观
            AccountLine(
                label = "余额",
                value = if (s.balanceFen >= 0) "￥%.2f".format(s.balanceFen / 100.0) else "—",
                action = {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .clickable(enabled = !s.balanceRefreshing) {
                                onRefreshBalance()
                            }
                            .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (s.balanceRefreshing) {
                            CircularProgressIndicator(
                                Modifier.size(10.dp),
                                strokeWidth = 1.5.dp,
                                color = UJingInk,
                            )
                        } else {
                            Icon(
                                CdsIcons.Refresh,
                                contentDescription = "刷新余额",
                                tint = UJingInk,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Spacer(Modifier.width(CdsSpace.hairline))
                        Text("刷新", fontSize = CdsType.caption, color = UJingInk)
                    }
                },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .clickable { showAccount = false; onLogout() }
                    .padding(vertical = CdsSpace.sm),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text("退出登录", fontSize = CdsType.body, color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun AccountLine(
    label: String,
    value: String,
    action: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = CdsType.bodySm, color = InkMid, modifier = Modifier.width(64.dp))
        Text(
            value, fontSize = CdsType.bodySm, color = InkDark, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
private fun UJingTabs(current: UJingTab, onSelect: (UJingTab) -> Unit) {
    // 震动与学习页保持同一实现：
    //   KEYBOARD_TAP + FLAG_IGNORE_GLOBAL_SETTING。
    // 不用 Compose 的 HapticFeedbackType.LongPress —— 部分 ROM 会把它归类成
    // 长按预览而静默忽略；TextHandleMove 在华为/荣耀上被当成光标移动也不响。
    // 只有在真正切换栏目时才震，点当前项不震，避免「点了没变化还响」的错觉。
    val view = androidx.compose.ui.platform.LocalView.current
    val haptic = {
        view.performHapticFeedback(
            android.view.HapticFeedbackConstants.KEYBOARD_TAP,
            android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
        )
    }

    // 固定四栏等分，不滚动。
    // 四栏总宽 = 屏宽 - 两侧 16dp 边距，单栏 = 总宽 / 4；
    // 字号 13sp、图标 15dp，中文两字在 4 栏下最宽也不会截断。
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (IsDark) Color.White.copy(alpha = 0.06f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
            .padding(CdsSpace.xs),
        horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
    ) {
        UJingTab.entries.forEach { tab ->
            val selected = tab == current
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(if (selected) UJingFill else Color.Transparent)
                    .clickable {
                        if (tab != current) haptic()
                        onSelect(tab)
                    }
                    .padding(vertical = CdsSpace.sm),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when (tab) {
                        UJingTab.Water -> CdsIcons.WaterDrop
                        UJingTab.Shower -> CdsIcons.Shower
                        UJingTab.Dryer -> CdsIcons.Air
                        UJingTab.Washer -> CdsIcons.LocalLaundryService
                    },
                    null,
                    tint = if (selected) Color.White else InkMid,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(CdsSpace.xs))
                Text(
                    tab.label,
                    fontSize = CdsType.body,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Color.White else InkDark,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 小尺寸扫码入口：标题行右侧的胶囊，只占一个字高。
 * 饮水与吹风用这个，避免扫码按钮喧宾夺主。
 */
@Composable
internal fun UJingScanChip(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.composer))
            .background(UJingSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            CdsIcons.QrCodeScanner, null,
            tint = UJingInk, modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(CdsSpace.hairline))
        Text(text, fontSize = CdsType.caption, fontWeight = FontWeight.Medium, color = UJingInk)
    }
}

/**
 * 标准尺寸扫码按钮。
 * 洗衣的主操作就是扫码，所以用这个而不是小胶囊。
 */
@Composable
internal fun UJingOldStyleScanButton(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(UJingSoft)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            CdsIcons.QrCodeScanner, null,
            tint = UJingInk, modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(CdsSpace.sm))
        Text(text, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = UJingInk)
    }
}

@Composable
internal fun UJingCard(content: @Composable ColumnScopeAlias.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(CardWhite).cdsTopHighlight()
            .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.xxl))
            .padding(CdsSpace.lg),
        content = content,
    )
}

/** Column 作用域的别名，避免与 material 的 ColumnScope 冲突 */
internal typealias ColumnScopeAlias = androidx.compose.foundation.layout.ColumnScope

/**
 * 「我的订单」入口条。
 *
 * 四个业务页底部各放一条，点开进入统一的订单页（对应业务默认选中）。
 * 用右箭头 + 轻底色，和主操作按钮区分开，避免抢走「启动取水」这类按钮的注意力。
 */
@Composable
internal fun UJingOrdersEntry(tab: UJingTab, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            CdsIcons.Receipt,
            null,
            tint = UJingInk,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(CdsSpace.sm))
        Text(
            when (tab) {
                UJingTab.Water -> "饮水订单记录"
                UJingTab.Shower -> "洗浴订单记录"
                UJingTab.Dryer -> "吹风机订单记录"
                UJingTab.Washer -> "洗衣订单记录"
            },
            fontSize = CdsType.bodySm,
            color = InkDark,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.weight(1f))
        Text("查看全部", fontSize = CdsType.caption, color = InkGray)
        Spacer(Modifier.width(CdsSpace.hairline))
        Icon(
            CdsIcons.AutoMirroredKeyboardArrowRight,
            null,
            tint = InkGray,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
internal fun UJingHint(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(BrandGreenSoft.copy(alpha = if (IsDark) 0.5f else 0.6f))
            .padding(CdsSpace.md),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            CdsIcons.Info, null,
            tint = InkMid, modifier = Modifier.size(14.dp).padding(top = CdsSpace.hairline),
        )
        Spacer(Modifier.width(CdsSpace.xs))
        Text(text, fontSize = CdsType.caption, lineHeight = 16.sp, color = InkMid)
    }
}

@Composable
internal fun UJingPrimaryButton(
    text: String,
    enabled: Boolean = true,
    busy: Boolean = false,
    color: Color = UJingInk,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (enabled && !busy) color else InkGray.copy(alpha = 0.25f))
            .clickable(enabled = enabled && !busy, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp), strokeWidth = 2.dp,
                color = if (enabled) Color.White else InkMid,
            )
            Spacer(Modifier.width(CdsSpace.sm))
        }
        Text(
            text, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold,
            color = if (enabled && !busy) Color.White else InkMid,
        )
    }
}

@Composable
internal fun UJingSecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(CardWhite).cdsTopHighlight()
            .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = CdsType.body, color = if (enabled) InkDark else InkGray, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun UJingMessage(text: String?) {
    if (text.isNullOrBlank()) return
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(CardWhite).cdsTopHighlight()
            .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
            .padding(CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CdsIcons.Info, null, tint = UJingInk, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(CdsSpace.xs))
        Text(text, fontSize = CdsType.bodySm, color = InkDark)
    }
}

@Composable
internal fun UJingStatChip(label: String, value: String, color: Color = InkDark) {
    Column(
        Modifier
            .clip(RoundedCornerShape(CdsRadius.panel))
            .background(if (IsDark) Color.White.copy(alpha = 0.06f) else cn.aufe.campus.ujing.ui.theme.FillFaint)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = CdsType.title, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = CdsType.caption, color = InkGray)
    }
}

@Composable
internal fun UJingSectionTitle(text: String) {
    Text(
        text, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkMid,
        modifier = Modifier.padding(bottom = CdsSpace.sm),
    )
}

@Composable
internal fun UJingDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
}

@Composable
internal fun UJingNeedLogin(onLogin: () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(40.dp))
        Text("登录后即可使用", fontSize = CdsType.body, color = InkMid)
        Spacer(Modifier.height(CdsSpace.xs))
        Text("U净 是校园共享设备平台，需用手机号登录", fontSize = CdsType.caption, color = InkGray)
        Spacer(Modifier.height(CdsSpace.lg))
        Box(Modifier.width(160.dp)) {
            UJingPrimaryButton("立即登录", onClick = onLogin)
        }
        Spacer(Modifier.height(40.dp))
    }
}
