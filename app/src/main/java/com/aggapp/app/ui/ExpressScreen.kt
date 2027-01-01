package com.aggapp.app.ui

import com.aggapp.app.di.AppGraph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aggapp.app.ui.theme.Brand
import com.aggapp.core.model.ExpressDetail
import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.ExpressStatus
import com.aggapp.core.model.TrackPoint
import com.schedule.rachelding.ui.common.CdsSheetHandle
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsEmptyState
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import com.schedule.rachelding.ui.theme.cds.CdsSkeleton
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsTag
import com.schedule.rachelding.ui.theme.cds.CdsTagTone
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.alpha1
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 快递页：顶部渐变头部 + 运单号查询卡 + 三分段列表（待取件/运输中/已签收）+ 详情弹窗。
 * v1.0.10：分段控件与身份码页同风格（浅灰轨道 + 选中白底浮起 + 数量角标）；
 * 待取件卡片带「已取出」按钮移入已签收；点卡片弹 ModalBottomSheet 懒加载物流详情。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressScreen(
    /** 点包裹上的平台标识 → 切到该平台的身份码（由外层 AggScaffold 处理） */
    onOpenPlatformCode: (com.aggapp.core.model.Platform) -> Unit = {},
    viewModel: ExpressViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppGraph.expressFactory()),
) {
    val ui by viewModel.ui.collectAsState()
    var waybillInput by remember { mutableStateOf("") }
    var suffixInput by remember { mutableStateOf("") }
    val toast = rememberToast()

    // 每次进入本页自动刷新（VM 内 30s 节流 + 静默合并，不闪 loading；刷新时并行扫描短信取件码）
    // 首次进入请求短信权限（拒绝过则不再重复弹，可去系统设置开启）
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var smsPermAsked by remember { mutableStateOf(false) }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    // 短信取件码是「我的」页里的开关，默认关；关着就不读短信、也不申请权限
    val smsOn = com.aggapp.app.ExpressSettings.smsEnabled(ctx)
    LaunchedEffect(Unit, smsOn) {
        if (smsOn) {
            viewModel.loadSmsPickups()
            if (!smsPermAsked &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.READ_SMS,
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                smsPermAsked = true
                permLauncher.launch(android.Manifest.permission.READ_SMS)
            }
        }
        viewModel.refresh()
    }

    // 点击页面空白处清除查询结果展示（结果单号已加入跟踪列表）
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    AggPage(
        title = "快递",
        subtitle = "包裹动态与取件码查询",
        action = {
            IconButton(
                onClick = { viewModel.refresh(force = true) },
                enabled = !ui.loading,
            ) {
                if (ui.loading) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.Refresh,
                        "刷新",
                        tint = com.schedule.rachelding.ui.theme.cds.CdsText.secondary,
                    )
                }
            }
        },
    ) { pagePad ->
    Column(
        Modifier
            .fillMaxSize()
            .clickable(interaction, indication = null) { viewModel.clearSearchResult() }
            .padding(bottom = pagePad.calculateBottomPadding()),
    ) {

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                // 尾号验证引导弹出时，点空白处收回（卡片内控件自行消费点击，不受影响）
                .clickable(enabled = ui.needSuffixFor != null) { viewModel.dismissSuffix() },
        ) {
            Spacer(Modifier.height(16.dp))

            // ============ 运单号查询卡 ============
            CdsCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExpressField(
                        value = waybillInput,
                        onValueChange = { waybillInput = it },
                        placeholder = "运单号",
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(CdsSpace.sm))
                    Button(
                        onClick = {
                            viewModel.lookupByTrackingNo(waybillInput)
                            waybillInput = "" // 查询后清空输入框（结果已在下方展示/加入跟踪）
                        },
                        enabled = waybillInput.isNotBlank() && !ui.searching,
                    ) {
                        if (ui.searching) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("查询")
                    }
                }

                ui.searchResult?.let { code ->
                    val copy = rememberCopy()
                    Spacer(Modifier.height(CdsSpace.md))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .background(alpha1)
                            .clickable { copy(code.code) }
                            .padding(CdsSpace.md),
                    ) {
                        Column {
                            Text(
                                "取件码（${code.expressId}）· 点击复制",
                                fontSize = CdsType.caption,
                                color = CdsText.secondary,
                            )
                            Text(
                                code.code,
                                fontSize = CdsType.numLg,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = CdsBrand.fill,
                            )
                        }
                    }
                }
                ui.searchDetail?.let { d ->
                    Spacer(Modifier.height(CdsSpace.sm))
                    RyllDetailCard(d)
                }
                ui.searchNotice?.let { notice ->
                    Spacer(Modifier.height(CdsSpace.md))
                    Text(notice, fontSize = CdsType.bodySm, color = CdsText.secondary)
                }
            }

            // 手机后4位验证（单号不在列表/详情无码时；可点关闭或空白处收回）
            ui.needSuffixFor?.let { no ->
                Spacer(Modifier.height(CdsSpace.sm))
                CdsCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "验证收件手机后 4 位查询 $no",
                            fontSize = CdsType.body,
                            color = CdsText.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = viewModel::dismissSuffix) {
                            Icon(
                                Icons.Filled.Close,
                                "收回",
                                Modifier.size(18.dp),
                                tint = CdsText.secondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(CdsSpace.sm))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExpressField(
                            value = suffixInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all { c -> c.isDigit() }) suffixInput = it
                            },
                            placeholder = "手机后 4 位",
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(CdsSpace.sm))
                        Button(
                            onClick = { viewModel.lookupWithSuffix(suffixInput) },
                            enabled = suffixInput.length == 4 && !ui.searching,
                        ) { Text("验证查询") }
                    }
                }
            }

            Spacer(Modifier.height(CdsSpace.sm))

            // ============ 三分段控件（CDS 弹簧滑块；数量并进标题里）============
            CdsSegmented(
                items = ExpressTab.entries.map { tab ->
                    val n = when (tab) {
                        ExpressTab.WAIT ->
                            ui.stations.sumOf { it.items.size } +
                                ui.smsPickups.count { it.id !in ui.smsPickedIds }
                        ExpressTab.TRANSIT -> ui.inTransit.sumOf { it.items.size }
                        ExpressTab.PICKED -> ui.picked.sumOf { it.items.size }
                    }
                    if (n > 0) "${tab.label} $n" else tab.label
                },
                selectedIndex = ExpressTab.entries.indexOf(ui.tab),
                onSelect = { viewModel.setTab(ExpressTab.entries[it]) },
            )

            Spacer(Modifier.height(CdsSpace.xs))

            // ============ 分段包裹列表（按驿站分组；待取件分区首组前并入短信识别的取件码） ============
            val smsWaiting = if (ui.tab == ExpressTab.WAIT) {
                ui.smsPickups.filterNot { it.id in ui.smsPickedIds }
            } else {
                emptyList()
            }
            val groups = when (ui.tab) {
                ExpressTab.WAIT -> ui.stations
                ExpressTab.TRANSIT -> ui.inTransit
                ExpressTab.PICKED -> ui.picked
            }
            when {
                ui.loading && groups.isEmpty() && smsWaiting.isEmpty() -> ExpressListSkeleton()

                ui.error != null && groups.isEmpty() && smsWaiting.isEmpty() -> CdsEmptyState(
                    title = ui.error ?: "未知错误",
                    action = {
                        Button(onClick = { viewModel.refresh(force = true) }) { Text("重试") }
                    },
                )

                groups.isEmpty() && smsWaiting.isEmpty() -> CdsEmptyState(
                    title = when (ui.tab) {
                        ExpressTab.WAIT -> "暂无待取件包裹"
                        ExpressTab.TRANSIT -> "暂无运输中包裹"
                        ExpressTab.PICKED -> "暂无已签收包裹"
                    },
                )

                else -> LazyColumn {
                    // 短信识别组（仅待取件分区）：无站点信息时归入「短信识别」组名
                    if (smsWaiting.isNotEmpty()) {
                        item(key = "header_${ui.tab.name}_sms") {
                            ExpressGroupHeader(
                                title = "短信识别",
                                note = "来自本机短信 · 自动识别",
                            )
                        }
                        items(smsWaiting, key = { "sms_${it.id}" }) { p ->
                            SmsPickupRow(
                                p = p,
                                onPicked = {
                                    viewModel.markSmsPicked(p.id)
                                    toast("已标记已取")
                                },
                                onDelete = {
                                    viewModel.deleteSmsPickup(p.id)
                                    toast("已删除")
                                },
                            )
                        }
                    }
                    groups.forEach { group ->
                        item(key = "header_${ui.tab.name}_${group.stationName}") {
                            ExpressGroupHeader(title = group.stationName)
                        }
                        items(group.items, key = { "pkg_${ui.tab.name}_${it.id}" }) { item ->
                            ExpressItemRow(
                                item = item,
                                showPickedAction = ui.tab != ExpressTab.PICKED, // 待取件/运输中均可手动标记已取出
                                onPicked = {
                                    viewModel.markPicked(item)
                                    toast("已移入已签收")
                                },
                                onClick = { viewModel.loadDetail(item) },
                                onOpenPlatform = { onOpenPlatformCode(item.platform) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(CdsSpace.xl)) }
                }
            }
        }
    }

    // ============ 详情弹窗（点击卡片懒加载） ============
    val detailItem = ui.detailFor
    if (detailItem != null) {
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissDetail,
            containerColor = CdsSurface.s2,
            shape = RoundedCornerShape(topStart = CdsRadius.xxl, topEnd = CdsRadius.xxl),
            dragHandle = { CdsSheetHandle() },
        ) {
            SyncSystemBarIcons()
            ExpressDetailSheet(
                item = detailItem,
                detail = ui.detail,
                loading = ui.detailLoading,
                error = ui.detailError,
                onRetry = { viewModel.loadDetail(detailItem) },
                toast = toast,
            )
        }
    }
    }
}

