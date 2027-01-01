package cn.aufe.campus.ui.select

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.model.SelectResult
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.SegmentedPills
import cn.aufe.campus.ui.components.TagChip
import cn.aufe.campus.ui.theme.ColorSuccess
import cn.aufe.campus.util.ScheduleUtils

/** 课程块配色（与课表页同款思路：按课程名哈希取色） */
private val RESULT_COLORS = listOf(
    Color(0xFF1A5FB4), Color(0xFF00897B), Color(0xFF8E24AA), Color(0xFFE64A19),
    Color(0xFF3949AB), Color(0xFFC2185B), Color(0xFF00796B), Color(0xFF5D4037),
    Color(0xFF0288D1), Color(0xFF689F38)
)

private fun resultColorOf(courseName: String): Color {
    val h = courseName.hashCode()
    val idx = (if (h < 0) -h else h) % RESULT_COLORS.size
    return RESULT_COLORS[idx]
}

/**
 * 已选课程入口卡片（v1.32.0）：点开看教务「选课结果」——
 * 已安排课程的周课表 + 按培养方案分组的全部课程清单。
 */
@Composable
fun SelectResultEntryCard(
    summary: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "选课课程表查询",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (summary.isNotBlank()) summary
                    else if (loading) "正在获取选课结果…"
                    else "周课表 + 全部课程清单（教务选课结果）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "查看",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * 选课课程表查询弹窗（v1.32.0）。
 *
 * 数据来自教务「选课结果」页（`courseSelectResult/index`）背后的
 * `thisSemesterCurriculum/callback`：
 * - 周课表：周一~周日 × 第 1~11 节，所有已安排时间的课程
 * - 课程清单：按培养方案分组，含选课状态（置入/选中/拟选/抽中）、教师、时间地点
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectResultSheet(
    loading: Boolean,
    error: String,
    result: SelectResult?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onTeacherEval: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    var page by rememberSaveable { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<SelectedCourse?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(screenHeight * 0.9f)
                .padding(horizontal = 14.dp)
        ) {
            // 标题栏
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "选课课程表查询",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val sub = result?.let { r ->
                        val plan = r.groups.firstOrNull()?.programPlanName.orEmpty()
                        buildString {
                            if (plan.isNotBlank()) append(plan).append(" · ")
                            append("${r.courseCount} 门")
                            if (r.allUnits > 0) append(" · ${formatCredit(r.allUnits)} 学分")
                        }
                    }.orEmpty()
                    Text(
                        sub.ifBlank { "已选课程周课表与全部课程清单" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRetry, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新选课结果")
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭")
                }
            }
            Spacer(Modifier.height(6.dp))
            SegmentedPills(
                options = listOf("周课表", "课程清单"),
                selected = page,
                onSelect = { page = it }
            )
            Spacer(Modifier.height(8.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    result == null && loading ->
                        LoadingBox("正在获取选课结果…", 220.dp)
                    result == null && error.isNotBlank() ->
                        ErrorBox(error, onRetry = onRetry, height = 220.dp)
                    result == null ->
                        EmptyBox("暂无选课结果", 220.dp)
                    page == 0 -> ResultWeekPane(courses = result.courses) { detail = it }
                    else -> ResultListPane(result = result) { detail = it }
                }
            }
        }
    }

    detail?.let { c ->
        ResultCourseDialog(
            course = c,
            onDismiss = { detail = null },
            onTeacherEval = {
                detail = null
                if (c.teacher.isNotBlank()) onTeacherEval(c.teacher)
            }
        )
    }
}

// ---------- 周课表 ----------

@Composable
private fun ResultWeekPane(courses: List<SelectedCourse>, onCourseClick: (SelectedCourse) -> Unit) {
    val withTime = remember(courses) { courses.filter { it.slots.isNotEmpty() } }
    if (withTime.isEmpty()) {
        EmptyBox("暂无已安排时间的课程\n未排时间的课程请在「课程清单」查看", 220.dp)
        return
    }
    ResultWeekGrid(withTime, onCourseClick)
}

/**
 * 静态周课表网格：7 天 × 11 节，展示所有已安排时间的课程（不做周次过滤，
 * 对齐教务选课结果页的「已安排的课程」课表）。列宽不足时横向滚动。
 */
