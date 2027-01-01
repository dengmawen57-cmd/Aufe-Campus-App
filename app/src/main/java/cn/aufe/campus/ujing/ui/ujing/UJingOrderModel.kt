package cn.aufe.campus.ujing.ui.ujing

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * U净 订单列表的统一数据模型。
 *
 * 四个业务的原始字段差异很大，这里统一成一份：
 *
 * | 业务   | 金额字段            | 单位 | 数据位置          |
 * |--------|--------------------|------|------------------|
 * | 饮水   | payment / payPrice | 元   | data（顶层数组）  |
 * | 洗浴   | payment            | 分   | data.orders       |
 * | 吹风   | payPrice           | 元   | data（顶层数组）  |
 * | 洗衣   | payPrice           | 元   | data（顶层数组）  |
 *
 * ★ 时间坑：所有接口返回的都是带 Z 的 UTC 时间，
 *   直接截字符串会显示成 UTC（比北京早 8 小时）。
 *   统一走 [UJingTime] 转成本地时区再格式化。
 */
data class UJingOrder(
    /** 业务归属，决定图标与配色 */
    val kind: UJingTab,
    /** 订单号/订单 ID，用于去重与点击 */
    val orderId: String,
    /** 门店名，例如「3号楼-饮水机」「A栋-1」 */
    val storeName: String,
    /** 设备编号，例如「05」「06」「01(左)」 */
    val deviceNo: String,
    /** 已格式化的本地时间，例如「11-23 19:01」 */
    val timeText: String,
    /** 展示用金额文本，例如「¥0.08」；空串表示该业务不提供金额 */
    val amountText: String,
    /** 状态文案，例如「已完成」「订单完成」；空串表示无状态字段 */
    val statusText: String,
    /** 洗浴特有：用水量（毫升），0 表示无 */
    val waterMl: Int = 0,
    /** 洗浴特有：本次时长描述，例如「6分2秒」 */
    val durationText: String = "",
) {
    /** 列表项副标题：门店 · 设备号 */
    val whereText: String
        get() = listOfNotNull(
            storeName.ifBlank { null },
            deviceNo.takeIf { it.isNotBlank() }?.let { "$it 号" },
        ).joinToString(" · ")
}

/**
 * 时间格式化。
 *
 * 服务端统一返回 ISO-8601 UTC（`2026-11-23T11:01:11Z`），
 * 必须转成设备本地时区再显示 —— 直接去掉 Z 会差 8 小时。
 */
object UJingTime {

    private val zone: ZoneId = ZoneId.systemDefault()

    /** 完整日期时间：2026-11-23 19:01 */
    private val full = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)

    /** 只有日期：2026-11-23 */
    private val dateOnly = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)

    /**
     * 解析服务端时间串并转本地时区。
     *
     * 兼容三种情况：
     *   1. 标准 ISO UTC      `2026-11-23T11:01:11Z`
     *   2. 带偏移            `2026-11-23T11:01:11+00:00`
     *   3. 已转换的本地串     `2026-11-23 11:01:11`（无 Z，按本地处理）
     *
     * 解析失败返回空串，绝不抛异常 —— 列表页不能因为一条脏数据整页崩。
     */
    fun format(raw: String?, withDate: Boolean = false): String {
        if (raw.isNullOrBlank()) return ""
        val text = raw.trim()
        return runCatching {
            val instant = when {
                // 带 Z 或带偏移：按 ISO 解析
                text.endsWith("Z") || text.contains('+') ||
                    Regex(""".T\d{2}:\d{2}:\d{2}[+-]\d{2}""").containsMatchIn(text) ->
                    Instant.parse(if (text.endsWith("Z")) text else text.replace(" ", "T"))

                // 无时区：服务端偶尔返回已转换的本地时间，直接按本地解析
                else -> {
                    val local = java.time.LocalDateTime.parse(
                        text.replace(" ", "T"),
                        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                    )
                    local.atZone(zone).toInstant()
                }
            }
            val fmt = if (withDate) dateOnly else full
            fmt.format(instant.atZone(zone))
        }.getOrDefault("")
    }

    /** 把秒数转成「6分2秒」，用于洗浴时长展示。 */
    fun duration(seconds: Int): String {
        if (seconds <= 0) return ""
        val m = seconds / 60
        val s = seconds % 60
        return when {
            m <= 0 -> "${s}秒"
            s == 0 -> "${m}分"
            else -> "${m}分${s}秒"
        }
    }

    /** 毫升转「27.9 L」，1L 以上用升，否则用毫升。 */
    fun volume(ml: Int): String {
        if (ml <= 0) return ""
        return if (ml >= 1000) "%.1f L".format(ml / 1000.0) else "$ml ml"
    }
}

/** 金额格式化：分 → ¥x.xx */
fun fenToYuan(fen: Int): String = "¥%.2f".format(fen / 100.0)

/** 金额格式化：已经是元，直接保留两位 */
fun yuanText(yuan: Double): String = "¥%.2f".format(yuan)

/**
 * 充值（店铺小票）账单条目。
 *
 * 对应接口 `POST app/bill/recharge/list`，实测字段：
 *   totalFee / actualIncome / giftAmount 单位都是【分】
 *   时间字段名是 `CreatedAt`（首字母大写），值 ISO UTC
 *   payFlag = 2 表示已支付
 */
data class RechargeBill(
    val orderNo: String,
    /** 面额（分）—— 用户实际付出的金额，余额按这个数增加 */
    val totalFen: Int,
    /** 商户实收（分），扣掉支付通道手续费后的金额，仅作参考不展示为主金额 */
    val actualFen: Int,
    /** 赠送（分） */
    val giftFen: Int,
    /** 已格式化的本地时间 */
    val timeText: String,
    /** 渠道中文，例如「购票（支付宝）」 */
    val channelName: String,
    val paid: Boolean,
) {
    /**
     * 主展示金额用 totalFee。
     *
     * ★ 不能用 actualIncome：那是商户实收，扣过支付通道手续费。
     *   实测 充 2 元 → totalFee=200 但 actualIncome=199（差 1 分）
     *        充 50 元 → totalFee=5000 但 actualIncome=4970（差 30 分）
     *   用户付的是面额，余额加的也是面额，所以展示 totalFee 才对。
     */
    val amountText: String get() = fenToYuan(totalFen)
}
