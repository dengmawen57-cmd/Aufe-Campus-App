package cn.aufe.campus.ui.fitness

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.api.FitnessStandard
import cn.aufe.campus.data.model.FitnessItemDef
import cn.aufe.campus.data.model.FitnessKind
import cn.aufe.campus.data.model.FitnessResult
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.ui.components.LoadingBox
import cn.aufe.campus.ui.components.SectionCard
import cn.aufe.campus.ui.components.SegmentedPills
import cn.aufe.campus.ui.theme.ColorSuccess
import cn.aufe.campus.ui.theme.ColorWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.round

/**
 * 体测计算（v1.27.3）。
 *
 * 纯离线：评分表在 assets/fitness_standard.json，输入什么当场查表，不联网。
 * 界面是全原生 Compose，不套 WebView —— 用户要的是「填完立刻看到分」。
 */
@Composable
fun FitnessScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val data by produceState<FitnessStandard.Data?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { FitnessStandard.of(ctx) }.getOrNull()
        }
    }

    FeatureScaffold(
        title = "体测计算",
        subtitle = "国家学生体质健康标准 · 自动查表算分",
        onBack = onBack
    ) { padding ->
        val d = data
        if (d == null) {
            LoadingBox(text = "正在准备评分表…")
        } else {
            FitnessContent(d, Modifier.padding(padding))
        }
    }
}

