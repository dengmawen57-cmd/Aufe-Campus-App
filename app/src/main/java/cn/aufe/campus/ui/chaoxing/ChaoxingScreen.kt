package cn.aufe.campus.ui.chaoxing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.chx.ChaoxingStore
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.ui.components.EmptyActionBox
import com.dmw.chaoxinginbox.data.WorkFallback
import com.dmw.chaoxinginbox.data.WorkSummary
import com.dmw.chaoxinginbox.data.WorkTask
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.TagChip
import com.dmw.chaoxinginbox.data.CourseTasks
import com.dmw.chaoxinginbox.data.Deadline
import com.dmw.chaoxinginbox.data.Notice
import com.dmw.chaoxinginbox.data.PendingDeadline
import com.dmw.chaoxinginbox.data.SessionManager
import kotlinx.coroutines.delay

/**
 * 学习通页面（v1.13.0 移植自 ChaoxingInbox）。
 *
 * 三块内容都在同一个路由里做状态切换（章节明细 / 网页 / 主列表）：
 * 章节明细与通知详情不属于 App 的主导航，单独开路由会让返回栈变得很奇怪，
 * 而且通知详情页的 URL 带一堆查询参数，塞进路由反而更难维护。
 *
 * ⚠️ 这里刻意不用 `return@LazyColumn` 这类 lambda 内提前返回 ——
 * Composable lambda 里 return 会跳过编译器插入的 `endGroup`，
 * 实测会导致 `ComposerImpl.exitGroup` 抛 `IndexOutOfBoundsException`（v1.11.1 的闪退）。
 * 一律改成 if / else。
 */
@Composable
fun ChaoxingScreen(
    onBack: () -> Unit,
    onOpenBrowser: (String) -> Unit = {}
) {
    val st by ChaoxingStore.state.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var courseId by rememberSaveable { mutableStateOf<String?>(null) }
    var webUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var webTitle by rememberSaveable { mutableStateOf("") }
    var watchLogin by rememberSaveable { mutableStateOf(false) }

    // 首次进来就抓一次。宿主容器可能还没挂上（冷启动直接进本页），
    // 最多等 1.2 秒，等不到就不吭声，用户点刷新还能再来。
    LaunchedEffect(Unit) {
        if (ChaoxingStore.state.value.courses.isNotEmpty()) return@LaunchedEffect
        repeat(12) {
            if (ChaoxingStore.hostReady()) {
                ChaoxingStore.refresh()
                return@LaunchedEffect
            }
            delay(100)
        }
    }

    val course = st.courses.firstOrNull { it.id == courseId }

    when {
        webUrl != null -> ChxWebScreen(
            url = webUrl!!,
            title = webTitle.ifBlank { "学习通" },
            onClose = {
                webUrl = null
                watchLogin = false
            },
            watchLogin = watchLogin,
            onLoginSuccess = {
                webUrl = null
                watchLogin = false
                ChaoxingStore.refresh()
                // v1.14.0：课表数据源可能选的就是学习通，登录完顺手把课表也同步一次
                runCatching {
                    cn.aufe.campus.chxtt.ChxTimetableStore.refresh(force = true)
                }
            }
        )

        course != null -> ChaoxingChapterScreen(
            course = course,
            onBack = { courseId = null },
            onOpenWeb = { url ->
                webUrl = url
                webTitle = course.name
                watchLogin = false
            }
        )

        else -> ChaoxingHome(
            st = st,
            tab = tab,
            onTab = { tab = it },
            onBack = onBack,
            onLogin = {
                webUrl = SessionManager.LOGIN_URL
                webTitle = "登录学习通"
                watchLogin = true
            },
            onOpenCourse = { courseId = it.id },
            onOpenNotice = { n ->
                webUrl = n.absoluteDetailUrl
                webTitle = n.title.ifBlank { "通知详情" }
                watchLogin = false
            },
            onOpenWork = { w ->
                webUrl = w.detailUrl
                webTitle = w.title.ifBlank { "作业详情" }
                watchLogin = false
            },
            onOpenBrowser = onOpenBrowser
        )
    }
}

