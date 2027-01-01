package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.animation.core.LinearEasing
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsPalette
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import cn.aufe.campus.ujing.ui.theme.cds.CdsRole
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ujing.ui.common.emilTap
import cn.aufe.campus.ujing.ui.common.rememberEmilEnter
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.Hairline
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.theme.appBackground
import kotlinx.coroutines.delay
import cn.aufe.campus.ujing.ui.theme.cds.CdsEmptyState

/**
 * 洗衣订单页。
 *
 * 版式口径（emil）：一张信息卡（细环 + 机器 + 状态胶囊），
 * 需要付款时才是「支付方式单选 + 一颗主按钮」，
 * 不该付款的时候页面上只剩真实可做的动作 —— 待支付时不再摆筒自洁和重启。
 *
 * 已挪走的元素：
 *   · 取消订单 / 重启机器 → 右上「⋯」菜单（危险动作不占主视觉）
 *   · 充值 → 小票余额那一行的胶囊（点了直接弹层，弹层现在能盖住这一页了）
 *   · 提示文案 → 带底色的提示条，不再是一行裸文字
 *
 * 数据：home/order/lastRunning｜控制：orders/{id}/control/{start|stop|continue|restart|selfClean}
 * 支付：payment/arguments（GET）→ payInfo.orderInfo → UJingPay（支付宝）／channel=ticketPay 扣小票余额
 */
