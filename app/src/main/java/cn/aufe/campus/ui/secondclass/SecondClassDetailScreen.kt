package cn.aufe.campus.ui.secondclass

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.aufe.campus.data.model.SecondClassDetail
import cn.aufe.campus.data.model.SecondClassField
import cn.aufe.campus.ui.components.ErrorBox
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.GridPulseLoader
import cn.aufe.campus.ui.components.InfoRow
import cn.aufe.campus.ui.components.Pill
import cn.aufe.campus.ui.components.PillTone

/**
 * 活动详情（v1.18.0）。
 *
 * 信息分三块：**是什么**（标题 + 状态 + 学时）、**什么时候在哪**（时间/地点/人数）、
 * **报名要读的正文**（`formData` 里 FieldType=2 的段落，通常是「活动内容」）。
 * 底部只有一件事可做：报名。
 */
@Composable
fun SecondClassDetailScreen(
    activityId: String,
    onBack: () -> Unit,
    vm: SecondClassViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }

    LaunchedEffect(activityId) { vm.loadDetail(activityId) }
    LaunchedEffect(state.toast) {
        if (state.toast.isNotBlank()) {
            Toast.makeText(context, state.toast, Toast.LENGTH_SHORT).show()
            vm.consumeToast()
        }
    }

    val d = state.detail

    FeatureScaffold(
        title = "活动详情",
        subtitle = listOfNotNull(
            d?.typeName?.ifBlank { null },
            d?.levelName?.ifBlank { null }
        ).joinToString(" · ").ifBlank { "第二课堂" },
        onBack = onBack
    ) { padding ->
        when {
            state.detailLoading && d == null -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) { GridPulseLoader() }

            state.detailError.isNotBlank() && d == null -> Box(Modifier.fillMaxSize().padding(padding)) {
                ErrorBox(
                    message = state.detailError,
                    onRetry = { vm.loadDetail(activityId, force = true) },
                    height = 220.dp
                )
            }

            d == null -> Box(Modifier.fillMaxSize().padding(padding))

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 4.dp,
                    bottom = padding.calculateBottomPadding() + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { HeaderCard(d) }
                item { InfoCard(d) }
                d.paragraphs.forEach { f ->
                    item(key = "p_" + f.name) { ParagraphCard(f) }
                }
                item { ApplyBlock(d, state.applying) { confirm = true } }
            }
        }
    }

    if (confirm && d != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认报名") },
            text = {
                Text(
                    buildString {
                        append(d.title)
                        if (d.hours.isNotBlank()) append("\n学时：").append(d.hours)
                        if (d.applyIsNeedExam) append("\n该活动需要审核，提交后等待主办方通过")
                    },
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.apply(d.id.ifBlank { activityId })
                }) { Text("确认报名") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("再想想") }
            }
        )
    }
}

// ---------------------------------------------------------------------------

@Composable
private fun HeaderCard(d: SecondClassDetail) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    d.title.ifBlank { "未命名活动" },
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 26.sp,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(d.statusText, toneOf(d))
                    if (d.levelName.isNotBlank()) {
                        Spacer(Modifier.width(5.dp))
                        Pill(d.levelName, PillTone.Brand)
                    }
                    if (d.isMember) {
                        Spacer(Modifier.width(5.dp))
                        Pill("已报名", PillTone.Success)
                    }
                }
            }
            if (d.hours.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Column(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(scheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        d.hours,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer
                    )
                    Text("学时", fontSize = 9.5.sp, color = scheme.onPrimaryContainer.copy(alpha = 0.72f))
                }
            }
        }
    }
}

@Composable
private fun InfoCard(d: SecondClassDetail) {
    // 固定几行已经覆盖了时间/报名/地点之外的主要信息；
    // formData 里的同名字段（活动对象、活动地点…）接着往下排，避免重复两遍。
    val fixed = listOf("活动对象", "活动地点", "活动内容", "主办方", "主办单位", "负责人", "活动时间", "报名时间")
    val extra = d.infoFields.filter { f -> fixed.none { it == f.name } }

    // "活动地点"单独提出来放固定行，比混在动态字段里好找
    val place = d.infoFields.firstOrNull { it.name.contains("地点") }?.plainValue.orEmpty()

    ExpressiveCard(padding = PaddingValues(16.dp)) {
        InfoRow("活动时间", d.timeText)
        InfoRow("报名时间", d.applyTimeText)
        if (place.isNotBlank()) InfoRow("活动地点", place)
        InfoRow("人数限制", d.peopleText)
        InfoRow("已报名", "${d.memberNum} 人")
        if (d.clubName.isNotBlank()) InfoRow("主办社团", d.clubName)
        if (d.chargeUserName.isNotBlank()) InfoRow("负责人", d.chargeUserName)
        if (d.className.isNotBlank()) InfoRow("面向班级", d.className)
        extra.forEach { InfoRow(it.name, it.plainValue) }
    }
}

@Composable
private fun ParagraphCard(f: SecondClassField) {
    val scheme = MaterialTheme.colorScheme
    ExpressiveCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(scheme.primary)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                f.name.ifBlank { "活动内容" },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            f.plainValue,
            fontSize = 13.sp,
            lineHeight = 21.sp,
            color = scheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ApplyBlock(d: SecondClassDetail, applying: Boolean, onApply: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    when {
        d.isMember -> Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.tertiaryContainer)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "你已报名这个活动",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onTertiaryContainer
            )
        }

        d.canApply -> Column {
            Button(
                onClick = onApply,
                enabled = !applying,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.HowToReg, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    when {
                        applying -> "正在提交…"
                        d.applyIsNeedExam -> "报名（需审核）"
                        else -> "立即报名"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "报名由主办方审核，通过后学时自动计入第二课堂学分。",
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        else -> Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surfaceContainerHigh)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (d.state == 5) "活动已完结" else "该活动无需在线报名",
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

private fun toneOf(d: SecondClassDetail): PillTone = when (d.state) {
    5 -> PillTone.Neutral
    3, 4 -> PillTone.Success
    else -> PillTone.Warning
}