/** 扁平输入框：跟作业模块同一套（s1 底 + 发丝边 + 占位文字），没有 Material 的浮动标签。 */
@Composable
private fun ExpressField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Box(
        modifier
            .height(44.dp)
            .clip(shape)
            .background(CdsSurface.s1)
            .border(0.5.dp, CdsBorder.normal, shape)
            .padding(horizontal = CdsSpace.md),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = CdsType.body, color = CdsText.disabled)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = CdsText.primary, fontSize = CdsType.body),
            cursorBrush = SolidColor(CdsBrand.fill),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 驿站分组标题：品牌色定位针 + 站名 + 可选说明。 */
@Composable
private fun ExpressGroupHeader(title: String, note: String? = null) {
    Row(
        Modifier.padding(top = CdsSpace.lg, bottom = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.LocationOn,
            null,
            Modifier.size(16.dp),
            tint = CdsBrand.fill,
        )
        Spacer(Modifier.width(CdsSpace.xs))
        Text(
            title,
            fontSize = CdsType.title,
            fontWeight = FontWeight.SemiBold,
            color = CdsText.primary,
        )
        if (note != null) {
            Spacer(Modifier.width(CdsSpace.sm))
            Text(note, fontSize = CdsType.caption, color = CdsText.muted)
        }
    }
}