@Composable
private fun ChaoxingHome(
    st: ChaoxingStore.State,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenCourse: (CourseTasks) -> Unit,
    onOpenNotice: (Notice) -> Unit,
    onOpenWork: (WorkTask) -> Unit = {},
    onOpenBrowser: (String) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    // 作业按课程分组（v1.16.2）：有未交的排前，其次按最近截止。
    // 分组放在 LazyColumn 外面算，LazyListScope 里不能调 remember。
    val workGroups = remember(st.works) {
        st.works.groupBy { it.courseId }
            .toList()
            .sortedWith(
                compareByDescending<Pair<String, List<WorkTask>>> { p ->
                    p.second.count { it.isPending }
                }.thenBy { p ->
                    p.second.filter { !it.isDone }
                        .minOfOrNull { it.deadlineMs ?: Long.MAX_VALUE }
                        ?: Long.MAX_VALUE
                }
            )
    }
    val workByCourse = remember(st.works) { st.works.groupBy { it.courseId } }
    // 作业列表一条都没读到时，用学习通知里的作业提醒兜底（v1.16.4）。
    // 通知走的是独立链路（notice.chaoxing.com），用户实测一直通，标题和截止时间
    // 都在里面；作业列表是服务端渲染的 HTML，结构一变就解析不出东西。两条路互为备份。
    val noticeWorks = remember(st.notices, st.works) {
        if (st.works.isEmpty()) WorkFallback.fromNotices(st.notices, System.currentTimeMillis())
        else emptyList()
    }
    // 通知倒计时用的时间戳：每 30 秒推进一次。页面一直开着时，
    // 「剩余 7 分钟」不会停在那儿变成假数据
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    FeatureScaffold(
        title = "学习通",
        subtitle = "任务点 · 作业 · 通知",
        onBack = onBack,
        actions = {
            IconButton(onClick = { ChaoxingStore.refreshTasks() }) {
                if (st.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "更多")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("课程中心（网页版）") },
                    onClick = {
                        menu = false
                        onOpenBrowser(SessionManager.COURSES_URL)
                    }
                )
                DropdownMenuItem(
                    text = { Text("收件箱（网页版）") },
                    onClick = {
                        menu = false
                        onOpenBrowser(SessionManager.INBOX_URL)
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (st.loggedIn) "退出学习通账号" else "登录学习通") },
                    onClick = {
                        menu = false
                        if (st.loggedIn) {
                            ChaoxingStore.logout()
                            // 学习通课表的登录态跟着一起没了，别让课表页继续显示上一份
                            cn.aufe.campus.chxtt.ChxTimetableStore.onSessionCleared()
                        } else {
                            onLogin()
                        }
                    }
                )
            }
        }
    ) { padding ->
        FadeLazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") { SummaryCard(st = st, onLogin = onLogin) }

            if (!st.loggedIn) {
                item(key = "login") {
                    EmptyActionBox(
                        text = "还没有登录学习通\n${ChaoxingStore.LOGIN_HINT}",
                        actionText = "去登录",
                        onAction = onLogin,
                        height = 220.dp
                    )
                }
            } else {
                item(key = "tabs") {
                    TabRow(
                        selectedTabIndex = tab,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    ) {
                        Tab(
                            selected = tab == 0,
                            onClick = { onTab(0) },
                            text = { Text("任务点") }
                        )
                        Tab(
                            selected = tab == 1,
                            onClick = { onTab(1) },
                            text = {
                                val todo = st.workSummary?.todo ?: 0
                                Text(if (todo > 0) "作业 · $todo" else "作业")
                            }
                        )
                        Tab(
                            selected = tab == 2,
                            onClick = { onTab(2) },
                            text = {
                                val unread = st.notices.count { it.unread }
                                Text(if (unread > 0) "通知 · $unread" else "通知")
                            }
                        )
                    }
                }

                if (tab == 0) {
                    when {
                        st.loading && st.courses.isEmpty() -> item(key = "taskLoading") {
                            LoadingBox(
                                if (st.fetchTotal > 0)
                                    "正在统计课程任务点 ${st.fetchDone}/${st.fetchTotal}…"
                                else "正在统计章节任务点…",
                                260.dp
                            )
                        }

                        st.error.isNotBlank() && st.courses.isEmpty() -> item(key = "taskError") {
                            ErrorBox(st.error, { ChaoxingStore.refreshTasks() }, 260.dp)
                        }

                        st.courses.isEmpty() -> item(key = "taskEmpty") {
                            EmptyBox("暂未获取到章节任务点", 220.dp)
                        }

                        else -> items(
                            items = st.courses,
                            key = { "${it.id}|${it.name}|${it.courseid}" }
                        ) { c ->
                            CourseRow(c, workByCourse[c.courseid]) { onOpenCourse(c) }
                        }
                    }
                } else if (tab == 1) {
                    when {
                        // 作业依赖任务点先给出课程参数，还没开始跑时别显示"没有作业"
                        !st.workInited && st.works.isEmpty() -> item(key = "workWait") {
                            Column(Modifier.fillMaxWidth()) {
                                LoadingBox(
                                    if (st.loading) "正在准备课程数据…" else "正在等待课程数据…",
                                    200.dp
                                )
                                Box(
                                    Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TextButton(onClick = { ChaoxingStore.refresh(force = true) }) {
                                        Text("重新统计")
                                    }
                                }
                            }
                        }

                        st.workLoading && st.works.isEmpty() -> item(key = "workLoading") {
                            Column(
                                Modifier.fillMaxWidth().padding(top = 56.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (st.workTotal > 0) {
                                    LinearProgressIndicator(
                                        progress = { st.workDone.toFloat() / st.workTotal },
                                        modifier = Modifier
                                            .fillMaxWidth(0.62f)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                    Spacer(Modifier.height(14.dp))
                                }
                                Text(
                                    if (st.workTotal > 0)
                                        "已读取 ${st.workDone} / ${st.workTotal} 门课程"
                                    else "正在读取作业…",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "逐门读取，约 1 分钟（故意放慢，避免被学习通拦）",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        st.workError.isNotBlank() && st.works.isEmpty() -> item(key = "workError") {
                            ErrorBox(
                                st.workError,
                                { ChaoxingStore.loadWorks(force = true) },
                                260.dp
                            )
                        }

                        // 作业列表没读出来，但通知里有作业提醒 → 先给能用的东西（v1.16.4）
                        st.works.isEmpty() && noticeWorks.isNotEmpty() -> {
                            item(key = "workNoticeHint") {
                                WorkNoticeHint(
                                    failed = st.workFailed.size,
                                    count = noticeWorks.size,
                                    blocked = st.workBlocked,
                                    onRetry = { ChaoxingStore.loadWorks(force = true) },
                                    onVerify = { ChaoxingStore.logout() }
                                )
                            }
                            item(key = "workNoticeCard") {
                                WorkCourseCard(
                                    name = "来自学习通知 · ${noticeWorks.size} 项",
                                    tasks = noticeWorks,
                                    now = now,
                                    onOpen = onOpenWork
                                )
                            }
                        }

                        st.works.isEmpty() && st.workFailed.isNotEmpty() -> item(key = "workDenied") {
                            Column(Modifier.fillMaxWidth()) {
                                ErrorBox(
                                    "这 ${st.workFailed.size} 门课没能读到作业列表：\n" +
                                        st.workFailed.take(3).joinToString("、") +
                                        if (st.workFailed.size > 3) " 等" else "",
                                    { ChaoxingStore.loadWorks(force = true) },
                                    220.dp
                                )
                                Box(
                                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TextButton(onClick = { onOpenBrowser(SessionManager.COURSES_URL) }) {
                                        Text("打开课程中心一次")
                                    }
                                }
                            }
                        }

                        st.works.isEmpty() -> item(key = "workEmpty") {
                            Column(Modifier.fillMaxWidth()) {
                                EmptyBox(
                                    if (st.workNoModule.isNotEmpty())
                                        "当前 ${st.workNoModule.size} 门课都没有作业模块"
                                    else "没有读到作业条目",
                                    200.dp
                                )
                                if (st.workNoModule.isNotEmpty()) {
                                    Text(
                                        st.workNoModule.take(3).joinToString("、") +
                                            if (st.workNoModule.size > 3) " 等" else "",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                // 诊断行：下次还不对，把这一行读出来就能定位卡在哪一步
                                Text(
                                    "已扫 ${st.workTotal} 门课 · 无作业入口 ${st.workNoModule.size} 门 · " +
                                        "读取失败 ${st.workFailed.size} 门",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 10.dp),
                                    textAlign = TextAlign.Center
                                )
                                TextButton(onClick = { ChaoxingStore.loadWorks(force = true) }) {
                                    Text("重新读取")
                                }
                            }
                        }

                        else -> {
                            item(key = "workSummary") { WorkSummaryBar(st.workSummary) }
                            items(
                                items = workGroups,
                                key = { "wg_${it.first}" }
                            ) { g ->
                                WorkCourseCard(
                                    name = g.second.first().courseName,
                                    tasks = g.second,
                                    now = now,
                                    onOpen = onOpenWork
                                )
                            }
                            if (st.workLoading) {
                                item(key = "workMoreLoading") {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(
                                            Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "正在读取 ${st.workDone}/${st.workTotal} 门课程…",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (st.workFailed.isNotEmpty() && !st.workLoading) {
                                item(key = "workFailedHint") {
                                    Text(
                                        "${st.workFailed.size} 门课没取到作业：" +
                                            st.workFailed.take(3).joinToString("、") +
                                            if (st.workFailed.size > 3) " 等" else "",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                            // 「没有作业模块」不是故障：这些课服务端压根没开作业功能，
                            // 跟「取不到」混在一起会让人以为出错了，所以单独一句
                            if (st.workNoModule.isNotEmpty() && !st.workLoading) {
                                item(key = "workNoModuleHint") {
                                    Text(
                                        "另有 ${st.workNoModule.size} 门课没有作业模块" +
                                            "（只提供教学资源的课程不计入失败）",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(
                                            start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // 诊断（v1.16.8）：每门课到底卡在哪一步，全部摊在界面上。
                    // 之前几版「单测全绿、真机全空」，就是因为包里没有任何现场信息。
                    if (!st.workLoading && st.workNotes.isNotEmpty() &&
                        st.workFailed.isNotEmpty()
                    ) {
                        item(key = "workDiag") { WorkDiagCard(st.workNotes) }
                    }
                } else {
                    when {
                        st.noticeLoading && st.notices.isEmpty() -> item(key = "noticeLoading") {
                            LoadingBox("正在加载通知…", 220.dp)
                        }

                        st.noticeError.isNotBlank() && st.notices.isEmpty() ->
                            item(key = "noticeError") {
                                ErrorBox(st.noticeError, { ChaoxingStore.loadNotices() }, 220.dp)
                            }

                        st.notices.isEmpty() -> item(key = "noticeEmpty") {
                            EmptyBox("暂无通知", 200.dp)
                        }

                        else -> {
                            // v1.14.4：列表已按剩余时间升序，这里给一行说明，
                            // 免得用户以为顺序乱了
                            item(key = "noticeSortHint") { NoticeSortHint(st.notices, now) }
                            // v1.16.5：全部铺出来。LazyColumn 只组合可视区域，
                            // 两百条也不会卡；本地那层「一次 8 条」的分页去掉了 ——
                            // 用户要的是「一次看到全部」，不是逐批点开。
                            items(
                                items = st.notices,
                                key = { "${it.id}|${it.title}|${it.time}" }
                            ) { n ->
                                NoticeRow(n, now) { onOpenNotice(n) }
                            }
                            // 底部：还在自动翻页 → 进度；翻完了 → 什么都不显示
                            if (st.noticeLoading) {
                                item(key = "noticeMoreLoading") {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(
                                            Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            "正在读取全部通知…（已 ${st.notices.size} 条）",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else if (st.noticeMore) {
                                // 撞到页数上限或中途被网络打断时，留个手动口子
                                item(key = "noticeMore") {
                                    TextButton(
                                        onClick = { ChaoxingStore.loadNotices(append = true) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("继续加载更多（已 ${st.notices.size} 条）")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 顶部「全部任务点完成进度」大卡 */
@Composable
private fun SummaryCard(st: ChaoxingStore.State, onLogin: () -> Unit) {
    val s = st.summary
    // v1.14.2：最近一个未完成小节的截止时间；每分钟重算，倒计时不会停住
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            tick = System.currentTimeMillis()
        }
    }
    val nearest = remember(st.courses, tick) {
        st.courses.asSequence()
            .mapNotNull { it.nearestDeadline(tick) }
            .sortedWith(compareBy<PendingDeadline> { it.remain.expired }.thenBy { it.deadlineMs })
            .firstOrNull()
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(
                    percent = if (s != null) s.percent else 0,
                    size = 76.dp,
                    strokeWidth = 9.dp,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
                    progressColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Text(
                        if (s != null) "${s.percent}%" else "--",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "全部任务点完成进度",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (s != null) "${s.completed} / ${s.total}" else "— / —",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            !st.loggedIn -> "登录学习通后可自动统计"
                            st.loading && s == null && st.fetchTotal > 0 ->
                                "正在统计 ${st.fetchDone}/${st.fetchTotal} 门课程…"

                            st.loading && s == null -> "正在统计章节任务点…"
                            s != null && s.total > 0 -> "剩余 ${s.remain} 个任务点待完成"
                            s != null -> "各课程均无任务点"
                            st.error.isNotBlank() -> st.error
                            else -> "点击刷新开始统计"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (s != null && s.total > 0) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { s.percent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f)
                )
                Spacer(Modifier.height(10.dp))
                // v1.14.2：最近截止（没有就明说，避免让人以为是漏做了）
                if (nearest != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "最近截止",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${nearest.courseName} ${nearest.sectionTitle}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            Deadline.remainText(nearest.remain),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (nearest.remain.expired)
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    "共 ${s.totalCourses} 门课程 · ${s.coursesWithTasks} 门含任务点 · " +
                        "${s.chapterCount} 章 · ${s.sectionCount} 节",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
                // 作业（v1.16.2）：任务点看「看没看完」，作业看「交没交」，两件事分开说
                val ws = st.workSummary
                if (ws == null && st.workLoading) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "正在读取作业 ${st.workDone}/${st.workTotal} 门课程…",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    )
                }
                if (ws != null && ws.hasAny) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "作业",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "已交 ${ws.submitted}/${ws.total}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (ws.todo > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${ws.todo} 项待交",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (st.workLoading) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "读取中 ${st.workDone}/${st.workTotal}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
            if (!st.loggedIn) {
                Spacer(Modifier.height(10.dp))
                Button(onClick = onLogin) { Text("登录学习通") }
            }
        }
    }
}

@Composable
private fun CourseRow(
    c: CourseTasks,
    works: List<WorkTask>? = null,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        c.name.ifBlank { "未命名课程" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (c.hasTasks)
                            "${c.chapterCount} 章 · ${c.sectionCount} 节 · ${c.pendingSections} 节待完成"
                        else if (!c.ok) "该课程统计失败"
                        else "暂无任务点",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // 作业（v1.16.2）：这门课有几项作业、几项还没交
                    if (!works.isNullOrEmpty()) {
                        val todo = works.count { it.needsAction }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (todo > 0) "作业 ${works.size} 项 · $todo 项未交"
                            else "作业 ${works.size} 项 · 已交齐",
                            fontSize = 11.sp,
                            fontWeight = if (todo > 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (todo > 0) MaterialTheme.colorScheme.error
                            else DONE_COLOR
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                if (c.hasTasks) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${c.percent}%",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (c.percent >= 100) DONE_COLOR
                            else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "${c.completed}/${c.total}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    TagChip(if (c.ok) "无任务点" else "失败", Color.Gray)
                }
            }
            if (c.hasTasks) {
                Spacer(Modifier.height(9.dp))
                LinearProgressIndicator(
                    progress = { c.percent / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (c.percent >= 100) DONE_COLOR else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
            }
        }
    }
}

/** 通知列表顶部的一行排序说明：没有截止时间的通知一条都没有时不显示 */
@Composable
private fun NoticeSortHint(notices: List<Notice>, now: Long) {
    if (notices.none { it.deadlineMs != null }) return
    val pending = notices.count { it.deadlineMs?.let { d -> d > now } == true }
    Text(
        if (pending > 0) "按剩余时间排序 · $pending 项待办" else "按剩余时间排序 · 没有待办",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun NoticeRow(n: Notice, now: Long, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .padding(top = 6.dp, end = 10.dp)
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (n.unread) UNREAD_COLOR else Color.Transparent)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    n.title.ifBlank { "(无标题)" },
                    fontSize = 14.sp,
                    fontWeight = if (n.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // v1.14.3：有截止时间的才显示「剩余 X」徽标 + 具体截止时刻，
                // 没有的（普通通知）保持原样，不占位置
                val rem = n.remaining(now)
                if (rem != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DeadlineBadge(rem)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "截止 ${n.deadlineAtText()}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        n.sender.takeIf { it.isNotBlank() }?.let { "来自 $it" },
                        n.time.takeIf { it.isNotBlank() },
                        n.readCount?.let { "阅读 $it" }
                    ).joinToString(" · "),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 剩余时间徽标：不足 24 小时红、3 天内橙、其余蓝、已截止灰 */
@Composable
private fun DeadlineBadge(rem: com.dmw.chaoxinginbox.data.Deadline.Remain) {
    val (bg, fg) = when (com.dmw.chaoxinginbox.data.Deadline.level(rem)) {
        com.dmw.chaoxinginbox.data.Deadline.Level.URGENT -> DL_URGENT_BG to DL_URGENT_FG
        com.dmw.chaoxinginbox.data.Deadline.Level.SOON -> DL_SOON_BG to DL_SOON_FG
        com.dmw.chaoxinginbox.data.Deadline.Level.NORMAL -> DL_NORMAL_BG to DL_NORMAL_FG
        com.dmw.chaoxinginbox.data.Deadline.Level.EXPIRED -> DL_EXPIRED_BG to DL_EXPIRED_FG
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            com.dmw.chaoxinginbox.data.Deadline.remainText(rem, prefix = "剩余"),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}

private val DONE_COLOR = Color(0xFF2E7D32)
private val UNREAD_COLOR = Color(0xFFE53935)

// 通知剩余时间徽标配色（浅底深字，深色模式下同样清晰）
private val DL_URGENT_BG = Color(0xFFFDECEC)
private val DL_URGENT_FG = Color(0xFFD32F2F)
private val DL_SOON_BG = Color(0xFFFFF3E0)
private val DL_SOON_FG = Color(0xFFEF6C00)
private val DL_NORMAL_BG = Color(0xFFE8F0FE)
private val DL_NORMAL_FG = Color(0xFF1565C0)
private val DL_EXPIRED_BG = Color(0xFFF0F0F0)
private val DL_EXPIRED_FG = Color(0xFF9E9E9E)

// ---------------------------------------------------------------- 作业（v1.16.2）

/** 作业总览一行：已交多少、还剩几项没交 */
@Composable
private fun WorkSummaryBar(s: WorkSummary?) {
    if (s == null || !s.hasAny) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        )
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "作业已交 ${s.submitted} / ${s.total}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    buildString {
                        if (s.pending > 0) append("未交 ${s.pending}")
                        if (s.peer > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("待互评 ${s.peer}")
                        }
                        if (s.grading > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("待批阅 ${s.grading}")
                        }
                        if (isEmpty()) append("全部完成")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "${s.percent}%",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (s.percent >= 100) DONE_COLOR else MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * 诊断卡片（v1.16.8）。
 *
 * 默认收起，只露一句「23 门课 · 查看诊断」。展开后是每门课一行的结论，
 * 可长按复制 —— 真机上出问题时，这一块就是唯一可靠的现场证据。
 */
@Composable
private fun WorkDiagCard(notes: List<String>) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "诊断 · ${notes.size} 门课",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (open) "收起" else "查看",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (open) {
                SelectionContainer {
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        notes.forEach { line ->
                            Text(
                                line,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「作业列表没读出来，先看通知」的提示条（v1.16.4）。
 *
 * 这段话必须说清两件事：为什么这里显示的不是正式列表、以及数据从哪来。
 * 不加来源说明最省事，但用户会以为这就是全部作业 —— 通知只有老师发了才有。
 */
@Composable
private fun WorkNoticeHint(
    failed: Int,
    count: Int,
    blocked: Boolean = false,
    onRetry: () -> Unit,
    onVerify: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (blocked) "被学习通拦了一下" else "作业列表没读出来",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (blocked) {
                        "超星要求输入验证码（请求太密）。点「重新登录」换一个新会话，" +
                            "或在浏览器里打开学习通过一次验证码，再回来重试。下面是通知里的 " +
                            "$count 项，暂时只能确认「有这份作业」，交没交读不出来。"
                    } else {
                        buildString {
                            if (failed > 0) append("$failed 门课没返回列表。")
                            append("下面 $count 项取自学习通知，")
                            append("只能确认「有这份作业」，交没交要看作业页 —— ")
                            append("标「待确认」的不一定是没交。")
                        }
                    },
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text("重试", fontSize = 12.sp)
            }
            if (blocked && onVerify != null) {
                TextButton(onClick = onVerify, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("重新登录", fontSize = 12.sp)
                }
            }
        }
    }
}

/** 一门课的作业卡片 */
@Composable
private fun WorkCourseCard(
    name: String,
    tasks: List<WorkTask>,
    now: Long,
    onOpen: (WorkTask) -> Unit
) {
    val todo = tasks.count { it.needsAction }
    val unknown = tasks.count { it.isUndetermined }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name.ifBlank { "未命名课程" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                when {
                    todo > 0 -> TagChip("$todo 项待办", MaterialTheme.colorScheme.error)
                    // 全部来自通知兜底时不能说「已交齐」——谁也不知道交没交
                    unknown > 0 -> TagChip("$unknown 项待确认", MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> TagChip("已交齐", DONE_COLOR)
                }
            }
            Spacer(Modifier.height(4.dp))
            tasks.forEach { t -> WorkRow(t, now, onOpen) }
        }
    }
}

/** 单条作业：标题 + 状态 + 剩余时间，点进学习通的作业详情页 */
@Composable
private fun WorkRow(t: WorkTask, now: Long, onOpen: (WorkTask) -> Unit) {
    val accent = when {
        t.isDone -> DONE_COLOR
        t.isPending -> MaterialTheme.colorScheme.error
        t.isPeer -> MaterialTheme.colorScheme.tertiary
        // 待确认：灰色。不能像「未交」那样打红点 —— 用户可能早就交了
        t.isUndetermined -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onOpen(t) }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.title,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            val remain = t.remainLabel(now)
            if (remain.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    remain,
                    fontSize = 10.sp,
                    color = if (t.isDone) MaterialTheme.colorScheme.onSurfaceVariant else accent
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(accent.copy(alpha = 0.13f))
                .padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            Text(
                t.statusLabel,
                fontSize = 10.sp,
                color = accent,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
