package cn.aufe.campus.data.api

import android.content.Context
import cn.aufe.campus.data.model.FitnessItemDef
import cn.aufe.campus.data.model.FitnessKind
import cn.aufe.campus.data.model.FitnessResult
import cn.aufe.campus.data.model.FitnessScoreItem
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * 体测得分计算（《国家学生体质健康标准（2014 年修订）》）。
 *
 * 评分表来自 assets/fitness_standard.json —— 由用户提供的离线计算器页面里
 * 内嵌的 16 张表原样导出，只做结构转换，不改任何一个数值。
 *
 * 纯逻辑部分（[Data.items] / [compute] / [parseTime]）不依赖 Android，
 * 单测直接喂 JSON 即可跑。
 */
object FitnessStandard {

    /** 评分表一行：达到 / 不超过 [threshold] 得 [score] 分 */
    data class Row(val score: Int, val threshold: Double)

    /** BMI 分段：低体重 / 正常 / 超重 / 肥胖 */
    data class BmiRange(
        val lowMax: Double,
        val normalMin: Double,
        val normalMax: Double,
        val overMin: Double,
        val overMax: Double,
        val obeseMin: Double
    )

    data class BmiScore(val value: Double, val raw: Double, val score: Int, val label: String)

    class Data(
        val grades: List<String>,
        val tables: Map<String, Map<String, List<Row>>>,
        val bmi: Map<String, Map<String, BmiRange>>
    ) {

        fun rows(table: String, col: String): List<Row> = tables[table]?.get(col).orEmpty()

        fun bmiRange(sex: String, grade: String): BmiRange? = bmi[sex]?.get(bmiColFor(grade))

        /** 该年级 + 性别的全部测试项，顺序与官方一致 */
        fun items(grade: String, sex: String): List<FitnessItemDef> {
            val idx = grades.indexOf(grade)
            val g = if (idx >= 0) idx else grades.size - 4
            val p12 = g < 2
            val p34 = g in 2..3
            val p56 = g in 4..5
            val hi = g >= 6
            val c = colFor(grade)

            val out = mutableListOf(
                FitnessItemDef("bmi", "体重指数 BMI", "", 15, FitnessKind.BMI),
                FitnessItemDef("肺活量", "肺活量", "毫升", 15, FitnessKind.HIGH, "肺活量_$sex", c),
                FitnessItemDef("50米跑", "50 米跑", "秒", 20, FitnessKind.LOW, "50米跑_$sex", c),
                FitnessItemDef(
                    "坐位体前屈", "坐位体前屈", "厘米",
                    if (p12) 30 else if (p34) 20 else 10,
                    FitnessKind.HIGH, "坐位体前屈_$sex", c
                )
            )
            if (p12 || p34 || p56) {
                out += FitnessItemDef(
                    "跳绳", "1 分钟跳绳", "次",
                    if (p12 || p34) 20 else 10,
                    FitnessKind.HIGH, "跳绳_$sex", grade
                )
            }
            if (p34 || p56) {
                out += FitnessItemDef(
                    "仰卧起坐小学", "1 分钟仰卧起坐", "次",
                    if (p34) 10 else 20,
                    FitnessKind.HIGH, "力量_$sex", grade
                )
            }
            if (p56) {
                out += FitnessItemDef(
                    "50x8", "50 米×8 往返跑", "分秒", 10,
                    FitnessKind.TIME, "耐力_$sex", grade
                )
            }
            if (hi) {
                out += FitnessItemDef("立定跳远", "立定跳远", "厘米", 10, FitnessKind.HIGH, "立定跳远_$sex", c)
                out += FitnessItemDef(
                    "力量", if (sex == "男") "引体向上" else "1 分钟仰卧起坐", "次", 10,
                    FitnessKind.HIGH, "力量_$sex", c
                )
                out += FitnessItemDef(
                    "耐力", if (sex == "男") "1000 米跑" else "800 米跑", "分秒", 20,
                    FitnessKind.TIME, "耐力_$sex", c
                )
            }
            return out
        }

        /** 查表：从 100 分档往下找，命中哪档取哪档；都不到按 0 分 */
        fun lookup(item: FitnessItemDef, value: Double): Row? {
            val list = rows(item.table, item.col)
            for (r in list) {
                val hit = when (item.kind) {
                    FitnessKind.LOW, FitnessKind.TIME -> value <= r.threshold + 1e-9
                    else -> value >= r.threshold - 1e-9
                }
                if (hit) return r
            }
            return null
        }

        /** 及格线（60 分档）对应的成绩，用于输入框下的提示 */
        fun passLine(item: FitnessItemDef): Double? =
            rows(item.table, item.col).firstOrNull { it.score == 60 }?.threshold
                ?: rows(item.table, item.col).lastOrNull()?.threshold

        fun bmiScore(sex: String, grade: String, heightCm: Double, weightKg: Double): BmiScore? {
            val h = heightCm / 100.0
            if (h <= 0 || weightKg <= 0) return null
            val raw = weightKg / (h * h)
            val v = round(raw * 10) / 10
            val b = bmiRange(sex, grade) ?: return null
            val (score, label) = when {
                v <= b.lowMax -> 80 to "低体重"
                v in b.normalMin..b.normalMax -> 100 to "正常"
                v in b.overMin..b.overMax -> 80 to "超重"
                v >= b.obeseMin -> 60 to "肥胖"
                else -> 0 to "超出评分表范围"
            }
            return BmiScore(v, raw, score, label)
        }
    }

