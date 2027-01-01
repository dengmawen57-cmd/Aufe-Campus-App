package cn.aufe.campus.ujing.ui.ujing

import android.os.Build
import cn.aufe.campus.ujing.ui.theme.Hairline
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import cn.aufe.campus.ujing.ui.common.emilTap
import cn.aufe.campus.ujing.ui.common.CdsDialogButton
import cn.aufe.campus.ujing.ui.theme.cds.CdsButtonVariant
import cn.aufe.campus.ujing.ui.common.rememberEmilEnter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ujing.data.ujing.UJingApi
import cn.aufe.campus.ujing.ui.theme.CardWhite
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark

// ── 饮水 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingWaterSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    // 长按已绑定的格子 → 打开设备设置（改名 / 换位 / 解绑）
    var editingSlot by remember { mutableStateOf<WaterSlot?>(null) }

    // 设备选择
    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CdsIcons.WaterDrop, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            // 设备槽由扫码绑定，不再写死楼栋与机器
            Text("饮水机", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            UJingScanChip("扫码绑定") { model.requestScan(UJingTab.Water) }
        }
        Spacer(Modifier.height(CdsSpace.md))
        // 两格，空着就等扫码绑定；长按已绑的格子解除绑定
        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            s.waterSlots.take(2).forEach { slot ->
                if (slot.cd.isBlank()) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                            .clickable { model.requestScan(UJingTab.Water) }
                            .padding(vertical = CdsSpace.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            CdsIcons.QrCodeScanner, null,
                            tint = UJingInk, modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.height(CdsSpace.xs))
                        Text("扫码绑定", fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = UJingInk)
                        Text("扫码后绑定到这一格", fontSize = CdsType.caption, color = InkGray)
                    }
                } else {
                    val selected = slot.cd == s.waterSelectedCd
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(
                                if (selected) UJingSoft
                                else if (IsDark) Color.White.copy(alpha = 0.05f)
                                else cn.aufe.campus.ujing.ui.theme.FillSubtle
                            )
                            .pointerInput(slot.cd) {
                                detectTapGestures(
                                    onTap = { model.selectWaterDevice(slot.cd) },
                                    onLongPress = { editingSlot = slot },
                                )
                            }
                            .padding(vertical = CdsSpace.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            slot.label, fontSize = CdsType.title, fontWeight = FontWeight.Bold,
                            color = if (selected) UJingInk else InkDark,
                        )
                        Spacer(Modifier.height(CdsSpace.hairline))
                        Text(slot.cd.takeLast(4), fontSize = CdsType.caption, color = InkGray)
                    }
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Text("长按已绑定的格子可以解绑", fontSize = CdsType.caption, color = InkGray)
        Spacer(Modifier.height(CdsSpace.md))
        UJingPrimaryButton(
            text = if (s.waterBusy) "正在启动…" else "启动取水",
            busy = s.waterBusy,
            onClick = { model.startWater() },
        )
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            "启动后接水即可，费用按实际取水量结算",
            fontSize = CdsType.caption, color = InkGray,
        )
    }

    editingSlot?.let { slot ->
        var name by remember(slot.cd) { mutableStateOf(slot.label) }
        val boundCount = s.waterSlots.count { it.cd.isNotBlank() }
        cn.aufe.campus.ujing.ui.common.AppAlertDialog(
            onDismissRequest = { editingSlot = null },
            title = { Text("设备设置", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("名称") },
                        supportingText = { Text("默认是设备编号，改成「楼下凉水」这种更好认") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(CdsSpace.sm))
                    WaterSlotMenuRow(
                        title = "和另一格换位置",
                        subtitle = if (boundCount >= 2) "两个格子左右对调" else "先绑两台才有得换",
                        enabled = boundCount >= 2,
                    ) {
                        model.swapWaterSlots()
                        editingSlot = null
                    }
                    WaterSlotMenuRow(
                        title = "解绑这台设备",
                        subtitle = "从格子里移除，历史订单不受影响",
                        danger = true,
                    ) {
                        model.unbindWaterSlot(slot.cd)
                        editingSlot = null
                    }
                }
            },
            confirmButton = {
                CdsDialogButton(
                    text = "保存",
                    variant = CdsButtonVariant.Primary,
                    onClick = {
                        model.renameWaterSlot(slot.cd, name)
                        editingSlot = null
                    },
                )
            },
            dismissButton = {
                CdsDialogButton(text = "取消", onClick = { editingSlot = null })
            },
        )
    }

    if (s.waterStatusText.isNotBlank()) {
        Spacer(Modifier.height(CdsSpace.md))
        UJingCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CdsIcons.CheckCircle, null, tint = UJingInk, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(CdsSpace.sm))
                Text(s.waterStatusText, fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
            }
            if (s.waterResultText.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.xs))
                Text(s.waterResultText, fontSize = CdsType.bodySm, color = InkMid)
            }
            if (s.waterTiming.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.xs))
                // 取水链路各段耗时：慢的时候一眼看出是切主体/下单/还是平台没回状态
                Text(s.waterTiming, fontSize = CdsType.caption, color = InkGray)
            }
            if (s.waterOrderId.isNotBlank()) {
                Spacer(Modifier.height(CdsSpace.xs))
                Text("订单号 ${s.waterOrderId}", fontSize = CdsType.caption, color = InkGray)
            }
        }
    }

    Spacer(Modifier.height(CdsSpace.md))
    UJingHint("启动后直接接水即可，无需在设备上刷卡，也无需选择水温。")
    Spacer(Modifier.height(CdsSpace.sm))
    UJingOrdersEntry(UJingTab.Water) { model.openOrders(UJingTab.Water) }
    UJingMessage(s.message)
}

