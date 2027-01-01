package cn.aufe.campus.ui.select

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import cn.aufe.campus.ui.components.ScrollFade
import cn.aufe.campus.ui.components.SegmentedPills
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.local.SplitScreenPrefs
import cn.aufe.campus.data.model.SelectableCourse
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.ui.CampusViewModel
import cn.aufe.campus.ui.FeatureViewModel
import cn.aufe.campus.ui.coursequery.CourseQueryPane
import cn.aufe.campus.ui.plan.LocalPlanCourseSearch
import cn.aufe.campus.ui.plan.PlanPane
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.TagChip
import cn.aufe.campus.ui.theme.ColorSuccess
import kotlinx.coroutines.launch

/**
 * 四个标签页。v1.9.1 把「开课查询」接到最后 ——
 * 它和「自由选课」是两个不同的数据源（一个是"我能选什么"，一个是"全校开了什么"）。
 * 用户在「设置 → 界面自定义」里关掉后，这个标签页整个不出现。
 */
private val BASE_TABS = listOf("方案内选课", "自由选课", "已选课程")
private const val TAB_COURSE_QUERY = "开课查询"

/**
 * 选课中心入口（v1.28.0 增加横屏分屏）。
 *
 * 横屏且设置里打开「横屏分屏」时，左右各占一半：
 * 左半边照常选课 / 开课查询，右半边同步显示「我的培养方案」。
 * 竖屏或关掉开关时维持原来的单栏布局。
 */