@Composable
internal fun UJingWasherOrderScreen(s: UJingUiState, model: UJingViewModel) {
    androidx.activity.compose.BackHandler(enabled = true) { model.closeWasherOrder() }

    val ctx = LocalContext.current
    LaunchedEffect(s.washerPayOrderInfo) {
        if (s.washerPayOrderInfo.isBlank()) return@LaunchedEffect
        val act = ctx as? android.app.Activity ?: return@LaunchedEffect
        UJingPay.payAlipay(act, s.washerPayOrderInfo) { ok, msg ->
            if (ok) model.onWasherPaid() else model.onWasherPayFailed(msg)
        }
    }
    // 洗衣的支付宝走的是「授权页链接」（alipays://platformapi/...），
    // 不是 App 支付签名串：直接交给系统打开，支付宝会接住。
    LaunchedEffect(s.washerPayUrl) {
        if (s.washerPayUrl.isBlank()) return@LaunchedEffect
        runCatching {
            ctx.startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(s.washerPayUrl),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        model.consumeWasherPayUrl()
    }

    LaunchedEffect(Unit) {
        // 进来先刷一次小票余额，「小票余额」那行要显示付不付得起
        model.refreshBalance()
        while (true) {
            delay(30_000)
            model.loadWasherRunning()
        }
    }

    val run = s.washerRunning
    val unpaid = run != null && run.payFlag != 1
    var menu by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 顶栏
        Row(
            Modifier.fillMaxWidth().padding(start = CdsSpace.sm, end = CdsSpace.sm, top = CdsSpace.xs, bottom = CdsSpace.hairline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).emilTap(onTap = model::closeWasherOrder),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CdsIcons.ArrowBack, "返回", tint = InkDark, modifier = Modifier.size(19.dp))
            }
            Text(
                "洗衣订单",
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                modifier = Modifier.weight(1f).padding(start = CdsSpace.xs),
            )
            Box(
                Modifier.size(48.dp).clip(CircleShape).emilTap(
                    enabled = !s.washerRunningBusy,
                    onTap = { model.loadWasherRunning() },
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (s.washerRunningBusy) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.6.dp, color = InkGray)
                } else {
                    Icon(CdsIcons.Refresh, "刷新", tint = InkGray, modifier = Modifier.size(17.dp))
                }
            }
            // 「⋯」：危险动作与低频动作都收在这里
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .emilTap(enabled = !s.washerBusy, onTap = { menu = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CdsIcons.MoreHoriz, "更多", tint = InkGray, modifier = Modifier.size(19.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("刷新状态", fontSize = CdsType.body) },
                        onClick = { menu = false; model.loadWasherRunning() },
                    )
                    if (unpaid) {
                        DropdownMenuItem(
                            text = { Text("取消订单", fontSize = CdsType.body, color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger) },
                            onClick = { menu = false; model.cancelWasherOrder() },
                        )
                    } else if (run != null) {
                        DropdownMenuItem(
                            text = { Text("重新启动这台机器", fontSize = CdsType.body) },
                            onClick = { menu = false; model.washerControl("restart") },
                        )
                    }
                }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CdsSpace.lg),
        ) {
            if (run == null) {
                EmptyOrderState(onExplore = model::closeWasherOrder)
            } else {
                Spacer(Modifier.height(CdsSpace.sm))

                // ── 主卡：细环 + 机器信息 + 状态胶囊
                val enterCard = rememberEmilEnter(0, key = run.orderId)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = enterCard
                            val sc = 0.98f + 0.02f * enterCard
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(RoundedCornerShape(CdsRadius.composer))
                        .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
                        .border(0.5.dp, Hairline, RoundedCornerShape(CdsRadius.composer))
                        .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.lg),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RemainRing(
                            remainSec = run.remainTime,
                            running = washerPhase(run) == WasherPhase.RUNNING,
                            caption = ringCaption(run),
                        )
                        Spacer(Modifier.width(CdsSpace.lg))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    listOfNotNull(
                                        run.deviceTypeName.ifBlank { null },
                                        run.deviceNo.ifBlank { null },
                                    ).joinToString(" ").ifBlank { "洗衣机" },
                                    fontSize = CdsType.title,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkDark,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(CdsSpace.sm))
                                StatusPill(statusText(run), statusTint(run.status))
                            }
                            Spacer(Modifier.height(CdsSpace.xs))
                            if (run.storeName.isNotBlank()) {
                                Text(run.storeName, fontSize = CdsType.bodySm, color = InkGray, maxLines = 1)
                            }
                            if (run.workModel.isNotBlank()) {
                                Text("套餐 · ${run.workModel}", fontSize = CdsType.bodySm, color = InkGray, maxLines = 1)
                            }
                            val amount = run.payPrice
                            if (unpaid && amount != null) {
                                Spacer(Modifier.height(CdsSpace.xs))
                                Text(
                                    "￥%.2f".format(amount),
                                    fontSize = CdsType.titleLg,
                                    fontWeight = FontWeight.SemiBold,
                                    color = UJingInk,
                                )
                            }
                        }
                    }
                }

                // ── 待支付：支付方式单选 + 单一主按钮
                if (unpaid) {
                    Spacer(Modifier.height(CdsSpace.md))
                    val enterPay = rememberEmilEnter(1, key = run.orderId)
                    Column(
                        Modifier.graphicsLayer {
                            alpha = enterPay
                            val sc = 0.98f + 0.02f * enterPay
                            scaleX = sc
                            scaleY = sc
                        },
                    ) {
                        PaymentCard(
                            s = s,
                            onPick = model::selectWasherPayMethod,
                            onRecharge = model::openRecharge,
                        )
                        Spacer(Modifier.height(CdsSpace.sm))

                        val amount = run.payPrice
                        val byTicket = s.washerPayMethod == "ticket"
                        val priceFen = amount?.let { Math.round(it * 100).toInt() }
                        val noBalance = byTicket && s.balanceFen >= 0 &&
                            (s.balanceFen == 0L || (priceFen != null && s.balanceFen < priceFen))
                        val enabled = !s.washerBusy && !noBalance
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.xxl))
                                .background(UJingFill.copy(alpha = if (enabled) 1f else 0.35f))
                                .emilTap(enabled = enabled, onTap = {
                                    if (byTicket) {
                                        if (s.balanceFen < 0) model.refreshBalance()
                                        model.payWasherByTicket()
                                    } else model.fetchWasherPayArgs(run.orderId.toString())
                                })
                                .padding(vertical = CdsSpace.lg),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (s.washerBusy) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                    Spacer(Modifier.width(CdsSpace.sm))
                                    Text("支付中…", fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                            } else {
                                Text(
                                    if (amount != null) "支付 ￥%.2f".format(amount) else "支付",
                                    fontSize = CdsType.title,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                        if (noBalance) {
                            Spacer(Modifier.height(CdsSpace.xs))
                            Row(
                                Modifier.fillMaxWidth().padding(start = CdsSpace.xs, end = CdsSpace.xs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (s.balanceFen == 0L) "小票余额不足，先充值或用支付宝"
                                    else "小票余额 ￥%.2f 不够付这单，可充值或改用支付宝".format(s.balanceFen / 100.0),
                                    fontSize = CdsType.caption,
                                    color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger,
                                    modifier = Modifier.weight(1f),
                                )
                                if (s.balanceFen > 0) {
                                    Text(
                                        "改用支付宝",
                                        fontSize = CdsType.caption,
                                        color = UJingInk,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .emilTap(onTap = { model.selectWasherPayMethod("alipay") })
                                            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ── 已支付：只有真实能做的动作
                    Spacer(Modifier.height(CdsSpace.md))
                    val enterActions = rememberEmilEnter(1, key = run.orderId)
                    Column(
                        Modifier.graphicsLayer {
                            alpha = enterActions
                            val sc = 0.98f + 0.02f * enterActions
                            scaleX = sc
                            scaleY = sc
                        },
                    ) {
                        when (washerPhase(run)) {
                            WasherPhase.PENDING -> PrimaryAction(
                                text = "启动洗衣",
                                enabled = !s.washerBusy,
                            ) { model.washerControl("start") }
                            WasherPhase.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                                SecondaryAction("继续", Modifier.weight(1f), enabled = !s.washerBusy) {
                                    model.washerControl("continue")
                                }
                            }
                            // 运行中：不摆「暂停」（实际是提前结束且不退款）这颗雷，只保留下面的筒自洁/小票
                            WasherPhase.RUNNING -> {}
                            else -> PrimaryAction(
                                text = "重新启动",
                                enabled = !s.washerBusy,
                            ) { model.washerControl("restart") }
                        }
                        Spacer(Modifier.height(CdsSpace.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                            SecondaryAction("筒自洁", Modifier.weight(1f), enabled = !s.washerBusy) {
                                model.washerControl("selfClean")
                            }
                            SecondaryAction("小票余额", Modifier.weight(1f), enabled = !s.washerBusy) {
                                model.openRecharge()
                            }
                        }
                    }
                }

                // ── 提示条
                val hint = s.message
                if (!hint.isNullOrBlank()) {
                    Spacer(Modifier.height(CdsSpace.md))
                    HintBar(hint)
                }

                // ── 洗完提醒
                Spacer(Modifier.height(CdsSpace.md))
                var watching by remember {
                    mutableStateOf(cn.aufe.campus.ujing.notify.WasherWatch.isOrderWatching(ctx))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CdsRadius.xxl))
                        .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
                        .border(0.5.dp, Hairline, RoundedCornerShape(CdsRadius.xxl))
                        .padding(start = CdsSpace.md, end = CdsSpace.sm, top = CdsSpace.sm, bottom = CdsSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("洗完提醒我", fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
                        Text("后台盯这单，洗完推一条通知", fontSize = CdsType.caption, color = InkGray)
                    }
                    Switch(
                        checked = watching,
                        onCheckedChange = { on ->
                            if (on) cn.aufe.campus.ujing.notify.WasherWatch.startOrderWatch(ctx)
                            else cn.aufe.campus.ujing.notify.WasherWatch.stop(ctx)
                            watching = on
                        },
                    )
                }
            }
            Spacer(Modifier.height(60.dp))
        }
    }
}