// ── 洗浴 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingShowerSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    val sh = s.shower
    var showPlaces by remember { mutableStateOf(false) }

    if (showPlaces) {
        cn.aufe.campus.ujing.ui.common.AppAlertDialog(
            onDismissRequest = { showPlaces = false },
            title = { Text("选择浴室", fontWeight = FontWeight.SemiBold) },
            text = {
                // 全校 45 家：必须能滚，否则只露出前十几家
                Column(
                    Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    s.showerPlaces.forEach { place ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.panel))
                                .clickable {
                                    showPlaces = false
                                    model.selectShowerPlace(place.id)
                                }
                                .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                place.name,
                                fontSize = CdsType.body,
                                color = if (place.id == s.shower.storeId) UJingInk else InkDark,
                                fontWeight = if (place.id == s.shower.storeId) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (place.free >= 0) {
                                    "空闲 ${place.free}" + if (place.total > 0) " / 共 ${place.total}" else ""
                                } else "",
                                fontSize = CdsType.bodySm, color = InkGray,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                CdsDialogButton(text = "关闭", variant = CdsButtonVariant.Primary, onClick = { showPlaces = false })
            },
        )
    }

    // 状态卡
    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CdsIcons.Shower, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            Text(
                if (sh.active) "洗浴进行中" else "未激活",
                fontSize = CdsType.body, fontWeight = FontWeight.SemiBold,
                color = if (sh.active) UJingInk else InkDark,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "剩余 %d:%02d".format(sh.ttlSeconds / 60, sh.ttlSeconds % 60),
                fontSize = CdsType.bodySm, color = InkMid,
            )
        }
        // 浴室：官方 App 这里是「浴室列表」，我们也给一个可切换入口
        Spacer(Modifier.height(CdsSpace.sm))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("浴室", fontSize = CdsType.caption, color = InkGray)
            Spacer(Modifier.width(CdsSpace.sm))
            Text(
                s.shower.storeName.ifBlank { "未选择" },
                fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium, color = InkDark,
                modifier = Modifier.weight(1f), maxLines = 1,
            )
            Text(
                if (s.showerPlaces.isEmpty()) "刷新" else "切换",
                fontSize = CdsType.bodySm, color = UJingInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .clickable {
                        if (s.showerPlaces.isEmpty()) model.loadShower() else showPlaces = true
                    }
                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
            )
        }

        /*
         * 这里必须始终占位，不能条件渲染。
         *
         * 之前写的是 if (storeName.isNotBlank() || free+busy+fault > 0) { ... }，
         * 数据没回来时这段高度是 0，回来后突然撑高约 70dp，
         * 把下方「用水码」整块顶下去，滚动位置被重算，
         * 表现出来就是下滑时「回抽一下」。
         *
         * 现在改成常驻，数据未到时用占位符，高度基本稳定。
         */
        val loaded = sh.storeName.isNotBlank() || sh.free + sh.busy + sh.fault > 0
        Spacer(Modifier.height(CdsSpace.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            UJingStatChip("空闲", if (loaded) sh.free.toString() else "—", UJingInk)
            UJingStatChip("使用中", if (loaded) sh.busy.toString() else "—", InkDark)
            UJingStatChip("故障", if (loaded) sh.fault.toString() else "—", InkGray)
        }
        Spacer(Modifier.height(CdsSpace.sm))
        // 门店名也用固定高度占位，避免加载完成时二次跳动
        Text(
            sh.storeName.ifBlank { if (s.showerBusy) "正在获取门店…" else " " },
            fontSize = CdsType.caption,
            color = InkGray,
            maxLines = 1,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        UJingSecondaryButton("刷新状态") { model.loadShower() }
    }

    // 用水码
    Spacer(Modifier.height(CdsSpace.md))
    UJingCard {
        UJingSectionTitle("用水码")
        var input by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(if (IsDark) Color.White.copy(alpha = 0.06f) else cn.aufe.campus.ujing.ui.theme.FillFaint)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
            ) {
                Text(
                    if (sh.code8.isNotBlank()) sh.code8 else "未设置",
                    fontSize = CdsType.title, fontWeight = FontWeight.Bold,
                    color = if (sh.code8.isNotBlank()) InkDark else InkGray,
                    letterSpacing = 3.sp,
                )
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            "修改用水码（6 位数字，服务端会自动补齐 8 位）",
            fontSize = CdsType.caption, color = InkGray,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            UJingCodeField(
                value = input,
                onValueChange = { input = it.filter(Char::isDigit).take(6) },
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(88.dp)) {
                UJingPrimaryButton("保存", enabled = input.length == 6 && !s.showerBusy) {
                    model.setShowerCode(input)
                    input = ""
                }
            }
        }
    }

    // 激活控制
    Spacer(Modifier.height(CdsSpace.md))
    UJingCard {
        UJingSectionTitle(if (sh.active) "已激活" else "激活洗浴")
        if (sh.active) {
            Text(
                "当前用水码已激活，剩余 %d 分钟".format(sh.ttlSeconds / 60),
                fontSize = CdsType.bodySm, color = InkMid,
            )
            Spacer(Modifier.height(CdsSpace.md))
            UJingPrimaryButton("取消激活", busy = s.showerBusy, color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger) {
                model.cancelShower()
            }
        } else {
            UJingPrimaryButton("激活 2 小时", busy = s.showerBusy) {
                model.activateShower(2)
            }
            Spacer(Modifier.height(CdsSpace.sm))
            Text(
                "激活后到浴室输入用水码即可出水；这个学校的机器只认 2 小时一档",
                fontSize = CdsType.caption, color = InkGray,
            )
        }
    }

    // 余额不足时的充值入口。洗浴按小时预扣，余额常见瓶颈就在这里。
    Spacer(Modifier.height(CdsSpace.md))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(UJingSoft)
            .clickable { model.openRecharge() }
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("余额充值", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = UJingInk)
            Text(
                if (s.balanceFen >= 0) "当前 ￥%.2f · 扫码支付即时到账".format(s.balanceFen / 100.0)
                else "扫码支付即时到账",
                fontSize = CdsType.caption, color = InkMid,
            )
        }
        Text("去充值", fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = UJingInk)
    }

    Spacer(Modifier.height(CdsSpace.sm))
    UJingOrdersEntry(UJingTab.Shower) { model.openOrders(UJingTab.Shower) }

    UJingMessage(s.message)
}

