package cn.aufe.campus.ui.plan

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.model.PlanCourse
import cn.aufe.campus.data.model.PlanCourseStatus
import cn.aufe.campus.data.model.PlanGroup
import cn.aufe.campus.data.model.PlanOverview
import cn.aufe.campus.ui.CampusViewModel
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.StatItem
import cn.aufe.campus.ui.components.TagChip
import cn.aufe.campus.ui.theme.ColorSuccess
import cn.aufe.campus.ui.theme.ColorWarning
import cn.aufe.campus.util.AppLog
import kotlin.math.roundToInt

/**
 * 我的培养方案。
 *
 * ## v1.8.2 收纳
 *
 * 培养方案的课组往往有七八层，一屏塞满之后想找某个模块得滑很久。
 * 这里给每个课组卡片加了折叠：点标题栏收起/展开，选择会存到本地，
 * 下次进来保持原样。
 *
 * 折叠状态用**路径字符串**做 key（`0:通识必修/2:数学与自然科学`），
 * 而不是课组名——同名课组（比如好几个"选修课"）不会互相干扰。
 * 路径里带上同级序号，所以即使某个课组被删掉，其它课组的折叠状态也不会串。
 *
 * ## v1.27.1 细化到课程
 *
 * 以前只到课组就停了，学生看不到"这个模块具体要修哪几门、哪门还没修"。
 * 现在和 LoveACE 对齐：
 * - 每个课组给三组数字：最低学分 / 已通过学分 / 完成百分比
 * - 已修 / 已过 / 必修缺修 三个门数标签
 * - 展开后按课程逐个列出，带课程代码、学分、成绩与状态（已通过 / 未通过 / 未修读）
 */
@Composable
fun PlanScreen(vm: CampusViewModel, onBack: () -> Unit) {
    PlanHost(vm = vm, onBack = onBack, embedded = false)
}

/**
 * 嵌入式「我的培养方案」（v1.28.0）。
 *
 * 选课中心横屏分屏时放在右半边：没有返回箭头和整页 Scaffold，
 * 只保留紧凑标题栏 + 收藏/展开按钮，列表高度自适应剩余空间。
 */
@Composable
fun PlanPane(
    vm: CampusViewModel,
    modifier: Modifier = Modifier,
    /** 标题栏右侧额外操作（分屏时放「切换右半屏内容」按钮） */
    headerAction: (@Composable () -> Unit)? = null
) {
    PlanHost(vm = vm, onBack = null, embedded = true, modifier = modifier, headerAction = headerAction)
}

/**
 * 嵌入式分屏时由外层提供：点培养方案里的课程名 / 课程号，把文本交给选课中心的搜索框。
 * 非嵌入式整页（默认 null）时文字不可点。
 */
val LocalPlanCourseSearch = staticCompositionLocalOf<((String) -> Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanHost(
    vm: CampusViewModel,
    onBack: (() -> Unit)?,
    embedded: Boolean,
    modifier: Modifier = Modifier,
    headerAction: (@Composable () -> Unit)? = null
) {
    val state by vm.plan.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { vm.loadPlan() }

    var collapsed by remember { mutableStateOf(PlanFoldPrefs.load(context)) }

    fun persist(next: Set<String>) {
        collapsed = next
        PlanFoldPrefs.save(context, next)
    }

    val collapseAll: () -> Unit = {
        persist(collectAllPaths(state.groups))
        AppLog.i("Plan", "全部收起")
    }
    val expandAll: () -> Unit = {
        persist(emptySet())
        AppLog.i("Plan", "全部展开")
    }

    @Composable
    fun Body(modifier: Modifier) {
        Box(modifier) {
            when {
                state.loading && state.overview == null -> LoadingBox("正在获取培养方案…", 260.dp)
                state.error.isNotBlank() && state.overview == null ->
                    ErrorBox(state.error, { vm.loadPlan(force = true) }, 260.dp)
                else -> PlanContent(
                    overview = state.overview,
                    groups = state.groups,
                    collapsed = collapsed,
                    onToggle = { path ->
                        persist(
                            if (path in collapsed) collapsed - path else collapsed + path
                        )
                    }
                )
            }
        }
    }

    if (embedded) {
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "我的培养方案",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "对照培养方案看还缺哪些课",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = collapseAll) {
                    Icon(Icons.Filled.UnfoldLess, "全部收起")
                }
                IconButton(onClick = expandAll) {
                    Icon(Icons.Filled.UnfoldMore, "全部展开")
                }
                headerAction?.invoke()
            }
            Body(Modifier.weight(1f).fillMaxWidth())
        }
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("我的培养方案") },
                    navigationIcon = {
                        IconButton(onClick = { onBack?.invoke() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        IconButton(onClick = collapseAll) {
                            Icon(Icons.Filled.UnfoldLess, "全部收起")
                        }
                        IconButton(onClick = expandAll) {
                            Icon(Icons.Filled.UnfoldMore, "全部展开")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        ) { padding ->
            Body(Modifier.fillMaxWidth().padding(padding))
        }
    }
}

@Composable
private fun PlanContent(
    overview: PlanOverview?,
    groups: List<PlanGroup>,
    collapsed: Set<String>,
    onToggle: (String) -> Unit
) {
    FadeLazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (overview != null) {
            item { OverviewCard(overview, groups) }
        }

        if (groups.isEmpty()) {
            item { EmptyBox("暂无培养方案数据", 200.dp) }
        } else {
            items(groups.size) { index ->
                GroupNode(
                    group = groups[index],
                    depth = 0,
                    path = "$index:${groups[index].name}",
                    collapsed = collapsed,
                    onToggle = onToggle
                )
            }
        }
    }
}

