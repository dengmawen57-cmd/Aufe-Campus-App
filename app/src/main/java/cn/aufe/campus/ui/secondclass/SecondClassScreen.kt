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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backpack
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.ScoreReport
import cn.aufe.campus.data.model.SecondClassNews
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.HeroShape
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone
import cn.aufe.campus.ui.components.SectionHeader
import java.util.Locale

/**
 * 第二课堂板块首页（v1.19.0）。
 *
 * 结构与官方 App 的首页对齐：**学分卡 → 八个入口 → 通知公告**。
 * v1.18.0 只做了「活动大厅 / 我的活动」两格，等于把半个平台丢了；
 * 这一版把剩余六个入口（实践团队、学生组织、劳动俱乐部、获奖记录、学分明细、管理活动）
 * 和公告一起搬进来，全部是校园通自己的原生页面，不拉起第二课堂 App、不套 WebView。
 *
 * 为什么首页不做底部 tab：它本身是校园通的一个板块，再叠一层底栏会和主 App 的
 * 导航打架（返回栈里会出现两套"首页"）。改用宫格，进入哪个功能就是一层页面，
 * 返回手势的语义始终是「回到上一级」。
 */
@Composable
fun SecondClassScreen(
    onBack: () -> Unit,
    onOpenHall: () -> Unit,
    onOpenMine: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenClub: () -> Unit,
    onOpenLabor: () -> Unit,
    onOpenPrize: () -> Unit,
    onOpenScore: () -> Unit,
    onOpenManage: () -> Unit,
    onOpenNews: () -> Unit,
    onOpenNewsDetail: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    vm: SecondClassViewModel = viewModel(),
    newsVm: NewsViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val news by newsVm.state.collectAsState()

    LaunchedEffect(Unit) {
        vm.ensureLoaded()
        newsVm.start()
    }

    FeatureScaffold(
        title = "第二课堂",
        subtitle = "学分认定 · 活动报名",
        onBack = onBack,
        actions = {
            IconButton(onClick = {
                vm.refresh()
                newsVm.refresh()
            }) {
                Icon(
                    Icons.Rounded.Refresh, "刷新",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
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
            item(key = "score") {
                ScoreHeroCard(
                    score = state.score,
                    loading = state.scoreLoading,
                    error = state.scoreError,
                    onRetry = { vm.loadScore(force = true) },
                    onOpenDetail = onOpenScore
                )
            }

            item(key = "entries") {
                EntryGrid(
                    onOpenHall = onOpenHall,
                    onOpenMine = onOpenMine,
                    onOpenPractice = onOpenPractice,
                    onOpenClub = onOpenClub,
                    onOpenLabor = onOpenLabor,
                    onOpenPrize = onOpenPrize,
                    onOpenScore = onOpenScore,
                    onOpenManage = onOpenManage
                )
            }

            item(key = "newsHeader") {
                SectionHeader(
                    title = "通知公告",
                    subtitle = if (news.total > 0) "共 ${news.total} 条" else null,
                    action = "查看全部",
                    onAction = onOpenNews
                )
            }

            when {
                news.items.isEmpty() && news.loading -> item(key = "newsLoading") {
                    Text(
                        "正在读取公告…",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp)
                    )
                }

                news.items.isEmpty() && news.error.isNotBlank() -> item(key = "newsError") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            news.error,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { newsVm.refresh() }) { Text("重试", fontSize = 12.sp) }
                    }
                }

                news.items.isEmpty() -> item(key = "newsEmpty") {
                    Text(
                        "暂无通知公告",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp)
                    )
                }

                else -> items(news.items.take(5), key = { "n" + it.id + it.title }) { n ->
                    NewsRow(n) { onOpenNewsDetail(n.id) }
                }
            }

            // 活动大厅 / 我的活动仍是第二课堂最高频的动作，首页底部给一排快捷入口
            item(key = "quickHeader") {
                SectionHeader(title = "最近活动", action = "去活动大厅", onAction = onOpenHall)
            }
            if (state.loading && state.items.isEmpty()) {
                item(key = "actLoading") {
                    Text(
                        "正在读取活动…",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp)
                    )
                }
            } else if (state.items.isEmpty()) {
                item(key = "actEmpty") {
                    Text(
                        if (state.listError.isNotBlank()) state.listError else "暂时没有可报名的活动",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp)
                    )
                }
            } else {
                items(state.items.take(3), key = { "a" + it.id + it.title }) { a ->
                    ActivityCard(a = a, onClick = { onOpenDetail(a.id) })
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 八个入口
// ---------------------------------------------------------------------------

private data class Entry(
    val title: String,
    val sub: String,
    val icon: ImageVector,
    val tone: Int,
    val onClick: () -> Unit
)

@Composable
private fun EntryGrid(
    onOpenHall: () -> Unit,
    onOpenMine: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenClub: () -> Unit,
    onOpenLabor: () -> Unit,
    onOpenPrize: () -> Unit,
    onOpenScore: () -> Unit,
    onOpenManage: () -> Unit
) {
    val entries = listOf(
        Entry("活动大厅", "发现可报名活动", Icons.Rounded.EventAvailable, 0, onOpenHall),
        Entry("我的活动", "报名与参与记录", Icons.Rounded.FactCheck, 1, onOpenMine),
        Entry("实践团队", "寒暑假社会实践", Icons.Rounded.Backpack, 2, onOpenPractice),
        Entry("学生组织", "社团与部门", Icons.Rounded.Groups, 3, onOpenClub),
        Entry("劳动俱乐部", "五大俱乐部与劳动学时", Icons.Rounded.Handyman, 4, onOpenLabor),
        Entry("获奖记录", "竞赛与荣誉", Icons.Rounded.EmojiEvents, 5, onOpenPrize),
        Entry("学分明细", "各模块认定情况", Icons.Rounded.School, 6, onOpenScore),
        Entry("管理活动", "我发起活动的报名审核", Icons.Rounded.Campaign, 7, onOpenManage)
    )
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { e ->
                    EntryTile(e, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EntryTile(e: Entry, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (e.tone % 4) {
        0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        2 -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    ExpressiveCard(
        modifier = modifier,
        onClick = e.onClick,
        shape = RoundedCornerShape(18.dp),
        padding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(e.icon, null, tint = fg, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    e.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    e.sub,
                    fontSize = 10.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 公告条目
// ---------------------------------------------------------------------------

@Composable
internal fun NewsRow(n: SecondClassNews, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(onClick = onClick, padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Rounded.NotificationsNone, null,
                tint = scheme.primary,
                modifier = Modifier.size(16.dp).padding(top = 2.dp)
            )
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    n.title.ifBlank { "未命名公告" },
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 5.dp)) {
                    Text(n.date, fontSize = 10.5.sp, color = scheme.onSurfaceVariant)
                    if (n.typeName.isNotBlank()) {
                        Spacer(Modifier.width(7.dp))
                        Pill(n.typeName, PillTone.Neutral)
                    }
                }
            }
            Icon(
                Icons.Rounded.ChevronRight, null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 学分卡
// ---------------------------------------------------------------------------

@Composable
private fun ScoreHeroCard(
    score: ScoreReport?,
    loading: Boolean,
    error: String,
    onRetry: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(
        shape = HeroShape,
        color = scheme.primaryContainer,
        padding = PaddingValues(18.dp),
        onClick = onOpenDetail
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "第二课堂学分",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimaryContainer.copy(alpha = 0.78f)
            )
            Spacer(Modifier.weight(1f))
            when {
                loading && score == null -> Pill("读取中", PillTone.Neutral)
                score != null -> when (score.adopted) {
                    true -> Pill("已达标", PillTone.Success)
                    false -> Pill("未达标", PillTone.Warning)
                    null -> Unit
                }
            }
        }

        when {
            loading && score == null -> {
                Text(
                    "正在读取学分认定情况…",
                    fontSize = 13.sp,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                )
            }

            score != null -> {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                    Text(
                        fmtScore(score.displayScore),
                        fontSize = 42.sp,
                        fontWeight = FontWeight(800),
                        letterSpacing = (-1.2).sp,
                        color = scheme.onPrimaryContainer
                    )
                    Text(
                        " 分",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 9.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                        if (score.official) {
                            Text(
                                "学校认定 ${fmtScore(score.totalScore)} 分",
                                fontSize = 11.5.sp,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        if (score.evaluationNote.isNotBlank()) {
                            Text(
                                score.evaluationNote,
                                fontSize = 11.sp,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (score.groups.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        score.groups.forEach { g ->
                            val short = shortGroupName(g.groupName)
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(scheme.onPrimaryContainer.copy(alpha = 0.10f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    "$short ${fmtScore(g.totalScore.toDoubleOrNull() ?: 0.0)}",
                                    fontSize = 10.5.sp,
                                    color = scheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            error.isNotBlank() -> {
                Text(
                    error,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 10.dp)
                )
                TextButton(onClick = onRetry, modifier = Modifier.padding(top = 2.dp)) {
                    Text("重新读取", fontSize = 12.sp, color = scheme.onPrimaryContainer)
                }
            }

            else -> Unit
        }
    }
}

// ---------------------------------------------------------------------------
// 工具
// ---------------------------------------------------------------------------

/** 3.5 而不是 3.50；整数不带小数点 */
internal fun fmtScore(v: Double): String {
    if (kotlin.math.abs(v - v.toLong()) < 0.005) return v.toLong().toString()
    return String.format(Locale.CHINA, "%.2f", v).trimEnd('0').trimEnd('.')
}

/**
 * 类目名太长（"智圆行方（智育）"），卡片里只留括号前的四个字。
 * 括号里那部分对"够不够分"没有信息量。
 */
internal fun shortGroupName(name: String): String {
    val base = name.substringBefore('（').substringBefore('(').trim()
    return base.ifBlank { name }.take(6)
}