@Composable
private fun UJingCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = androidx.compose.ui.text.TextStyle(
            fontSize = CdsType.title, color = InkDark, letterSpacing = 4.sp,
            fontWeight = FontWeight.Medium,
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(UJingInk),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(if (IsDark) Color.White.copy(alpha = 0.06f) else cn.aufe.campus.ujing.ui.theme.FillFaint)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text("输入 6 位数字", fontSize = CdsType.body, color = InkGray)
                }
                inner()
            }
        },
    )
}

// ── 吹风 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingDryerSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Android 12+ 的 BLUETOOTH_SCAN / CONNECT 是运行时权限，Manifest 声明了还得申请，
    // 不然一点扫描就抛 "Need android.permission.BLUETOOTH_SCAN permission"
    val blePerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasBlePerm(): Boolean = blePerms.all {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }
    // 探测要先记住「探哪一侧」：授权弹窗回来时列表可能已经变了，
    // 不能再靠 firstOrNull 去猜（猜错就一直探另一台）。
    var pendingProbeId by remember(s.dryerHubId) { mutableStateOf("") }
    var pickAfterGrant by remember(s.dryerHubId) { mutableStateOf(false) }
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val id = pendingProbeId
        pendingProbeId = ""
        if (id.isNotBlank() && grants.isNotEmpty() && grants.values.all { it }) {
            if (pickAfterGrant) s.dryers.singleOrNull { it.subDeviceId == id && it.canStart }?.let { model.loadDryerModels(it) }
            else model.probeDryerLocal(ctx, id)
        } else {
            android.widget.Toast.makeText(ctx, "请允许蓝牙权限后再试", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    fun probeUnit(unit: DryerUnit, pick: Boolean = false) {
        if (s.dryerBusy) return
        if (hasBlePerm()) {
            if (pick) model.loadDryerModels(unit) else model.probeDryerLocal(ctx, unit.subDeviceId)
        } else {
            pendingProbeId = unit.subDeviceId
            pickAfterGrant = pick
            blePermLauncher.launch(blePerms)
        }
    }
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    // ★ 吹风设备状态只靠 5 个瞬时点刷新（切 tab / 扫码 / 建单失败 / 启动结束 / 手动按钮），
    //   没有任何轮询 → 人站在机器旁，别人用完走了，界面上那台还是「使用中」。
    //   这里做前台轮询：可见时每 15 秒拉一次，离开页面立即取消（DisposableEffect）。
    //   15 秒的依据：设备状态变化以分钟计，15 秒足够及时又不至于给服务端添压力。
    val scope = rememberCoroutineScope()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // ★ 只在 App 处于前台（RESUMED）时轮询：退到后台还每 15 秒发一个请求纯属浪费电和流量。
    var foreground by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> foreground = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> foreground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        foreground = lifecycleOwner.lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(foreground) {
        val job = if (foreground) {
            scope.launch {
                while (true) {
                    delay(15_000)
                    model.refreshDryerStatuses()
                }
            }
        } else null
        onDispose { job?.cancel() }
    }

    // ── 残留订单提示：服务端记着未完成订单时，顶部先给一条能点的提示 ──
    var showLeftover by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<DryerRunningOrder?>(null) }

    if (s.dryerLeftover > 0) {
        Spacer(Modifier.height(CdsSpace.sm))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CdsRadius.xl))
                .background(CdsRole.dangerSoft)
                .padding(CdsSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "你有 ${s.dryerLeftover} 个未完成的吹风订单，可能占着设备",
                fontSize = CdsType.caption,
                lineHeight = 16.sp,
                color = InkMid,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(CdsSpace.xs))
            Text(
                "查看并取消",
                fontSize = CdsType.caption,
                fontWeight = FontWeight.Medium,
                color = UJingInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .clickable { showLeftover = true }
                    .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
            )
        }
    }

    if (showLeftover) {
        cn.aufe.campus.ujing.ui.common.AppAlertDialog(
            onDismissRequest = { showLeftover = false },
            title = { Text("未完成的吹风订单", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (s.dryerRunning.isEmpty()) {
                        Text(
                            "服务端记着 ${s.dryerLeftover} 笔未完成订单，但没有返回明细",
                            fontSize = CdsType.caption,
                        )
                    } else {
                        s.dryerRunning.forEach { o ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(CdsRadius.panel))
                                    .clickable {
                                        showLeftover = false
                                        cancelTarget = o
                                    }
                                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.sm),
                            ) {
                                Text("订单 ${o.orderId}", fontSize = CdsType.body, color = InkDark)
                                Text(
                                    listOfNotNull(
                                        o.timeText.ifBlank { null },
                                        o.statusText.ifBlank { null },
                                    ).joinToString(" · ").ifBlank { "时间未知" },
                                    fontSize = CdsType.caption,
                                    color = InkGray,
                                )
                            }
                        }
                        Spacer(Modifier.height(CdsSpace.xs))
                        Text(
                            "点其中一笔可以取消它。取消立即生效，机器若正在用会马上停。",
                            fontSize = CdsType.caption,
                            color = InkGray,
                        )
                    }
                }
            },
            confirmButton = {
                CdsDialogButton(text = "关闭", variant = CdsButtonVariant.Primary, onClick = { showLeftover = false })
            },
        )
    }

    cancelTarget?.let { target ->
        cn.aufe.campus.ujing.ui.common.AppAlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("确认取消这笔订单？", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text("订单号 ${target.orderId}", fontSize = CdsType.body, color = InkDark)
                    if (target.timeText.isNotBlank()) {
                        Text("下单时间 ${target.timeText}", fontSize = CdsType.caption, color = InkGray)
                    }
                    Spacer(Modifier.height(CdsSpace.xs))
                    Text(
                        "取消后这笔订单立即终止：如果它正占着某台吹风机，那台会马上停下。" +
                            "确认无误再点「确认取消」。",
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                }
            },
            confirmButton = {
                CdsDialogButton(
                    text = "确认取消",
                    variant = CdsButtonVariant.Danger,
                    onClick = {
                        // ★ 取消请求只从这里发出：必须先在列表里选中订单、再经过这层确认。
                        //   没有确认对话框不发请求 —— 误点会毁掉用户正在用的服务。
                        val id = target.orderId
                        cancelTarget = null
                        model.cancelDryerOrder(id) { _, _ -> }
                    },
                )
            },
            dismissButton = {
                CdsDialogButton(text = "再想想", onClick = { cancelTarget = null })
            },
        )
    }

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CdsIcons.Air, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            Text("吹风机", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            UJingScanChip("扫码") { model.requestScan(UJingTab.Dryer) }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Text(
            if (s.dryerHubId.isBlank()) "还没绑定机柜，点上面扫码"
            else "机柜 ${s.dryerHubId.takeLast(6)} · 左右机同一个码",
            fontSize = CdsType.caption, color = InkGray,
        )
        Spacer(Modifier.height(CdsSpace.md))

        /*
         * 设备卡必须始终占位，不能「一行文字 → 两个大方块」切换。
         *
         * 之前加载中只渲染一行 12sp 文字（约 16dp），数据回来换成两个
         * padding 16dp 的设备卡（约 90dp），高度暴涨把下面内容顶走，
         * 滚动位置重算就表现为「回抽一下」。
         *
         * 现在加载中和加载完成都用同样布局的占位卡，高度基本不变。
         */
        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            val units = if (s.dryers.isEmpty()) {
                listOf(DryerUnit("", 1, "扫码绑定吹风机", -1, ""))
            } else {
                s.dryers
            }
            units.forEach { unit ->
                val placeholder = unit.subDeviceId.isBlank()
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(
                            when {
                                unit.busy -> cn.aufe.campus.ujing.ui.theme.cds.CdsRole.dangerSoft
                                else -> if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle
                            }
                        )
                        .clickable(enabled = !s.dryerBusy) {
                            // 没绑机柜时，这块就是绑定入口；绑好之后才是「选设备启动」
                            if (placeholder) model.requestScan(UJingTab.Dryer)
                            else probeUnit(unit, pick = unit.canStart)
                        }
                        .padding(vertical = CdsSpace.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        unit.name, fontSize = CdsType.title, fontWeight = FontWeight.Bold,
                        color = when {
                            placeholder -> InkGray
                            unit.idle -> UJingInk
                            else -> InkMid
                        },
                    )
                    Spacer(Modifier.height(CdsSpace.xs))
                    Text(
                        when {
                            placeholder -> if (s.dryerBusy) "获取中…" else "左右机同一个码，扫一次即可"
                            // status==-1：这次没查到状态。最常见的原因是
                            // 不在设备附近（BLE 状态由设备上报）或网络抖动。
                            unit.status == -1 -> "状态未知"
                            unit.orderRejected -> "建单报占用 · 点击复查"
                            unit.busy -> "服务端报占用"
                            unit.idle -> "空闲 · 点击启动"
                            else -> "不可用"
                        },
                        fontSize = CdsType.caption,
                        color = when {
                            placeholder -> InkGray
                            unit.idle -> UJingInk
                            else -> InkGray
                        },
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.md))
        UJingSecondaryButton("刷新设备状态") { model.loadDryers() }

        // BLE 现场测试：默认折叠。
        //
        // 这两个按钮是开发期排查用的（确认能不能扫到机柜、握手/收帧是否正常），
        // 正常使用吹风机完全用不到；一直摆在主界面会让人以为是必须步骤。
        // 收到「设备诊断」折叠区里，需要时再展开。
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var showDiag by remember { mutableStateOf(false) }
        Spacer(Modifier.height(CdsSpace.sm))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CdsRadius.panel))
                .clickable { showDiag = !showDiag }
                .padding(vertical = CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "设备诊断",
                fontSize = CdsType.caption,
                color = InkMid,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (showDiag) "收起" else "展开",
                fontSize = CdsType.caption,
                color = InkGray,
            )
        }

        if (showDiag) {
        UJingSecondaryButton("扫描附近蓝牙（测试）") { model.scanBleAround(ctx) }
        if (s.bleScanResult.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.sm))
            Text(
                s.bleScanResult,
                fontSize = CdsType.caption,
                lineHeight = 14.sp,
                color = InkMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                    .padding(CdsSpace.sm),
            )
        }

        // 全链路诊断：扫描→连接→握手→取帧→写入
        Spacer(Modifier.height(CdsSpace.sm))
        UJingSecondaryButton("BLE 全链路诊断") { model.runBleDiagnose(ctx) }
        if (s.bleState.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(s.bleState, fontSize = CdsType.caption, color = UJingInk)
        }
        if (s.bleLog.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                s.bleLog,
                fontSize = CdsType.caption,
                lineHeight = 13.sp,
                color = InkMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                    .padding(CdsSpace.sm),
            )
        }

        }   // end showDiag

        // 左右机各自一个探测入口。原来只有一个「探测机柜」按钮，
        // 内部靠 firstOrNull 选机 —— 想查右机却总在问左机，等于白探。
        val probeTargets = s.dryers.filter { it.subDeviceId.isNotBlank() }
        if (probeTargets.isNotEmpty()) {
            Spacer(Modifier.height(CdsSpace.sm))
            UJingHint("在机柜旁探测可同步对应机位。探测不会下单或付款。")
            probeTargets.forEach { unit ->
                Spacer(Modifier.height(CdsSpace.xs))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(CdsRadius.panel))
                        .clickable(enabled = !s.dryerBusy) { probeUnit(unit) }
                        .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                ) {
                    Text(
                        "蓝牙探测${unit.name}",
                        fontSize = CdsType.caption,
                        color = UJingInk,
                    )
                }
            }
        }
    }

    if (s.dryerOrderId.isNotBlank()) {
        Spacer(Modifier.height(CdsSpace.md))
        UJingCard {
            Text(
                if (s.dryerPayOrderInfo.isNotBlank()) "等待支付" else "订单已创建",
                fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark,
            )
            Spacer(Modifier.height(CdsSpace.xs))
            Text("订单号 ${s.dryerOrderId}", fontSize = CdsType.caption, color = InkGray)
            Text(
                if (s.dryerPayOrderInfo.isNotBlank()) "请在支付宝完成付款后返回"
                else "付款成功后即可启动设备",
                fontSize = CdsType.caption, color = InkGray,
                modifier = Modifier.padding(top = CdsSpace.hairline),
            )
        }
    }

    // 建单成功后自动拉起支付宝（与充值走同一套 PayTask）
    val dryCtx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(s.dryerPayOrderInfo) {
        val oid = s.dryerOrderId
        if (s.dryerPayOrderInfo.isBlank() || !model.beginDryerPayment(oid)) return@LaunchedEffect
        val act = dryCtx as? android.app.Activity
        if (act == null) {
            model.onDryerPaid(oid, false, "无法打开支付宝，请查看未完成订单", dryCtx)
            return@LaunchedEffect
        }
        UJingPay.payAlipay(act, s.dryerPayOrderInfo) { ok, msg ->
            model.onDryerPaid(oid, ok, msg, dryCtx)
        }
    }

    // 启动过程日志（付款后连 BLE、取指令、写入设备）
    if (s.dryerLaunchLog.isNotBlank()) {
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            s.dryerLaunchLog,
            fontSize = CdsType.caption,
            lineHeight = 13.sp,
            color = InkMid,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(CdsRadius.panel))
                .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                .padding(CdsSpace.sm),
        )
    }

    Spacer(Modifier.height(CdsSpace.sm))
    UJingOrdersEntry(UJingTab.Dryer) { model.openOrders(UJingTab.Dryer) }

    UJingMessage(s.message)
}

