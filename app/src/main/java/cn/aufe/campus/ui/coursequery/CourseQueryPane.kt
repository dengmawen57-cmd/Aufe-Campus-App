package cn.aufe.campus.ui.coursequery

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.model.OfferedCourse
import cn.aufe.campus.data.model.QueryOption
import cn.aufe.campus.ui.FeatureViewModel
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.ui.components.EmptyActionBox
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.TagChip
import cn.aufe.campus.ui.select.TeacherEvalDialog
import cn.aufe.campus.ui.select.cleanTeacherNameForUi
import cn.aufe.campus.ui.theme.ColorSuccess

/**
 * 开课查询（嵌在「选课」板块的第四个标签页里）。
 *
 * ## 和「自由选课」的区别
 *
 * - 自由选课：查的是**这学期你能选什么**（受培养方案、选课阶段限制，能直接选）
 * - 开课查询：查的是**全校这学期开了什么课**（只读，看清容量、时间、地点、任课老师）
 *
 * 两者数据源不同（`courseSelect` vs `integratedQuery/courseSchdule`），
 * 所以是两套接口、两个页面，不是同一个列表换个标题。
 *
 * ## 分页
 *
 * 学校这个接口一次只给 20 条，整学期几百条全拉会很慢。这里做成
 * 「滚到底部点加载更多」，既不给服务端压力，也不至于一次等十几秒。
 */