@Composable
fun CourseSelectScreen(vm: CampusViewModel, fvm: FeatureViewModel) {
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val splitVersion by SplitScreenPrefs.version.collectAsState()
    val split = remember(splitVersion, landscape) {
        SplitScreenPrefs.shouldSplit(context, landscape)
    }
    val splitPane = remember(splitVersion) { SplitScreenPrefs.pane(context) }
    val queryOnRight = split && splitPane == SplitScreenPrefs.PANE_QUERY
    // tab 提升到这一层：横竖屏切换/进出分屏时仍停在原来的标签页
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // v1.28.8 搜索词 / 表头折叠也提到这一层：右侧开课查询点文字，要能直接填进来
    var selectKeyword by rememberSaveable { mutableStateOf("") }
    var headerCollapsed by rememberSaveable { mutableStateOf(false) }
    // 右半边已经是开课查询时，左边不再重复挂「开课查询」标签
    LaunchedEffect(queryOnRight) { if (queryOnRight && tab == 3) tab = 0 }

    // 开课查询详情里点课程号 / 课程名 / 教师：填入左侧「自由选课」的搜索框并筛出来
    val fillSelectSearch: (String) -> Unit = { text ->
        selectKeyword = text
        headerCollapsed = false
        tab = 1
    }
    // 我的培养方案里点课程名 / 课程号：填进左侧搜索框（左半屏正在选课列表就原地筛，否则回自由选课）
    val searchFromPlan: (String) -> Unit = { text ->
        selectKeyword = text
        headerCollapsed = false
        if (tab != 0 && tab != 1) tab = 1
    }

    // 分屏状态变化会重建两侧输入框：先收起键盘并清焦点，
    // 否则输入法还拿着 InputConnection 去请求光标位置会触发
    // IllegalStateException: LayoutCoordinate operations are only valid when isAttached is true
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(split, queryOnRight) {
        keyboard?.hide()
        focusManager.clearFocus(force = true)
    }
    // 右半屏在「开课查询 / 我的培养方案」间快速切换；用 saveable 容器保住两边各自的滚动位置等进度
    val paneStateHolder = rememberSaveableStateHolder()
    val switchSplitPane: () -> Unit = {
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        SplitScreenPrefs.setPane(
            context,
            if (queryOnRight) SplitScreenPrefs.PANE_PLAN else SplitScreenPrefs.PANE_QUERY
        )
    }

    if (split) {
        Row(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                CourseSelectContent(
                    vm = vm,
                    fvm = fvm,
                    compact = true,
                    tab = tab,
                    onTabChange = { tab = it },
                    queryOnRight = queryOnRight,
                    onFilterQuery = if (queryOnRight) { name, teacher ->
                        fvm.filterCourseQuery(name, teacher)
                    } else null,
                    keyword = selectKeyword,
                    onKeywordChange = { selectKeyword = it },
                    headerCollapsed = headerCollapsed,
                    onHeaderCollapsedChange = { headerCollapsed = it },
                    onFillSelectSearch = fillSelectSearch
                )
            }
            VerticalDivider(
                modifier = Modifier.fillMaxHeight(),
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (queryOnRight) {
                    // 用独立 key 保存右半屏状态：切走再切回来，滚动位置等进度不丢
                    paneStateHolder.SaveableStateProvider("split_right_query") {
                        Column(Modifier.fillMaxSize()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "开课查询",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "查全校这学期开了哪些课（只读）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = switchSplitPane) {
                                    Icon(
                                        Icons.Filled.SwapHoriz,
                                        contentDescription = "切换到我的培养方案",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                CourseQueryPane(
                                    vm = fvm,
                                    compact = true,
                                    onFillSelectSearch = fillSelectSearch
                                )
                            }
                        }
                    }
                } else {
                    paneStateHolder.SaveableStateProvider("split_right_plan") {
                        CompositionLocalProvider(LocalPlanCourseSearch provides searchFromPlan) {
                            PlanPane(
                                vm = vm,
                                modifier = Modifier.fillMaxSize(),
                                headerAction = {
                                    IconButton(onClick = switchSplitPane) {
                                        Icon(
                                            Icons.Filled.SwapHoriz,
                                            contentDescription = "切换到开课查询",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    } else {
        CourseSelectContent(
            vm = vm,
            fvm = fvm,
            compact = false,
            tab = tab,
            onTabChange = { tab = it },
            queryOnRight = false,
            onFilterQuery = null,
            keyword = selectKeyword,
            onKeywordChange = { selectKeyword = it },
            headerCollapsed = headerCollapsed,
            onHeaderCollapsedChange = { headerCollapsed = it },
            onFillSelectSearch = fillSelectSearch
        )
    }
}

@Composable
private fun CourseSelectContent(
    vm: CampusViewModel,
    fvm: FeatureViewModel,
    compact: Boolean,
    tab: Int,
    onTabChange: (Int) -> Unit,
    queryOnRight: Boolean = false,
    /** 分屏右半是开课查询时，点左侧课程名/教师名直接灌进右侧筛选（null 表示不启用） */
    onFilterQuery: ((courseName: String?, teacher: String?) -> Unit)? = null,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    headerCollapsed: Boolean,
    onHeaderCollapsedChange: (Boolean) -> Unit,
    /** 开课查询详情里点课程号/课程名/教师时，填进本页搜索框（null 表示不启用） */
    onFillSelectSearch: ((String) -> Unit)? = null
) {
    val state by vm.select.collectAsState()
    val cart by vm.cart.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    var confirming by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var resultTitle by remember { mutableStateOf("选课结果") }
    // v1.28.11：点击卡片查看详情 / 已选课程退课确认 / 教师评价弹窗
    var detailCourse by remember { mutableStateOf<SelectableCourse?>(null) }
    var dropTarget by remember { mutableStateOf<SelectedCourse?>(null) }
    // v1.32.0：已选课程 → 选课课程表查询（周课表 + 全部课程清单）
    var showSelectResult by rememberSaveable { mutableStateOf(false) }
    val teacherEval by fvm.teacherEval.collectAsState()

    LaunchedEffect(Unit) { vm.loadSelectData() }
    // 打开选课课程表查询弹窗时按需加载（已加载过不重复请求）
    LaunchedEffect(showSelectResult) { if (showSelectResult) vm.loadSelectResult() }

    val dealType = if (tab == 0) 2 else 5
    val pool = if (tab == 0) state.planCourses else state.freeCourses
    val filtered = if (keyword.isBlank()) pool
    else pool.filter {
        it.courseName.contains(keyword, true) || it.courseNo.contains(keyword, true) ||
            it.teacher.contains(keyword, true)
    }

    // 「开课查询」是否显示，由界面自定义控制
    val context = LocalContext.current
    val featureVersion by cn.aufe.campus.data.local.FeaturePrefs.version.collectAsState()
    val showQuery = remember(featureVersion) {
        cn.aufe.campus.data.local.FeaturePrefs.isVisible(
            context, cn.aufe.campus.data.local.FeaturePrefs.COURSE_QUERY
        )
    }
    val showQueryTab = showQuery && !queryOnRight
    val tabs = if (showQueryTab) BASE_TABS + TAB_COURSE_QUERY else BASE_TABS
    // 用户在开课查询页里把这个功能关掉时，tab 会越界，这里兜回第一页
    LaunchedEffect(showQueryTab, queryOnRight) { if (tab > tabs.lastIndex) onTabChange(0) }


    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        val subtitle = when {
            tab == 3 -> if (compact) "查全校开了哪些课（只读）" else "查全校这学期开了哪些课（只读）"
            state.notInPhase -> "当前为非选课阶段"
            else -> "共 ${pool.size} 门可选课程"
        }
        if (compact && headerCollapsed) {
            // 收起态：只剩一条细栏，点一下展开
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onHeaderCollapsedChange(false) }
                    .padding(start = 14.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "选课中心",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    tabs.getOrElse(tab.coerceIn(0, tabs.lastIndex)) { "" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = "展开表头",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            // 标题：分屏时压缩成一行（外层已处理状态栏），把空间让给列表
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (compact) 2.dp else 50.dp,
                        bottom = if (compact) 2.dp else 8.dp,
                        start = if (compact) 14.dp else 20.dp,
                        end = if (compact) 14.dp else 20.dp
                    )
            ) {
                if (compact) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "选课中心",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            Modifier
                                .size(28.dp)
                                .clickable { onHeaderCollapsedChange(true) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.ExpandLess,
                                contentDescription = "收起表头",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else {
                    Column {
                        Text(
                            "选课中心",
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 标签切换：TabRow 换成胶囊分段。TabRow 底下那条 1dp 分割线
            // 在浅色底上很脏，而且四个标签太宽时会被压成一条缝。
            SegmentedPills(
                options = tabs,
                selected = tab.coerceIn(0, tabs.lastIndex),
                onSelect = { onTabChange(it) },
                modifier = Modifier.padding(horizontal = if (compact) 12.dp else 16.dp, vertical = 4.dp)
            )
        }

        when (tab) {
            3 -> CourseQueryPane(vm = fvm, compact = compact, onFillSelectSearch = onFillSelectSearch)
            0, 1 -> {
                // 搜索栏
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = keyword,
                        onValueChange = onKeywordChange,
                        placeholder = { Text("课程名称 / 课程号 / 教师", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(19.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                when {
                    state.loading && pool.isEmpty() -> LoadingBox("正在获取选课列表…", 240.dp)
                    state.error.isNotBlank() && pool.isEmpty() ->
                        ErrorBox(state.error, { vm.loadSelectData(force = true) }, 240.dp)
                    filtered.isEmpty() && state.notInPhase ->
                        EmptyBox("当前为非选课阶段\n可选课程列表暂未开放", 220.dp)
                    filtered.isEmpty() ->
                        EmptyBox("没有匹配的课程", 220.dp)
                    else -> {
                        val listState = rememberLazyListState()
                        // 搜索词变了（含从开课查询详情填入）就回到列表顶部看结果
                        LaunchedEffect(keyword) { listState.scrollToItem(0) }
                        FadedLazyList(
                            PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp),
                            10.dp,
                            state = listState
                        ) {
                        items(filtered, key = { it.selectKey }) { c ->
                            val check = checkSelectable(c, state.selected)
                            val filter = onFilterQuery
                            // 分屏右侧是开课查询时点教师名 → 填右侧筛选；其余情况（竖屏 / 右半是培养方案）→ 看教师评价
                            val teacherClick: (() -> Unit)? = if (c.teacher.isBlank()) null
                            else if (filter != null) ({ filter(null, c.teacher) })
                            else ({ fvm.openTeacherEval(c.teacher) })
                            SelectableCourseCard(
                                course = c,
                                checked = c.selectKey in cart,
                                check = check,
                                onToggle = { vm.toggleCart(c.selectKey) },
                                onCourseNameClick = onFilterQuery?.let { f -> { f(c.courseName, null) } },
                                onTeacherClick = teacherClick,
                                onCardClick = { detailCourse = c }
                            )
                        }
                        }
                    }
                }
            }
            else -> {
                // 已选课程（v1.32.0：顶部固定「选课课程表查询」入口，空列表时也能点开）
                Column(Modifier.fillMaxSize()) {
                    SelectResultEntryCard(
                        summary = selectResultSummary(state),
                        loading = state.resultLoading,
                        onClick = { showSelectResult = true },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        when {
                            state.loading && state.selected.isEmpty() -> LoadingBox("正在获取已选课程…", 240.dp)
                            state.selected.isEmpty() -> EmptyBox("暂无已选课程", 220.dp)
                            else -> FadedLazyList(
                                PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                                10.dp
                            ) {
                                items(state.selected, key = { it.courseNo + it.classSeq + it.courseName }) { c ->
                                    val filter = onFilterQuery
                                    val teacherClick: (() -> Unit)? = if (c.teacher.isBlank()) null
                                    else if (filter != null) ({ filter(null, c.teacher) })
                                    else ({ fvm.openTeacherEval(c.teacher) })
                                    SelectedCourseCard(
                                        course = c,
                                        onCourseNameClick = onFilterQuery?.let { f -> { f(c.courseName, null) } },
                                        onTeacherClick = teacherClick,
                                        onDrop = if (c.courseNo.isNotBlank() && c.classSeq.isNotBlank()) {
                                            { dropTarget = c }
                                        } else null,
                                        dropping = state.dropping
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 底部提交栏 ----------
    if (cart.isNotEmpty() && tab != 2 && tab != 3) {
        if (compact) {
            // v1.28.7 分屏（左半屏）下不再挂整条悬浮栏，缩成右下角一个圆圈，
            // 带已选数量角标，点一下照常弹「确认提交」。
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(52.dp)
                        .clickable(enabled = !state.submitting) { confirming = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                Icons.Filled.Send,
                                contentDescription = "提交选课（已选 ${cart.size} 门）",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-4).dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (cart.size > 99) "99+" else "${cart.size}",
                        color = MaterialTheme.colorScheme.onError,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "已选 ${cart.size} 门",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.width(14.dp))
                    Button(
                        onClick = { confirming = true },
                        enabled = !state.submitting,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (state.submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Filled.Send, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("提交选课")
                    }
                }
            }
        }
        }
    }

    // ---------- 确认弹窗 ----------
    if (confirming) {
        val names = pool.filter { it.selectKey in cart }.map { it.courseName }
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("确认提交选课") },
            text = {
                Column {
                    Text("即将提交以下课程：")
                    Spacer(Modifier.height(8.dp))
                    names.forEach {
                        Text("· $it", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "提交后如需退课，请在教务系统规定时间内操作。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    resultTitle = "选课结果"
                    vm.submitSelection(dealType) { r -> resultText = r }
                }) { Text("确认提交") }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("取消") }
            }
        )
    }

    // ---------- 结果弹窗 ----------
    resultText?.let { r ->
        AlertDialog(
            onDismissRequest = { resultText = null },
            title = { Text(resultTitle) },
            text = { Text(r) },
            confirmButton = {
                TextButton(onClick = { resultText = null }) { Text("知道了") }
            }
        )
    }

    // ---------- 课程详情底部弹窗（v1.28.11） ----------
    detailCourse?.let { c ->
        SelectableCourseDetailSheet(
            course = c,
            check = checkSelectable(c, state.selected),
            checked = c.selectKey in cart,
            onToggle = { vm.toggleCart(c.selectKey) },
            onDismiss = { detailCourse = null },
            onTeacherEval = {
                if (c.teacher.isNotBlank()) fvm.openTeacherEval(c.teacher)
            }
        )
    }

    // ---------- 退课确认弹窗（v1.28.11） ----------
    dropTarget?.let { c ->
        AlertDialog(
            onDismissRequest = { if (!state.dropping) dropTarget = null },
            title = { Text("确认退课") },
            text = {
                Text(
                    "确定要退掉《${c.courseName.ifBlank { c.courseNo }}》吗？\n" +
                        "退课会提交到教务退课接口，成功后该课程将从已选课程中移除。"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.dropping,
                    onClick = {
                        val target = c
                        dropTarget = null
                        resultTitle = "退课结果"
                        vm.dropSelection(target) { r -> resultText = r }
                    }
                ) { Text("确认退课", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(enabled = !state.dropping, onClick = { dropTarget = null }) { Text("取消") }
            }
        )
    }

    // ---------- 选课课程表查询弹窗（v1.32.0） ----------
    if (showSelectResult) {
        SelectResultSheet(
            loading = state.resultLoading,
            error = state.resultError,
            result = state.selectResult,
            onRetry = { vm.loadSelectResult(force = true) },
            onDismiss = { showSelectResult = false },
            onTeacherEval = { fvm.openTeacherEval(it) }
        )
    }

    // ---------- 教师评价弹窗（v1.28.11） ----------
    // 开课查询页（tab==3）已自带同一弹窗（分屏右半屏也要能弹），这里跳过避免同时挂两层
    if (tab != 3) {
        TeacherEvalDialog(
            state = teacherEval,
            onDismiss = { fvm.closeTeacherEval() },
            onRetry = { fvm.openTeacherEval(teacherEval.name) }
        )
    }
    }
}

/** 已选课程入口副标题：已取到选课结果时展示门数/学分，否则返回空串由卡片展示默认文案 */
private fun selectResultSummary(state: CampusViewModel.SelectState): String {
    val r = state.selectResult ?: return ""
    return buildString {
        append("已选 ${r.courseCount} 门")
        if (r.allUnits > 0) append(" · ${formatCredit(r.allUnits)} 学分")
        append(" · 周课表 + 全部课程清单")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectableCourseCard(
    course: SelectableCourse,
    checked: Boolean,
    check: SelectCheck,
    onToggle: () -> Unit,
    onCourseNameClick: (() -> Unit)? = null,
    onTeacherClick: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null
) {
    val statusColor = when {
        check.isSelected -> MaterialTheme.colorScheme.primary
        check.hasConflict || check.isFull -> MaterialTheme.colorScheme.error
        else -> ColorSuccess
    }
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onCardClick != null) Modifier.clickable { onCardClick() } else Modifier)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            IconButton(onClick = onToggle, modifier = Modifier.size(28.dp)) {
                Icon(
                    if (checked) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = if (checked) "取消选择" else "选择课程",
                    tint = if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                // 标题 + 学分
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        course.courseName.ifBlank { "未命名课程" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (onCourseNameClick != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (onCourseNameClick != null) {
                                    Modifier.clickable { onCourseNameClick() }
                                } else Modifier
                            )
                    )
                    TagChip("${formatCredit(course.credit)}学分")
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "课程号 ${course.courseNo} · 课序号 ${course.classSeq}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // 授课教师（竖屏点姓名看教师评价；分屏右侧开课查询时点姓名筛选）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Person, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.width(4.dp))
                    if (onTeacherClick != null && course.teacher.isNotBlank()) {
                        Text(
                            course.teacher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { onTeacherClick() }
                        )
                    } else {
                        Text(
                            course.teacher.ifBlank { "教师待定" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (course.dept.isNotBlank()) {
                        Text(
                            (if (course.teacher.isBlank()) "" else " · ") + course.dept,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // 上课时间地点（每个时间段一行）
                if (course.slots.isNotEmpty()) {
                    course.slots.forEachIndexed { idx, s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (idx == 0) {
                                Icon(
                                    Icons.Filled.LocationOn,
                                    null,
                                    Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                                Spacer(Modifier.width(4.dp))
                            } else {
                                Spacer(Modifier.width(17.dp))
                            }
                            Text(
                                slotLine(s),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                // 标签：状态 / 余量 / 课程类别 / 性质 / 考核
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TagChip(
                        check.statusLabel,
                        color = statusColor,
                        filled = check.isSelected || check.hasConflict || check.isFull
                    )
                    // v1.28.12：主状态已是「已满」时不再重复显示余量徽章，避免出现两个「已满」
                    remainingBadge(course, suppressFull = check.statusLabel == "已满")?.let { badge ->
                        TagChip(
                            badge.text,
                            color = if (badge.isWarn) MaterialTheme.colorScheme.error else ColorSuccess,
                            filled = badge.isWarn
                        )
                    }
                    if (course.category.isNotBlank()) TagChip(course.category)
                    if (course.courseProperty.isNotBlank()) {
                        TagChip(course.courseProperty, MaterialTheme.colorScheme.secondary)
                    }
                    if (course.examType.isNotBlank()) TagChip(course.examType, MaterialTheme.colorScheme.tertiary)
                }
                // 容量 / 已选 / 选课模式 / 面向班级 / 学时
                val extraParts = listOfNotNull(
                    course.capacity.takeIf { it > 0 }?.let { "容量 $it 人" },
                    course.selectedCount.takeIf { it > 0 }?.let { "已选 $it 人" },
                    course.hours.takeIf { it.isNotBlank() }?.let { "${it} 学时" },
                    course.selectMode.takeIf { it.isNotBlank() },
                    course.targetClass.takeIf { it.isNotBlank() }?.let { "面向 $it" }
                )
                if (extraParts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        extraParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // 课程备注 / 限制说明 / 选课限制（已清理重复分号）
                val rules = ruleItems(course)
                rules.forEach { (label, text) ->
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "$label：$text",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // 与已选课程冲突明细（v1.28.12：明确标题，逐条列出与哪门课、哪个时段冲突）
                if (check.conflictTexts.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "与已选课程冲突",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                    check.conflictTexts.forEach { msg ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "· $msg",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "点击卡片查看详情",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedCourseCard(
    course: SelectedCourse,
    onCourseNameClick: (() -> Unit)? = null,
    onTeacherClick: (() -> Unit)? = null,
    onDrop: (() -> Unit)? = null,
    dropping: Boolean = false
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.courseName.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (onCourseNameClick != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (onCourseNameClick != null) {
                                Modifier.clickable { onCourseNameClick() }
                            } else Modifier
                        )
                )
                TagChip("${formatCredit(course.credit)}学分")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "课程号 ${course.courseNo} · 课序号 ${course.classSeq}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (course.teacher.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Person, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.width(4.dp))
                    if (onTeacherClick != null) {
                        Text(
                            course.teacher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { onTeacherClick() }
                        )
                    } else {
                        Text(
                            course.teacher,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (course.slots.isNotEmpty()) {
                course.slots.forEachIndexed { idx, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (idx == 0) {
                            Icon(
                                Icons.Filled.LocationOn,
                                null,
                                Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                            Spacer(Modifier.width(4.dp))
                        } else {
                            Spacer(Modifier.width(17.dp))
                        }
                        Text(
                            slotLine(s),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (course.selectStatus.isNotBlank()) {
                    TagChip(course.selectStatus, MaterialTheme.colorScheme.secondary)
                }
                if (course.category.isNotBlank()) TagChip(course.category)
                if (course.examType.isNotBlank()) TagChip(course.examType)
                if (course.studyMode.isNotBlank()) TagChip("修读 ${course.studyMode}")
                if (course.termCode.isNotBlank()) TagChip(course.termCode)
            }
            if (onDrop != null) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(
                        onClick = onDrop,
                        enabled = !dropping,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        if (dropping) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("退课")
                    }
                }
            }
        }
    }
}

/**
 * 带两端虚化的懒加载列表。
 * 选课页两个 tab 的列表共用这一个壳，省得每处都写一遍 state + ScrollFade。
 */
@Composable
private fun FadedLazyList(
    contentPadding: PaddingValues,
    spacing: Dp,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit
) {
    ScrollFade(state = state, modifier = Modifier.fillMaxWidth()) {
        LazyColumn(
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content
        )
    }
}
