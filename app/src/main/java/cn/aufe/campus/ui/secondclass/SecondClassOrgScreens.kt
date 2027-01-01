package cn.aufe.campus.ui.secondclass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.SecondClassClub
import cn.aufe.campus.data.model.SecondClassTeam
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.GridPulseLoader
import cn.aufe.campus.ui.components.InfoRow
import cn.aufe.campus.ui.components.MetaText
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone
import cn.aufe.campus.ui.components.SectionHeader
import cn.aufe.campus.ui.components.SegmentedPills
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 学生组织与实践团队（v1.19.0）。
 *
 * 这两块在官方 App 里是独立页面，但数据形状一致（分页列表 + 详情），
 * 所以放在一起；样式沿用校园通的卡片与分段控件，只借结构、不抄外观。
 */

// ---------------------------------------------------------------------------
// 学生组织
// ---------------------------------------------------------------------------

@Composable
fun ClubScreen(
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    vm: ClubViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.start() }

    FeatureScaffold(
        title = "学生组织",
        subtitle = "社团与部门",
        onBack = onBack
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
            item(key = "seg") {
                SegmentedPills(
                    options = listOf("全部组织", "我加入的", "我管理的"),
                    selected = state.relation,
                    onSelect = vm::setRelation
                )
            }

            if (state.relation == 0) {
                item(key = "search") { SearchBar("搜索组织名称", vm::search) }
            }

            when {
                state.loading -> item {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GridPulseLoader() }
                }

                state.error.isNotBlank() -> item {
                    ErrorBox(state.error, { vm.refresh() }, 180.dp)
                }

                state.items.isEmpty() && state.loaded -> item {
                    EmptyBox(
                        when (state.relation) {
                            1 -> "你还没有加入任何学生组织"
                            2 -> "你没有管理中的学生组织"
                            else -> "暂无学生组织"
                        },
                        170.dp
                    )
                }

                else -> {
                    items(state.items, key = { it.id.ifBlank { it.name } }) { c ->
                        ClubCard(c) { onOpenDetail(c.id) }
                    }
                    item { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }
}

@Composable
private fun ClubCard(c: SecondClassClub, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Groups, null,
                    tint = scheme.onTertiaryContainer,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.name.ifBlank { "未命名组织" },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    if (c.typeName.isNotBlank()) Pill(c.typeName, PillTone.Brand)
                    if (c.relation == 1) {
                        Spacer(Modifier.width(5.dp))
                        Pill("已加入", PillTone.Success)
                    }
                    if (c.relation == 2) {
                        Spacer(Modifier.width(5.dp))
                        Pill("我管理", PillTone.Warning)
                    }
                }
                if (c.departName.isNotBlank() || c.managerName.isNotBlank()) {
                    Text(
                        listOf(c.departName, c.managerName.takeIf { it.isNotBlank() }?.let { "负责人 $it" })
                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 10.5.sp,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 5.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (c.memberNum > 0) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${c.memberNum}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary
                    )
                    Text("成员", fontSize = 9.sp, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ClubDetailScreen(
    clubId: String,
    onBack: () -> Unit,
    vm: ClubViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showJoin by remember { mutableStateOf(false) }
    var showQuit by remember { mutableStateOf(false) }
    LaunchedEffect(clubId) { vm.loadDetail(clubId) }
    LaunchedEffect(state.toast) {
        val t = state.toast
        if (!t.isNullOrBlank()) {
            android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }
    val d = state.detail

    FeatureScaffold(
        title = "组织详情",
        subtitle = d?.typeName?.ifBlank { "学生组织" },
        onBack = onBack,
        bottomBar = {
            // 只有拿到详情、且不是管理员时，才给出加入/退出的操作
            if (d != null && !d.isManager) {
                ClubActionBar(
                    joined = d.isMember,
                    applied = state.joinApplied,
                    busy = state.actionBusy,
                    onJoin = { showJoin = true },
                    onQuit = { showQuit = true }
                )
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
                state.detailLoading && d == null -> item {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { GridPulseLoader() }
                }

                state.detailError.isNotBlank() -> item {
                    ErrorBox(state.detailError, { vm.loadDetail(clubId, force = true) }, 200.dp)
                }

                d == null -> item { EmptyBox("组织不存在或已停用", 200.dp) }

                else -> {
                    item {
                        ExpressiveCard(padding = PaddingValues(16.dp)) {
                            Text(
                                d.name.ifBlank { "未命名组织" },
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                if (d.typeName.isNotBlank()) Pill(d.typeName, PillTone.Brand)
                                Spacer(Modifier.width(6.dp))
                                Pill(if (d.isEnable) "正常" else "已停用", if (d.isEnable) PillTone.Success else PillTone.Neutral)
                                if (d.isMember) {
                                    Spacer(Modifier.width(6.dp))
                                    Pill(if (d.isManager) "我是管理者" else "已加入", PillTone.Success)
                                }
                            }
                            if (d.departName.isNotBlank()) {
                                InfoRow("所属单位", d.departName)
                            }
                            if (d.chairman.isNotBlank()) {
                                InfoRow("负责人", d.chairman)
                            }
                        }
                    }
                    item { SectionHeader(title = "组织简介") }
                    item {
                        ExpressiveCard(padding = PaddingValues(16.dp)) {
                            Text(
                                d.desc.ifBlank { "该组织还没有填写简介。" },
                                fontSize = 13.sp,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showJoin) {
        JoinClubDialog(
            clubName = d?.name.orEmpty(),
            onDismiss = { showJoin = false },
            onConfirm = { reason ->
                showJoin = false
                vm.join(clubId, reason)
            }
        )
    }

    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            title = { Text("退出组织") },
            text = { Text("退出后需要重新申请并通过审核才能再加入，确定退出「${d?.name.orEmpty()}」？") },
            confirmButton = {
                TextButton(onClick = {
                    showQuit = false
                    vm.quit(clubId)
                }) { Text("退出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("再想想") } }
        )
    }
}

/** 详情页底部操作条：未加入给主按钮，已加入给描边按钮 */
@Composable
private fun ClubActionBar(
    joined: Boolean,
    applied: Boolean,
    busy: Boolean,
    onJoin: () -> Unit,
    onQuit: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (joined) {
                OutlinedButton(
                    onClick = onQuit,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("退出组织", fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = onJoin,
                    // 已经交过申请就锁住，避免同一份申请重复提交
                    enabled = !busy && !applied,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    when {
                        busy -> CircularProgressIndicator(
                            Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )

                        applied -> Text("申请已提交，等待审核", fontWeight = FontWeight.SemiBold)
                        else -> Text("申请加入", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * 申请加入的弹窗。
 *
 * 平台 `DoApplyJoin` 对理由不校验（空串也收），但审核人就是看这段话，
 * 所以这里要求至少 4 个字，并提供一句模板让用户不用凭空想。
 */
@Composable
private fun JoinClubDialog(
    clubName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    val ok = reason.trim().length >= 4
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("申请加入") },
        text = {
            Column {
                Text(
                    clubName.ifBlank { "该组织" },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(200) },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    placeholder = { Text("简单说说你想加入的原因（4 字以上）", fontSize = 12.sp) },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp)
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "点一下填入常用理由",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "${reason.length}/200",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "点此填入常用理由 ›",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clickable {
                            reason = "对${clubName.ifBlank { "该组织" }}的活动很感兴趣，希望加入一起参与组织工作"
                        }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason.trim()) }, enabled = ok) { Text("提交申请") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

// ---------------------------------------------------------------------------
// 实践团队
// ---------------------------------------------------------------------------

@Composable
fun PracticeScreen(
    onBack: () -> Unit,
    onRegister: (String) -> Unit = {},
    onOpenTeam: (String) -> Unit = {},
    onOpenMembers: (String, String) -> Unit = { _, _ -> },
    vm: PracticeViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirmReturn by remember { mutableStateOf<SecondClassTeam?>(null) }
    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(state.toast) {
        val t = state.toast
        if (!t.isNullOrBlank()) {
            android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }
    // 从「注册团队」返回时刷新：NavHost 给每个目的地一个 NavBackStackEntry 当 LifecycleOwner，
    // pop 回来正好走一次 ON_RESUME
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) vm.onScreenResume()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    FeatureScaffold(
        title = "实践团队",
        subtitle = "寒暑假社会实践",
        onBack = onBack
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
            if (state.sessions.size > 1) {
                item(key = "sessions") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        state.sessions.forEach { s ->
                            FilterChipLite(
                                text = s.name.ifBlank { "批次" },
                                active = s.id == state.sessionId
                            ) { vm.setSession(s.id) }
                        }
                    }
                }
            }

            item(key = "seg") {
                SegmentedPills(
                    options = listOf("我的申报", "我参与的"),
                    selected = if (state.joined) 1 else 0,
                    onSelect = { vm.setJoined(it == 1) }
                )
            }

            if (!state.joined && state.sessionId.isNotBlank()) {
                item(key = "register") {
                    ExpressiveCard(
                        padding = PaddingValues(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        onClick = { onRegister(state.sessionId) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "注册团队",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "填写申报材料，可先暂存再提交",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Icon(
                                Icons.Rounded.Groups, null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (!state.joined) {
                item(key = "search") { SearchBar("搜索团队或负责人", vm::search) }
            }

            if (state.sessionsError.isNotBlank()) {
                item(key = "sErr") {
                    Text(
                        state.sessionsError,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            when {
                state.loading -> item {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GridPulseLoader() }
                }

                state.sessionId.isBlank() -> item {
                    EmptyBox("当前没有可申报的实践批次", 180.dp)
                }

                state.error.isNotBlank() -> item {
                    ErrorBox(state.error, { vm.refresh() }, 180.dp)
                }

                state.teams.isEmpty() && state.loaded -> item {
                    EmptyBox(
                        if (state.joined) "你还没有加入实践团队" else "该批次下还没有团队",
                        170.dp
                    )
                }

                else -> {
                    items(state.teams, key = { it.id.ifBlank { it.name + it.addTime } }) { t ->
                        TeamCard(
                            t = t,
                            // 只有「我的申报」里的草稿能点进去改；别人团队详情平台没给接口
                            onClick = if (!state.joined && t.id.isNotBlank()) {
                                { onOpenTeam(t.id) }
                            } else {
                                null
                            },
                            returning = state.returningId == t.id,
                            onMembers = if (!state.joined && t.id.isNotBlank()) {
                                { onOpenMembers(t.id, t.name) }
                            } else {
                                null
                            },
                            onReturn = if (!state.joined && t.submitted) {
                                { confirmReturn = t }
                            } else {
                                null
                            }
                        )
                    }
                    item { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }

    confirmReturn?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmReturn = null },
            title = { Text("撤回申报") },
            text = { Text("把「${t.name.ifBlank { "这个团队" }}」撤回成草稿？撤回后可以继续修改，再提交。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReturn = null
                    vm.returnTeam(t.id)
                }) { Text("撤回", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReturn = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun TeamCard(
    t: SecondClassTeam,
    onClick: (() -> Unit)? = null,
    returning: Boolean = false,
    onMembers: (() -> Unit)? = null,
    onReturn: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    t.name.ifBlank { "未命名团队" },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Pill(
                        t.statusText,
                        when {
                            t.draft -> PillTone.Warning
                            t.approved -> PillTone.Success
                            else -> PillTone.Brand
                        }
                    )
                    if (t.teamTypeName.isNotBlank()) {
                        Spacer(Modifier.width(5.dp))
                        Pill(t.teamTypeName, PillTone.Brand)
                    }
                }
                if (t.practiceThemeName.isNotBlank() || t.themeName.isNotBlank()) {
                    Text(
                        t.practiceThemeName.ifBlank { t.themeName },
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.chargeUserName.isNotBlank()) {
                        MetaText(t.chargeUserName, Icons.Rounded.Groups)
                    }
                    if (t.address.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        MetaText(t.address, Icons.Rounded.Place, Modifier.weight(1f, fill = false))
                    }
                }
                if (t.departName.isNotBlank()) {
                    Text(
                        t.departName,
                        fontSize = 10.5.sp,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (t.memberNum > 0) {
                Spacer(Modifier.width(8.dp))
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "${t.memberNum}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    Text("人", fontSize = 9.sp, color = scheme.onSurfaceVariant)
                }
            }
        }
        if (t.addTime.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Icon(
                    Icons.Rounded.AccessTime, null,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    "提交于 ${t.addTime.take(16)}",
                    fontSize = 10.sp,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }

        // 网页端那排图标里最常用的两个：成员管理、撤销申报（v1.26.0）
        if (onMembers != null || onReturn != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (onMembers != null) {
                    TextButton(
                        onClick = onMembers,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Rounded.Groups, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            if (t.memberNum > 0) "成员管理 · ${t.memberNum} 人" else "成员管理",
                            fontSize = 12.sp
                        )
                    }
                }
                if (onReturn != null) {
                    TextButton(
                        onClick = onReturn,
                        enabled = !returning,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        if (returning) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(5.dp))
                            Text("正在撤回…", fontSize = 12.sp)
                        } else {
                            Text("撤回申报", fontSize = 12.sp, color = scheme.error)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 报名审核
// ---------------------------------------------------------------------------

/**
 * 某活动的报名申请审核（管理活动 → 「报名审核」）。
 *
 * 平台对这个接口有权限校验：不是活动负责人时返回「权限不足」，
 * 所以普通账号进来会看到一条明确提示，而不是空白页。
 */
@Composable
fun ApplyReviewScreen(
    activityId: String,
    activityTitle: String,
    onBack: () -> Unit,
    vm: ApplyViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(activityId) { vm.start(activityId) }
    LaunchedEffect(state.toast) {
        if (state.toast.isNotBlank()) {
            android.widget.Toast.makeText(ctx, state.toast, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }

    FeatureScaffold(
        title = "报名审核",
        subtitle = activityTitle.ifBlank { "活动报名申请" },
        onBack = onBack
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            when {
                state.loading -> item {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GridPulseLoader() }
                }

                state.error.isNotBlank() -> item {
                    ErrorBox(state.error, { vm.refresh() }, 180.dp)
                }

                state.items.isEmpty() && state.loaded -> item {
                    EmptyBox("还没有人报名这个活动", 170.dp)
                }

                else -> {
                    items(state.items, key = { it.id.ifBlank { it.userNo + it.addTime } }) { a ->
                        ApplyCard(
                            a = a,
                            busy = state.busyId == a.id,
                            onAgree = { vm.exam(a.id, true) },
                            onReject = { vm.exam(a.id, false) }
                        )
                    }
                    item { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }
}

@Composable
private fun ApplyCard(
    a: cn.aufe.campus.data.model.SecondClassApply,
    busy: Boolean,
    onAgree: () -> Unit,
    onReject: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                a.name.ifBlank { "未署名" },
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface
            )
            if (a.userNo.isNotBlank()) {
                Spacer(Modifier.width(7.dp))
                Text(a.userNo, fontSize = 10.5.sp, color = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            Pill(
                a.statusText,
                when (a.isAgree) {
                    1 -> PillTone.Success
                    2 -> PillTone.Neutral
                    else -> PillTone.Warning
                }
            )
        }
        if (a.memberTypeName.isNotBlank()) {
            Text(
                a.memberTypeName,
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
        if (a.reason.isNotBlank()) {
            Text(
                "申请理由：${a.reason}",
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = scheme.onSurface,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (a.replyComment.isNotBlank()) {
            Text(
                "审核意见：${a.replyComment}",
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text(
                a.addTime.take(16).ifBlank { "—" },
                fontSize = 10.sp,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
        if (a.pending) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 10.dp)
            ) {
                ReviewButton("通过", true, busy, Modifier.weight(1f), onAgree)
                ReviewButton("拒绝", false, busy, Modifier.weight(1f), onReject)
            }
        }
    }
}

@Composable
private fun ReviewButton(
    text: String,
    positive: Boolean,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (positive) scheme.primary else scheme.surfaceContainerHigh
    val fg = if (positive) scheme.onPrimary else scheme.onSurfaceVariant
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (busy) bg.copy(alpha = 0.45f) else bg)
            .clickable(enabled = !busy, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}