@Composable
private fun ResultWeekGrid(courses: List<SelectedCourse>, onCourseClick: (SelectedCourse) -> Unit) {
    val rows = ScheduleUtils.MAX_SESSION
    val occupancy = remember(courses) {
        val map = HashMap<Pair<Int, Int>, SelectedCourse>()
        courses.forEach { c ->
            c.slots.forEach { s ->
                if (s.day !in 1..7 || s.startSession !in 1..rows) return@forEach
                val span = s.sessionCount.coerceIn(1, rows - s.startSession + 1)
                for (k in 0 until span) map[s.day to (s.startSession + k)] = c
            }
        }
        map
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cellW = ((maxWidth - 44.dp) / 7).coerceAtLeast(42.dp)
        val totalW = 44.dp + cellW * 7
        Box(
            Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState())
        ) {
            Column(
                Modifier
                    .width(totalW)
                    .verticalScroll(rememberScrollState())
            ) {
                // 表头
                Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(44.dp))
                    for (d in 1..7) {
                        Box(Modifier.width(cellW), contentAlignment = Alignment.Center) {
                            Text(
                                "周" + "一二三四五六日"[d - 1],
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                for (s in 1..rows) {
                    Row(Modifier.height(56.dp)) {
                        Column(
                            Modifier.width(44.dp).fillMaxHeight(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "第${s}节",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ScheduleUtils.sessionTime(s)?.let {
                                Text(
                                    it.first,
                                    fontSize = 7.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        for (d in 1..7) {
                            val course = occupancy[d to s]
                            Box(
                                Modifier
                                    .width(cellW)
                                    .height(56.dp)
                                    .padding(1.dp)
                            ) {
                                if (course != null) {
                                    val isStart = course.slots.any { it.day == d && it.startSession == s }
                                    val color = resultColorOf(course.courseName)
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(
                                                if (isStart) color else color.copy(alpha = 0.22f),
                                                RoundedCornerShape(5.dp)
                                            )
                                            .clickable { onCourseClick(course) }
                                            .padding(3.dp)
                                    ) {
                                        if (isStart) {
                                            val slot = course.slots.firstOrNull {
                                                it.day == d && it.startSession == s
                                            }
                                            Column {
                                                Text(
                                                    course.courseName,
                                                    fontSize = 9.sp,
                                                    lineHeight = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val room = slot?.let {
                                                    listOf(it.building, it.room)
                                                        .filter { v -> v.isNotBlank() }
                                                        .joinToString(" ")
                                                }.orEmpty()
                                                if (room.isNotBlank()) {
                                                    Spacer(Modifier.height(1.dp))
                                                    Text(
                                                        "@$room",
                                                        fontSize = 7.sp,
                                                        lineHeight = 9.sp,
                                                        color = Color.White.copy(alpha = 0.88f),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                                RoundedCornerShape(5.dp)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- 课程清单 ----------

@Composable
private fun ResultListPane(result: SelectResult, onCourseClick: (SelectedCourse) -> Unit) {
    val groups = remember(result) {
        result.groups.filter { it.courses.isNotEmpty() }
    }
    if (result.courses.isEmpty() && groups.isEmpty()) {
        EmptyBox("暂无已选课程", 220.dp)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (groups.isNotEmpty()) {
            groups.forEachIndexed { gi, g ->
                item(key = "group_${g.programPlanCode}_$gi") {
                    Column(Modifier.padding(top = if (gi == 0) 0.dp else 8.dp)) {
                        Text(
                            g.programPlanName.ifBlank { "培养方案" },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "全部课程清单 · ${g.courses.size} 门" +
                                if (g.totalUnits > 0) " · 总学分 ${formatCredit(g.totalUnits)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(g.courses, key = { "g${gi}_" + it.courseNo + "@" + it.classSeq + "@" + it.courseName }) { c ->
                    ResultCourseCard(c, onClick = { onCourseClick(c) })
                }
            }
        } else {
            item(key = "all_header") {
                Text(
                    "全部课程清单 · ${result.courses.size} 门",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(result.courses, key = { it.courseNo + "@" + it.classSeq + "@" + it.courseName }) { c ->
                ResultCourseCard(c, onClick = { onCourseClick(c) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCourseCard(course: SelectedCourse, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.courseName.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (course.credit > 0) {
                    TagChip("${formatCredit(course.credit)} 学分")
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                listOfNotNull(
                    course.courseNo.takeIf { it.isNotBlank() }?.let { "课程号 $it" },
                    course.classSeq.takeIf { it.isNotBlank() }?.let { "课序号 $it" }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "教师：${course.teacher.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodySmall
            )
            val secondary = MaterialTheme.colorScheme.secondary
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary
            val variant = MaterialTheme.colorScheme.onSurfaceVariant
            val stColor = statusColorOf(course.selectStatus, tertiary, primary, variant)
            val tags = buildList {
                if (course.courseProperty.isNotBlank()) add(course.courseProperty to secondary)
                if (course.category.isNotBlank()) add(course.category to primary)
                if (course.examType.isNotBlank()) add(course.examType to tertiary)
                if (course.studyMode.isNotBlank()) add(course.studyMode to variant)
                if (course.selectStatus.isNotBlank()) add(course.selectStatus to stColor)
            }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tags.forEach { (text, color) -> TagChip(text, color) }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (course.slots.isEmpty()) {
                Text(
                    "未安排具体时间（教务页面提示：请在全部课程清单查看）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                course.slots.forEachIndexed { idx, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (idx == 0) "时间：" else "　　　") + slotLine(s),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun statusColorOf(
    status: String,
    tertiary: Color,
    primary: Color,
    variant: Color
): Color = when {
    status.contains("选中") || status.contains("置入") -> ColorSuccess
    status.contains("抽中") -> tertiary
    status.contains("拟选") -> primary
    else -> variant
}

// ---------- 课程详情 ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResultCourseDialog(
    course: SelectedCourse,
    onDismiss: () -> Unit,
    onTeacherEval: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                course.courseName.ifBlank { "未命名课程" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val rows = listOfNotNull(
                    "课程号" to course.courseNo,
                    "课序号" to course.classSeq,
                    "授课教师" to course.teacher,
                    "学分" to if (course.credit > 0) formatCredit(course.credit) else "",
                    "课程性质" to course.courseProperty,
                    "课程类别" to course.category,
                    "考试类型" to course.examType,
                    "修读方式" to course.studyMode,
                    "选课状态" to course.selectStatus
                ).filter { it.second.isNotBlank() }
                rows.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(66.dp)
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (course.slots.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "上课时间与地点",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    course.slots.forEach { s ->
                        Text(
                            slotLine(s),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row {
                if (course.teacher.isNotBlank()) {
                    TextButton(onClick = onTeacherEval) {
                        Icon(
                            Icons.Filled.RateReview,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("教师评价")
                    }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}