// ── 洗衣 ─────────────────────────────────────────────────────────────────

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.UJingWasherSection(
    s: UJingUiState,
    model: UJingViewModel,
) {
    if (!s.loggedIn) {
        UJingNeedLogin(model::openLogin)
        return
    }

    // ── 当前洗衣（有在跑的单才显示）：直达进度页
    if (s.washerRunning != null) {
        UJingCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CdsIcons.LocalLaundryService, null, tint = UJingInk, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(CdsSpace.sm))
                Column(Modifier.weight(1f)) {
                    Text("洗衣进行中", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        listOfNotNull(
                            s.washerRunning.storeName.ifBlank { null },
                            s.washerRunning.deviceNo.ifBlank { null },
                            s.washerRunning.workModel.ifBlank { null },
                        ).joinToString(" · "),
                        fontSize = CdsType.caption,
                        color = InkGray,
                    )
                }
                Text(
                    if (s.washerRunning.remainTime > 0)
                        "%d:%02d".format(s.washerRunning.remainTime / 60, s.washerRunning.remainTime % 60)
                    else s.washerRunning.statusRemark.ifBlank { "查看" },
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.Bold,
                    color = UJingInk,
                )
            }
            Spacer(Modifier.height(CdsSpace.sm))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.panel))
                    .background(UJingInk.copy(alpha = 0.10f))
                    .clickable { model.openWasherOrder() }
                    .padding(vertical = CdsSpace.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text("查看进度 / 启动 / 取消", fontSize = CdsType.bodySm, color = UJingInk)
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
    }

    // ── 洗衣房列表：不再写死天津楼栋关键词，按当前真实定位拉附近门店；
    //    扫码绑定洗衣机时自动把所在门店加进来（见 ViewModel.addMyStore） ──
    val ctx = LocalContext.current
    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            model.loadCampusStores(force = true)
        } else {
            android.widget.Toast.makeText(
                ctx, "没有定位权限就只能靠扫码绑定来添加洗衣房", android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val refreshNearby: () -> Unit = {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            model.loadCampusStores(force = true)
        } else {
            locPermLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
        }
    }
    LaunchedEffect(Unit) {
        // 进页面先把「我的洗衣房」+ 有效缓存铺出来（没授权定位时不会弹权限框）
        if (!s.washerStoresLoaded && !s.washerStoresBusy) model.loadCampusStores()
    }

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CdsIcons.LocationOn, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            Text("洗衣房", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            Spacer(Modifier.weight(1f))
            if (s.washerStoresBusy) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = UJingInk)
            } else {
                Text(
                    "刷新",
                    fontSize = CdsType.bodySm,
                    color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .clickable { refreshNearby() }
                        .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                )
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
        if (s.washerStores.isEmpty()) {
            UJingHint(
                if (s.washerLocating || s.washerStoresBusy) "正在按定位搜索附近洗衣房…"
                else "列表为空。允许定位后点「刷新」搜附近门店；或扫洗衣机二维码，绑定后自动加入这里",
            )
        } else {
            // 我们实际用的坐标：小字显示，方便和官方 App 对照
            if (s.washerLat != 0.0 && s.washerLon != 0.0) {
                Text(
                    "定位 %.5f, %.5f".format(s.washerLat, s.washerLon) +
                        if (s.washerLocationAccuracyM > 0) " · ±${s.washerLocationAccuracyM.toInt()}m" else "",
                    fontSize = CdsType.caption,
                    color = InkGray.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(CdsSpace.xs))
            }

            // 定位质量提示：精度差 / 点太旧 / 只给了「大致位置」都直说
            val poorAccuracy = s.washerLocationAccuracyM > 120f
            val stale = s.washerLocationAgeMs > 5 * 60_000L
            if (poorAccuracy || stale) {
                Text(
                    buildString {
                        run {
                            append("定位")
                            if (s.washerLocationAccuracyM > 0) append(" ±${s.washerLocationAccuracyM.toInt()} 米")
                            if (stale) append("，取自 ${s.washerLocationAgeMs / 60_000} 分钟前")
                            append("，可能不准；到窗边点「刷新」再试")
                        }
                    },
                    fontSize = CdsType.caption,
                    color = cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger,
                    lineHeight = 14.sp,
                )
                Spacer(Modifier.height(CdsSpace.xs))
            }
            // 楼栋筛选：店名前两个字就是楼栋（东苑 / 西苑 / 南苑 …）
            val blocks = s.washerStores.map { it.name.take(2) }.filter { it.isNotBlank() }.distinct()
            if (blocks.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
                ) {
                    listOf("全部" to "").plus(blocks.map { it to it }).forEach { (label, key) ->
                        val on = (s.washerStoreFilter.isEmpty() && key.isEmpty()) || s.washerStoreFilter == key
                        Text(
                            label,
                            fontSize = CdsType.caption,
                            color = if (on) Color.White else InkMid,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) UJingFill else Color.Transparent)
                                .border(
                                    0.5.dp,
                                    if (on) UJingInk else Hairline,
                                    RoundedCornerShape(50),
                                )
                                .clickable { model.setWasherStoreFilter(key) }
                                .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                        )
                    }
                }
                Spacer(Modifier.height(CdsSpace.sm))
            }
            val favStores = s.washerStores.filter { it.id in s.washerFavs }
            // 距离可能不准（室内定位），所以普通列表按店名排序：
            // 同楼栋的会排在一起，东苑就在东苑那一段，不会因为错误的距离把西苑顶上来
            val otherStores = s.washerStores
                .filter { it.id !in s.washerFavs }
                .filter { s.washerStoreFilter.isEmpty() || it.name.startsWith(s.washerStoreFilter) }
                .sortedWith(compareBy({ it.name.take(2) }, { it.name }))
            // 默认折叠：只留收藏的店，不「先凑三家」。
            // 展开才显示其余全部 —— 折叠态本来就该是一份干净的常驻清单。
            // 铃铛状态存在 SharedPreferences，不在 Compose 里；
            // 用这个 tick 手动触发重组，切换后按钮能立刻变样
            var watchTick by remember { mutableStateOf(0) }
            val watchingStoreId = remember(watchTick) {
                cn.aufe.campus.ujing.notify.WasherWatch.idleStoreId(ctx)
            }
            val haptic = LocalView.current
            val onLong: (String) -> Unit = { id ->
                runCatching {
                    haptic.performHapticFeedback(
                        android.view.HapticFeedbackConstants.LONG_PRESS,
                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                    )
                }
                model.toggleWasherFav(id)
            }

            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                if (favStores.isNotEmpty()) {
                    Text(
                        "收藏",
                        fontSize = CdsType.caption,
                        color = InkGray,
                        modifier = Modifier.padding(start = CdsSpace.hairline),
                    )
                    favStores.forEach { st ->
                        WasherStoreRow(
                            st = st, fav = true, showDistance = s.washerLat != 0.0,
                            watching = watchingStoreId == st.id,
                            onToggleWatch = {
                                if (watchingStoreId == st.id)
                                    cn.aufe.campus.ujing.notify.WasherWatch.stop(ctx)
                                else cn.aufe.campus.ujing.notify.WasherWatch.startIdleWatch(ctx, st.id, st.name, 1)
                                watchTick++
                            },
                            onLongClick = { onLong(st.id) },
                        ) {
                            model.openWasherStore(st)
                        }
                    }
                    if (otherStores.isNotEmpty()) Spacer(Modifier.height(CdsSpace.hairline))
                }

                // 折叠时不渲染其它店（只留上面的收藏）；
                // 展开才整段放进来，过渡动画保持不变。
                if (!s.washerStoresExpanded && favStores.isEmpty() && otherStores.isNotEmpty()) {
                    Text(
                        "长按洗衣房可收藏，收藏的会一直留在这",
                        fontSize = CdsType.caption,
                        color = InkGray,
                        modifier = Modifier.padding(start = CdsSpace.hairline, top = CdsSpace.hairline),
                    )
                }

                AnimatedVisibility(
                    visible = s.washerStoresExpanded && otherStores.isNotEmpty(),
                    enter = expandVertically(
                        animationSpec = tween(cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durBase),
                    ) + fadeIn(tween(cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durBase)),
                    exit = shrinkVertically(
                        animationSpec = tween(cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durFast),
                    ) + fadeOut(tween(cn.aufe.campus.ujing.ui.theme.cds.CdsMotion.durFast)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                        otherStores.forEach { st ->
                            WasherStoreRow(
                                st = st, fav = false, showDistance = s.washerLat != 0.0,
                                watching = watchingStoreId == st.id,
                                onToggleWatch = {
                                    if (watchingStoreId == st.id)
                                        cn.aufe.campus.ujing.notify.WasherWatch.stop(ctx)
                                    else cn.aufe.campus.ujing.notify.WasherWatch.startIdleWatch(ctx, st.id, st.name, 1)
                                    watchTick++
                                },
                                onLongClick = { onLong(st.id) },
                            ) {
                                model.openWasherStore(st)
                            }
                        }
                    }
                }

                if (otherStores.isNotEmpty()) {
                    Text(
                        if (s.washerStoresExpanded) "收起"
                        else "展开全部 ${otherStores.size} 家",
                        fontSize = CdsType.caption,
                        color = UJingInk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.panel))
                            .clickable { model.toggleWasherStoresExpanded() }
                            .padding(vertical = CdsSpace.sm),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                if (s.washerStoresMore) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.panel))
                            .clickable(enabled = !s.washerStoresLoadingMore) {
                                model.loadCampusStores(force = true)
                            }
                            .padding(vertical = CdsSpace.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (s.washerStoresLoadingMore) "加载中…" else "加载更多",
                            fontSize = CdsType.caption,
                            color = UJingInk,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(CdsSpace.sm))

    UJingCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(CdsIcons.LocalLaundryService, null, tint = UJingInk, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            Text("洗衣机", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            if (s.washerDeviceId.isBlank()) "扫描洗衣机上的二维码开始"
            else "设备 ${s.washerDeviceId}",
            fontSize = CdsType.bodySm, color = if (s.washerDeviceId.isBlank()) InkGray else InkMid,
        )
        Spacer(Modifier.height(CdsSpace.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            Box(Modifier.weight(1f)) {
                UJingOldStyleScanButton("扫描洗衣机二维码") { model.requestScan(UJingTab.Washer) }
            }
        }
        Spacer(Modifier.height(CdsSpace.sm))
        UJingHint("洗衣机需扫描机身二维码；扫码后选择套餐并下单，再到机器上确认启动。")

        if (s.washerBusy && s.washerPrograms.isNotEmpty()) {
            Spacer(Modifier.height(CdsSpace.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = UJingInk)
                Spacer(Modifier.width(CdsSpace.sm))
                Text("正在下单…", fontSize = CdsType.caption, color = InkMid)
            }
        }
        if (s.washerDeviceId.isNotBlank() && s.washerPrograms.isNotEmpty()) {
            Spacer(Modifier.height(CdsSpace.md))
            UJingSectionTitle("选择套餐")
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                s.washerPrograms.forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
                            .clickable(enabled = !s.washerBusy) { model.startWasher(p) }
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
                            Text("${p.minutes} 分钟", fontSize = CdsType.caption, color = InkGray)
                        }
                        Text(
                            "￥%.2f".format(p.basePriceFen / 100.0),
                            fontSize = CdsType.body, fontWeight = FontWeight.Bold, color = UJingInk,
                        )
                    }
                }
            }
        }
        if (s.message != null && (s.washerBusy || s.washerPrograms.isNotEmpty() || s.washerOrderId.isNotBlank())) {
            Spacer(Modifier.height(CdsSpace.sm))
            Text(
                s.message,
                fontSize = CdsType.caption,
                color = if (s.washerOrderId.isNotBlank() && !s.washerBusy) UJingInk else cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger,
            )
        }
    }

    if (s.washerOrderId.isNotBlank()) {
        Spacer(Modifier.height(CdsSpace.md))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CdsRadius.xl))
                .background(UJingInk.copy(alpha = 0.10f))
                .emilTap(onTap = model::openWasherOrder)
                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("已下单，待支付", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = UJingInk)
                Spacer(Modifier.height(CdsSpace.hairline))
                Text("订单号 ${s.washerOrderId}", fontSize = CdsType.caption, color = InkGray)
            }
            Text("去支付 ›", fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold, color = UJingInk)
        }
    }

    Spacer(Modifier.height(CdsSpace.sm))
    UJingOrdersEntry(UJingTab.Washer) { model.openOrders(UJingTab.Washer) }

    UJingMessage(s.message)
}

