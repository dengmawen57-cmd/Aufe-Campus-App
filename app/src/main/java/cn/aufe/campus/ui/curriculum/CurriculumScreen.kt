package cn.aufe.campus.ui.curriculum

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.api.PastScheduleMapper
import cn.aufe.campus.data.model.ClassEntry
import cn.aufe.campus.data.model.KbLesson
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.data.model.TeacherEntry
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.SegmentedPills
import cn.aufe.campus.ui.secondclass.FilterChipLite
import cn.aufe.campus.util.ScheduleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 课表查询：教师课表 / 班级课表 / 个人课表（历年学期课表），原生实现，可导出图片。
 *
 * 教师与班级数据来自教务「教学资源」；个人课表来自「选课管理 → 历年学期课表」页，均与网页同源。
 */
@Composable
fun CurriculumScreen(
    onBack: () -> Unit,
    vm: CurriculumQueryViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val detail = state.detail
    if (state.tab == 2) {
        PastScheduleScaffold(state = state, vm = vm, onBack = onBack)
    } else if (detail != null) {
        KbDetailScaffold(
            detail = detail,
            loading = state.detailLoading,
            error = state.error,
            onBack = { vm.closeDetail() }
        )
    } else {
        QueryScaffold(state = state, vm = vm, onBack = onBack)
    }
}

// ---------------------------------------------------------------------------
// 查询
// ---------------------------------------------------------------------------

