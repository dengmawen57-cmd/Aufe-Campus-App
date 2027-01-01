package cn.aufe.campus.ui.select

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.aufe.campus.data.model.SelectableCourse
import cn.aufe.campus.ui.components.TagChip
import cn.aufe.campus.ui.theme.ColorSuccess

/**
 * 可选课程详情底部弹窗（v1.28.11）。
 *
 * 点卡片任意位置打开：把课程号/课序号、教师、院系、学分学时、容量余量已选、
 * 选课模式、面向班级、上课时间地点、课程备注与选课限制完整摊开；
 * 顶部给出「可选 / 冲突 / 已选 / 已满」状态，并支持直接打开教师评价。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectableCourseDetailSheet(
    course: SelectableCourse,
    check: SelectCheck,
    checked: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onTeacherEval: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 标题 + 学分
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.courseName.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TagChip("${formatCredit(course.credit)} 学分")
            }

            // 状态/分类标签
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val statusColor = when {
                    check.isSelected -> MaterialTheme.colorScheme.primary
                    check.hasConflict || check.isFull -> MaterialTheme.colorScheme.error
                    else -> ColorSuccess
                }
                TagChip(
                    check.statusLabel,
                    color = statusColor,
                    filled = check.isSelected || check.hasConflict || check.isFull
                )
                if (course.category.isNotBlank()) TagChip(course.category)
                if (course.courseProperty.isNotBlank()) {
                    TagChip(course.courseProperty, MaterialTheme.colorScheme.secondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // v1.28.12：主状态已是「已满」时不再重复挂余量「已满」徽章
                remainingBadge(course, suppressFull = check.statusLabel == "已满")?.let { badge ->
                    TagChip(
                        badge.text,
                        color = if (badge.isWarn) MaterialTheme.colorScheme.error else ColorSuccess,
                        filled = badge.isWarn
                    )
                }
                if (course.examType.isNotBlank()) TagChip(course.examType, MaterialTheme.colorScheme.tertiary)
                if (course.capacity > 0 && course.selectedCount > 0) {
                    TagChip("已选 ${course.selectedCount}/${course.capacity}")
                }
            }

            // 选课状态提示
            when {
                check.isSelected -> HintLine("该教学班已在你的已选课程中", MaterialTheme.colorScheme.primary)
                check.hasConflict -> {
                    // 冲突提示单独做一块醒目卡片，逐条写明与哪门已选课（课序号）、哪一天第几节冲突
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "与已选课程冲突",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            check.conflictTexts.forEach {
                                HintLine("· $it", MaterialTheme.colorScheme.error)
                            }
                            if (check.isFull) {
                                HintLine("· 另：该教学班余量已满", MaterialTheme.colorScheme.error)
                            }
                            HintLine("提交前需先退掉冲突的已选课程，或改选其他教学班", MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                check.isFull -> HintLine("· 该教学班余量已满，提交后能否选中以教务返回为准", MaterialTheme.colorScheme.error)
                else -> HintLine("当前可选：与已选课程没有时间冲突", ColorSuccess)
            }

            // 授课教师（可点开教师评价）
            if (course.teacher.isNotBlank()) {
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

            // 基本信息
            val infoRows = listOfNotNull(
                "课程号" to course.courseNo,
                "课序号" to course.classSeq,
                "学分" to formatCredit(course.credit),
                "学时" to course.hours,
                "授课教师" to course.teacher,
                "开课院系" to course.dept,
                "课程类别" to course.category,
                "课程性质" to course.courseProperty,
                "考试类型" to course.examType,
                "选课模式" to course.selectMode,
                "面向班级" to course.targetClass,
                "课容量" to if (course.capacity > 0) "${course.capacity} 人" else "",
                "剩余名额" to (course.remaining?.let { if (it > 0) "$it 人" else "已满" } ?: ""),
                "已选人数" to if (course.selectedCount > 0) "${course.selectedCount} 人" else "",
                "计划学期" to course.termCode
            ).filter { it.second.isNotBlank() }
            DetailSection(title = "基本信息", rows = infoRows)

            // 上课时间地点
            if (course.slots.isNotEmpty()) {
                Text(
                    "上课时间与地点",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    course.slots.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                slotLine(s),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 课程备注 / 限制说明 / 选课限制（已清理连续分号）
            val rules = ruleItems(course)
            if (rules.isNotEmpty()) {
                DetailSection(
                    title = "备注与限制",
                    rows = rules
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // 选择 / 取消选择
            Button(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
                Text(if (checked) "取消选择该课程" else "选择该课程")
            }
            Text(
                "提交选课前可勾选多门课程，状态提示仅用于提前发现同课程重复与时间冲突，最终结果以教务返回为准。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun HintLine(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun DetailSection(title: String, rows: List<Pair<String, String>>) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        rows.forEach { (label, value) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(78.dp)
                )
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

internal fun cleanTeacherNameForUi(raw: String): String =
    raw.replace(Regex("[*＊]"), "").replace('\u3000', ' ').replace(Regex("\\s+"), " ").trim()