/** 最近一次已知位置：三家 provider 里挑最新的一条，不主动唤醒 GPS */
private fun lastKnownLatLon(ctx: Context): Pair<Double, Double>? {
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    var best: android.location.Location? = null
    listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    ).forEach { p ->
        val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: return@forEach
        if (best == null || l.time > best!!.time) best = l
    }
    return best?.let { it.latitude to it.longitude }
}

/** 附近洗衣房的一行：店名 / 校区 / 空闲胶囊 / 距离；长按收藏 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@androidx.compose.runtime.Composable
private fun WasherStoreRow(
    st: WasherStore,
    fav: Boolean,
    showDistance: Boolean = true,
    watching: Boolean = false,
    onToggleWatch: () -> Unit = {},
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    // emil：入场 0.98→1 + 淡入，收藏/展开时新出现的行不会硬蹦出来
    val enter = rememberEmilEnter(0, key = st.id)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enter
                val sc = 0.98f + 0.02f * enter
                scaleX = sc
                scaleY = sc
            }
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (IsDark) Color.White.copy(alpha = 0.05f) else cn.aufe.campus.ujing.ui.theme.FillSubtle)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fav) {
                    Text("★", fontSize = CdsType.caption, color = CdsRole.warning)
                    Spacer(Modifier.width(CdsSpace.xs))
                }
                Text(
                    st.name,
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(CdsSpace.hairline))
            Row(
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(st.campus, fontSize = CdsType.caption, color = InkGray, maxLines = 1)
                st.tags.forEach { t -> StoreTagChip(t) }
            }
        }
        if (showDistance) {
            Spacer(Modifier.width(CdsSpace.sm))
            Text("${"%.2f".format(st.distanceKm)}km", fontSize = CdsType.caption, color = InkGray)
        }
        // 盯这家：空出机器就通知（前台服务，最多 2 小时）
        Box(
            Modifier
                .size(28.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (watching) UJingInk.copy(alpha = 0.12f) else Color.Transparent)
                .emilTap(onTap = onToggleWatch),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CdsIcons.Notifications,
                "盯这家",
                tint = if (watching) UJingInk else InkGray.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** 空闲/总数小胶囊：有闲机用品牌色描边，没有就灰掉 */
@androidx.compose.runtime.Composable
private fun StoreTagChip(t: WasherStoreTag) {
    val ink = if (t.idle > 0) UJingInk else InkGray
    Text(
        "${t.name} ${t.idle}/${t.total}",
        fontSize = CdsType.caption,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .border(0.5.dp, ink.copy(alpha = 0.45f), RoundedCornerShape(CdsRadius.sm))
            .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
    )
}

/** 设备设置弹窗里的一行动作：整行可点，按下有 emil 的轻微回弹 */
@Composable
private fun WaterSlotMenuRow(
    title: String,
    subtitle: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .emilTap(enabled = enabled, onTap = onClick)
            .padding(vertical = CdsSpace.sm),
    ) {
        Text(
            title,
            fontSize = CdsType.body,
            fontWeight = FontWeight.Medium,
            color = when {
                !enabled -> InkGray
                danger -> cn.aufe.campus.ujing.ui.theme.cds.CdsRole.danger
                else -> InkDark
            },
        )
        Spacer(Modifier.height(CdsSpace.hairline))
        Text(subtitle, fontSize = CdsType.caption, color = InkGray, lineHeight = 15.sp)
    }
}