/** 支付方式卡片：两行单选，小票那行带「充值」胶囊 */
@Composable
private fun PaymentCard(
    s: UJingUiState,
    onPick: (String) -> Unit,
    onRecharge: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else CardWhite)
            .border(0.5.dp, Hairline, RoundedCornerShape(CdsRadius.xxl))
            .padding(vertical = CdsSpace.xs),
    ) {
        Text(
            "支付方式",
            fontSize = CdsType.caption,
            color = InkGray,
            modifier = Modifier.padding(start = CdsSpace.lg, top = CdsSpace.xs, bottom = CdsSpace.hairline),
        )
        PayOption(
            selected = s.washerPayMethod == "alipay",
            title = "支付宝",
            subtitle = "拉起支付宝付款",
            onClick = { onPick("alipay") },
        )
        PayOption(
            selected = s.washerPayMethod == "ticket",
            title = "店铺小票余额",
            subtitle = when {
                s.balanceFen < 0 -> "余额查询中…"
                s.balanceFen == 0L -> "余额不足"
                else -> "余额 ￥%.2f".format(s.balanceFen / 100.0)
            },
            warn = s.balanceFen == 0L,
            onClick = { onPick("ticket") },
            trailing = { RechargeChip(onRecharge) },
        )
    }
}

@Composable
private fun PayOption(
    selected: Boolean,
    title: String,
    subtitle: String,
    warn: Boolean = false,
    onClick: () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().emilTap(onTap = onClick).padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) UJingInk else Hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(UJingInk))
            }
        }
        Spacer(Modifier.width(CdsSpace.md))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
            Text(
                subtitle,
                fontSize = CdsType.caption,
                color = if (warn) cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger else InkGray,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(CdsSpace.sm))
            trailing()
        }
    }
}

@Composable
private fun RechargeChip(onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(UJingInk.copy(alpha = 0.10f))
            .emilTap(onTap = onClick)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
    ) {
        Text("充值", fontSize = CdsType.bodySm, color = UJingInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HintBar(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(UJingInk.copy(alpha = 0.08f))
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CdsIcons.Info, null, tint = UJingInk, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(CdsSpace.sm))
        Text(text, fontSize = CdsType.bodySm, color = InkDark, lineHeight = 17.sp)
    }
}