@Composable
private fun FitnessContent(data: FitnessStandard.Data, modifier: Modifier = Modifier) {
    var sex by remember { mutableStateOf("男") }
    var grade by remember { mutableStateOf("大一") }
    // 所有输入都放一个 map 里：换性别/年级时不用重建一堆 state
    val inputs = remember { mutableStateMapOf<String, String>() }

    val defs = data.items(grade, sex)
    // 直接读 inputs，任何一格变动都会触发重组重新算分
    val result = FitnessStandard.compute(data, grade, sex, inputs)
    val started = result.items.any { !it.missing }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(4.dp))

        // ---------- 基本信息 ----------
        SectionCard(title = "基本信息", icon = Icons.Filled.FitnessCenter) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "性别",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(48.dp)
                    )
                    SegmentedPills(
                        options = listOf("男", "女"),
                        selected = if (sex == "男") 0 else 1,
                        onSelect = { sex = if (it == 0) "男" else "女" },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "年级",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(48.dp)
                    )
                    GradePicker(
                        grades = data.grades,
                        grade = grade,
                        onChange = { grade = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---------- 录入 ----------
        SectionCard(
            title = "录入成绩",
            trailing = {
                Text(
                    "${defs.size} 项 · 权重 ${result.weightSum}%",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        ) {
            Column {
                defs.forEachIndexed { index, def ->
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    if (def.kind == FitnessKind.BMI) {
                        BmiInput(
                            data = data,
                            sex = sex,
                            grade = grade,
                            height = inputs["height"].orEmpty(),
                            weight = inputs["weight"].orEmpty(),
                            onHeight = { inputs["height"] = it },
                            onWeight = { inputs["weight"] = it }
                        )
                    } else {
                        ItemInput(
                            def = def,
                            value = inputs[def.key].orEmpty(),
                            hint = passLineText(data, def),
                            onChange = { inputs[def.key] = it }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // ---------- 结果 ----------
        ResultCard(result, started)

        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                onClick = { fillDemo(data, grade, sex, inputs) },
                modifier = Modifier.weight(1f)
            ) { Text("满分示例") }
            TextButton(
                onClick = { inputs.clear() },
                modifier = Modifier.weight(1f)
            ) { Text("清空") }
        }

        Spacer(Modifier.height(4.dp))
        RuleCard()
        Spacer(Modifier.height(24.dp))
    }
}

// ------------------------------------------------------------------ 子组件

@Composable
private fun GradePicker(
    grades: List<String>,
    grade: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(scheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .clickable { open = true }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(grade, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 360.dp)
        ) {
            grades.forEach { g ->
                DropdownMenuItem(
                    text = {
                        Text(
                            g,
                            fontSize = 14.sp,
                            fontWeight = if (g == grade) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (g == grade) scheme.primary else scheme.onSurface
                        )
                    },
                    onClick = {
                        onChange(g)
                        open = false
                    }
                )
            }
        }
    }
}

@Composable
private fun BmiInput(
    data: FitnessStandard.Data,
    sex: String,
    grade: String,
    height: String,
    weight: String,
    onHeight: (String) -> Unit,
    onWeight: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("体重指数 BMI", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            WeightChip(15)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                value = height,
                onChange = onHeight,
                label = "身高 cm",
                modifier = Modifier.weight(1f)
            )
            NumberField(
                value = weight,
                onChange = onWeight,
                label = "体重 kg",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(6.dp))
        val h = height.trim().toDoubleOrNull() ?: 0.0
        val w = weight.trim().toDoubleOrNull() ?: 0.0
        val bmi = data.bmiScore(sex, grade, h, w)
        val range = data.bmiRange(sex, grade)
        Text(
            if (bmi != null) "BMI ${String.format(java.util.Locale.US, "%.1f", bmi.value)} · ${bmi.label} · 单项 ${bmi.score} 分"
            else if (range != null) "正常范围 ${FitnessStandard.fmtNum(range.normalMin)} ~ ${FitnessStandard.fmtNum(range.normalMax)}（100 分）"
            else "填写身高体重后自动算 BMI",
            fontSize = 11.sp,
            color = if (bmi != null) scheme.primary else scheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ItemInput(
    def: FitnessItemDef,
    value: String,
    hint: String,
    onChange: (String) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(def.label, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            WeightChip(def.weight)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                placeholder = {
                    Text(
                        when {
                            def.unit == "毫升" -> "如 4800"
                            def.unit == "分秒" -> "如 3'27\" 或 207"
                            def.unit == "次" -> "如 45"
                            else -> "如 7.3"
                        },
                        fontSize = 13.sp
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (def.kind == FitnessKind.TIME) KeyboardType.Text else KeyboardType.Decimal
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                def.unit,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp)
            )
        }
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(hint, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(label, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun WeightChip(weight: Int) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .background(scheme.primaryContainer, RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text("权重 $weight%", fontSize = 10.sp, color = scheme.onPrimaryContainer)
    }
}

@Composable
private fun ResultCard(result: FitnessResult, started: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val levelColor = when (result.level) {
        "优秀" -> ColorSuccess
        "良好" -> scheme.primary
        "及格" -> ColorWarning
        else -> scheme.error
    }

    SectionCard(title = "测算结果") {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    String.format(java.util.Locale.US, "%.1f", result.total),
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (started) levelColor else scheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "分",
                    fontSize = 14.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .background(levelColor.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        if (started) result.level else "待录入",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (started) levelColor else scheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (result.missingCount == 0) "权重合计 ${result.weightSum}% · ${result.items.size} 项已填齐"
                else "权重合计 ${result.weightSum}% · ${result.items.size} 项，${result.missingCount} 项未填按 0 分计",
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            result.items.forEachIndexed { index, item ->
                if (index > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(scheme.outlineVariant.copy(alpha = 0.4f))
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(6.dp))
                            Text("权重 ${item.weight}%", fontSize = 10.sp, color = scheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (item.missing) "未填写" else item.display,
                            fontSize = 11.sp,
                            color = if (item.missing) scheme.error else scheme.onSurfaceVariant
                        )
                        if (item.note.isNotBlank()) {
                            Text(item.note, fontSize = 10.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.8f))
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${item.score}",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                item.missing -> scheme.onSurfaceVariant
                                item.score >= 60 -> scheme.primary
                                else -> scheme.error
                            }
                        )
                        Text(
                            "加权 ${String.format(java.util.Locale.US, "%.1f", item.weighted)}",
                            fontSize = 10.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleCard() {
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = "计算口径") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "查表规则：从 100 分档往下找，达到哪一档取哪一档；两档之间取低档。",
                "总分 = Σ（单项得分 × 权重），保留 1 位小数，各年级权重合计均为 100%。",
                "等级：≥90 优秀，80–89.9 良好，60–79.9 及格，≤59.9 不及格。",
                "BMI = 体重(kg) ÷ 身高(m)²，保留 1 位小数后判区间。",
                "计时项可填 3'27\"、3:27 或 207（秒）。"
            ).forEach { line ->
                Row {
                    Text("·", fontSize = 12.sp, color = scheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(line, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(2.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(ColorWarning.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Text(
                    "这里算的是标准分（满分 100），不含《标准》里的附加分：男引体向上与 1000 米、女仰卧起坐与 800 米各最多 +10，合计最多 +20。学校上报成绩如含加分，会高于此结果。",
                    fontSize = 11.sp,
                    color = ColorWarning
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 工具

private fun passLineText(data: FitnessStandard.Data, def: FitnessItemDef): String {
    val line = data.passLine(def) ?: return ""
    val text = if (def.kind == FitnessKind.TIME) FitnessStandard.fmtTime(line)
    else FitnessStandard.fmtNum(line)
    val sign = if (def.kind == FitnessKind.HIGH) "≥" else "≤"
    return "及格线：$sign $text${if (def.unit == "分秒") "" else " ${def.unit}"}"
}

/** 满分示例：BMI 取正常范围中值对应的体重，其余项取 100 分档 */
private fun fillDemo(
    data: FitnessStandard.Data,
    grade: String,
    sex: String,
    inputs: MutableMap<String, String>
) {
    val range = data.bmiRange(sex, grade)
    if (range != null) {
        val h = 170.0
        val mid = (range.normalMin + range.normalMax) / 2
        val w = round(mid * (h / 100) * (h / 100) * 10) / 10
        inputs["height"] = FitnessStandard.fmtNum(h)
        inputs["weight"] = FitnessStandard.fmtNum(w)
    }
    data.items(grade, sex).forEach { def ->
        if (def.kind == FitnessKind.BMI) return@forEach
        val top = data.rows(def.table, def.col).firstOrNull() ?: return@forEach
        inputs[def.key] =
            if (def.kind == FitnessKind.TIME) FitnessStandard.fmtTime(top.threshold)
            else FitnessStandard.fmtNum(top.threshold)
    }
}