@Composable
private fun OverviewCard(overview: PlanOverview, groups: List<PlanGroup>) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.AccountTree, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    overview.planName.ifBlank { "培养方案" },
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                StatItem("${overview.totalCourses}", "总门数", Modifier.weight(1f))
                StatItem(fmt(overview.totalCredits), "总学分", Modifier.weight(1f))
                StatItem(fmt(overview.totalHours), "总课时", Modifier.weight(1f))
            }
            // 根模块的统计已经包含子课组，直接相加就是全案口径
            val missing = groups.sumOf { it.requiredMissing }
            val passed = groups.sumOf { it.passedCredit }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已通过 ${fmt(passed)} 学分",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (passed >= overview.totalCredits && overview.totalCredits > 0) ColorSuccess
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (missing > 0) "必修缺修 $missing 门" else "必修已修满",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (missing > 0) ColorWarning else ColorSuccess,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun GroupNode(
    group: PlanGroup,
    depth: Int,
    path: String,
    collapsed: Set<String>,
    onToggle: (String) -> Unit
) {
    val indent = (depth * 10).dp
    val hasChildren = group.children.isNotEmpty()
    val hasCourses = group.courses.isNotEmpty()
    val expandable = hasChildren || hasCourses
    val isCollapsed = path in collapsed

    val accent = when (depth) {
        0 -> MaterialTheme.colorScheme.primary
        1 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.tertiary
    }

    Column(Modifier.padding(start = indent)) {
        Card(
            shape = RoundedCornerShape(if (depth == 0) 18.dp else 14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (depth == 0) MaterialTheme.colorScheme.surfaceContainerLow
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .then(if (expandable) Modifier.clickable { onToggle(path) } else Modifier)
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                // ---------- 标题行：图标 + 名称 + 学分 + 箭头 ----------
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (depth == 0) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .background(accent.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AccountTree, null,
                                tint = accent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        group.name.ifBlank { "未命名课组" },
                        style = if (depth == 0) MaterialTheme.typography.titleMedium
                        else MaterialTheme.typography.bodyLarge,
                        fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (group.minCredit > 0) {
                        Text(
                            "${fmt(group.passedCredit)}/${fmt(group.minCredit)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = accent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (expandable) {
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = if (isCollapsed) Icons.Filled.ExpandMore
                            else Icons.Filled.ExpandLess,
                            contentDescription = if (isCollapsed) "展开" else "收起",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // ---------- 学分进度 ----------
                if (group.minCredit > 0) {
                    Spacer(Modifier.height(9.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "最低 ${fmt(group.minCredit)} 学分 · 已过 ${fmt(group.passedCredit)} 学分",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${(group.progress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (group.progress >= 1f) ColorSuccess else accent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { group.progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                        color = when {
                            group.progress >= 1f -> ColorSuccess
                            group.progress >= 0.6f -> accent
                            else -> ColorWarning
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }

                // ---------- 门数标签 ----------
                Spacer(Modifier.height(9.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TagChip("已修 ${group.takenCourses} 门", MaterialTheme.colorScheme.onSurfaceVariant)
                    TagChip("已过 ${group.passedCourses} 门", ColorSuccess)
                    if (group.requiredMissing > 0) {
                        TagChip("必修缺修 ${group.requiredMissing} 门", ColorWarning)
                    } else {
                        TagChip("未及格 ${group.failedCourses} 门", MaterialTheme.colorScheme.outline)
                    }
                }

                // 收起时给一句摘要，否则用户看不出里面还有东西
                if (expandable && isCollapsed) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        buildString {
                            if (hasChildren) append("已收起 ${group.children.size} 个下级课组")
                            if (hasChildren && hasCourses) append(" · ")
                            if (hasCourses) append("${group.courses.size} 门课程")
                            append(" · 点此展开")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expandable && !isCollapsed,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column {
                group.children.forEachIndexed { i, child ->
                    GroupNode(
                        group = child,
                        depth = depth + 1,
                        path = "$path/${i}:${child.name}",
                        collapsed = collapsed,
                        onToggle = onToggle
                    )
                }
                if (hasCourses) {
                    CourseList(group.courses)
                }
            }
        }
    }
}

/** 一个课组下挂的课程清单：状态点 + 课程名 + 代码/学分 + 右侧状态 */
@Composable
private fun CourseList(courses: List<PlanCourse>) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, bottom = 8.dp)
    ) {
        Column {
            courses.forEachIndexed { i, course ->
                if (i > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
                CourseRow(course)
            }
        }
    }
}

@Composable
private fun CourseRow(course: PlanCourse) {
    val onSearch = LocalPlanCourseSearch.current
    val canClickName = onSearch != null && course.name.isNotBlank()
    val canClickCode = onSearch != null && course.code.isNotBlank()
    val (statusIcon, statusColor) = when (course.status) {
        PlanCourseStatus.PASSED -> Icons.Filled.CheckCircle to ColorSuccess
        PlanCourseStatus.FAILED -> Icons.Filled.Cancel to MaterialTheme.colorScheme.error
        PlanCourseStatus.NOT_TAKEN -> Icons.Filled.RadioButtonUnchecked to MaterialTheme.colorScheme.outlineVariant
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                course.name.ifBlank { "未命名课程" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (canClickName) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(
                    if (canClickName) Modifier.clickable { onSearch?.invoke(course.name.trim()) }
                    else Modifier
                )
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (course.code.isNotBlank()) {
                    Text(
                        course.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canClickCode) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.then(
                            if (canClickCode) Modifier.clickable { onSearch?.invoke(course.code.trim()) }
                            else Modifier
                        )
                    )
                }
                if (course.credits > 0) {
                    if (course.code.isNotBlank()) {
                        Text(
                            " · ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Text(
                        "${fmt(course.credits)} 学分",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                course.statusText,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
                fontWeight = FontWeight.Medium
            )
            if (course.score.isNotBlank()) {
                Text(
                    "${course.score} 分",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 收集所有"有子节点"的课组路径，供「全部收起」使用 */
private fun collectAllPaths(groups: List<PlanGroup>): Set<String> {
    val out = mutableSetOf<String>()
    fun walk(list: List<PlanGroup>, prefix: String) {
        list.forEachIndexed { i, g ->
            val path = if (prefix.isEmpty()) "$i:${g.name}" else "$prefix/$i:${g.name}"
            if (g.children.isNotEmpty() || g.courses.isNotEmpty()) {
                out.add(path)
                walk(g.children, path)
            }
        }
    }
    walk(groups, "")
    return out
}

private fun fmt(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString()
    else String.format(java.util.Locale.CHINA, "%.1f", v)

/** 折叠状态持久化：只存被收起的路径，默认（空集）即全部展开 */
internal object PlanFoldPrefs {
    private const val PREFS = "aufe_plan_fold"
    private const val KEY = "collapsed_paths"

    fun load(context: Context): Set<String> = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    fun save(context: Context, paths: Set<String>) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY, paths).apply()
        }
    }
}
