package cn.aufe.campus.data.model

/** 单项类型：数值越大越好 / 越小越好 / 计时（越小越好）/ BMI（查区间） */
enum class FitnessKind { HIGH, LOW, TIME, BMI }

/** 体测的一个单项，权重随年级变化 */
data class FitnessItemDef(
    val key: String,
    val label: String,
    val unit: String,
    val weight: Int,
    val kind: FitnessKind,
    /** 评分表名，如 `肺活量_男`；BMI 项为空 */
    val table: String = "",
    /** 评分表里的列名，如 `大一大二`；BMI 项为空 */
    val col: String = ""
)

/** 单项得分结果 */
data class FitnessScoreItem(
    val key: String,
    val label: String,
    val weight: Int,
    val display: String,
    val score: Int,
    val weighted: Double,
    val note: String,
    val missing: Boolean
)

/** 总分结果 */
data class FitnessResult(
    val total: Double,
    val level: String,
    val items: List<FitnessScoreItem>,
    val weightSum: Int
) {
    val missingCount: Int get() = items.count { it.missing }
}
