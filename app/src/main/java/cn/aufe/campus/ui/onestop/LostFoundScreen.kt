@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package cn.aufe.campus.ui.onestop

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.aufe.campus.data.model.LostFoundDetail
import cn.aufe.campus.data.model.LostFoundRow
import cn.aufe.campus.data.model.LostFoundStatus
import cn.aufe.campus.data.model.LostFoundType
import cn.aufe.campus.ui.onestop.design.ExpressiveBottomSheet
import cn.aufe.campus.ui.onestop.design.ExpressiveSegmentedSelector

/**
 * 一站式「失物招领」主内容（v1.30.0）：失物招领查询 + 失物招领登记。
 * 挂在 OneStopScreen 的「失物招领」标签页下，共用页面顶部的登录态与刷新按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LostFoundHomeContent(vm: LostFoundViewModel) {
    val context = LocalContext.current
    val state by vm.ui.collectAsState()

    LaunchedEffect(Unit) { vm.ensureLoaded() }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
    ) { uris ->
        if (uris.isNotEmpty()) vm.uploadSelectedImages(context, uris)
    }

    state.selectedRow?.let { row ->
        ExpressiveBottomSheet(onDismissRequest = vm::dismissDetail) {
            LostFoundDetailContent(
                row = row,
                detail = state.detail,
                loading = state.detailLoading,
                error = state.detailError,
                onRetry = { vm.openDetail(row) },
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        ExpressiveSegmentedSelector(
            options = LostFoundPane.entries.map { it to it.label },
            selected = state.pane,
            onSelect = vm::selectPane,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when (state.pane) {
            LostFoundPane.QUERY -> LostFoundQueryPane(
                state = state,
                onRefresh = vm::loadFirst,
                onLoadMore = vm::loadMore,
                onOpenDetail = vm::openDetail,
            )
            LostFoundPane.PUBLISH -> LostFoundPublishPane(
                state = state,
                onType = vm::setType,
                onItem = vm::updateItem,
                onPlace = vm::updatePlace,
                onDate = vm::updateDate,
                onPickImages = { imagePicker.launch("image/*") },
                onRemoveAttachment = vm::removeAttachment,
                onRetryForm = vm::loadForm,
                onSubmit = vm::submit,
                onResetForm = vm::resetForm,
                onGoQuery = {
                    vm.selectPane(LostFoundPane.QUERY)
                    vm.loadFirst()
                },
            )
        }
    }
}

// ==================== 查询列表 ====================

@Composable
private fun LostFoundQueryPane(
    state: LostFoundUiState,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (LostFoundRow) -> Unit,
) {
    when {
        state.loading && state.rows.isEmpty() -> CenterHint("正在加载失物招领列表…", loading = true)
        state.error != null && state.rows.isEmpty() -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("失物招领列表加载失败", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onRefresh) { Text("重新加载") }
        }
        state.rows.isEmpty() -> CenterHint("暂无失物招领信息")
        else -> {
            val listState = rememberLazyListState()
            val nearEnd by remember {
                derivedStateOf {
                    val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val total = listState.layoutInfo.totalItemsCount
                    total > 0 && last >= total - 2
                }
            }
            LaunchedEffect(nearEnd, state.rows.size, state.total, state.loadingMore) {
                if (nearEnd && !state.loadingMore && state.rows.size < state.total) onLoadMore()
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "stats") {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val counts = state.counts
                        if (counts != null) {
                            LostFoundTag("找回中 ${counts.searching}", MaterialTheme.colorScheme.tertiary, filled = true)
                            LostFoundTag("已找回 ${counts.recovered}", MaterialTheme.colorScheme.primary, filled = true)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            "共 ${state.total} 条",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.rows.size, key = { idx -> state.rows[idx].id + "#" + idx }) { idx ->
                    val row = state.rows[idx]
                    LostFoundCard(row = row, onClick = { onOpenDetail(row) })
                }
                item(key = "footer") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.loadingMore -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            state.loadMoreError != null -> TextButton(onClick = onLoadMore) { Text("加载更多失败，点击重试") }
                            state.hasMore -> TextButton(onClick = onLoadMore) { Text("加载更多") }
                            else -> Text(
                                "已显示全部 ${state.rows.size} 条",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LostFoundCard(row: LostFoundRow, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.item,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                LostFoundTypeTag(row.type, row.typeText)
                Spacer(Modifier.width(6.dp))
                LostFoundStatusTag(row.status, row.statusText)
            }
            if (row.place.isNotBlank()) MetaLine("地点", row.place)
            if (row.eventDate.isNotBlank()) MetaLine("时间", row.eventDate)
            if (row.claimPlace.isNotBlank()) MetaLine("领取地点", row.claimPlace)
            if (row.claimContact.isNotBlank()) MetaLine("领取联系方式", row.claimContact)
            if (row.handling.isNotBlank()) MetaLine("处理情况", row.handling)
            if (row.publishTime.isNotBlank()) MetaLine("发布时间", row.publishTime)
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (row.attachmentCount > 0) {
                    Text(
                        "附件 ${row.attachmentCount} 个",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (row.serial.isNotBlank()) {
                    if (row.attachmentCount > 0) Spacer(Modifier.width(10.dp))
                    Text(
                        "流程 ${row.serial}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "查看详情 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MetaLine(label: String, value: String) {
    Text(
        "$label：$value",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LostFoundTypeTag(type: LostFoundType?, text: String) {
    val color = when (type) {
        LostFoundType.LOST -> MaterialTheme.colorScheme.tertiary
        LostFoundType.FOUND -> MaterialTheme.colorScheme.secondary
        null -> MaterialTheme.colorScheme.outline
    }
    LostFoundTag(text, color)
}

@Composable
private fun LostFoundStatusTag(status: LostFoundStatus?, text: String) {
    val color = when (status) {
        LostFoundStatus.RECOVERED -> MaterialTheme.colorScheme.primary
        LostFoundStatus.SEARCHING -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.outline
    }
    LostFoundTag(text, color)
}

@Composable
private fun LostFoundTag(text: String, color: Color, filled: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (filled) color else color.copy(alpha = 0.13f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if (filled) Color.White else color,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

// ==================== 详情底部弹窗 ====================

@Composable
private fun LostFoundDetailContent(
    row: LostFoundRow,
    detail: LostFoundDetail?,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                detail?.item ?: row.item,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            LostFoundTypeTag(detail?.type ?: row.type, detail?.typeText ?: row.typeText)
            Spacer(Modifier.width(6.dp))
            LostFoundStatusTag(detail?.status ?: row.status, detail?.statusText ?: row.statusText)
        }
        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在加载详情…", style = MaterialTheme.typography.bodySmall)
            }
            error != null -> Column {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onRetry) { Text("重试") }
            }
            else -> {
                val rows = listOfNotNull(
                    "流程编号" to (detail?.serial ?: row.serial),
                    "物品" to (detail?.item ?: row.item),
                    "类型" to (detail?.typeText ?: row.typeText),
                    "地点" to (detail?.place ?: row.place),
                    "时间" to (detail?.eventDate ?: row.eventDate),
                    "发布时间" to (detail?.publishTime ?: row.publishTime),
                    "状态" to (detail?.statusText ?: row.statusText),
                    "领取地点" to (detail?.claimPlace ?: row.claimPlace),
                    "领取联系方式" to (detail?.claimContact ?: row.claimContact),
                    "处理情况" to (detail?.handling ?: row.handling),
                    "附件" to ((detail?.attachmentCount ?: row.attachmentCount).let { if (it > 0) "$it 个" else "" }),
                    "发布人编号" to (detail?.publisher ?: ""),
                ).filter { it.second.isNotBlank() }
                rows.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(84.dp),
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "领取失物请联系上方领取联系方式与领取地点；详见学校「失物招领查询」页面。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

// ==================== 登记表单 ====================

@Composable
private fun LostFoundPublishPane(
    state: LostFoundUiState,
    onType: (LostFoundType) -> Unit,
    onItem: (String) -> Unit,
    onPlace: (String) -> Unit,
    onDate: (String) -> Unit,
    onPickImages: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRetryForm: () -> Unit,
    onSubmit: () -> Unit,
    onResetForm: () -> Unit,
    onGoQuery: () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("提交失物招领？") },
            text = {
                Text("类型：${state.type.label}\n物品：${state.item.trim()}\n地点：${state.place.trim().ifBlank { "未填写" }}\n时间：${state.date.trim()}\n提交后将进入学校失物招领流程。")
            },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    onSubmit()
                }) { Text("确认提交") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("取消") }
            },
        )
    }

    when {
        state.submittedRequestId != null -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text("失物招领已提交", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("流程编号：${state.submittedRequestId}", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "学校值班人员会按流程核实处理，可到「失物招领查询」查看发布结果。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onGoQuery, modifier = Modifier.fillMaxWidth()) { Text("去失物招领查询看看") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onResetForm, modifier = Modifier.fillMaxWidth()) { Text("再登记一件") }
        }
        state.formLoading && state.formSession == null -> CenterHint("正在打开学校失物招领登记表单…", loading = true)
        state.formError != null && state.formSession == null -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("登记表单加载失败", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(state.formError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onRetryForm) { Text("重新加载") }
        }
        else -> Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "失物招领登记",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "请填写失物/拾获物品信息，提交后由学校值班人员处理。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 类型
            Text("类型 *", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LostFoundType.entries.forEach { t ->
                    val selected = state.type == t
                    Surface(
                        onClick = { onType(t) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            t.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.item,
                onValueChange = onItem,
                label = { Text("物品名称 *") },
                placeholder = { Text("如：水杯 / 校园卡 / 耳机") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.date,
                onValueChange = onDate,
                label = { Text("时间 *") },
                placeholder = { Text("格式 2026-12-19") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.place,
                onValueChange = onPlace,
                label = { Text("地点") },
                placeholder = { Text("如：致远楼 406 / 图书馆 108 附近") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // 附件
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onPickImages, enabled = state.formSession != null) {
                    Text("添加图片附件")
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "可选，PNG/JPG/GIF/BMP",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.attachments.forEach { att ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            att.fileName,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val (statusText, statusColor) = when (val st = att.status) {
                            LostFoundUploadStatus.Uploading -> "上传中…" to MaterialTheme.colorScheme.onSurfaceVariant
                            is LostFoundUploadStatus.Uploaded -> "已上传" to MaterialTheme.colorScheme.primary
                            is LostFoundUploadStatus.Failed -> st.message to MaterialTheme.colorScheme.error
                        }
                        Text(statusText, style = MaterialTheme.typography.labelSmall, color = statusColor)
                    }
                    IconButton(onClick = { onRemoveAttachment(att.localId) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "移除附件")
                    }
                }
            }

            if (state.formSession?.publisherContact?.isNotBlank() == true) {
                Text(
                    "发布人联系方式：${state.formSession.publisherContact}（学校表单自动带出）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.formMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Button(
                onClick = { showConfirm = true },
                enabled = state.canSubmit,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("提交失物招领")
                }
            }
            Text(
                "提交前请确认物品信息真实准确；提交后会进入学校「失物招领」流程，由值班老师处理。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun CenterHint(text: String, loading: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