@Composable
private fun QueryScaffold(
    state: CurriculumQueryViewModel.UiState,
    vm: CurriculumQueryViewModel,
    onBack: () -> Unit
) {
    FeatureScaffold(
        title = "课表查询",
        subtitle = "教师课表 · 班级课表 · 个人课表",
        onBack = onBack
    ) { padding ->
        val classes = if (state.tab == 1) vm.visibleClasses(state) else emptyList()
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
            item("tabs") {
                SegmentedPills(
                    options = listOf("教师课表", "班级课表", "个人课表"),
                    selected = state.tab,
                    onSelect = vm::selectTab
                )
            }

            // 班级课表多一个「全部学期」：有些班级没归到具体学期下，只能全部里找
            if (state.tab == 1 || state.terms.size > 1) {
                item("terms") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (state.tab == 1) {
                            FilterChipLite(
                                text = "全部学期",
                                active = state.termIndex < 0
                            ) { vm.setTerm(-1) }
                        }
                        state.terms.forEachIndexed { i, t ->
                            FilterChipLite(
                                text = t.name.ifBlank { t.code },
                                active = i == state.termIndex
                            ) { vm.setTerm(i) }
                        }
                    }
                }
            }

            item("search") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.keyword,
                        onValueChange = vm::setKeyword,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text(
                                if (state.tab == 0) "教师姓名或工号" else "班级 / 专业 / 学院",
                                fontSize = 13.sp
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (state.tab == 0) vm.searchTeachers()
                        })
                    )
                    if (state.tab == 0) {
                        IconButton(onClick = { vm.searchTeachers() }) {
                            Icon(Icons.Rounded.Search, contentDescription = "搜索")
                        }
                    }
                }
            }

            if (state.error.isNotBlank()) {
                item("error") {
                    Text(
                        state.error,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (state.loading) {
                item("loading") {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (state.tab == 1 && state.termIndex < 0 && state.classTotal > 0) {
                                "正在加载全部学期班级… ${state.classLoaded}/${state.classTotal}"
                            } else if (state.tab == 1 && state.termIndex < 0) {
                                "正在加载全部学期班级…"
                            } else {
                                "正在查询…"
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (state.tab == 0) {
                if (state.teachers.isEmpty()) {
                    item("hint") { EmptyHint("输入教师姓名或工号后回车，也可以留空查看全部教师") }
                } else {
                    item("count") {
                        Text(
                            "共 ${state.teacherTotal} 位教师",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(state.teachers, key = { it.number + it.name }) { t ->
                        EntryRow(
                            title = t.label,
                            subtitle = t.subtitle,
                            tag = "教师"
                        ) { vm.openTeacher(t) }
                    }
                }
            } else {
                if (classes.isEmpty()) {
                    item("hint") {
                        EmptyHint(
                            if (state.allClasses.isEmpty()) "正在加载班级列表…"
                            else "没有匹配的班级，换个关键字试试"
                        )
                    }
                } else {
                    item("count") {
                        Text(
                            if (classes.size > 300) {
                                "共 ${classes.size} 个班级 · 当前只显示前 300 个，输入关键字筛选"
                            } else {
                                "共 ${classes.size} 个班级"
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // 全部学期里同一班级每个学期一条，classNum 会重复，key 必须带学期和序号
                    itemsIndexed(
                        classes.take(300),
                        key = { idx, c -> "${c.classNum}#${c.planCode}#$idx" }
                    ) { _, c ->
                        EntryRow(
                            title = c.classNum,
                            subtitle = c.subtitle,
                            tag = c.planName.ifBlank { "班级" }
                        ) { vm.openClass(c) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            tag,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 20.dp)
    )
}

// ---------------------------------------------------------------------------
// 课表详情
// ---------------------------------------------------------------------------

@Composable
private fun KbDetailScaffold(
    detail: CurriculumQueryViewModel.Detail,
    loading: Boolean,
    error: String,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var week by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf<File?>(null) }
    var picked by remember { mutableStateOf<KbLesson?>(null) }

    val maxWeek = remember(detail.lessons) {
        detail.lessons.maxOfOrNull { it.weekCount }?.coerceAtMost(30) ?: 0
    }
    val shown = remember(detail.lessons, week) {
        if (week <= 0) detail.lessons else detail.lessons.filter { it.inWeek(week) }
    }

    FeatureScaffold(
        title = detail.title.ifBlank { "课表" },
        subtitle = detail.subtitle.ifBlank { null },
        onBack = onBack,
        actions = {
            if (detail.lessons.isNotEmpty()) {
                IconButton(
                    onClick = {
                        if (exporting) return@IconButton
                        exporting = true
                        scope.launch {
                            val f = withContext(Dispatchers.IO) {
                                runCatching {
                                    KbExporter.export(
                                        ctx, detail.title, detail.subtitle, detail.lessons, week
                                    )
                                }.getOrNull()
                            }
                            exporting = false
                            exported = f
                        }
                    }
                ) {
                    if (exporting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.FileDownload, contentDescription = "导出课表")
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = padding.calculateTopPadding() + 4.dp,
                    bottom = padding.calculateBottomPadding() + 12.dp
                )
        ) {
            when {
                loading -> {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 40.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }

                error.isNotBlank() && detail.lessons.isEmpty() -> {
                    Text(error, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }

                detail.lessons.isEmpty() -> {
                    Text(
                        "这个学期没有排到课",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 30.dp)
                    )
                }

                else -> {
                    // 周次切换
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChipLite(text = "全部", active = week == 0) { week = 0 }
                        for (w in 1..maxWeek) {
                            FilterChipLite(text = "$w", active = week == w) { week = w }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (week == 0) "共 ${detail.lessons.size} 个时段 · ${detail.lessons.sumOf { it.span }} 节课"
                        else "第 $week 周 · ${shown.size} 个时段",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        KbGrid(lessons = shown) { picked = it }
                    }

                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (exporting) return@Button
                            exporting = true
                            scope.launch {
                                val f = withContext(Dispatchers.IO) {
                                    runCatching {
                                        KbExporter.export(ctx, detail.title, detail.subtitle, detail.lessons, week)
                                    }.getOrNull()
                                }
                                exporting = false
                                exported = f
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (exporting) "正在导出…" else "导出课表图片")
                    }
                }
            }
        }
    }

    KbExportDoneDialog(file = exported, onClose = { exported = null })
    KbLessonDialog(lesson = picked, onClose = { picked = null })
}

@Composable
private fun KbExportDoneDialog(file: File?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    file?.let {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("已导出") },
            text = {
                Text(
                    "图片已保存到应用目录：\n${it.name}\n\n可以直接分享到微信 / QQ，或存入相册。",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    KbExporter.share(ctx, it)
                    onClose()
                }) { Text("分享") }
            },
            dismissButton = {
                TextButton(onClick = onClose) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun KbLessonDialog(lesson: KbLesson?, onClose: () -> Unit) {
    lesson?.let { l ->
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(l.courseName, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    DetailLine("时间", l.timeText)
                    if (l.teacher.isNotBlank()) DetailLine("教师", l.teacher)
                    if (l.placeText.isNotBlank()) DetailLine("地点", l.placeText)
                    if (l.classes.isNotBlank()) DetailLine("班级", l.classes)
                    if (l.credit.isNotBlank()) DetailLine("学分", l.credit)
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text("关闭") } }
        )
    }
}

// ---------------------------------------------------------------------------
// 个人课表（教务「历年学期课表」）
// ---------------------------------------------------------------------------

@Composable
private fun PastScheduleScaffold(
    state: CurriculumQueryViewModel.UiState,
    vm: CurriculumQueryViewModel,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val term = state.pastTerms.getOrNull(state.pastTermIndex)
    val termTitle = term?.let { PastScheduleMapper.termLabel(it) } ?: "个人课表"

    var week by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf<File?>(null) }
    var picked by remember { mutableStateOf<KbLesson?>(null) }
    var pickedCourse by remember { mutableStateOf<SelectedCourse?>(null) }

    LaunchedEffect(state.pastTermIndex) { week = 0 }

    val lessons = remember(state.pastCourses) { PastScheduleMapper.toLessons(state.pastCourses) }
    val maxWeek = remember(lessons) {
        lessons.maxOfOrNull { it.weekCount }?.coerceIn(0, 30) ?: 0
    }
    val shown = remember(lessons, week) {
        if (week <= 0) lessons else lessons.filter { it.inWeek(week) }
    }

    val exportTitle = termTitle
    val exportSub = "个人课表"
    val doExport: () -> Unit = {
        if (!exporting) {
            exporting = true
            scope.launch {
                val f = withContext(Dispatchers.IO) {
                    runCatching {
                        KbExporter.export(ctx, exportTitle, exportSub, lessons, week)
                    }.getOrNull()
                }
                exporting = false
                exported = f
            }
        }
    }

    FeatureScaffold(
        title = "个人课表",
        subtitle = termTitle,
        onBack = onBack,
        actions = {
            IconButton(onClick = { vm.loadPastSchedule(force = true) }, enabled = !state.pastLoading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新个人课表")
            }
            if (lessons.isNotEmpty()) {
                IconButton(onClick = doExport) {
                    if (exporting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.FileDownload, contentDescription = "导出课表")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item("tabs") {
                SegmentedPills(
                    options = listOf("教师课表", "班级课表", "个人课表"),
                    selected = 2,
                    onSelect = vm::selectTab
                )
            }

            item("terms") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    state.pastTerms.forEachIndexed { i, t ->
                        FilterChipLite(
                            text = PastScheduleMapper.termLabel(t, withCurrent = true),
                            active = i == state.pastTermIndex
                        ) { vm.selectPastTerm(i) }
                    }
                }
            }

            if (state.pastError.isNotBlank()) {
                item("error") {
                    Text(state.pastError, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                }
            }

            when {
                state.pastLoading && lessons.isEmpty() -> {
                    item("loading") {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "正在加载 $termTitle 课表…",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                state.pastLoaded && lessons.isEmpty() && state.pastError.isBlank() -> {
                    item("empty") {
                        EmptyHint("该学期暂无个人课表安排（共 ${state.pastCourses.size} 门课程无固定时间）")
                    }
                }

                lessons.isNotEmpty() -> {
                    item("weekBar") {
                        Column {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChipLite(text = "全部", active = week == 0) { week = 0 }
                                for (w in 1..maxWeek) {
                                    FilterChipLite(text = "$w", active = week == w) { week = w }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (week == 0) {
                                    "共 ${state.pastCourses.size} 门 · ${lessons.size} 个时段 · ${lessons.sumOf { it.span }} 节课（点课程块看详情）"
                                } else {
                                    "第 $week 周 · ${shown.size} 个时段 · 导出时将只包含第 $week 周"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item("grid") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(450.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            KbGrid(lessons = shown) { picked = it }
                        }
                    }

                    item("export") {
                        Button(
                            onClick = doExport,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                when {
                                    exporting -> "正在导出…"
                                    week > 0 -> "导出第 $week 周课表图片"
                                    else -> "导出课表图片"
                                }
                            )
                        }
                    }

                    item("courseListTitle") {
                        Text(
                            "全部课程信息（${state.pastCourses.size} 门）",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(
                        state.pastCourses,
                        key = { it.courseNo + "@" + it.classSeq + "@" + it.courseName }
                    ) { c ->
                        PastCourseCard(c) { pickedCourse = c }
                    }
                }
            }
        }
    }

    KbExportDoneDialog(file = exported, onClose = { exported = null })
    KbLessonDialog(lesson = picked, onClose = { picked = null })

    pickedCourse?.let { c ->
        AlertDialog(
            onDismissRequest = { pickedCourse = null },
            title = { Text(c.courseName, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (c.courseNo.isNotBlank()) {
                        DetailLine(
                            "课号",
                            c.courseNo + if (c.classSeq.isNotBlank()) " · 序号 ${c.classSeq}" else ""
                        )
                    }
                    if (c.teacher.isNotBlank()) DetailLine("教师", c.teacher)
                    if (c.credit > 0) DetailLine("学分", formatCreditText(c.credit))
                    if (c.courseProperty.isNotBlank()) DetailLine("属性", c.courseProperty)
                    if (c.category.isNotBlank()) DetailLine("类别", c.category)
                    if (c.examType.isNotBlank()) DetailLine("考试", c.examType)
                    if (c.studyMode.isNotBlank()) DetailLine("修读", c.studyMode)
                    if (c.selectStatus.isNotBlank()) DetailLine("状态", c.selectStatus)
                    if (c.slots.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("上课时间与地点", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        c.slots.forEach { s ->
                            Text(
                                "· " + s.timeText + if (s.placeText.isNotBlank()) "\n   ${s.placeText}" else "",
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickedCourse = null }) { Text("关闭") } }
        )
    }
}

@Composable
private fun PastCourseCard(c: SelectedCourse, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                c.courseName,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (c.credit > 0) {
                Text(
                    "${formatCreditText(c.credit)} 学分",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            listOf(c.teacher, c.courseProperty, c.selectStatus).filter { it.isNotBlank() }.joinToString(" · "),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (c.slots.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            c.slots.take(3).forEach { s ->
                Text(
                    s.timeText + if (s.placeText.isNotBlank()) " · ${s.placeText}" else "",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (c.slots.size > 3) {
                Text(
                    "等 ${c.slots.size} 个时段（点击查看全部）",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

private fun formatCreditText(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

@Composable
private fun DetailLine(label: String, value: String) {
    Row {
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp)
        )
        Text(value, fontSize = 12.sp)
    }
}

/**
 * 课表网格：7 天 × 11 节。
 *
 * 与「我的课表」同一套视觉，但数据模型不同（[KbLesson] 是教务原始字段），
 * 单独实现一份，避免为了复用去改学生课表的私有组件。
 */
@Composable
private fun KbGrid(lessons: List<KbLesson>, onLesson: (KbLesson) -> Unit) {
    val rows = ScheduleUtils.MAX_SESSION
    val occupancy = remember(lessons) {
        val map = HashMap<Pair<Int, Int>, KbLesson>()
        lessons.forEach { l ->
            if (l.day !in 1..7 || l.start !in 1..rows) return@forEach
            val span = l.span.coerceIn(1, rows - l.start + 1)
            for (k in 0 until span) map[l.day to (l.start + k)] = l
        }
        map
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cellW = ((maxWidth - 44.dp) / 7).coerceAtLeast(42.dp)
        val totalW = 44.dp + cellW * 7
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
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
                    Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$s", fontSize = 10.sp, fontWeight = FontWeight.Medium)
                            ScheduleUtils.sessionTime(s)?.let {
                                Text(
                                    it.first,
                                    fontSize = 7.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    for (d in 1..7) {
                        val lesson = occupancy[d to s]
                        Box(
                            Modifier
                                .width(cellW)
                                .height(56.dp)
                                .padding(1.dp)
                        ) {
                            if (lesson != null) {
                                val isStart = lesson.start == s
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(
                                            paletteColor(lesson.courseName).copy(alpha = if (isStart) 1f else 0.25f),
                                            RoundedCornerShape(5.dp)
                                        )
                                        .clickable { onLesson(lesson) }
                                        .padding(3.dp)
                                ) {
                                    if (isStart) {
                                        Column {
                                            Text(
                                                lesson.courseName,
                                                fontSize = 9.sp,
                                                lineHeight = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = if (lesson.span >= 3) 4 else 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(1.dp))
                                            Text(
                                                listOf(lesson.building, lesson.room)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" "),
                                                fontSize = 7.sp,
                                                lineHeight = 9.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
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

private fun paletteColor(name: String): androidx.compose.ui.graphics.Color {
    val list = listOf(
        0xFFDCE9F8, 0xFFF8DEE4, 0xFFDDF0E0, 0xFFF8EBD9,
        0xFFE7E1F5, 0xFFD9EEF1, 0xFFF8F2D4, 0xFFF1E0F2
    )
    val c = list[(name.hashCode() and 0x7fffffff) % list.size]
    return androidx.compose.ui.graphics.Color(c)
}
