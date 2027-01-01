package cn.aufe.campus.ui.score

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.HeroShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.model.ScoreGroup
import cn.aufe.campus.data.model.ScoreItem
import cn.aufe.campus.data.model.ScoreReport
import cn.aufe.campus.ui.CampusViewModel
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.ScrollFade
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.TagChip

@Composable
fun ScoreScreen(vm: CampusViewModel) {
    val state by vm.score.collectAsState()

    LaunchedEffect(Unit) { vm.loadScore() }

    Column(Modifier.fillMaxWidth()) {
        // 标题栏（v1.15.0：主色条换成大标题，跟课表/我的保持同一套骨架）
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 50.dp, bottom = 4.dp)
        ) {
            Text(
                "第二课堂成绩单",
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "爱安财 · 安徽财经大学第二课堂平台",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when {
            state.loading && state.report == null -> LoadingBox("正在获取成绩单…", 260.dp)
            state.error.isNotBlank() && state.report == null ->
                ErrorBox(state.error, { vm.loadScore(force = true) }, 260.dp)
            state.report != null -> ScoreContent(state.report!!)
        }
    }
}

/** 成绩英雄卡：明细合计 + 学校认定 + 达标徽章 + 学生信息 */
@Composable
private fun ScoreHeroCard(report: ScoreReport) {
    val scheme = MaterialTheme.colorScheme
    val onCard = scheme.onPrimaryContainer
    ExpressiveCard(
        shape = HeroShape,
        color = scheme.primaryContainer,
        padding = PaddingValues(20.dp)
    ) {
        Box(Modifier.fillMaxWidth()) {
            // 右上两枚半透明圆：呼应官方成绩单卡片的装饰。用 offset 摆到卡片外面，
            // 由卡片自身的 clip(shape) 收边，于是只会露出圆弧而不会露出方角。
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 78.dp, y = (-92).dp)
                    .size(210.dp)
                    .background(Color.White.copy(alpha = 0.065f), CircleShape)
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-30).dp)
                    .size(120.dp)
                    .background(Color.White.copy(alpha = 0.05f), CircleShape)
            )

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        // 官方口径下就叫「第二课堂学分」，与手机上第二课堂 App 的标题一字不差；
                        // HTML 兜底时说明这个数字是"明细合计"，避免与认定分混淆
                        when {
                            report.official -> "第二课堂学分"
                            report.hasGap -> "明细合计"
                            else -> "第二课堂总学分"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onCard.copy(alpha = 0.78f)
                    )
                    Spacer(Modifier.weight(1f))
                    report.adopted?.let { AdoptBadge(it, onCard, scheme.error) }
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                    Text(
                        fmtScore(report.displayScore),
                        fontSize = 44.sp,
                        fontWeight = FontWeight(800),
                        letterSpacing = (-1.2).sp,
                        color = onCard
                    )
                    Text(
                        " 分",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onCard.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                Text(
                    scoreSubtitle(report),
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = onCard.copy(alpha = 0.72f),
                    modifier = Modifier.padding(top = 4.dp)
                )
                // 官方口径已经把评定说明拼进副行了，再挂一个胶囊就是同一句话说两遍；
                // 只有走 HTML 兜底（拿不到认定分）时才把说明单独摆出来
                if (!report.official && report.evaluationNote.isNotBlank()) {
                    Box(
                        Modifier
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(onCard.copy(alpha = 0.10f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(report.evaluationNote, fontSize = 11.5.sp, color = onCard)
                    }
                }

                Box(
                    Modifier
                        .padding(vertical = 14.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(onCard.copy(alpha = 0.12f))
                )
                Row(Modifier.fillMaxWidth()) {
                    InfoCell("姓名", report.userName, Modifier.weight(1f))
                    InfoCell("学号", report.userNo, Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    InfoCell("年级", report.grade, Modifier.weight(1f))
                    InfoCell("班级", report.className, Modifier.weight(1f))
                }
                if (report.college.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    InfoCell("学院", report.college, Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * 达标徽章。
 *
 * 未达标用「白底 + 错误色字」：在蓝色卡片上这是唯一一个对比度足够、
 * 又能一眼看出是"提醒"的组合；达标只做轻提示，不抢主数字。
 */
@Composable
private fun AdoptBadge(adopted: Boolean, onCard: Color, errorColor: Color) {
    Text(
        if (adopted) "已达标" else "未达标",
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = if (adopted) onCard else errorColor,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (adopted) onCard.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.94f))
            .padding(horizontal = 11.dp, vertical = 4.dp)
    )
}

/** 3.5 而不是 3.50：整数不带小数点，小数最多两位 */
private fun fmtScore(v: Double): String {
    if (kotlin.math.abs(v - v.toLong()) < 0.005) return v.toLong().toString()
    return String.format(java.util.Locale.CHINA, "%.2f", v).trimEnd('0').trimEnd('.')
}

/**
 * 主数字下面那行说明。
 *
 * 官方口径（[ScoreReport.official]）写「学校认定 1 分 · 社会实践不满1.00分」——
 * 这与第二课堂 App 完全一致，学生对照时不至于怀疑哪边算错了。
 * 走 HTML 兜底时没有认定分，只能说明这个数字是五大类相加来的。
 */
private fun scoreSubtitle(report: ScoreReport): String {
    if (report.official) {
        return buildString {
            append("学校认定 ").append(fmtScore(report.totalScore)).append(" 分")
            if (report.evaluationNote.isNotBlank()) {
                append(" · ").append(report.evaluationNote)
            }
        }
    }
    return when {
        report.hasGap -> "五大类相加 · 学校认定 ${fmtScore(report.totalScore)} 分"
        report.groups.isNotEmpty() -> "五大类相加 · 与学校认定一致"
        else -> "平台没有返回明细，这里显示的是学校认定分"
    }
}

@Composable
private fun ScoreContent(report: ScoreReport) {
    val listState = rememberLazyListState()
    // 展开状态必须放在 LazyColumn **外面**：
    // 列表把滑出屏幕的 item 回收后，写在 item 里的 remember 会被重置成初始值，
    // 表现就是「收起一个，滑两下全部又展开了」。放到这里按课组 key 存，滑多远都不丢。
    val expandedGroups = remember(report) { mutableStateMapOf<String, Boolean>() }
    ScrollFade(state = listState, modifier = Modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 成绩英雄卡。
            //
            // 平台给的「总分」是**学校认定**口径，和五大类明细相加经常对不上
            // （本校实测：认定 1.00，明细 0.4+0.2+0.5+1.0+1.4=3.5）。
            // 学生对着明细一项项加会发现少了一截，所以主数字用明细合计，
            // 认定值紧跟着写在下面，两个都摆出来。
            item { ScoreHeroCard(report) }

            // ---------- 学分明细（可展开，展示分数来源） ----------
            if (report.groups.isNotEmpty()) {
                item {
                    Text(
                        "学分明细 · 点击展开查看每项记录",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                items(report.groups.size, key = { "group-${report.groups[it].groupName}-$it" }) { idx ->
                    val g = report.groups[idx]
                    val k = "${g.groupName}#$idx"
                    val defaultOpen = g.items.isNotEmpty()
                    GroupCard(
                        g = g,
                        expanded = expandedGroups[k] ?: defaultOpen,
                        onToggle = { expandedGroups[k] = !(expandedGroups[k] ?: defaultOpen) }
                    )
                }
            }

            // ---------- 工作履历 / 获奖信息 ----------
            //
            // 这两块来自成绩单页面（HTML），官方学分接口不返回。
            // 走官方口径时不渲染：否则会出现「暂无工作履历记录」这种假空态 ——
            // 学生明明有记录，只是这个接口没给，看起来就像丢了数据。
            if (!report.official) {
                item {
                    Text(
                        "工作履历",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                item {
                    RecordSection(
                        icon = Icons.Filled.WorkOutline,
                        items = report.jobs,
                        emptyText = "暂无工作履历记录"
                    )
                }

                item {
                    Text(
                        "获奖信息",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }
                item {
                    RecordSection(
                        icon = Icons.Filled.EmojiEvents,
                        items = report.awards,
                        emptyText = "暂无获奖记录"
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
        )
        Text(
            value.ifBlank { "—" },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1
        )
    }
}

/** 可展开课组卡：左侧分数圆标 + 组名 + 记录数，展开显示每条记录 */
@Composable
private fun GroupCard(
    g: ScoreGroup,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    // 展开状态由外层持有，这里只负责画（有记录的课组默认展开，方便直接看到分数来源）
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().clickable { onToggle() }
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 分数圆标
                Box(
                    Modifier
                        .size(40.dp)
                        .background(groupScoreColor(g.totalScore), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        g.totalScore.ifBlank { "0" },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        g.groupName.ifBlank { "未命名课组" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "${g.items.size} 项记录",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${g.totalScore.ifBlank { "0" }} 分",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    if (g.items.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "暂无记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            g.items.forEach { item ->
                                ItemRow(item, showAwardChip = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 课组分数圆标配色：0 分灰色，>0 主色 */
@Composable
private fun groupScoreColor(score: String): Color {
    val v = score.toDoubleOrNull() ?: 0.0
    return if (v > 0) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
}

/** 通用记录行：名称 + 奖项标签 + 分值 */
@Composable
private fun ItemRow(item: ScoreItem, showAwardChip: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.name.ifBlank { "未命名项目" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2
            )
            if (showAwardChip && item.award.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                TagChip(item.award, MaterialTheme.colorScheme.secondary)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "${item.score.ifBlank { "0" }}分",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** 工作履历 / 获奖信息区块 */
@Composable
private fun RecordSection(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    items: List<ScoreItem>,
    emptyText: String
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            if (items.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon, null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        icon, null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "共 ${items.size} 条",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { item ->
                        ItemRow(item, showAwardChip = true)
                    }
                }
            }
        }
    }
}
