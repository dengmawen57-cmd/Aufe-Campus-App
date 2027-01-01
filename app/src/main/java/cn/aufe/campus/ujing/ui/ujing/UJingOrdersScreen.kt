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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.theme.appBackground
import cn.aufe.campus.ujing.ui.navigation.LocalPredictiveBack

/**
 * U净 订单页。
 *
 * 四个业务共用一套列表，顶部用四栏切换。
 * 时间统一在 [UJingTime] 里从 UTC 转本地时区 —— 服务端返回的是带 Z 的 UTC，
 * 直接截字符串会差 8 小时（这是之前显示 11:01 实际应为 19:01 的原因）。
 */
@Composable
internal fun UJingOrdersScreen(s: UJingUiState, model: UJingViewModel) {
    // 订单页是 U净 内部的一层，不是独立 Activity。
    // 不拦返回键的话，侧滑会被系统当成退出 Activity 直接回桌面；
    // 这里拦下来退回业务页（订单页从哪个业务打开就回哪个业务）。
    val predictive = LocalPredictiveBack.current
    androidx.activity.compose.BackHandler(enabled = !predictive) { model.closeOrders() }
    androidx.activity.compose.PredictiveBackHandler(enabled = predictive) { events ->
        try {
            events.collect { /* 跟随手势进度，无需额外渲染 */ }
            model.closeOrders()
        } catch (_: kotlinx.coroutines.CancellationException) {
            // 手势取消，什么都不做
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        // ── 标题行
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = CdsSpace.md, end = CdsSpace.lg, top = CdsSpace.sm, bottom = CdsSpace.hairline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(CdsRadius.xxl))
                    .clickable { model.closeOrders() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CdsIcons.AutoMirroredArrowBack,
                    contentDescription = "返回",
                    tint = InkDark,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(CdsSpace.xs))
            Text("我的订单", fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = InkDark)
            Spacer(Modifier.weight(1f))
            Text(
                when (s.ordersTab) {
                    UJingTab.Water -> "饮水"
                    UJingTab.Shower -> "洗浴"
                    UJingTab.Dryer -> "吹风"
                    UJingTab.Washer -> "洗衣"
                } + "记录",
                fontSize = CdsType.caption,
                color = InkGray,
            )
        }

        // ── 仅洗衣订单

        // ── 列表
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                s.ordersBusy && s.orders.isEmpty() -> LoadingBox("正在加载订单…")
                s.ordersError != null -> EmptyBox(s.ordersError, "重试") {
                    model.loadOrders(s.ordersTab)
                }
                s.ordersLoaded && s.orders.isEmpty() -> EmptyBox(
                    emptyText(s.ordersTab),
                    "刷新",
                ) { model.loadOrders(s.ordersTab) }
                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = CdsSpace.lg),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                ) {
                    item { Spacer(Modifier.height(CdsSpace.xs)) }
                    items(s.orders, key = { o -> o.kind.name + o.orderId + o.timeText }) { order ->
                        OrderRow(order)
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

private fun emptyText(tab: UJingTab): String = when (tab) {
    UJingTab.Water -> "暂无饮水记录"
    UJingTab.Shower -> "暂无洗浴记录"
    UJingTab.Dryer -> "暂无吹风机记录"
    UJingTab.Washer -> "暂无洗衣记录"
}

@Composable
private fun UJingOrderTabs(current: UJingTab, onSelect: (UJingTab) -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val haptic = {
        view.performHapticFeedback(
            android.view.HapticFeedbackConstants.KEYBOARD_TAP,
            android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
        )
    }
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
            val on = tab == current
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(if (on) UJingFill else Color.Transparent)
                    .clickable {
                        if (!on) {
                            haptic()
                            onSelect(tab)
                        }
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
                    tint = if (on) Color.White else InkMid,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(CdsSpace.xs))
                Text(
                    tab.label,
                    fontSize = CdsType.bodySm,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) Color.White else InkDark,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun OrderRow(order: UJingOrder) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(CardWhite).cdsTopHighlight()
            .border(0.5.dp, cn.aufe.campus.ujing.ui.theme.cds.CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧业务图标
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(CdsRadius.xl))
                .background(UJingSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (order.kind) {
                    UJingTab.Water -> CdsIcons.WaterDrop
                    UJingTab.Shower -> CdsIcons.Shower
                    UJingTab.Dryer -> CdsIcons.Air
                    UJingTab.Washer -> CdsIcons.LocalLaundryService
                },
                null,
                tint = UJingInk,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(CdsSpace.md))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    order.whereText.ifBlank { order.orderId },
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(CdsSpace.hairline))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(order.timeText, fontSize = CdsType.caption, color = InkGray)
                // 洗浴额外给出用水量与时长
                if (order.waterMl > 0) {
                    Text(" · ", fontSize = CdsType.caption, color = InkGray)
                    Text(UJingTime.volume(order.waterMl), fontSize = CdsType.caption, color = InkMid)
                }
                if (order.durationText.isNotBlank()) {
                    Text(" · ", fontSize = CdsType.caption, color = InkGray)
                    Text(order.durationText, fontSize = CdsType.caption, color = InkMid)
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            if (order.amountText.isNotBlank()) {
                Text(
                    order.amountText,
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.Bold,
                    color = UJingInk,
                )
            }
            if (order.statusText.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.hairline))
                Text(order.statusText, fontSize = CdsType.caption, color = InkGray)
            }
        }
    }
}

@Composable
private fun LoadingBox(text: String) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = UJingInk)
        Spacer(Modifier.height(CdsSpace.sm))
        Text(text, fontSize = CdsType.bodySm, color = InkGray)
    }
}

@Composable
private fun EmptyBox(text: String?, actionText: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text ?: "暂无记录",
            fontSize = CdsType.body,
            color = InkGray,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp),
        )
        Spacer(Modifier.height(CdsSpace.md))
        Box(
            Modifier
                .clip(RoundedCornerShape(CdsRadius.composer))
                .background(UJingSoft)
                .clickable(onClick = onAction)
                .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
        ) {
            Text(actionText, fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium, color = UJingInk)
        }
    }
}