/** 列表骨架：卡片高度与真实包裹卡一致，加载完不跳。 */
@Composable
private fun ExpressListSkeleton() {
    Column(
        Modifier.fillMaxWidth().padding(top = CdsSpace.md),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
    ) {
        repeat(3) {
            CdsCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CdsSkeleton(48.dp, Modifier.size(48.dp), radius = CdsRadius.lg)
                    Spacer(Modifier.width(CdsSpace.sm))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                        CdsSkeleton(14.dp, Modifier.fillMaxWidth(0.55f))
                        CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.8f))
                    }
                }
                Spacer(Modifier.height(CdsSpace.sm))
                CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.35f))
            }
        }
    }
}

/** 复制文本到剪贴板并 Toast 提示 */
@Composable
private fun rememberCopy(): (String) -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return { text ->
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("code", text))
        android.widget.Toast.makeText(ctx, "已复制：$text", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** 短信识别取件码卡片（样式对齐 ExpressItemRow）：快递首字图标 + 取件码大字 + 快递公司/站点/时间/短信摘要 */
@Composable
private fun SmsPickupRow(
    p: com.aggapp.app.sms.SmsCodeExtractor.SmsPickup,
    onPicked: () -> Unit,
    onDelete: () -> Unit,
) {
    val copy = rememberCopy()
    CdsCard(
        Modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.xs),
    ) {
        // ===== 头部行：快递公司首字图标 + 状态标签 =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .background(CdsBrand.soft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (p.carrier.ifBlank { "短信" }).first().toString(),
                    fontSize = CdsType.titleLg,
                    fontWeight = FontWeight.Bold,
                    color = CdsBrand.onSoft,
                )
            }
            Spacer(Modifier.width(CdsSpace.sm))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        p.carrier.ifBlank { "未知快递" },
                        fontSize = CdsType.body,
                        fontWeight = FontWeight.SemiBold,
                        color = CdsText.primary,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(CdsSpace.xs))
                    CdsTag("待取件", tone = CdsTagTone.Brand)
                }
                p.station.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(
                        it,
                        fontSize = CdsType.bodySm,
                        color = CdsText.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        // 短信原文摘要（展示更多信息；点击复制取件码）
        Text(
            p.content,
            fontSize = CdsType.bodySm,
            color = CdsText.secondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { copy(p.content) },
        )
        Spacer(Modifier.height(CdsSpace.xs))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                fmtTime(p.receivedAt),
                fontSize = CdsType.caption,
                color = CdsText.muted,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            ) {
                Text(
                    p.code,
                    fontSize = CdsType.titleLg,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.clickable { copy(p.code) },
                    color = CdsBrand.fill,
                )
                TextButton(
                    onClick = onPicked,
                    modifier = Modifier.height(30.dp),
                    contentPadding = PaddingValues(horizontal = CdsSpace.sm),
                ) {
                    Text("已取出", fontSize = CdsType.bodySm, color = CdsText.secondary)
                }
                IconButton(onClick = onDelete, Modifier.size(24.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        "删除",
                        Modifier.size(14.dp),
                        tint = CdsText.muted,
                    )
                }
            }
        }
    }
}

