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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.SecondClassActivity
import cn.aufe.campus.data.model.SecondClassPrize
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.GridPulseLoader
import cn.aufe.campus.ui.components.MetaText
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone
import cn.aufe.campus.ui.components.SectionHeader
import cn.aufe.campus.ui.components.SegmentedPills

/**
 * 第二课堂的四个「活动型」列表（v1.19.0）：
 * 活动大厅、我的活动、管理活动、劳动俱乐部。
 *
 * 四者共用一套列表骨架，差异只在顶部筛选条：
 * - 大厅：分类 chips + 搜索（接口的搜索参数叫 `key`，不是 `keyword`）
 * - 我的 / 我发起：进行中 / 待完结 / 已完结三段
 * - 劳动俱乐部：不是独立接口，而是「分类名带劳动的那一支」下的活动
 */
@Composable
fun ActivityListScreen(
    mode: ActivityMode,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    /** 仅「管理活动」用：进入某活动的报名审核 */
    onOpenApplies: ((id: String, title: String) -> Unit)? = null,
    vm: ActivityListViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(mode) { vm.start(mode) }

    val title = when (mode) {
        ActivityMode.HALL -> "活动大厅"
        ActivityMode.MINE -> "我的活动"
        ActivityMode.MANAGE -> "管理活动"
        ActivityMode.LABOR -> "劳动俱乐部"
    }
    val subtitle = when (mode) {
        ActivityMode.HALL -> "按分类浏览可报名活动"
        ActivityMode.MINE -> "报名与参与记录"
        ActivityMode.MANAGE -> "我发起的活动与审核"
        ActivityMode.LABOR -> state.laborName.ifBlank { "劳动学时与五大俱乐部" }
    }

    FeatureScaffold(title = title, subtitle = subtitle, onBack = onBack) { padding ->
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
            when (mode) {
                ActivityMode.HALL -> {
                    item(key = "search") {
                        SearchBar(hint = "搜索活动名称", onSubmit = vm::search)
                    }
                    item(key = "types") {
                        TypeChips(
                            types = state.types.map { it.id to it.name },
                            selected = state.typeId,
                            onSelect = { vm.selectType(it) }
                        )
                    }
                }

                ActivityMode.MINE, ActivityMode.MANAGE -> item(key = "progress") {
                    SegmentedPills(
                        options = listOf("进行中", "待完结", "已完结"),
                        selected = state.progress - 1,
                        onSelect = { vm.setProgress(it + 1) }
                    )
                }

                // 劳动教育的学分要求是硬规定（2 学分 / 36 学时），
                // 接口不返回这部分，所以写成固定说明卡，学生一眼能对上自己的进度
                ActivityMode.LABOR -> item(key = "laborCredit") { LaborCreditCard() }
            }

            when {
                state.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        GridPulseLoader()
                    }
                }

                state.error.isNotBlank() -> item(key = "error") {
                    ErrorBox(
                        message = state.error,
                        onRetry = { vm.refresh() },
                        height = 180.dp
                    )
                }

                state.items.isEmpty() && state.loaded -> item(key = "empty") {
                    EmptyBox(
                        text = when (mode) {
                            ActivityMode.HALL -> "这个分类下暂时没有可报名的活动"
                            ActivityMode.MANAGE -> "你还没有发起过活动"
                            ActivityMode.LABOR -> "劳动俱乐部暂时没有活动"
                            else -> "这里还没有活动记录"
                        },
                        height = 170.dp
                    )
                }

                else -> {
                    items(state.items, key = { it.id.ifBlank { it.title + it.startTime } }) { a ->
                        ActivityCard(
                            a = a,
                            onClick = { onOpenDetail(a.id) },
                            onManage = onOpenApplies?.let { cb -> { cb(a.id, a.title) } }
                        )
                    }
                    item(key = "footer") { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 通知公告
// ---------------------------------------------------------------------------

@Composable
fun NewsListScreen(
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    vm: NewsViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.start() }

    FeatureScaffold(
        title = "通知公告",
        subtitle = if (state.total > 0) "共 ${state.total} 条" else "学校发布的通知与操作手册",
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
                state.loading -> item { Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GridPulseLoader() } }
                state.error.isNotBlank() -> item { ErrorBox(state.error, { vm.refresh() }, 180.dp) }
                state.items.isEmpty() -> item { EmptyBox("暂无通知公告", 170.dp) }
                else -> {
                    items(state.items, key = { it.id.ifBlank { it.title } }) { n ->
                        NewsRow(n) { onOpenDetail(n.id) }
                    }
                    item { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }
}

@Composable
fun NewsDetailScreen(
    newsId: String,
    onBack: () -> Unit,
    vm: NewsViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(newsId) { vm.loadDetail(newsId) }
    val d = state.detail

    FeatureScaffold(
        title = "公告详情",
        subtitle = d?.typeName?.ifBlank { "通知公告" },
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
            when {
                state.detailLoading && d == null -> item {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { GridPulseLoader() }
                }

                state.detailError.isNotBlank() -> item {
                    ErrorBox(state.detailError, { vm.loadDetail(newsId, force = true) }, 200.dp)
                }

                d == null -> item { EmptyBox("公告不存在或已被删除", 200.dp) }

                else -> {
                    item {
                        ExpressiveCard(padding = PaddingValues(16.dp)) {
                            Text(
                                d.title.ifBlank { "未命名公告" },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 26.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text(
                                    d.addTime.take(16).ifBlank { "—" },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (d.addUserName.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        d.addUserName,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    item {
                        ExpressiveCard(padding = PaddingValues(16.dp)) {
                            Text(
                                d.plainContent.ifBlank { "（正文为空）" },
                                fontSize = 13.5.sp,
                                lineHeight = 23.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 获奖记录
// ---------------------------------------------------------------------------

@Composable
fun PrizeScreen(
    onBack: () -> Unit,
    vm: PrizeViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.start() }

    FeatureScaffold(
        title = "获奖记录",
        subtitle = "竞赛与荣誉",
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
                state.loading -> item { Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { GridPulseLoader() } }
                state.error.isNotBlank() -> item { ErrorBox(state.error, { vm.refresh() }, 180.dp) }
                state.items.isEmpty() -> item { EmptyBox("还没有获奖记录", 170.dp) }
                else -> {
                    items(state.items, key = { it.id.ifBlank { it.title + it.addTime } }) { p ->
                        PrizeCard(p)
                    }
                    item { ListFooter(state.hasMore, state.loadingMore) { vm.loadMore() } }
                }
            }
        }
    }
}

@Composable
private fun PrizeCard(p: SecondClassPrize) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.EmojiEvents, null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    p.title.ifBlank { "未命名奖项" },
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    if (p.levelName.isNotBlank()) Pill(p.levelName, PillTone.Brand)
                    if (p.typeName.isNotBlank()) {
                        Spacer(Modifier.width(5.dp))
                        Pill(p.typeName, PillTone.Neutral)
                    }
                    if (p.stateName.isNotBlank()) {
                        Spacer(Modifier.width(5.dp))
                        Pill(p.stateName, PillTone.Success)
                    }
                }
                Text(
                    p.date,
                    fontSize = 10.5.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 学分明细
// ---------------------------------------------------------------------------

@Composable
fun ScoreDetailScreen(
    onBack: () -> Unit,
    vm: ScoreDetailViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.start() }
    val report = state.report
    val groups = state.groups.ifEmpty { report?.groups.orEmpty() }

    FeatureScaffold(
        title = "学分明细",
        subtitle = "各模块认定情况",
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
            item {
                ExpressiveCard(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    padding = PaddingValues(16.dp)
                ) {
                    Text(
                        "第二课堂学分",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                        Text(
                            fmtScore(report?.displayScore ?: 0.0),
                            fontSize = 36.sp,
                            fontWeight = FontWeight(800),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            " 分",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            modifier = Modifier.padding(bottom = 7.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        if (report != null && report.official) {
                            Text(
                                "学校认定 ${fmtScore(report.totalScore)} 分",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                    if (report?.evaluationNote?.isNotBlank() == true) {
                        Text(
                            report.evaluationNote,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            when {
                state.loading -> item { Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { GridPulseLoader() } }
                state.error.isNotBlank() -> item { ErrorBox(state.error, { vm.load() }, 160.dp) }
                groups.isEmpty() -> item { EmptyBox("平台没有返回学分明细", 160.dp) }
                else -> {
                    item(key = "five") { SectionHeader(title = "五大类明细", subtitle = "按模块统计") }
                    items(groups, key = { it.groupName }) { g ->
                        GroupCard(g.groupName, g.totalScore, g.items)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCard(
    name: String,
    total: String,
    items: List<cn.aufe.campus.data.model.ScoreItem>
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name.ifBlank { "未命名模块" },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${fmtScore(total.toDoubleOrNull() ?: 0.0)} 分",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.primary
            )
        }
        if (items.isEmpty()) {
            Text(
                "该模块还没有认定记录",
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        } else {
            items.forEach { it ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 9.dp)
                ) {
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .size(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.outlineVariant)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            it.name.ifBlank { "未命名项目" },
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (it.award.isNotBlank()) {
                            Text(
                                it.award,
                                fontSize = 10.5.sp,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 1.dp)
                            )
                        }
                    }
                    Text(
                        fmtScore(it.score.toDoubleOrNull() ?: 0.0),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 共用小件
// ---------------------------------------------------------------------------

@Composable
internal fun TypeChips(
    types: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    if (types.isEmpty()) return
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        FilterChipLite("全部", selected == null) { onSelect(null) }
        types.forEach { (id, name) ->
            FilterChipLite(name, selected == id) { onSelect(id) }
        }
    }
}

@Composable
internal fun FilterChipLite(text: String, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) scheme.primary else scheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
internal fun ActivityCard(
    a: SecondClassActivity,
    onClick: () -> Unit,
    /** 管理活动时多一个「报名审核」入口；其余场景传 null */
    onManage: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(onClick = onClick, padding = PaddingValues(15.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    a.title.ifBlank { "未命名活动" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    lineHeight = 21.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(a.statusText, toneOf(a))
                    if (a.levelName.isNotBlank()) {
                        Spacer(Modifier.width(5.dp))
                        Pill(a.levelName, PillTone.Brand)
                    }
                    if (a.typeName.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            a.typeName,
                            fontSize = 10.5.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaText("${a.startShort} 起", Icons.Rounded.AccessTime)
                    if (a.clubName.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        MetaText(
                            a.clubName, Icons.Rounded.Groups,
                            Modifier.weight(1f, fill = false)
                        )
                    }
                }
                if (onManage != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.primaryContainer)
                            .clickable(onClick = onManage)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            "报名审核",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onPrimaryContainer
                        )
                        Icon(
                            Icons.Rounded.ChevronRight, null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            if (a.hours.isNotBlank()) {
                Spacer(Modifier.width(10.dp))
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.primaryContainer)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        a.hours,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer
                    )
                    Text("学时", fontSize = 9.sp, color = scheme.onPrimaryContainer.copy(alpha = 0.72f))
                }
            }
        }
    }
}

internal fun toneOf(a: SecondClassActivity): PillTone = when {
    a.finished -> PillTone.Neutral
    a.approved -> PillTone.Success
    else -> PillTone.Warning
}

@Composable
internal fun ListFooter(hasMore: Boolean, loadingMore: Boolean, onLoadMore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            loadingMore -> Text("正在加载…", fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
            hasMore -> TextButton(onClick = onLoadMore) {
                Text("加载更多", fontSize = 12.5.sp)
            }
            else -> Text("没有更多了", fontSize = 11.5.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
    }
}

/**
 * 轻量搜索框。
 *
 * 没有用 OutlinedTextField：它自带 56dp 高度和浮动标签，在这个已经排了
 * 分类 chips 的顶栏里会显得过重。输入法回车或点右侧放大镜才真正发请求，
 * 避免每敲一个字就打一次接口（学校的接口经不起这个）。
 */
@Composable
internal fun SearchBar(hint: String, onSubmit: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Search, null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(hint, fontSize = 12.5.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 12.5.sp, color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focus.clearFocus()
                    onSubmit(text.trim())
                }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (text.isNotBlank()) {
            Text(
                "搜索",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
                modifier = Modifier
                    .clickable {
                        focus.clearFocus()
                        onSubmit(text.trim())
                    }
                    .padding(start = 8.dp)
            )
        }
    }
}

/** 劳动教育学分要求（学校规定，非接口数据）：理论 1 学分 + 实践 1 学分 */
@Composable
private fun LaborCreditCard() {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(
        color = scheme.primary,
        padding = PaddingValues(16.dp)
    ) {
        Text(
            "劳动教育必修",
            fontSize = 12.sp,
            color = scheme.onPrimary.copy(alpha = 0.85f)
        )
        Text(
            "2 学分 · 不少于 36 学时",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = scheme.onPrimary,
            modifier = Modifier.padding(top = 2.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.padding(top = 12.dp)
        ) {
            LaborStat("理论", "≥18 学时 · 1 学分", Modifier.weight(1f))
            LaborStat("实践", "≥18 学时 · 1 学分", Modifier.weight(1f))
        }
        Text(
            "实践再细分：专业性劳动 ≥10 学时、日常生活劳动 ≥8 学时，服务性劳动按项目认定。",
            fontSize = 10.5.sp,
            lineHeight = 16.sp,
            color = scheme.onPrimary.copy(alpha = 0.78f),
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

@Composable
private fun LaborStat(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.onPrimary.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, fontSize = 10.5.sp, color = scheme.onPrimary.copy(alpha = 0.8f))
        Text(
            value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onPrimary,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
