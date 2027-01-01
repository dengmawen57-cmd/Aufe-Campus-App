package cn.aufe.campus.ui.secondclass

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.SecondClassOption
import cn.aufe.campus.data.model.SecondClassTeamField
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.GridPulseLoader
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone
import cn.aufe.campus.ui.components.SectionHeader

/**
 * 注册团队（v1.20.0）。
 *
 * 字段全部来自学校的表单模板（`DoGetFormList`）：`FieldType` 2 文本域、3 数字、
 * 4 金额、9 单选。所以这一页不是写死的十几个输入框，而是「固定项 + 模板项」两段。
 *
 * 保存分两步：先 `DoAdd` 拿 id，再 `DoSubmit`。已提交的（State=2）只读，
 * 平台也明确拒绝修改与删除，按钮这里同步禁用，避免让用户白点。
 */
@Composable
fun TeamFormScreen(
    teamId: String,
    sessionId: String,
    onBack: () -> Unit,
    vm: TeamFormViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var picker by remember { mutableStateOf<PickerSpec?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmReturn by remember { mutableStateOf(false) }

    LaunchedEffect(teamId, sessionId) {
        if (teamId.isNotBlank()) vm.startEdit(teamId) else vm.startNew(sessionId)
    }
    LaunchedEffect(state.toast) {
        val t = state.toast
        if (!t.isNullOrBlank()) {
            android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }

    FeatureScaffold(
        title = if (teamId.isBlank()) "注册团队" else "团队申报",
        subtitle = state.stateName.ifBlank { "寒暑假社会实践" },
        onBack = onBack,
        actions = {
            if (teamId.isNotBlank() && state.editable) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除草稿",
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { confirmDelete = true }
                        .padding(8.dp),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        },
        bottomBar = {
            if (!state.loading && state.error.isBlank() && teamId.isNotBlank() && !state.editable) {
                // 已提交（State=2）平台只读：给出「撤回申报」，撤回后回到可编辑的暂存态
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { confirmReturn = true },
                            enabled = !state.saving,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                if (state.saving) "正在撤回…" else "撤回申报",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            } else if (!state.loading && state.error.isBlank()) {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { vm.save(submit = false) },
                            enabled = !state.saving && state.editable,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("暂存", fontWeight = FontWeight.SemiBold) }
                        Button(
                            onClick = { vm.save(submit = true) },
                            enabled = !state.saving && state.editable,
                            modifier = Modifier.weight(1.4f).height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.saving) {
                                CircularProgressIndicator(
                                    Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("提交申报", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                state.loading -> item {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        GridPulseLoader()
                    }
                }

                state.error.isNotBlank() -> item {
                    ErrorBox(
                        state.error,
                        {
                            if (teamId.isBlank()) vm.startNew(sessionId)
                            else vm.startEdit(teamId, force = true)
                        },
                        200.dp
                    )
                }

                else -> {
                    if (!state.editable) {
                        item {
                            ExpressiveCard(padding = PaddingValues(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Pill(state.stateName.ifBlank { "已提交" }, PillTone.Warning)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "已提交的申报不能修改，如需调整请联系学院管理员退回",
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item { SectionHeader(title = "实践批次") }
                    item {
                        ExpressiveCard(padding = PaddingValues(14.dp)) {
                            if (state.sessions.isEmpty()) {
                                Text(
                                    "当前没有开放申报的批次",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    state.sessions.forEach { s ->
                                        FilterChipLite(
                                            text = s.name.ifBlank { "批次" },
                                            active = s.id == state.sessionId
                                        ) { if (state.editable) vm.setSession(s.id) }
                                    }
                                }
                                val cur = state.sessions.firstOrNull { it.id == state.sessionId }
                                if (cur != null && cur.endTime.isNotBlank()) {
                                    Text(
                                        "截止 ${cur.endTime.take(16)}",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    item { SectionHeader(title = "团队信息") }
                    item {
                        ExpressiveCard(padding = PaddingValues(14.dp)) {
                            LabeledInput(
                                label = "团队名称",
                                value = state.title,
                                enabled = state.editable,
                                placeholder = "例如：赴金寨县乡村振兴调研团"
                            ) { vm.setTitle(it) }

                            PickerRow(
                                label = "实践主题",
                                value = state.themes.firstOrNull { it.id == state.themeId }?.name.orEmpty(),
                                placeholder = "请选择主题",
                                enabled = state.editable
                            ) {
                                picker = PickerSpec("实践主题", state.themes, state.themeId) { vm.setTheme(it) }
                            }
                            PickerRow(
                                label = "团队类型",
                                value = state.types.firstOrNull { it.id == state.typeId }?.name.orEmpty(),
                                placeholder = "请选择类型",
                                enabled = state.editable
                            ) {
                                picker = PickerSpec("团队类型", state.types, state.typeId) { vm.setType(it) }
                            }
                            PickerRow(
                                label = "所属学院",
                                value = state.departs.firstOrNull { it.key == state.departCode }?.name.orEmpty(),
                                placeholder = "请选择学院",
                                enabled = state.editable
                            ) {
                                picker = PickerSpec("所属学院", state.departs, state.departCode, useCode = true) {
                                    vm.setDepart(it)
                                }
                            }
                            PickerRow(
                                label = "实践省份",
                                value = state.provinces.firstOrNull { it.id == state.provinceId }?.name.orEmpty(),
                                placeholder = "请选择省份",
                                enabled = state.editable
                            ) {
                                picker = PickerSpec("实践省份", state.provinces, state.provinceId) {
                                    vm.loadCities(it)
                                }
                            }
                            PickerRow(
                                label = "实践城市",
                                value = state.cities.firstOrNull { it.id == state.cityId }?.name.orEmpty(),
                                placeholder = if (state.provinceId.isBlank()) "先选省份" else "请选择城市",
                                enabled = state.editable && state.provinceId.isNotBlank() && !state.cityLoading
                            ) {
                                picker = PickerSpec("实践城市", state.cities, state.cityId) { vm.setCity(it) }
                            }
                            LabeledInput(
                                label = "负责人手机",
                                value = state.phone,
                                enabled = state.editable,
                                placeholder = "用于接收审核通知",
                                numeric = true
                            ) { vm.setPhone(it) }
                        }
                    }

                    if (state.fields.isNotEmpty()) {
                        item { SectionHeader(title = "申报材料") }
                        items(state.fields, key = { it.id }) { f ->
                            ExpressiveCard(padding = PaddingValues(14.dp)) {
                                FieldBlock(
                                    field = f,
                                    value = state.values[f.id].orEmpty(),
                                    enabled = state.editable
                                ) { vm.setField(f.id, it) }
                            }
                        }
                    }

                    item {
                        Text(
                            "成员与指导教师提交后可继续在网页端补充；这里是申报主体信息与材料。",
                            fontSize = 10.5.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    picker?.let { p ->
        OptionPickerDialog(
            title = p.title,
            options = p.options,
            selected = p.selected,
            useCode = p.useCode,
            onDismiss = { picker = null },
            onPick = { key ->
                picker = null
                p.onPick(key)
            }
        )
    }

    if (confirmReturn) {
        AlertDialog(
            onDismissRequest = { confirmReturn = false },
            title = { Text("撤回申报") },
            text = { Text("撤回后这份申报回到「待提交」，可以继续修改，确定撤回？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReturn = false
                    vm.returnBack()
                }) { Text("撤回", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReturn = false }) { Text("取消") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除草稿") },
            text = { Text("删除后这份申报内容不可恢复，确定删除？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.delete()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}

/** 选择器的一次性配置：点开哪个列表、当前选中谁、选完回调什么 */
private data class PickerSpec(
    val title: String,
    val options: List<SecondClassOption>,
    val selected: String,
    val useCode: Boolean = false,
    val onPick: (String) -> Unit
)

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    enabled: Boolean,
    placeholder: String = "",
    numeric: Boolean = false,
    onChange: (String) -> Unit
) {
    Column(Modifier.padding(bottom = 4.dp)) {
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            placeholder = { Text(placeholder, fontSize = 12.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = if (numeric) {
                KeyboardOptions(keyboardType = KeyboardType.Number)
            } else {
                KeyboardOptions.Default
            }
        )
    }
}

/** 一行「标签 + 当前值 + 下拉箭头」，点整行弹选择器 */
@Composable
private fun PickerRow(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp)
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                value.ifBlank { placeholder },
                fontSize = 14.sp,
                color = if (value.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Rounded.ArrowDropDown,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.8f else 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        )
    }
}

/** 模板字段：单选给一排胶囊，数字给数字键盘，其余给多行文本 */
@Composable
private fun FieldBlock(
    field: SecondClassTeamField,
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                field.name,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (field.must) {
                Text(" *", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
            if (field.numeric) {
                Spacer(Modifier.width(6.dp))
                Pill(if (field.fieldType == 4) "金额" else "数字", PillTone.Neutral)
            }
        }
        if (field.options.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                field.options.forEach { opt ->
                    FilterChipLite(text = opt, active = opt == value) {
                        if (enabled) onChange(if (opt == value) "" else opt)
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                placeholder = { Text(field.placeholder, fontSize = 12.sp) },
                minLines = if (field.multiline) 3 else 1,
                maxLines = if (field.multiline) 6 else 1,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = if (field.numeric) {
                    KeyboardOptions(keyboardType = KeyboardType.Number)
                } else {
                    KeyboardOptions.Default
                }
            )
        }
    }
}

/** 通用选项弹窗：带搜索，学院有几十个、城市也有十几个，不搜索翻起来太累 */
@Composable
private fun OptionPickerDialog(
    title: String,
    options: List<SecondClassOption>,
    selected: String,
    useCode: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var kw by remember { mutableStateOf("") }
    val list = remember(kw, options) {
        if (kw.isBlank()) options else options.filter { it.name.contains(kw.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = kw,
                    onValueChange = { kw = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                if (options.isEmpty()) {
                    Text(
                        "暂无可选项，可能是网络或权限问题",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp).padding(top = 8.dp)) {
                        items(list, key = { it.key + it.name }) { o ->
                            val key = if (useCode) o.key else o.id
                            val active = key == selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(key) }
                                    .padding(vertical = 11.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    o.name,
                                    fontSize = 13.sp,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                if (active) Pill("已选", PillTone.Brand)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
