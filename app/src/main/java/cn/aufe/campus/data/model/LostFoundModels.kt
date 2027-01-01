package cn.aufe.campus.data.model

/** 失物招领类型（lx：0 丢失物品 / 1 拾取物品） */
enum class LostFoundType(val code: String, val label: String) {
    LOST("0", "丢失物品"),
    FOUND("1", "拾取物品");

    companion object {
        fun fromCode(raw: String?): LostFoundType? = when (raw?.trim()) {
            "0" -> LOST
            "1" -> FOUND
            else -> null
        }

        fun fromLabel(raw: String?): LostFoundType? {
            val s = raw?.trim().orEmpty()
            return when {
                s.contains("丢失") -> LOST
                s.contains("拾取") || s.contains("拾获") -> FOUND
                else -> null
            }
        }
    }
}

/** 失物招领状态（zt：0 找回中 / 1 已找回） */
enum class LostFoundStatus(val code: String, val label: String) {
    SEARCHING("0", "找回中"),
    RECOVERED("1", "已找回");

    companion object {
        fun fromCode(raw: String?): LostFoundStatus? = when (raw?.trim()) {
            "0" -> SEARCHING
            "1" -> RECOVERED
            else -> null
        }

        fun fromLabel(raw: String?): LostFoundStatus? {
            val s = raw?.trim().orEmpty()
            return when {
                s.contains("已找回") -> RECOVERED
                s.contains("找回中") -> SEARCHING
                else -> null
            }
        }
    }
}

data class LostFoundCounts(
    val searching: Int = 0,
    val recovered: Int = 0,
) {
    val total: Int get() = searching + recovered
}

data class LostFoundRow(
    val id: String,
    /** 流程编号（lc） */
    val serial: String,
    val item: String,
    val type: LostFoundType?,
    val typeText: String,
    val place: String,
    val eventDate: String,
    val publishTime: String,
    val status: LostFoundStatus?,
    val statusText: String,
    val claimPlace: String,
    val claimContact: String,
    val handling: String,
    val attachmentIds: String,
) {
    val attachmentCount: Int
        get() = attachmentIds.split(",").count { it.trim().isNotEmpty() }
}

data class LostFoundPage(
    val rows: List<LostFoundRow>,
    val total: Int,
    val dataKey: String,
    val counts: LostFoundCounts? = null,
)

data class LostFoundDetail(
    val billId: String,
    val serial: String,
    val item: String,
    val type: LostFoundType?,
    val typeText: String,
    val place: String,
    val eventDate: String,
    val publishTime: String,
    val status: LostFoundStatus?,
    val statusText: String,
    val claimPlace: String,
    val claimContact: String,
    val handling: String,
    val attachmentCount: Int,
    val publisher: String,
)

/** 失物招领登记表单上下文（workflowid=128027 → 内部流程 132026，表单 -917） */
data class LostFoundFormSession(
    val workflowName: String,
    val requestId: String,
    val internalWorkflowId: String,
    val nodeId: String,
    val formId: String,
    val docCategory: String,
    val maxUploadSizeMb: Int,
    val userId: String,
    val userType: String,
    val initialItem: String,
    val initialPlace: String,
    val initialDate: String,
    /** 发布人联系方式（联动 field324036） */
    val publisherContact: String,
    val rawFormJson: String,
    val linkageChangesJson: String? = null,
) {
    val isEditMode: Boolean
        get() = requestId.toLongOrNull()?.let { it > 0L } == true
}