/** Toast 提示 */
@Composable
private fun rememberToast(): (String) -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return { msg -> android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show() }
}

@Composable
private fun ExpressItemRow(
    item: ExpressItem,
    showPickedAction: Boolean,
    onPicked: () -> Unit,
    onClick: () -> Unit,
    onOpenPlatform: () -> Unit = {},
) {
    val copy = rememberCopy()
    CdsCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.xs),
        onClick = onClick,
    ) {
        // ===== 头部行：商品图（无则平台色首字降级）+ 单号/状态 + 商品名 =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            val accent = Brand.PlatformColor[item.platform] ?: CdsBrand.fill
            val img = item.imageUrl
            if (img != null) {
                AsyncImage(
                    model = img,
                    contentDescription = "查看${item.platform.label}身份码",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .clickable { onOpenPlatform() },
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(accent.copy(alpha = 0.12f))
                        .clickable { onOpenPlatform() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.platform.label.first().toString(),
                        fontSize = CdsType.titleLg,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                }
            }
            Spacer(Modifier.width(CdsSpace.sm))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        item.trackingNo.orEmpty(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = CdsType.body,
                        color = CdsText.primary,
                        // 复制运单号仅在详情弹窗内可点，列表卡片纯展示
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(CdsSpace.xs))
                    CdsTag(
                        text = when (item.status) {
                            ExpressStatus.WAIT_PICKUP -> "待取件"
                            ExpressStatus.IN_TRANSIT -> "运输中"
                            ExpressStatus.PICKED -> "已取出"
                            ExpressStatus.TIMEOUT -> "超时"
                            ExpressStatus.UNKNOWN -> "未知"
                        },
                        tone = when (item.status) {
                            ExpressStatus.WAIT_PICKUP -> CdsTagTone.Brand
                            ExpressStatus.IN_TRANSIT -> CdsTagTone.Info
                            ExpressStatus.PICKED -> CdsTagTone.Success
                            ExpressStatus.TIMEOUT -> CdsTagTone.Warning
                            ExpressStatus.UNKNOWN -> CdsTagTone.Neutral
                        },
                    )
                }
                // 商品名单行小字
                item.summary?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(
                        it,
                        fontSize = CdsType.bodySm,
                        color = CdsText.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                item.arrivedAt?.let { "入仓 " + fmtTime(it) } ?: "",
                fontSize = CdsType.caption,
                color = CdsText.muted,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            ) {
                item.pickupCode?.let {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            it,
                            fontSize = CdsType.titleLg,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.clickable { copy(it) },
                            color = CdsBrand.fill,
                        )
                        // 互补查询命中时标注取件码来源渠道（如「来自淘宝」）
                        item.pickupCodeSource?.let { src ->
                            Text(
                                "来自${src.label}",
                                fontSize = CdsType.caption,
                                color = CdsText.muted,
                            )
                        }
                    }
                }
                // 「已取出」：待取件分区内一键移入已签收（小号灰字，避免喧宾夺主）
                if (showPickedAction) {
                    TextButton(
                        onClick = onPicked,
                        modifier = Modifier.height(30.dp),
                        contentPadding = PaddingValues(horizontal = CdsSpace.sm),
                    ) {
                        Text("已取出", fontSize = CdsType.bodySm, color = CdsText.secondary)
                    }
                }
            }
        }
    }
}

