package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.foundation.background
import cn.aufe.campus.ujing.ui.theme.cds.cdsTopHighlight
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.common.AppAlertDialog
import cn.aufe.campus.ujing.ui.common.CdsDialogButton
import cn.aufe.campus.ujing.ui.common.GlassDialog
import cn.aufe.campus.ujing.ui.common.GlassDialogButton
import cn.aufe.campus.ujing.ui.theme.cds.CdsBrand
import cn.aufe.campus.ujing.ui.theme.cds.CdsButtonVariant
import cn.aufe.campus.ujing.ui.theme.cds.CdsSurface
import cn.aufe.campus.ujing.ui.common.SyncSystemBarIcons

/**
 * 充值（店铺小票）弹窗。
 *
 * 官方 App / 支付宝小程序里这一页叫「店铺小票」：
 *   · 选面额档位（服务端下发）
 *   · 选支付渠道（支付宝当面付 / 银联 / 抖音 / 微信）
 *   · 下单后跳收银台
 *
 * 余额与档位单位都是【分】，展示时统一除以 100。
 */
@Composable
internal fun UJingRechargeDialog(s: UJingUiState, model: UJingViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val activity = ctx as? android.app.Activity

    // 下单成功后自动唤起支付宝。
    // 支付宝用 orderInfo 签名串（PayTask），微信渠道已移除。
    androidx.compose.runtime.LaunchedEffect(s.rechargePayUrl) {
        if (activity == null) return@LaunchedEffect
        if (s.rechargePayChannel == "alipay" && s.rechargePayUrl.isNotBlank()) {
            UJingPay.payAlipay(activity, s.rechargePayUrl) { ok, msg ->
                model.onPayResult(ok, msg)
            }
        }
    }

    AppAlertDialog(
        onDismissRequest = { model.closeRecharge() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("充值", fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold, color = InkDark)
                Spacer(Modifier.width(CdsSpace.xs))
                Text(
                    "店铺小票",
                    fontSize = CdsType.caption, color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(CdsRadius.md))
                        .background(UJingSoft)
                        .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (s.balanceFen >= 0) "当前 ￥%.2f".format(s.balanceFen / 100.0) else "当前 --",
                    fontSize = CdsType.caption, color = InkMid,
                )
            }
        },
        text = {
            Column {
                if (s.rechargeBusy && s.rechargeItems.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = UJingInk)
                        Spacer(Modifier.width(CdsSpace.sm))
                        Text("正在获取档位…", fontSize = CdsType.bodySm, color = InkGray)
                    }
                } else {
                    Text("选择面额", fontSize = CdsType.caption, color = InkGray, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(CdsSpace.sm))
                    // 3 列网格，档位来自服务端
                    val rows = s.rechargeItems.chunked(3)
                    rows.forEach { row ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = CdsSpace.sm),
                            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                        ) {
                            row.forEach { item ->
                                val on = item.id == s.rechargeItemId
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(CdsRadius.xl))
                                        .background(
                                            when {
                                                on -> UJingFill
                                                IsDark -> Color.White.copy(alpha = 0.06f)
                                                else -> cn.aufe.campus.ujing.ui.theme.FillRaised
                                            }
                                        )
                                        .clickable { model.selectRechargeItem(item.id) }
                                        .padding(vertical = CdsSpace.md),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "￥${item.yuan}",
                                        fontSize = CdsType.title, fontWeight = FontWeight.Bold,
                                        color = if (on) Color.White else InkDark,
                                    )
                                    if (item.giftFen > 0) {
                                        Text(
                                            "赠 %.2f".format(item.giftFen / 100.0),
                                            fontSize = CdsType.caption,
                                            color = if (on) Color.White.copy(alpha = 0.85f) else UJingInk,
                                        )
                                    }
                                }
                            }
                            // 补空位，保持等宽
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    Spacer(Modifier.height(CdsSpace.xs))
                    Text("支付方式", fontSize = CdsType.caption, color = InkGray, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(CdsSpace.sm))
                    // 只有支付宝一个渠道，直接做成静态说明，不再给单选控件
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.panel))
                            .background(UJingSoft)
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "支付宝",
                            fontSize = CdsType.bodySm,
                            fontWeight = FontWeight.SemiBold,
                            color = UJingInk,
                        )
                        Spacer(Modifier.weight(1f))
                        Text("点击下方按钮唤起支付宝", fontSize = CdsType.caption, color = InkMid)
                    }
                }

                s.rechargeMessage?.let { msg ->
                    Spacer(Modifier.height(CdsSpace.md))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.panel))
                            .background(UJingSoft)
                            .padding(CdsSpace.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(CdsIcons.CheckCircle, null, tint = UJingInk, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(CdsSpace.xs))
                        Text(msg, fontSize = CdsType.caption, color = InkDark)
                    }
                }

                Spacer(Modifier.height(CdsSpace.lg))
                // ── 账单：只显示充值记录 ──
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("充值账单", fontSize = CdsType.caption, color = InkGray, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "刷新",
                        fontSize = CdsType.caption,
                        color = UJingInk,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .clickable { model.loadBills() }
                            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
                    )
                }
                Spacer(Modifier.height(CdsSpace.sm))
                when {
                    s.billsBusy && s.bills.isEmpty() -> Row(
                        Modifier.fillMaxWidth().padding(vertical = CdsSpace.md),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = UJingInk)
                        Spacer(Modifier.width(CdsSpace.sm))
                        Text("加载中…", fontSize = CdsType.caption, color = InkGray)
                    }
                    s.billsLoaded && s.bills.isEmpty() -> Text(
                        "暂无充值记录",
                        fontSize = CdsType.caption, color = InkGray,
                        modifier = Modifier.fillMaxWidth().padding(vertical = CdsSpace.md),
                        textAlign = TextAlign.Center,
                    )
                    else -> Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(if (IsDark) Color.White.copy(alpha = 0.04f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                            .padding(vertical = CdsSpace.xs),
                    ) {
                        s.bills.take(5).forEach { bill ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        bill.channelName.ifBlank { "店铺小票" },
                                        fontSize = CdsType.bodySm, color = InkDark, maxLines = 1,
                                    )
                                    Spacer(Modifier.height(CdsSpace.hairline))
                                    Text(bill.timeText, fontSize = CdsType.caption, color = InkGray)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "+${bill.amountText}",
                                        fontSize = CdsType.body, fontWeight = FontWeight.Bold, color = UJingInk,
                                    )
                                    if (bill.giftFen > 0) {
                                        Text(
                                            "赠 ${fenToYuan(bill.giftFen)}",
                                            fontSize = CdsType.caption, color = InkGray,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(CdsSpace.sm))
                Text(
                    "小票到账后可直接用于饮水、洗浴、吹风、洗衣，按实际用量扣费。",
                    fontSize = CdsType.caption, color = InkGray, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            CdsDialogButton("关闭", onClick = { model.closeRecharge() })
        },
        confirmButton = {
            CdsDialogButton(
                text = "立即支付",
                variant = CdsButtonVariant.Primary,
                enabled = !s.rechargeBusy && s.rechargeItemId != 0,
                loading = s.rechargeBusy,
                onClick = { model.buyRecharge() },
            )
        },
    )
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PayChannelChip(
    label: String,
    channel: String,
    s: UJingUiState,
    model: UJingViewModel,
) {
    val on = s.rechargePayChannel == channel
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(CdsRadius.panel))
            .background(
                when {
                    on -> UJingSoft
                    IsDark -> Color.White.copy(alpha = 0.05f)
                    else -> cn.aufe.campus.ujing.ui.theme.FillRaised
                }
            )
            .clickable { model.selectPayChannel(channel) }
            .padding(vertical = CdsSpace.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = CdsType.bodySm,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            color = if (on) UJingInk else InkMid,
        )
    }
}

