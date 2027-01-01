package cn.aufe.campus.ui.secondclass

import android.app.Application
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.TeamMember
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.GridPulseLoader
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 团队成员管理（v1.26.0）。
 *
 * 对齐网页端「寒暑假实践团队 → 成员」那排绿色小人图标：能看名单、按学号加人、
 * 把队员移出去。队长行不给删除按钮 —— 平台没提供转让负责人的接口，
 * 网页上也只能去改申报里的负责人，这里不假装能做。
 */
@Composable
fun TeamMemberScreen(
    teamId: String,
    teamName: String,
    onBack: () -> Unit,
    vm: TeamMemberViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val ctx = LocalContext.current
    var removing by remember { mutableStateOf<TeamMember?>(null) }

    LaunchedEffect(teamId) { vm.start(teamId) }
    LaunchedEffect(state.toast) {
        val t = state.toast
        if (!t.isNullOrBlank()) {
            android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }

    FeatureScaffold(
        title = "团队成员",
        subtitle = teamName.ifBlank { "寒暑假社会实践" },
        onBack = onBack
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "add") {
                ExpressiveCard(padding = PaddingValues(14.dp)) {
                    Text(
                        "按学号添加队员",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = state.input,
                            onValueChange = vm::setInput,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("输入 11 位学号", fontSize = 13.sp) },
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            )
                        )
                        Button(
                            onClick = { vm.add() },
                            enabled = !state.busy && state.input.length >= 6,
                            modifier = Modifier.height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.busy) {
                                CircularProgressIndicator(
                                    Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("添加", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Text(
                        "同学需要先在本校第二课堂注册过账号，姓名由平台按学号自动补全",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            when {
                state.loading && state.members.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        GridPulseLoader()
                    }
                }

                state.error.isNotBlank() && state.members.isEmpty() -> item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
                        Text(state.error, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { vm.refresh() }) { Text("重试") }
                    }
                }

                state.members.isEmpty() -> item {
                    EmptyBox("还没有队员，先输入学号添加", 160.dp)
                }

                else -> {
                    item(key = "count") {
                        Text(
                            "共 ${state.members.size} 人",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(state.members, key = { it.id.ifBlank { it.userNo } }) { m ->
                        MemberRow(
                            member = m,
                            removing = state.removingId == m.id,
                            onRemove = if (m.captain) null else ({ removing = m })
                        )
                    }
                }
            }
        }
    }

    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移出团队") },
            text = { Text("把 ${m.displayName}（${m.userNo}）移出这个团队？") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    vm.remove(m.id)
                }) { Text("移出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun MemberRow(member: TeamMember, removing: Boolean, onRemove: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(
                        scheme.primaryContainer,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    member.displayName.take(1),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        member.displayName,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface
                    )
                    if (member.captain) {
                        Spacer(Modifier.width(6.dp))
                        Pill("负责人", PillTone.Brand)
                    }
                }
                Text(
                    member.userNo + if (member.addTime.isNotBlank()) " · ${member.addTime.take(10)}" else "",
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, enabled = !removing) {
                    if (removing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "移出团队",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

class TeamMemberViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val teamId: String = "",
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: String = "",
        val members: List<TeamMember> = emptyList(),
        val input: String = "",
        val busy: Boolean = false,
        val removingId: String = "",
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    fun start(teamId: String) {
        if (teamId.isBlank()) return
        if (_state.value.teamId == teamId && _state.value.loaded) return
        _state.update { it.copy(teamId = teamId) }
        refresh()
    }

    fun setInput(v: String) =
        _state.update { it.copy(input = v.filter { c -> c.isDigit() }.take(11)) }

    fun refresh() {
        val id = _state.value.teamId
        if (id.isBlank()) return
        _state.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchTeamMembers(token(), id) }
            }
            r.onSuccess { list ->
                _state.update { it.copy(loading = false, loaded = true, members = list, error = "") }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, loaded = true, error = friendlyError(e)) }
            }
        }
    }

    fun add() {
        val s = _state.value
        if (s.busy || s.input.length < 6 || s.teamId.isBlank()) return
        val no = s.input
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.addTeamMember(token(), s.teamId, no) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(busy = false, input = "", toast = msg) }
                refresh()
            }.onFailure { e ->
                _state.update { it.copy(busy = false, toast = friendlyError(e)) }
            }
        }
    }

    fun remove(memberId: String) {
        val id = _state.value.teamId
        if (memberId.isBlank() || id.isBlank() || _state.value.removingId.isNotBlank()) return
        _state.update { it.copy(removingId = memberId) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.removeTeamMember(token(), memberId) }
            }
            r.onSuccess { msg ->
                _state.update { cur ->
                    cur.copy(
                        removingId = "",
                        members = cur.members.filterNot { it.id == memberId },
                        toast = msg
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(removingId = "", toast = friendlyError(e)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