    // ---------------------------------------------------------------- 计算

    /**
     * 算总分。
     * [raw] 里 `height` / `weight` 是厘米与千克，其余键与 [Data.items] 的 key 对应，
     * 计时项允许 `3'27"` / `3:27` / `207`（秒）三种写法。
     */
    fun compute(data: Data, grade: String, sex: String, raw: Map<String, String>): FitnessResult {
        var sum = 0.0
        var weightSum = 0
        val items = data.items(grade, sex).map { d ->
            weightSum += d.weight
            var score = 0
            var display = "未填写"
            var note = ""
            var missing = true

            if (d.kind == FitnessKind.BMI) {
                val h = raw["height"]?.trim()?.toDoubleOrNull() ?: 0.0
                val w = raw["weight"]?.trim()?.toDoubleOrNull() ?: 0.0
                val r = data.bmiScore(sex, grade, h, w)
                if (r != null) {
                    missing = false
                    score = r.score
                    display = "${fmt1(r.value)}（${r.label}）"
                    note = "身高 ${fmtNum(h)} cm / 体重 ${fmtNum(w)} kg，原始值 ${fmt2(r.raw)}"
                }
            } else {
                val text = raw[d.key]?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    val v = if (d.kind == FitnessKind.TIME) parseTime(text) else text.toDoubleOrNull()
                    if (v != null) {
                        missing = false
                        val hit = data.lookup(d, v)
                        score = hit?.score ?: 0
                        display = if (d.kind == FitnessKind.TIME) "${fmtTime(v)} ${d.unit}"
                        else "${fmtNum(v)} ${d.unit}"
                        note = if (hit != null) {
                            val sign = if (d.kind == FitnessKind.HIGH) "≥" else "≤"
                            "命中 ${hit.score} 分档（标准 $sign ${fmtTh(hit.threshold, d.kind)}${if (d.unit == "分秒") "" else " ${d.unit}"}）"
                        } else {
                            "低于评分表最低档，按 0 分计"
                        }
                    } else {
                        display = "输入无效：$text"
                    }
                }
            }

            val weighted = score * d.weight / 100.0
            sum += weighted
            FitnessScoreItem(d.key, d.label, d.weight, display, score, weighted, note, missing)
        }
        val total = round(sum * 10) / 10
        return FitnessResult(total, levelOf(total), items, weightSum)
    }

    fun levelOf(total: Double): String = when {
        total >= 90 -> "优秀"
        total >= 80 -> "良好"
        total >= 60 -> "及格"
        else -> "不及格"
    }

    /** 计时输入：`3'27"`、`3:27`、`207` 都认，返回秒 */
    fun parseTime(input: String): Double? {
        var t = input.trim()
            .replace("″", "\"")
            .replace("”", "\"")
            .replace("’", "'")
            .replace("′", "'")
            .replace("：", ":")
            .replace(":", "'")
            .replace("分", "'")
            .replace("秒", "")
            .replace(" ", "")
        Regex("^(\\d+)'(\\d+(?:\\.\\d+)?)\"?$").find(t)?.let {
            return it.groupValues[1].toDouble() * 60 + it.groupValues[2].toDouble()
        }
        return t.toDoubleOrNull()
    }

    fun fmtTime(seconds: Double): String {
        val m = (seconds / 60).toInt()
        val s = (seconds - m * 60).roundToInt()
        return "$m'${if (s < 10) "0$s" else "$s"}\""
    }

    private fun fmtTh(v: Double, kind: FitnessKind): String =
        if (kind == FitnessKind.TIME) fmtTime(v) else fmtNum(v)

    /** 去掉没意义的小数：4800 不显示成 4800.0 */
    fun fmtNum(v: Double): String =
        if (abs(v - round(v)) < 1e-9) round(v).toInt().toString()
        else String.format(Locale.US, "%.1f", v)

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun colFor(grade: String): String = when (grade) {
        "大一", "大二" -> "大一大二"
        "大三", "大四" -> "大三大四"
        else -> grade
    }

    private fun bmiColFor(grade: String): String =
        if (grade in setOf("大一", "大二", "大三", "大四")) "大学" else grade

    // ---------------------------------------------------------------- 数据

    @Volatile
    private var cache: Data? = null

    /** 读 assets 里的评分表，进程内只解析一次 */
    fun of(context: Context): Data = cache ?: synchronized(this) {
        cache ?: parse(context.assets.open("fitness_standard.json").bufferedReader().use { it.readText() })
            .also { cache = it }
    }

    fun parse(json: String): Data {
        val o = JSONObject(json)

        val gArr = o.getJSONArray("grades")
        val grades = (0 until gArr.length()).map { gArr.getString(it) }

        val tObj = o.getJSONObject("tables")
        val tables = mutableMapOf<String, Map<String, List<Row>>>()
        for (name in tObj.keys()) {
            val cols = tObj.getJSONObject(name)
            val colMap = mutableMapOf<String, List<Row>>()
            for (col in cols.keys()) {
                val arr = cols.getJSONArray(col)
                colMap[col] = (0 until arr.length()).map { i ->
                    val pair = arr.getJSONArray(i)
                    Row(pair.getInt(0), pair.getDouble(1))
                }
            }
            tables[name] = colMap
        }

        val bObj = o.getJSONObject("bmi")
        val bmi = mutableMapOf<String, Map<String, BmiRange>>()
        for (sex in bObj.keys()) {
            val byGrade = bObj.getJSONObject(sex)
            val m = mutableMapOf<String, BmiRange>()
            for (g in byGrade.keys()) {
                val x = byGrade.getJSONObject(g)
                val normal = x.getJSONArray("normal")
                val over = x.getJSONArray("over")
                m[g] = BmiRange(
                    lowMax = x.getDouble("lowMax"),
                    normalMin = normal.getDouble(0),
                    normalMax = normal.getDouble(1),
                    overMin = over.getDouble(0),
                    overMax = over.getDouble(1),
                    obeseMin = x.getDouble("obeseMin")
                )
            }
            bmi[sex] = m
        }

        return Data(grades, tables, bmi)
    }
}