/**
 * 吹风机档位选择。
 *
 * 官方 placeOrder 页面的三档由 `/controlBox/devices/<sub>/model` 下发：
 * 快速 3 分钟 0.2 元 / 普通 5 分钟 0.4 元 / 超长 10 分钟 0.7 元（实测值，随门店变动）。
 */
@Composable
internal fun DryerModelPicker(unit: DryerUnit?, s: UJingUiState, model: UJingViewModel) {
    GlassDialog(
        onDismissRequest = { model.dismissDryerModels() },
        title = "${unit?.name ?: "吹风机"} · 选择时长",
        description = "选档后先通过蓝牙同步机位，确认空闲再建单并进入支付",
        actions = {
            GlassDialogButton("取消", onClick = { model.dismissDryerModels() }, modifier = Modifier.fillMaxWidth())
        },
    ) {
        if (s.dryerModelsBusy) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = CdsSpace.lg),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = UJingInk)
                Spacer(Modifier.width(CdsSpace.sm))
                Text("正在获取档位…", fontSize = CdsType.bodySm, color = InkGray)
            }
        } else if (s.dryerModels.isEmpty()) {
            Text("该设备暂无可用档位", fontSize = CdsType.bodySm, color = InkGray)
            Spacer(Modifier.height(CdsSpace.md))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                s.dryerModels.forEach { m ->
                    // 付款前要连机柜做一次 BLE 同步，需要 Context
                    val clickCtx = androidx.compose.ui.platform.LocalContext.current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(CdsSurface.s1)
                            .border(0.5.dp, CdsBrand.border, RoundedCornerShape(CdsRadius.xl))
                            .clickable(enabled = !s.dryerBusy) { model.startDryer(clickCtx, unit ?: return@clickable, m) }
                            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                            Text(m.name, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                            Text("${m.minutes} 分钟", fontSize = CdsType.bodySm, color = InkMid)
                        }
                        Text(
                            "￥%.2f".format(m.priceYuan),
                            fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold, color = UJingInk,
                        )
                    }
                }
            }
        }
    }
}