@Composable
fun CourseQueryPane(
    vm: FeatureViewModel,
    compact: Boolean = false,
    /** v1.28.8 详情里点课程号 / 课程名 / 教师时，填入「自由选课」的搜索框（null 表示不启用） */
    onFillSelectSearch: ((String) -> Unit)? = null
) {
    val state by vm.courseQuery.collectAsState()
    var advanced by rememberSaveable { mutableStateOf(false) }
    // 分屏紧凑模式：更多筛选放进底部弹窗，避免再把列表挤出去/被底栏遮挡
    var advancedSheet by remember { mutableStateOf(false) }
    // 点开的开课记录：详情数据已经在列表项里，不用再请求一次
    var detailCourse by remember { mutableStateOf<OfferedCourse?>(null) }

    // 「更多筛选」里已经选了几项，折叠着也要能看出来，否则用户会以为查询没生效
    val advCount = with(state.query) {
        listOf(
            department, campus, building, category,
            weekday?.toString() ?: "",
            startSession?.toString() ?: "",
            if (compact) courseName else "",
            if (compact) teacher else ""
        ).count { it.isNotBlank() }
    }

    LaunchedEffect(Unit) { vm.loadCourseQueryOptions() }

    Column(Modifier.fillMaxSize()) {
        // ---------- 查询条件 ----------
        Column(Modifier.padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 学期（必选）
                Box(Modifier.weight(1f)) {
                    OptionPicker(
                        label = "学期",
                        selected = state.options.terms.firstOrNull { it.code == state.query.termCode }?.name
                            ?: "选择学期",
                        options = state.options.terms,
                        onPick = { vm.updateCourseQuery { q -> q.copy(termCode = it.code) } }
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.searchCourses() },
                    enabled = !state.loading,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Search, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("查询")
                    }
                }
            }

            // 分屏窄屏时课程名/教师收进「更多筛选」，把首屏留给结果列表
            if (!compact) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.query.courseName,
                        onValueChange = { v -> vm.updateCourseQuery { it.copy(courseName = v) } },
                        label = { Text("课程名") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state.query.teacher,
                        onValueChange = { v -> vm.updateCourseQuery { it.copy(teacher = v) } },
                        label = { Text("教师") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 更多筛选：院系 / 校区 / 教学楼 / 类别
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (compact) advancedSheet = true else advanced = !advanced
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (advCount > 0) "更多筛选 · 已选 $advCount 项" else "更多筛选",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    if (!compact && advanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (!compact && advanced) {
                AdvancedFilterFields(vm = vm, state = state, includeKeyword = false)
            }
        }

        // ---------- 结果 ----------
        when {
            state.loading && state.records.isEmpty() -> LoadingBox("正在查询开课信息…", 220.dp)
            state.error.isNotBlank() && state.records.isEmpty() ->
                ErrorBox(state.error, onRetry = { vm.searchCourses() }, height = 220.dp)
            !state.searched ->
                EmptyActionBox(
                    "选好学期后点「查询」，可以看到全校这门课开了哪些班、谁教、在哪上。",
                    "查一下",
                    onAction = { vm.searchCourses() }
                )
            state.records.isEmpty() ->
                EmptyActionBox("没有符合条件的开课记录", "重新查询", onAction = { vm.searchCourses() })
            else -> FadeLazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "共 ${state.total} 条 · 已显示 ${state.records.size} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(state.records) { course ->
                    OfferedCourseCard(course, onClick = { detailCourse = course })
                }
                item {
                    if (state.canLoadMore) {
                        TextButton(
                            onClick = { vm.loadMoreCourses() },
                            enabled = !state.loadingMore,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.loadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("加载中…")
                            } else {
                                Text("加载更多")
                            }
                        }
                    } else {
                        Text(
                            "已经到底了",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }

    if (compact && advancedSheet) {
        AdvancedFilterSheet(vm = vm, state = state, onDismiss = { advancedSheet = false })
    }

    detailCourse?.let { course ->
        OfferedCourseDetailSheet(
            course = course,
            onDismiss = { detailCourse = null },
            // v1.28.8 详情里点课程号 / 课程名 / 教师：填入左侧「自由选课」的搜索框
            onFillSearch = onFillSelectSearch,
            // v1.32.0：开课查询详情里也能看教师评价（与自由选课同款弹窗）
            onTeacherEval = if (course.teacher.isNotBlank()) {
                { vm.openTeacherEval(course.teacher) }
            } else null
        )
    }

    // v1.32.0：开课查询页自带教师评价弹窗（分屏时右半屏也渲染本页，必须在此处挂载）
    val teacherEvalState by vm.teacherEval.collectAsState()
    TeacherEvalDialog(
        state = teacherEvalState,
        onDismiss = { vm.closeTeacherEval() },
        onRetry = { vm.openTeacherEval(teacherEvalState.name) }
    )
}

/**
 * 星期筛选项：code 就是教务接口的 skxq（1=周一 … 7=周日）。
 * 单独列出来而不是从首页 HTML 抓 —— 星期是固定 7 天，没必要多一次请求。
 */
private val WEEKDAYS = (1..7).map { QueryOption(it.toString(), "周" + "一二三四五六日"[it - 1]) }

/** 节次筛选项：学校一天最多 12 节（上午 1-4 / 下午 5-8 / 晚上 9-12） */
private val SESSIONS = (1..12).map { QueryOption(it.toString(), "第${it}节") }

/** 一门开课记录：整张卡片可点，点开看详情；标题下方醒目标出余量 */
@Composable
private fun OfferedCourseCard(course: OfferedCourse, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.courseName.ifBlank { "未命名课程" },
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (course.categoryName.isNotBlank()) {
                    TagChip(course.categoryName)
                }
            }
            Spacer(Modifier.height(6.dp))
            // 课程号 / 教学班 / 学分，用一行紧凑展示
            Text(
                listOfNotNull(
                    course.courseNo.takeIf { it.isNotBlank() }?.let { "课号 $it" },
                    course.classNo.takeIf { it.isNotBlank() }?.let { "班 $it" },
                    course.credits.takeIf { it.isNotBlank() }?.let { "$it 学分" },
                    course.hours.takeIf { it.isNotBlank() }?.let { "$it 学时" }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "教师：${course.teacher.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "时间：${course.timeText}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "地点：${course.placeText}",
                style = MaterialTheme.typography.bodySmall
            )
            val extra = listOfNotNull(
                course.weeks.takeIf { it.isNotBlank() }?.let { "周次 $it" },
                if (course.capacity.isNotBlank()) "容量 ${course.capacity}" else null,
                if (course.selectedCount.isNotBlank()) "已选 ${course.selectedCount}" else null,
                course.examType.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (extra.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    extra,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val remainLabel = course.remainingLabel
                if (remainLabel.isNotBlank()) {
                    val remainColor = when {
                        course.remainingCount == 0 -> MaterialTheme.colorScheme.error
                        course.remainingCount != null -> ColorSuccess
                        else -> MaterialTheme.colorScheme.primary
                    }
                    TagChip(remainLabel, remainColor, filled = true)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "查看详情",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * 开课详情底部弹窗（v1.28.0）。
 *
 * 学校列表接口返回的字段其实很全（院系、面向班级、选课模式、备注……），
 * 只是卡片一屏放不下。点开卡片把列表接口里已有的信息完整摊开，不额外发请求。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfferedCourseDetailSheet(
    course: OfferedCourse,
    onDismiss: () -> Unit,
    /** 把文本填入「自由选课」的搜索框（null 时相关文字不可点） */
    onFillSearch: ((String) -> Unit)? = null,
    /** v1.32.0：查看该课程教师的评价（与自由选课同款弹窗） */
    onTeacherEval: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val remainLabel = course.remainingLabel
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val canFillName = onFillSearch != null && course.courseName.isNotBlank()
    val canFillTeacher = onFillSearch != null && course.teacher.isNotBlank()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 标题：点课程名直接填入筛选（v1.28.7）
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        course.courseName.ifBlank { "未命名课程" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (canFillName) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (canFillName) Modifier.clickable {
                                    onFillSearch?.invoke(course.courseName.trim())
                                    Toast.makeText(
                                        context,
                                        "已填入自由选课搜索：${course.courseName.trim()}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else Modifier
                            )
                    )
                    if (canFillName) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = "填入自由选课搜索",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                // 课程号点一下复制并填入筛选；课序号只复制
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "课程号 ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CopyableCode("课程号", course.courseNo, clipboard, context) { value ->
                        onFillSearch?.invoke(value)
                        Toast.makeText(
                            context,
                            "已复制并填入自由选课搜索：$value",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    Text(
                        "  ·  课序号 ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CopyableCode("课序号", course.classNo, clipboard, context)
                }
                if (onFillSearch != null) {
                    Text(
                        "点课程号 / 课程名 / 教师可填入左侧自由选课搜索框（后点覆盖前点）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // 概览标签
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (course.credits.isNotBlank()) TagChip("${course.credits} 学分")
                if (course.hours.isNotBlank()) TagChip("${course.hours} 学时", MaterialTheme.colorScheme.secondary)
                if (remainLabel.isNotBlank()) {
                    val remainColor = when {
                        course.remainingCount == 0 -> MaterialTheme.colorScheme.error
                        course.remainingCount != null -> ColorSuccess
                        else -> MaterialTheme.colorScheme.primary
                    }
                    TagChip(
                        if (course.capacity.isNotBlank()) "$remainLabel / 容量 ${course.capacity}" else remainLabel,
                        remainColor,
                        filled = true
                    )
                }
            }

            // v1.32.0：查看教师评价（与自由选课详情里的入口一致）
            if (onTeacherEval != null && course.teacher.isNotBlank()) {
                OutlinedButton(onClick = onTeacherEval, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        Icons.Filled.RateReview,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("查看 ${cleanTeacherNameForUi(course.teacher)} 的教师评价")
                }
            }

            if (course.remark.isNotBlank()) {
                DetailCard(title = "选课备注") {
                    Text(
                        course.remark,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            DetailSection(
                title = "时间与地点",
                rows = listOf(
                    "上课时间" to course.timeText,
                    "上课地点" to course.placeText,
                    "上课周次" to course.weeks,
                    "校区" to course.campusName
                )
            )

            DetailSection(
                title = "课程信息",
                rows = listOf(
                    "授课教师" to course.teacher,
                    "课程类别" to course.categoryName,
                    "开课院系" to course.department,
                    "考试类型" to course.examType,
                    "课容量" to course.capacity,
                    "剩余名额" to (course.remainingCount?.toString() ?: course.remaining),
                    "已选人数" to course.selectedCount,
                    "选课模式" to course.selectMode,
                    "面向班级" to course.targetClass
                ),
                clickableLabel = "授课教师",
                onValueClick = if (canFillTeacher) { value ->
                    val clean = value.trim().trimEnd('*').trim()
                    onFillSearch?.invoke(clean)
                    Toast.makeText(context, "已填入自由选课搜索：$clean", Toast.LENGTH_SHORT).show()
                } else null
            )
        }
    }
}

/**
 * 可点击复制的编号：高亮文字 + 小复制图标，点一下写入剪贴板并 Toast 提示。
 * 传入 [onFill] 时复制后还会把它填入筛选（Toast 文案由调用方负责）。
 */
@Composable
private fun CopyableCode(
    label: String,
    value: String,
    clipboard: ClipboardManager,
    context: Context,
    onFill: ((String) -> Unit)? = null
) {
    if (value.isBlank()) {
        Text(
            "—",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Row(
        Modifier
            .clickable {
                clipboard.setText(AnnotatedString(value))
                if (onFill != null) {
                    onFill(value)
                } else {
                    Toast.makeText(context, "已复制$label：$value", Toast.LENGTH_SHORT).show()
                }
            }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(3.dp))
        Icon(
            Icons.Rounded.ContentCopy,
            contentDescription = "复制$label",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(13.dp)
        )
    }
}

/**
 * 详情里的一组信息：小标题 + 若干「标签 / 值」行。
 * [onValueClick] 非空时，只有 [clickableLabel] 那一行的值可以点（高亮 + 小图标）。
 */
@Composable
private fun DetailSection(
    title: String,
    rows: List<Pair<String, String>>,
    clickableLabel: String? = null,
    onValueClick: ((String) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        DetailCard {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
                val clickable = onValueClick != null && label == clickableLabel && value.isNotBlank()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(76.dp)
                    )
                    Text(
                        value.ifBlank { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (clickable) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (clickable) FontWeight.SemiBold else null,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (clickable) Modifier.clickable { onValueClick!!(value) }
                                else Modifier
                            )
                    )
                    if (clickable) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = "填入自由选课搜索",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCard(title: String? = null, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdvancedFilterSheet(
    vm: FeatureViewModel,
    state: FeatureViewModel.CourseQueryState,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val handler = remember { Handler(Looper.getMainLooper()) }
    var closing by remember { mutableStateOf(false) }

    // 关闭弹窗前必须先收键盘、清焦点，并等一小会儿再真正移除：
    // 弹窗里的输入框在获得焦点时被直接从组合里拿掉，输入法仍会回调
    // requestCursorAnchorInfo（要求布局节点 isAttached），Compose 1.6 会抛
    // IllegalStateException: LayoutCoordinate operations are only valid when isAttached is true
    fun closeSafely(after: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        after?.invoke()
        handler.postDelayed(onDismiss, 160)
    }

    ModalBottomSheet(
        onDismissRequest = { closeSafely() },
        sheetState = sheetState
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "更多筛选",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            AdvancedFilterFields(vm = vm, state = state, includeKeyword = true)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        // 重置非学期条件，保留当前学期
                        vm.updateCourseQuery { q ->
                            q.copy(
                                courseName = "",
                                teacher = "",
                                department = "",
                                campus = "",
                                building = "",
                                category = "",
                                weekday = null,
                                startSession = null
                            )
                        }
                        closeSafely()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("重置筛选") }
                Button(
                    onClick = {
                        closeSafely { vm.searchCourses() }
                    },
                    enabled = !state.loading,
                    modifier = Modifier.weight(1f)
                ) { Text("查询") }
            }
        }
    }
}

/** 高级筛选字段：非紧凑模式内联展开，分屏紧凑模式放进底部弹窗 */
@Composable
private fun AdvancedFilterFields(
    vm: FeatureViewModel,
    state: FeatureViewModel.CourseQueryState,
    includeKeyword: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (includeKeyword) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.query.courseName,
                    onValueChange = { v -> vm.updateCourseQuery { it.copy(courseName = v) } },
                    label = { Text("课程名") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = state.query.teacher,
                    onValueChange = { v -> vm.updateCourseQuery { it.copy(teacher = v) } },
                    label = { Text("教师") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "院系",
                    selected = state.options.departments
                        .firstOrNull { it.code == state.query.department }?.name ?: "不限",
                    options = state.options.departments,
                    includeAll = true,
                    onPick = { vm.updateCourseQuery { q -> q.copy(department = it.code) } }
                )
            }
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "校区",
                    selected = state.options.campuses
                        .firstOrNull { it.code == state.query.campus }?.name ?: "不限",
                    options = state.options.campuses,
                    includeAll = true,
                    onPick = { vm.updateCourseQuery { q -> q.copy(campus = it.code) } }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "教学楼",
                    selected = state.options.buildings
                        .firstOrNull { it.code == state.query.building }?.name ?: "不限",
                    options = state.options.buildings,
                    includeAll = true,
                    onPick = { vm.updateCourseQuery { q -> q.copy(building = it.code) } }
                )
            }
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "课程类别",
                    selected = state.options.categories
                        .firstOrNull { it.code == state.query.category }?.name ?: "不限",
                    options = state.options.categories,
                    includeAll = true,
                    onPick = { vm.updateCourseQuery { q -> q.copy(category = it.code) } }
                )
            }
        }
        // 按上课时间筛：星期 + 起始节次。
        // 只筛「起始节次」，因为教务的 skjc 参数含义就是"第几节开始"，
        // 想找「周二下午有没有空」就是 周二 + 第5节 起。
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "星期",
                    selected = WEEKDAYS.firstOrNull { it.code == state.query.weekday?.toString() }?.name
                        ?: "不限",
                    options = WEEKDAYS,
                    includeAll = true,
                    onPick = { q ->
                        vm.updateCourseQuery { it.copy(weekday = q.code.toIntOrNull()) }
                    }
                )
            }
            Box(Modifier.weight(1f)) {
                OptionPicker(
                    label = "从第几节开始",
                    selected = SESSIONS.firstOrNull { it.code == state.query.startSession?.toString() }?.name
                        ?: "不限",
                    options = SESSIONS,
                    includeAll = true,
                    onPick = { q ->
                        vm.updateCourseQuery { it.copy(startSession = q.code.toIntOrNull()) }
                    }
                )
            }
        }
    }
}

/**
 * 下拉选择器。
 *
 * @param includeAll true 时在列表最前面加一个「不限」，用于非必选的筛选项
 */@Composable
internal fun OptionPicker(
    label: String,
    selected: String,
    options: List<QueryOption>,
    includeAll: Boolean = false,
    onPick: (QueryOption) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = options.isNotEmpty()) { expanded = true }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    selected.ifBlank { "不限" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
            }
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (includeAll) {
                DropdownMenuItem(
                    text = { Text("不限") },
                    onClick = {
                        onPick(QueryOption("", "不限"))
                        expanded = false
                    }
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.name, maxLines = 1) },
                    onClick = {
                        onPick(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
