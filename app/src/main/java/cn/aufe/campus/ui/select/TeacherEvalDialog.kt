package cn.aufe.campus.ui.select

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cn.aufe.campus.data.api.TeacherEvalInfo
import cn.aufe.campus.data.api.TeacherEvalResult
import cn.aufe.campus.data.api.TeacherTag
import cn.aufe.campus.ui.FeatureViewModel
import cn.aufe.campus.ui.theme.ColorSuccess
import cn.aufe.campus.ui.theme.ColorWarning
import java.util.Locale

/**
 * 教师评价弹窗（v1.28.11，移植自网页版 v1.4.5 智能排课的教师评价）。
 *
 * 点击课程卡片/详情里的教师姓名弹出；数据来自复联课程备忘录公开接口 + 内置离线快照。
 */
@Composable
fun TeacherEvalDialog(
    state: FeatureViewModel.TeacherEvalState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    if (!state.visible || state.name.isBlank()) return
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.RateReview,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "教师评价",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            state.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭")
                    }
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(8.dp))

                when {
                    state.loading -> Column(
                        Modifier.fillMaxWidth().heightIn(min = 160.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "正在查询「${state.name}」的教师评价…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    state.error.isNotBlank() -> Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "查询教师评价失败：${state.error}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRetry) { Text("重试") }
                    }

                    state.result != null -> TeacherEvalBody(state.result)
                }
            }
        }
    }
}

@Composable
private fun TeacherEvalBody(result: TeacherEvalResult) {
    val list = result.found
    if (list.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 140.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "暂未收录「${result.name}」的教师评价",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "可能是新入职教师、外聘教师，或姓名与评价库里的写法不同（如曾用名、别字）。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Text(
                sourceNote(result),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
        return
    }

    var idx by remember(result.name, list.size) { mutableIntStateOf(0) }
    val safeIdx = idx.coerceIn(0, list.lastIndex)
    val t = list[safeIdx]

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 同名教师切换
        if (list.size > 1) {
            Text(
                "查到 ${list.size} 位同名教师，点下方切换查看：",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                list.forEachIndexed { i, item ->
                    val active = i == safeIdx
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        TextButton(
                            onClick = { idx = i },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    item.department.ifBlank { "院系未知" },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                                Text(
                                    "${fmt2(item.ratingOverall)} 分 · ${item.ratingCount} 条",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        val score = t.ratingOverall
        val count = t.ratingCount
        val scoreColor = when {
            count == 0 -> MaterialTheme.colorScheme.outline
            score >= 9 -> ColorSuccess
            score >= 8 -> MaterialTheme.colorScheme.primary
            score >= 7 -> ColorWarning
            else -> MaterialTheme.colorScheme.error
        }

        // 头部：总分 + 姓名/院系
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.width(104.dp)) {
                        Text(
                            scoreWord(score, count),
                            style = MaterialTheme.typography.labelSmall,
                            color = scoreColor
                        )
                        Text(
                            if (count == 0) "—" else fmt2(score),
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                        Text(
                            if (count > 0) "满分 10 · $count 条评价" else "满分 10 · 暂无评价",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                t.name.ifBlank { result.name },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (t.department.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        t.department,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        DimRow("授课评分", t.ratingTeaching, scoreColor)
                        DimRow("到课点名", t.ratingAttendance, scoreColor)
                        DimRow("给分评分", t.ratingGrading, scoreColor)
                    }
                }
                if (count in 1..4) {
                    Text(
                        "评价样本较少（$count 条），仅供参考",
                        style = MaterialTheme.typography.labelSmall,
                        color = ColorWarning
                    )
                }
            }
        }

        // 学生标签
        val pos = t.tags.filter { !it.isNegative }
        val neg = t.tags.filter { it.isNegative }
        Text(
            "学生标签（括号内为提到人数，绿色正面 / 红色负面）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (pos.isEmpty() && neg.isEmpty()) {
            Text(
                "暂无标签评价",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (pos.isNotEmpty()) TagFlowRow(pos, isNegative = false)
                if (neg.isNotEmpty()) TagFlowRow(neg, isNegative = true)
            }
        }

        // 教过的课程
        if (t.courses.isNotEmpty()) {
            Text(
                "教过的课程（复联课程备忘录收录 ${t.courses.size} 门）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                t.courses.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            c.name.ifBlank { "未命名课程" },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            c.code,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Text(
            sourceNote(result),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun TagFlowRow(tags: List<TeacherTag>, isNegative: Boolean) {
    val color = if (isNegative) MaterialTheme.colorScheme.error else ColorSuccess
    FlowRowCompat(
        horizontalSpacing = 6.dp,
        verticalSpacing = 6.dp
    ) {
        tags.forEach { g ->
            Box(
                Modifier
                    .background(color.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    buildString {
                        append(g.name)
                        if (g.count > 0) append("  ×${g.count}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** 简单的自动换行行：把标签按行排，避免依赖实验性 API 的版本差异 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowCompat(
    horizontalSpacing: androidx.compose.ui.unit.Dp,
    verticalSpacing: androidx.compose.ui.unit.Dp,
    content: @Composable () -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) { content() }
}

@Composable
private fun DimRow(label: String, value: Double, barColor: Color) {
    val v = value.coerceIn(0.0, 10.0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(54.dp)
        )
        LinearProgressIndicator(
            progress = { (v / 10.0).toFloat() },
            modifier = Modifier.weight(1f).height(6.dp),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            fmt2(v),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(34.dp)
        )
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun scoreWord(score: Double, count: Int): String = when {
    count <= 0 -> "暂无评分"
    score >= 9 -> "口碑很好"
    score >= 8 -> "评价不错"
    score >= 7 -> "中规中矩"
    score >= 6 -> "口碑一般"
    else -> "评价偏低"
}

/** 数据来源说明（对齐网页版 teSourceHTML） */
private fun sourceNote(result: TeacherEvalResult): String {
    val t = result.found.firstOrNull()
    val base = when (result.source) {
        "live" -> "数据来源：「复联课程备忘录」公开接口，已按姓名实时匹配。"
        "mixed" -> "在线接口没有查到「${result.name}」，当前显示内置离线快照的数据" +
            (if (result.snapshotFetchedAt.isNotBlank()) "（${result.snapshotFetchedAt} 抓取）" else "") +
            "，可能不是最新。"
        "snapshot" -> "在线接口暂时连不上" +
            (if (result.liveError.isNotBlank()) "（${result.liveError}）" else "") +
            "，当前显示内置离线快照的数据" +
            (if (result.snapshotFetchedAt.isNotBlank()) "（${result.snapshotFetchedAt} 抓取）" else "") +
            "，可能不是最新。"
        else -> if (result.liveError.isNotBlank()) {
            "在线接口暂时连不上（${result.liveError}），内置离线快照（${result.snapshotCount} 位教师）里也没有「${result.name}」的评价记录。"
        } else {
            "「复联课程备忘录」在线接口与内置离线快照（${result.snapshotCount} 位教师）里都没有「${result.name}」的评价记录，可能该教师尚未被收录。"
        }
    }
    val extra = if (result.source == "live" && t != null && t.ratingCount == 0) " 该教师当前暂无评价。" else ""
    return base + extra + "\n评分和标签来自「复联课程备忘录」用户公开提交的评价，仅供参考；同名教师按院系 / 评价条数区分。"
}
