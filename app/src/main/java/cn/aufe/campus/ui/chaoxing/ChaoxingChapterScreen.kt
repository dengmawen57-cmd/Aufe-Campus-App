package cn.aufe.campus.ui.chaoxing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.ui.components.EmptyBox
import cn.aufe.campus.ui.components.FeatureScaffold
import com.dmw.chaoxinginbox.data.CourseTasks
import com.dmw.chaoxinginbox.data.Deadline
import com.dmw.chaoxinginbox.data.TaskChapter
import com.dmw.chaoxinginbox.data.TaskSection
import kotlinx.coroutines.delay

/**
 * 某门课的章节任务点明细（v1.13.0）。
 *
 * 数据结构是两级：章节（第 N 章）→ 小节（1.1 / 1.2 …），每个小节带
 * 「共 N 个任务点、M 个未完成」。服务端只给到"节"这一层，不再往下拆。
 */
@Composable
fun ChaoxingChapterScreen(
    course: CourseTasks,
    onBack: () -> Unit,
    onOpenWeb: (String) -> Unit = {}
) {
    FeatureScaffold(
        title = course.name.ifBlank { "章节任务点" },
        subtitle = "${course.completed}/${course.total} 个任务点",
        onBack = onBack,
        actions = {
            IconButton(onClick = { onOpenWeb(course.chapterUrl) }) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = "网页版章节")
            }
        }
    ) { padding ->
        // 倒计时每 30 秒重算一次，页面开着不动也不会停在"剩 59 分钟"上
        var tick by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000L)
                tick = System.currentTimeMillis()
            }
        }
        FadeLazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "head") { CourseHead(course, tick) }
            if (course.chapters.isEmpty()) {
                item(key = "empty") { EmptyBox("该课程没有解析到章节目录", 200.dp) }
            } else {
                items(course.chapters, key = { "${it.num}|${it.name}" }) { ch ->
                    ChapterCard(ch, tick)
                }
            }
        }
    }
}

@Composable
private fun CourseHead(course: CourseTasks, now: Long) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${course.percent}%",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${course.completed} / ${course.total} 个任务点",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "${course.chapterCount} 章 · ${course.sectionCount} 节 · " +
                            "${course.pendingSections} 节待完成",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { course.percent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f)
            )
            // v1.14.2：这门课最近一个未完成小节的截止时间
            val near = course.nearestDeadline(now)
            if (near != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "最近截止",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        near.sectionTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Deadline.remainText(near.remain),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (near.remain.expired)
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterCard(ch: TaskChapter, now: Long) {
    val pending = ch.pendingSections
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
        )
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "第 ${ch.num} 章",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    ch.name.ifBlank { "未命名章节" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (pending > 0) {
                    Text(
                        "$pending/${ch.sectionCount} 待完成",
                        fontSize = 11.sp,
                        color = PENDING_COLOR
                    )
                } else if (ch.sectionCount > 0) {
                    Text(
                        "全部完成",
                        fontSize = 11.sp,
                        color = DONE_COLOR
                    )
                }
            }
            if (ch.items.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                ch.items.forEach { sec -> SectionRow(sec, now) }
            }
        }
    }
}

@Composable
private fun SectionRow(sec: TaskSection, now: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (sec.isPending) PENDING_COLOR.copy(alpha = 0.12f)
                    else DONE_COLOR.copy(alpha = 0.12f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                sec.num.ifBlank { "·" },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = if (sec.isPending) PENDING_COLOR else DONE_COLOR,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            sec.name.ifBlank { "未命名小节" },
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                sec.statusText,
                fontSize = 11.sp,
                color = when {
                    sec.unfinished > 0 -> PENDING_COLOR
                    sec.status == "completed" || sec.status == "done" -> DONE_COLOR
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            // v1.14.2：未完成且学习通给了截止时间的，显示倒计时
            val rem = sec.remaining(now)
            if (rem != null) {
                Spacer(Modifier.height(3.dp))
                DeadlineBadge(rem)
            }
        }
    }
}

/** 倒计时小徽标：不足 24 小时红、3 天内橙、其余绿、过期灰 */
@Composable
private fun DeadlineBadge(rem: Deadline.Remain) {
    val level = Deadline.level(rem)
    val color = when (level) {
        Deadline.Level.URGENT -> Color(0xFFD32F2F)
        Deadline.Level.SOON -> Color(0xFFF57C00)
        Deadline.Level.NORMAL -> Color(0xFF2E7D32)
        Deadline.Level.EXPIRED -> Color(0xFF757575)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            Deadline.compactText(rem),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1
        )
    }
}

private val DONE_COLOR = Color(0xFF2E7D32)
private val PENDING_COLOR = Color(0xFFE65100)
