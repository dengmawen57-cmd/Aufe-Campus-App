package cn.aufe.campus.ui.zhixin

import android.os.SystemClock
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.zx.ZX_ROLE_AI
import cn.aufe.campus.zx.ZX_ROLE_USER
import cn.aufe.campus.zx.ZxApi
import cn.aufe.campus.zx.ZxChat
import cn.aufe.campus.zx.ZxException
import cn.aufe.campus.zx.ZxIds
import cn.aufe.campus.zx.ZxMsg
import cn.aufe.campus.zx.ZxPrefs
import cn.aufe.campus.zx.ZxProfile
import cn.aufe.campus.zx.ZxStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 安财小智（v1.16.0，从独立版并入校园通）。
 *
 * ## 为什么能做成原生
 *
 * 服务端是 FastGPT 私有部署，分享页**免登录**：访客身份由客户端自己生成的
 * `shareId + outLinkUid` 决定，`chatId` 也是本地造的 24 位 nanoid。也就是说
 * 只要有一个有效 shareId，全程不需要网页 —— 这也是独立版能脱离 WebView 的前提。
 *
 * ## 与独立版的差别
 *
 * 独立版是 View 体系（RecyclerView + TextView + Spannable）。这里是 Compose：
 * 消息是不可变列表，流式增量靠 `copy()` 替换目标条目触发重组，节流 48ms；
 * Markdown 输出 `AnnotatedString`，代码块拆成独立卡片。视觉全部对齐校园通
 * （无阴影、色阶分层、大圆角、胶囊按钮）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhixinScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appCtx = context.applicationContext
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val api = remember { ZxApi(appCtx) }

    val initial = remember { ZxStore.loadAll(appCtx) }
    var chats by remember { mutableStateOf(initial) }
    var chatId by remember { mutableStateOf(initial.firstOrNull()?.id ?: ZxIds.nano(24)) }
    var msgs by remember { mutableStateOf(initial.firstOrNull()?.msgs ?: emptyList()) }

    var input by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<ZxProfile?>(null) }
    var profileError by remember { mutableStateOf<String?>(null) }
    var loadingProfile by remember { mutableStateOf(true) }
    var streamingId by remember { mutableStateOf<String?>(null) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val prefsVersion by ZxPrefs.version.collectAsState()

    // ---------------------------------------------------------------- 数据

    fun persist() {
        val title = msgs.firstOrNull { it.isUser }?.text?.replace('\n', ' ')?.take(20).orEmpty()
        val cur = ZxChat(
            id = chatId,
            title = title,
            updatedAt = System.currentTimeMillis(),
            msgs = msgs
        )
        ZxStore.save(appCtx, chats.filter { it.id != chatId } + cur)
        chats = ZxStore.chats
    }

    fun newChat() {
        job?.cancel()
        job = null
        streamingId = null
        statusLine = null
        chatId = ZxIds.nano(24)
        msgs = emptyList()
    }

    fun openChat(c: ZxChat) {
        job?.cancel()
        job = null
        streamingId = null
        statusLine = null
        chatId = c.id
        msgs = c.msgs
        showHistory = false
    }

    fun removeChat(c: ZxChat) {
        ZxStore.save(appCtx, chats.filter { it.id != c.id })
        chats = ZxStore.chats
        if (c.id == chatId) newChat()
    }

    suspend fun loadProfile() {
        loadingProfile = true
        profileError = null
        try {
            profile = api.profile(chatId)
        } catch (e: ZxException) {
            profileError = e.message
        } catch (e: Exception) {
            profileError = e.message?.takeIf { it.isNotBlank() } ?: "连接失败"
        } finally {
            loadingProfile = false
        }
    }

    // 进入页面拉一次应用信息；改过参数（分享 ID / 地址）后重拉
    LaunchedEffect(prefsVersion) { loadProfile() }

    // 新消息进来时贴底
    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(msgs.size - 1) }
        }
    }

    // ---------------------------------------------------------------- 发送

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || job?.isActive == true) return

        // 历史里剔除失败/空内容的条目，避免把半截回答再喂回去
        val history = msgs
            .filter { it.text.isNotBlank() && it.error == null }
            .map { it.role to it.text }

        val userMsg = ZxMsg(role = ZX_ROLE_USER, text = text)
        val aiMsg = ZxMsg(role = ZX_ROLE_AI, text = "")
        msgs = msgs + userMsg + aiMsg
        streamingId = aiMsg.id
        statusLine = "正在思考"
        input = ""

        val buf = StringBuilder()
        var lastPaint = 0L

        fun paint() {
            val t = synchronized(buf) { buf.toString() }
            msgs = msgs.map { if (it.id == aiMsg.id) it.copy(text = t) else it }
        }

        job = scope.launch {
            try {
                api.streamChat(
                    chatId = chatId,
                    history = history,
                    prompt = text,
                    onStatus = { s -> statusLine = s },
                    onDelta = { d ->
                        synchronized(buf) { buf.append(d) }
                        val now = SystemClock.uptimeMillis()
                        if (now - lastPaint >= 48) {
                            lastPaint = now
                            scope.launch(Dispatchers.Main) {
                                paint()
                                if (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                                        ?: 0 >= msgs.size - 2
                                ) {
                                    runCatching { listState.scrollToItem(msgs.size - 1) }
                                }
                            }
                        }
                    }
                )
            } catch (e: CancellationException) {
                // 用户点了停止：保留已经生成的部分
            } catch (e: ZxException) {
                msgs = msgs.map { if (it.id == aiMsg.id) it.copy(error = e.message) else it }
            } catch (e: Exception) {
                val m = e.message?.takeIf { it.isNotBlank() } ?: "生成失败，请重试"
                msgs = msgs.map { if (it.id == aiMsg.id) it.copy(error = m) else it }
            } finally {
                streamingId = null
                statusLine = null
                val finalText = synchronized(buf) { buf.toString() }
                msgs = msgs.map {
                    if (it.id != aiMsg.id) it
                    else it.copy(
                        text = finalText,
                        error = it.error ?: if (finalText.isBlank()) "没有收到回答，请重试" else null
                    )
                }
                withContext(Dispatchers.Main) { persist() }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun copyMsg(msg: ZxMsg) {
        clipboard.setText(AnnotatedString(msg.text))
    }

    /** 重试：砍掉这条回答及其后的全部内容，用同一个问题重发 */
    fun regenerate(ai: ZxMsg) {
        if (job?.isActive == true) return
        val idx = msgs.indexOfFirst { it.id == ai.id }
        if (idx <= 0) return
        var prev = idx - 1
        while (prev >= 0 && !msgs[prev].isUser) prev--
        if (prev < 0) return
        val prompt = msgs[prev].text
        msgs = msgs.subList(0, prev).toList()
        send(prompt)
    }

    // ---------------------------------------------------------------- 界面

    FeatureScaffold(
        title = "安财小智",
        subtitle = when {
            loadingProfile -> "正在连接…"
            profileError != null -> "连不上 · 去设置检查分享 ID"
            else -> profile?.name ?: "校园问答助手"
        },
        onBack = onBack,
        actions = {
            IconButton(onClick = { newChat() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "新建对话", modifier = Modifier.size(21.dp))
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多", modifier = Modifier.size(21.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("历史对话") },
                        leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; showHistory = true }
                    )
                    DropdownMenuItem(
                        text = { Text("小智设置") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; showSettings = true }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
        ) {
            Box(Modifier.weight(1f)) {
                if (msgs.isEmpty()) {
                    ZxWelcomePane(
                        profile = profile,
                        error = profileError,
                        loading = loadingProfile,
                        onRetry = { scope.launch { loadProfile() } },
                        onPick = { send(it) }
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(msgs, key = { it.id }) { m ->
                            if (m.isUser) ZxUserBubble(m)
                            else ZxAiBubble(
                                msg = m,
                                streaming = streamingId == m.id,
                                status = if (streamingId == m.id) statusLine else null,
                                onLongPress = { copyMsg(m) },
                                onRetry = { regenerate(m) }
                            )
                        }
                    }
                }
            }

            ZxInputBar(
                value = input,
                onValueChange = { input = it },
                streaming = streamingId != null,
                onSend = { send(input) },
                onStop = { stop() }
            )
        }
    }

    if (showHistory) {
        ModalBottomSheet(
            onDismissRequest = { showHistory = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            ZxHistorySheet(
                chats = chats,
                currentId = chatId,
                onOpen = { openChat(it) },
                onRemove = { removeChat(it) },
                onNew = { showHistory = false; newChat() }
            )
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            ZxSettingsSheet(
                onClose = { showSettings = false },
                onCleared = {
                    showSettings = false
                    newChat()
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 欢迎页
// ---------------------------------------------------------------------------

@Composable
private fun ZxWelcomePane(
    profile: ZxProfile?,
    error: String?,
    loading: Boolean,
    onRetry: () -> Unit,
    onPick: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val intro = profile?.intro?.takeIf { it.isNotBlank() }
        ?: "校园里的问题，先问一句小智。选课、绩点、图书馆、报修的口径都在这里。"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(Modifier.height(8.dp))

        if (error != null) {
            ZxHintRow(
                text = error,
                tone = ZxHintTone.Error,
                onClick = onRetry
            )
            Spacer(Modifier.height(12.dp))
        }

        Surface(
            color = scheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 34.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(scheme.primaryContainer, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = profile?.name ?: "安财小智",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface
                        )
                        Text(
                            text = if (loading) "正在连接服务…" else "校园问答 · 原生对话",
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = intro,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp,
                    color = scheme.onSurfaceVariant
                )

                profile?.welcomeText?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = it,
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = "可以这样问",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        val samples = listOf(
            "这学期的课表怎么在手机上查",
            "绩点和学分是怎么算的",
            "宿舍报修要走哪些流程",
            "图书馆借的书什么时候到期"
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            samples.forEach { s ->
                ZxSuggestChip(s) { onPick(s) }
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = "回答由安财小智生成，仅供校内参考；涉及教务与缴费请以官方系统为准。",
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// 输入栏
// ---------------------------------------------------------------------------

@Composable
private fun ZxInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val canSend = value.isNotBlank() && !streaming

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Surface(
            color = scheme.surface,
            shape = RoundedCornerShape(22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.weight(1f)
        ) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (value.isEmpty()) {
                    Text(
                        text = "问点什么…",
                        fontSize = 15.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = scheme.onSurface
                    ),
                    maxLines = 5,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSend = { if (canSend) onSend() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        if (streaming) {
            Surface(
                color = scheme.secondaryContainer,
                shape = CircleShape,
                onClick = onStop,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Stop,
                        contentDescription = "停止生成",
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        } else {
            Surface(
                color = if (canSend) scheme.primary else scheme.surfaceContainerHighest,
                shape = CircleShape,
                onClick = { if (canSend) onSend() },
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.ArrowUpward,
                        contentDescription = "发送",
                        tint = if (canSend) scheme.onPrimary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 历史 / 设置面板
// ---------------------------------------------------------------------------

@Composable
private fun ZxHistorySheet(
    chats: List<ZxChat>,
    currentId: String,
    onOpen: (ZxChat) -> Unit,
    onRemove: (ZxChat) -> Unit,
    onNew: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 6.dp)
        ) {
            Text(
                "历史对话",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onNew) { Text("新建") }
        }

        if (chats.isEmpty()) {
            ZxCenterNote("还没有对话记录\n问第一个问题，这里就会留下记录", 140)
        } else {
            LazyColumn(Modifier.height(420.dp).fillMaxWidth()) {
                items(chats, key = { it.id }) { c ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier
                                .weight(1f)
                                .background(Color.Transparent)
                        ) {
                            Text(
                                text = c.displayTitle,
                                fontSize = 14.5.sp,
                                color = if (c.id == currentId) scheme.primary else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (c.preview.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = c.preview,
                                    fontSize = 11.5.sp,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        IconButton(onClick = { onRemove(c) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "删除",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        TextButton(onClick = { onOpen(c) }) { Text("打开") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZxSettingsSheet(onClose: () -> Unit, onCleared: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var base by remember { mutableStateOf(ZxPrefs.baseUrl(context)) }
    var share by remember { mutableStateOf(ZxPrefs.shareId(context)) }
    var tls by remember { mutableStateOf(ZxPrefs.allowInsecureTls(context)) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        Text(
            "小智设置",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "分享链接里的 shareId 会过期。连不上时，把网页里「分享」得到的新链接整条粘进第二栏即可。",
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = scheme.onSurfaceVariant
        )

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = base,
            onValueChange = { base = it },
            label = { Text("服务器地址") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = share,
            onValueChange = { share = it },
            label = { Text("分享 ID（可直接粘整条链接）") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(6.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("证书兼容模式", fontSize = 14.sp, color = scheme.onSurface)
                Text(
                    "校内站点多为自签证书，仅在严格校验失败时放宽一次",
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant
                )
            }
            Switch(checked = tls, onCheckedChange = { tls = !tls })
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextButton(onClick = {
                ZxPrefs.resetUid(context)
            }) { Text("重置访客标识") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmClear = !confirmClear }) {
                Text(if (confirmClear) "再点一次清空记录" else "清空聊天记录")
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                color = scheme.surfaceContainerHigh,
                shape = RoundedCornerShape(14.dp),
                onClick = onClose,
                modifier = Modifier.weight(1f)
            ) {
                Box(Modifier.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                    Text("取消", fontSize = 14.sp, color = scheme.onSurface)
                }
            }
            Surface(
                color = scheme.primary,
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    ZxPrefs.setBaseUrl(context, base)
                    ZxPrefs.setShareId(context, share)
                    ZxPrefs.setAllowInsecureTls(context, tls)
                    if (confirmClear) {
                        ZxStore.clear(context)
                        onCleared()
                    } else {
                        onClose()
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Box(Modifier.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                    Text("保存", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = scheme.onPrimary)
                }
            }
        }
    }
}