@Composable
private fun StatusPill(text: String, tint: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
    ) {
        Text(text, fontSize = CdsType.caption, color = tint, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** 剩余时间环：72dp，细描边 + 转动的弧，静止时只留底环 */
@Composable
private fun RemainRing(remainSec: Int, running: Boolean, caption: String) {
    val spin = rememberInfiniteTransition(label = "ring")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "ringAngle",
    )
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(72.dp)) {
            val stroke = 4.dp.toPx()
            drawArc(
                color = UJingInk.copy(alpha = 0.12f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (running) {
                drawArc(
                    color = UJingInk,
                    startAngle = angle,
                    sweepAngle = 78f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                    topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                    size = Size(size.width, size.height),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                fmtRemain(remainSec),
                fontSize = CdsType.title,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )
            Text(caption, fontSize = CdsType.caption, color = InkGray, maxLines = 1)
        }
    }
}

@Composable
private fun PrimaryAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(UJingFill.copy(alpha = if (enabled) 1f else 0.4f))
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = CdsSpace.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun SecondaryAction(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .border(0.5.dp, UJingInk.copy(alpha = 0.4f), RoundedCornerShape(CdsRadius.xxl))
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = CdsSpace.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = CdsType.body,
            fontWeight = FontWeight.Medium,
            color = UJingInk.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

@Composable
private fun EmptyOrderState(onExplore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CdsEmptyState(
            title = "这台机器上没有在跑的订单",
            subtitle = "回洗衣房挑一台空闲机器下单",
            action = {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .border(0.5.dp, UJingInk.copy(alpha = 0.4f), RoundedCornerShape(CdsRadius.xl))
                        .emilTap(onTap = onExplore)
                        .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
                ) {
                    Text("返回洗衣房", fontSize = CdsType.body, color = UJingInk, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

/** 环里的标签：别把「预约剩余」写成「03:00」旁边那个孤零零的时间 */
private fun ringCaption(run: WasherRunning): String = when (washerPhase(run)) {
    WasherPhase.RUNNING -> "剩余"
    WasherPhase.PAUSED -> "已暂停"
    WasherPhase.PENDING -> "预约剩余"
    else -> statusText(run)
}

private enum class WasherPhase { PENDING, RUNNING, PAUSED, FINISHED, UNKNOWN }

/**
 * 把「洗衣机订单状态」归一化成阶段。
 *
 * ★ 服务端状态码既有单字符也有两位（且平时被中文 statusRemark 盖住），
 *   原来直接比 "0"/"1"/"2"… 基本永远不命中（issue #2）。这里先看中文备注，
 *   备注没有才退回数字，并兼容两位码（10/20/30/40/50…）。
 */
private fun washerPhase(run: WasherRunning): WasherPhase {
    val r = run.statusRemark
    return when {
        r.contains("运行") -> WasherPhase.RUNNING
        r.contains("暂停") -> WasherPhase.PAUSED
        r.contains("完成") || r.contains("结束") || r.contains("取消") || r.contains("退款") ->
            WasherPhase.FINISHED
        r.contains("预约") || r.contains("待") || r.contains("支付") -> WasherPhase.PENDING
        else -> when (run.status.trim()) {
            "", "0", "10" -> WasherPhase.PENDING
            "1", "40" -> WasherPhase.RUNNING
            "3", "30" -> WasherPhase.PAUSED
            "2", "20", "50", "4", "60" -> WasherPhase.FINISHED
            else -> WasherPhase.UNKNOWN
        }
    }
}

private fun statusTint(status: String): Color = when (status) {
    "1" -> UJingInk
    "2" -> cn.aufe.campus.ujing.ui.theme.cds.CdsRole.success
    "3" -> cn.aufe.campus.ujing.ui.theme.cds.CdsRole.warning
    "4" -> CdsPalette.ujingstatusTintToneGray
    "0", "" -> cn.aufe.campus.ujing.ui.theme.cds.CdsRole.warning
    else -> UJingInk
}

/** 服务端状态是字符串枚举，能翻成中文就翻，翻不了直接显示原文 */
private fun statusText(run: WasherRunning): String {
    if (run.statusRemark.isNotBlank()) return run.statusRemark
    return when (run.status) {
        "0" -> "待启动"
        "1" -> "运行中"
        "2" -> "已完成"
        "3" -> "已暂停"
        "4" -> "已取消"
        "" -> "已预约"
        else -> run.status
    }
}

/** 秒 → mm:ss */
private fun fmtRemain(sec: Int): String {
    if (sec <= 0) return "--:--"
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