private val timeFmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
private fun fmtTime(ms: Long): String = timeFmt.format(Date(ms))

/** 如意邻里查件详情卡（orderDetailByWayBillNo，2026-09-29 实测）：状态 + 收寄件 + 轨迹时间线 */
@Composable
private fun RyllDetailCard(d: com.aggapp.platform.ryll.RyllOrderDetail) {
    var expanded by remember { mutableStateOf(false) }
    CdsCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                d.mailNo,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = CdsType.body,
                color = CdsText.primary,
            )
            CdsTag(
                text = d.statusName.ifBlank { "查询成功" },
                tone = if (d.atStation) CdsTagTone.Brand else CdsTagTone.Neutral,
            )
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Text(
            listOfNotNull(
                "${d.fromCity.orEmpty()} → ${d.toCity.orEmpty()}".ifBlank { null },
                d.senderName?.let { "寄 $it" },
                d.receiverName?.let { "收 $it" },
            ).joinToString("  ·  "),
            fontSize = CdsType.bodySm,
            color = CdsText.secondary,
        )
        d.stationName?.takeIf { it.isNotBlank() }?.let {
            Text(
                "驿站 $it",
                fontSize = CdsType.bodySm,
                color = CdsBrand.fill,
                fontWeight = FontWeight.Medium,
            )
        }
        d.pickupCode?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                "取件码 $it",
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = CdsBrand.fill,
            )
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(CdsBorder.hairline))
        Spacer(Modifier.height(CdsSpace.xs))
        // 轨迹区限高（约 6 条），超出窗口内上下滑动（外层整个页面不跟着撑长）
        val tracks = if (expanded) d.tracks else d.tracks.take(3)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = if (expanded) 320.dp else Dp.Unspecified),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                tracks.forEach { t ->
                    Column(Modifier.padding(vertical = CdsSpace.xs)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(t.opName.orEmpty(), fontSize = CdsType.bodySm, color = CdsText.primary)
                            Text(
                                t.opTime.orEmpty(),
                                fontSize = CdsType.caption,
                                color = CdsText.muted,
                            )
                        }
                        t.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, fontSize = CdsType.bodySm, color = CdsText.secondary)
                        }
                    }
                }
            }
        }
        if (d.tracks.size > 3) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起轨迹" else "展开全部 ${d.tracks.size} 条轨迹")
            }
        }
    }
}

/**
 * 详情弹窗内容：商品图/平台色图标 + 商品名 + 单号（点击复制）+ 状态 +
 * 收寄信息 + 轨迹时间线；加载中骨架屏，结果 120ms 淡入。
 */
@Composable
private fun ExpressDetailSheet(
    item: ExpressItem,
    detail: ExpressDetail?,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    toast: (String) -> Unit,
) {
    val copy = rememberCopy()
    val accent = Brand.PlatformColor[item.platform] ?: CdsBrand.fill
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CdsSpace.xl)
            .padding(bottom = CdsSpace.xxl),
    ) {
        // ===== 头部：商品图（无则平台色图标降级）+ 商品名 + 单号 + 状态 =====
        Row(verticalAlignment = Alignment.CenterVertically) {
            val img = detail?.goodsImage
            if (img != null) {
                AsyncImage(
                    model = img,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(CdsRadius.lg)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.platform.label.first().toString(),
                        fontSize = CdsType.titleLg,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                }
            }
            Spacer(Modifier.width(CdsSpace.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    detail?.goodsName ?: item.summary ?: item.station,
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.Bold,
                    color = CdsText.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.trackingNo?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        fontFamily = FontFamily.Monospace,
                        fontSize = CdsType.caption,
                        color = CdsText.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { copy(it) },
                    )
                }
            }
            detail?.statusDesc?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.width(CdsSpace.xs))
                CdsTag(it, tone = CdsTagTone.Brand)
            }
        }
        // ===== 收寄信息行（含快递公司） =====
        val extra = listOfNotNull(
            detail?.courier?.takeIf { it.isNotBlank() }?.let { "快递 $it" },
            detail?.fromTo,
            detail?.sender?.let { "寄 $it" },
            detail?.receiver?.let { "收 $it" },
        ).joinToString("  ·  ")
        if (extra.isNotBlank()) {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                extra,
                fontSize = CdsType.bodySm,
                color = CdsText.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(CdsSpace.md))
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(CdsBorder.hairline))
        Spacer(Modifier.height(CdsSpace.md))
        when {
            loading -> DetailSkeleton()
            detail != null -> {
                // 结果 120ms 淡入（弹窗内轻动效，不引入重组风暴）
                val alpha = remember(detail) { Animatable(0f) }
                LaunchedEffect(detail) { alpha.animateTo(1f, tween(120)) }
                Column(Modifier.graphicsLayer { this.alpha = alpha.value }) {
                    TrackTimeline(detail.tracks)
                }
            }
            else -> Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    error ?: "暂无物流详情",
                    fontSize = CdsType.body,
                    color = CdsText.secondary,
                )
                Spacer(Modifier.height(CdsSpace.sm))
                OutlinedButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}

/** 加载中骨架屏（轨迹区占位）：高度与落地后的轨迹行一致，加载完不跳。 */
@Composable
private fun DetailSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        repeat(4) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CdsSkeleton(9.dp, Modifier.size(9.dp), radius = CdsRadius.pill)
                Spacer(Modifier.width(CdsSpace.sm))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                    CdsSkeleton(13.dp, Modifier.fillMaxWidth(0.4f))
                    CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.75f))
                }
            }
        }
    }
}

/** 物流轨迹时间线：首节点高亮，圆点 + 竖线连接，右侧节点名 + 时间 + 描述 */
@Composable
private fun TrackTimeline(tracks: List<TrackPoint>) {
    if (tracks.isEmpty()) {
        CdsEmptyState(title = "暂无物流轨迹")
        return
    }
    Column {
        tracks.forEachIndexed { index, t ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (index == 0) CdsBrand.fill else CdsBorder.normal),
                    )
                    if (index != tracks.lastIndex) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(CdsBorder.hairline),
                        )
                    }
                }
                Spacer(Modifier.width(CdsSpace.sm))
                Column(
                    Modifier
                        .weight(1f)
                        .padding(bottom = if (index == tracks.lastIndex) 0.dp else CdsSpace.md),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t.opName?.takeIf { it.isNotBlank() } ?: "物流更新",
                            fontSize = CdsType.bodySm,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (index == 0) CdsText.primary else CdsText.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        t.opTime?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.width(CdsSpace.sm))
                            Text(
                                it,
                                fontSize = CdsType.caption,
                                color = CdsText.muted,
                            )
                        }
                    }
                    t.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, fontSize = CdsType.bodySm, color = CdsText.secondary)
                    }
                }
            }
        }
    }
}
