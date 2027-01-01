package com.dmw.chaoxinginbox.data

/**
 * 学习通「作业」条目（v1.16.2 新增）。
 *
 * 数据来自课程页 → 作业 tab 里的服务端渲染列表
 * （`mooc1.chaoxing.com/mooc-ans/mooc2/work/list`），不是任务点接口。
 * 两者容易混：
 *
 * | | 来源 | 语义 |
 * |---|---|---|
 * | 任务点 TaskSection | 章节页 `studentcourse` 的 `.catalog_task` | 视频/文档/测验这些「点」看完没有 |
 * | 作业 WorkTask | 作业页 `work/list` 的 `li[data]` | 老师布置的第 N 次作业，交没交、批没批 |
 *
 * 抓包（2026-11-25）确认课程页里作业 tab 的 iframe 指向
 * `work/list?courseId=…&classId=…&cpi=…&ut=s&t=…&stuenc=…&enc=…`，
 * 其中 `enc` 是每门课独立的作业令牌（workEnc），`stuenc` 是课程页的 enc ——
 * 两者缺一个就会返回「无权限」，所以 [WorkRepository] 必须先过一遍课程页把它们取出来。
 */
data class WorkTask(
    val courseId: String,
    val courseName: String,
    val workId: String,
    val answerId: String,
    /** 作业标题，如「第三章 课后作业」 */
    val title: String,
    /** 归类后的状态，见 [STATUS_*] */
    val status: String,
    /** 页面原文状态，如「未交」「待批阅」（繁体也照原样保留） */
    val statusText: String,
    /** 是否互评作业（`div.tag.icon-hp-gy` 或 `.label` 含「互评」） */
    val peerReview: Boolean,
    /** 页面原文的剩余时间描述，如「剩余90小时37分钟」；已截止时为空 */
    val remainText: String,
    /**
     * 由相对时间反推出来的截止时刻（epoch 毫秒）。
     *
     * 列表页只给「剩余 90 小时 37 分钟」这种相对量，没有绝对时间，
     * 所以拿抓取时刻加上剩余时长 —— 误差就是解析到渲染之间的那几秒。
     */
    val deadlineMs: Long?,
    /** 已截止（`.time` 被服务端整个删掉，或者反推出来已经过了） */
    val expired: Boolean,
    /** 详情页直链（`li[data]` 原值，含 workId / answerId / 独立 enc） */
    val detailUrl: String
) {
    val isDone: Boolean get() = status == STATUS_DONE
    val isPending: Boolean get() = status == STATUS_PENDING
    val isGrading: Boolean get() = status == STATUS_GRADING
    val isPeer: Boolean get() = status == STATUS_PEER

    /** 还需要我动手的（没交，或者等着互评别人） */
    val needsAction: Boolean get() = isPending || isPeer

    /**
     * 状态未知（v1.16.6）。
     *
     * 只在「通知兜底」产生的条目上出现：通知只能证明「有这个作业、几号截止」，
     * 不能证明「你没交」。v1.16.4 把它们一律标成「未交」，于是用户已提交、
     * 正在等批阅的作业也被打了红点 —— 这一版改成如实标「待确认」。
     */
    val isUndetermined: Boolean get() = status == STATUS_UNDETERMINED

    val statusLabel: String
        get() = when {
            statusText.isNotBlank() -> statusText
            status == STATUS_PENDING -> "未交"
            status == STATUS_PEER -> "待互评"
            status == STATUS_GRADING -> "待批阅"
            status == STATUS_DONE -> "已完成"
            status == STATUS_UNDETERMINED -> "待确认"
            else -> "未知"
        }

    /** 剩余时间的展示文案；已截止显示「已截止」 */
    fun remainLabel(now: Long = System.currentTimeMillis()): String {
        if (isDone) return ""
        val dl = deadlineMs ?: return if (expired) "已截止" else ""
        val r = Deadline.of(dl, now) ?: return if (expired) "已截止" else ""
        return Deadline.remainText(r)
    }

    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_PEER = "peerreview"
        const val STATUS_GRADING = "grading"
        const val STATUS_DONE = "done"
        /** 通知兜底专用：只知道有这份作业，不知道交没交 */
        const val STATUS_UNDETERMINED = "undetermined"
        const val STATUS_UNKNOWN = "unknown"

        /** 页面上的状态词归类。繁简混用、带不带「交」都要吃得下 */
        fun classify(text: String): String {
            // 去掉所有空白再小写：中文状态词本身没有空格，英文则靠「tobesubmitted」
            // 这种去空格形式匹配，一条正则通吃两种模板
            val s = text.replace(Regex("\\s+"), "").lowercase()
            return when {
                s.contains("未交") || s.contains("未提交") -> STATUS_PENDING
                s.contains("待互评") || s.contains("待互評") -> STATUS_PEER
                s.contains("待批阅") || s.contains("待批閱") || s.contains("待批改") -> STATUS_GRADING
                s.contains("已完成") || s.contains("已批改") || s.contains("已批阅") ||
                    s.contains("已批閱") || s.contains("已互评") || s.contains("已互評") -> STATUS_DONE
                // 服务端按 Accept-Language 下发不同模板，英文界面下状态是
                // "To be Submitted / To be marked / Completed"（v1.16.7 实测）。
                // 顺序有讲究：`tobesubmitted` 必须排在 `submitted` 前面，
                // 否则「未交」会被 `submitted` 判成「已交」——正是反向错判的来源。
                s.contains("tobesubmitted") || s.contains("notsubmitted") ||
                    s.contains("unsubmitted") -> STATUS_PENDING
                s.contains("tobemarked") || s.contains("tobegraded") -> STATUS_GRADING
                s.contains("completed") || s.contains("submitted") ||
                    s.contains("marked") -> STATUS_DONE
                else -> STATUS_UNKNOWN
            }
        }

        /**
         * 排序：未交的排最前（快截止的在上），然后待互评 → 待批阅 → 已完成。
         *
         * 用户打开这一页的动机是「还有什么没做」，所以不能按课程顺序铺 ——
         * 那会把 20 门课里已完成的一堆顶到上面。
         */
        fun sort(list: List<WorkTask>): List<WorkTask> {
            val now = System.currentTimeMillis()
            fun rank(t: WorkTask): Int = when {
                t.isDone -> 4
                t.needsAction && t.deadlineMs != null && t.deadlineMs > now -> 0
                t.needsAction -> 1
                // 待确认：可能没交、也可能交了在等批，排在确定未交之后
                t.isUndetermined -> 2
                else -> 3
            }
            return list.sortedWith(
                Comparator { a, b ->
                    val ra = rank(a)
                    val rb = rank(b)
                    if (ra != rb) return@Comparator ra.compareTo(rb)
                    val da = a.deadlineMs
                    val db = b.deadlineMs
                    when {
                        da == null && db == null -> 0
                        da == null -> 1
                        db == null -> -1
                        else -> da.compareTo(db)
                    }
                }
            )
        }

        fun summary(list: List<WorkTask>, failedCourses: Int): WorkSummary {
            val courses = list.map { it.courseId }.distinct().size
            return WorkSummary(
                total = list.size,
                done = list.count { it.isDone },
                pending = list.count { it.isPending },
                grading = list.count { it.isGrading },
                peer = list.count { it.isPeer },
                courses = courses,
                failedCourses = failedCourses,
                unknown = list.count { it.isUndetermined }
            )
        }
    }
}

/** 一次抓取的结果：作业明细 + 没能取到的课程名 */
data class WorkBatch(
    val tasks: List<WorkTask>,
    val failed: List<String>,
    /** 抓取过程中被踢回登录页（用来区分「没权限」和「登录掉了」） */
    val loginLost: Boolean = false,
    /**
     * 课程页里根本没有作业模块的课程（选修课、只提供教学资源的课）。
     *
     * 单列出来的原因：这类课在旧版被算成「取不到作业」，于是界面显示
     * 「有 3 门课取不到作业列表」，看着像出了故障 —— 其实服务端压根没给
     * 这些课开作业功能。分开之后失败列表才是真的需要排查的。
     */
    val noModule: List<String> = emptyList(),
    /**
     * 每门课的结论（诊断用，v1.16.8）。
     *
     * 之前几版「全绿但真机全空」，就是因为包里没有任何现场信息：
     * 「作业没读出来」到底是没令牌、Referer 被拒、还是被风控拦了，
     * 界面上看不出来，只能靠猜。现在每门课留一行，出了问题一眼能定位。
     */
    val notes: List<String> = emptyList(),
    /** 本次是否被超星风控拦下（9010 验证码）。是的话重试没用，得先过验证码 */
    val blocked: Boolean = false
)

data class WorkSummary(
    val total: Int,
    val done: Int,
    val pending: Int,
    val grading: Int,
    val peer: Int,
    val courses: Int,
    val failedCourses: Int,
    /** 状态待确认（通知兜底没有提交凭证） */
    val unknown: Int = 0
) {
    /** 确定没交的。待确认不算 —— 宁可少报，也别谎报 */
    val todo: Int get() = pending + peer
    /** 已交（含待批阅 / 待互评，都算交过了） */
    val submitted: Int get() = done + grading + peer
    val percent: Int get() = if (total > 0) submitted * 100 / total else 0
    val hasAny: Boolean get() = total > 0
}

/**
 * 从「学习通知」里反推待办作业（v1.16.4 新增的兜底）。
 *
 * 为什么需要这一层：作业列表是服务端渲染的 HTML，结构随时会变；而通知是
 * 另一条独立链路（`notice.chaoxing.com/pc/notice/myNotice`），用户实测
 * 一直是通的。老师发作业时会同时发一条「作业：《xxx》将于 x 月 x 日截止」
 * 的通知，里面**标题和截止时间都有** —— 正好是我们列表页拿不到时的关键信息。
 *
 * 只在作业列表一条都没读到的时候用它，并且界面上必须标来源，
 * 不能让用户以为这就是完整列表（通知可能只有最近几条，也可能老师没发通知）。
 */
object WorkFallback {

    /** 通知标题里的噪声前缀，去掉之后才是作业名 */
    private val PREFIX = Regex("^\\s*(?:【?作业】?|作業)\\s*[：:]\\s*")

    /** 已批阅 / 成绩已出 —— 交了，老师也看过了 */
    private val GRADED = listOf(
        "已批阅", "已批改", "已批閱", "已评阅", "已評閱", "已评分", "已評分",
        "成绩已发布", "成绩发布", "成绩已出", "成绩出来", "批阅完成", "批改完成"
    )

    /** 待批阅 —— 交了，等老师看 */
    private val GRADING = listOf("待批阅", "待批改", "待批閱", "待评分", "待評分", "待评阅")

    /** 提交成功 —— 交了 */
    private val SUBMITTED = listOf(
        "提交成功", "已提交", "已交", "提交完成", "作业已交", "已完成", "已上传"
    )

    /** 待互评 */
    private val PEER = listOf("待互评", "待互評", "互评中", "互評中")

    /** 明确「这份作业已经翻篇」的，不再做成卡片 */
    private val CLOSED = listOf("补交", "重交", "已截止", "已结束", "已过期")

    /**
     * 从通知标题里读提交状态。null = 这就是一条普通的「布置作业」通知，
     * 里面没有任何关于「交没交」的信息。
     *
     * 这就是 v1.16.4 的病根：那时候不看这些词，一律给「未交」，
     * 于是已提交、正在等批阅的作业也被打了红标。
     */
    private fun statusOf(title: String): String? = when {
        GRADED.any { title.contains(it) } -> WorkTask.STATUS_DONE
        GRADING.any { title.contains(it) } -> WorkTask.STATUS_GRADING
        PEER.any { title.contains(it) } -> WorkTask.STATUS_PEER
        SUBMITTED.any { title.contains(it) } -> WorkTask.STATUS_DONE
        else -> null
    }

    /** 归一化：去掉空白和标点，只留实词，用来判断两条通知说的是不是同一份作业 */
    private fun norm(s: String): String =
        s.replace(Regex("[\\s\\u3000·・:：,，.。、\\-—_（）()《》〈〉\\[\\]【】\"'“”‘’]"), "")
            .lowercase()

    private fun tidy(s: String): String = s.replace(Regex("\\s+"), " ").trim()

    fun fromNotices(notices: List<Notice>, now: Long): List<WorkTask> {
        // ① 先把所有「提到作业」的通知收进证据池。
        //
        //    这里**不能**像 v1.16.4 那样把带「已批阅」的直接扔掉 —— 那恰恰是
        //    「这份作业我已经交了」的唯一线索，扔掉之后剩下的全是「布置作业」，
        //    于是每一份都被当成没交。
        data class Doc(
            val n: Notice,
            /** 去掉「作业：」前缀之后的标题 */
            val title: String,
            /** 归一化标题，用于判断两条通知是不是同一份作业 */
            val key: String,
            /** 标题自带的提交状态；null = 只是布置通知 */
            val status: String?,
            val deadline: Long?
        )

        val docs = notices.mapNotNull { n ->
            val raw = tidy(n.title)
            if (raw.isBlank()) return@mapNotNull null
            if (CLOSED.any { raw.contains(it) }) return@mapNotNull null
            val status = statusOf(raw)
            val mentionsWork = raw.contains("作业") || raw.contains("作業")
            if (!mentionsWork) {
                // 标题里连「作业」都没有的，只有带明确的提交/批阅词才当作业通知。
                // 学习通有些提交通知就写成「《大学英语》Unit 6 写作 提交成功」。
                if (status == null) return@mapNotNull null
                if (listOf("提交", "批阅", "批改", "评分", "評分").none { raw.contains(it) }) {
                    return@mapNotNull null
                }
            }
            val clean = raw.replace(PREFIX, "").trim().ifBlank { raw }
            Doc(n, clean, norm(clean), status, n.deadlineMs)
        }
        if (docs.isEmpty()) return emptyList()

        // ② 每份作业一张卡。同一份作业常对应两条通知（「布置」+「已批阅」），
        //    按归一化标题互相包含归成一族，状态取族里最明确的那条。
        class Card(
            var title: String,
            var key: String,
            var status: String?,
            var deadline: Long?,
            var detailUrl: String,
            var id: String
        )

        val cards = ArrayList<Card>()
        docs.forEach { d ->
            val family = docs.filter { o -> o.key.contains(d.key) || d.key.contains(o.key) }
            val known = d.status ?: family.firstNotNullOfOrNull { it.status }
            val dl = d.deadline ?: family.firstNotNullOfOrNull { it.deadline }
            // 既没有截止时间、又看不出状态的通知，对兜底没有任何价值
            if (dl == null && known == null) return@forEach

            val card = cards.firstOrNull { c -> c.key.contains(d.key) || d.key.contains(c.key) }
            if (card == null) {
                cards.add(
                    Card(
                        title = d.title,
                        key = d.key,
                        status = known,
                        deadline = dl,
                        detailUrl = d.n.absoluteDetailUrl,
                        id = d.n.id
                    )
                )
            } else {
                // 标题取更短的那个：「布置」通知里就是纯作业名，
                // 「已批阅」那条往往在后面又缀了一串状态词
                if (d.title.length < card.title.length) card.title = d.title
                if (card.status == null && known != null) card.status = known
                if (card.deadline == null && dl != null) card.deadline = dl
                if (card.detailUrl.isBlank()) card.detailUrl = d.n.absoluteDetailUrl
                if (card.id.isBlank()) card.id = d.n.id
            }
        }

        val out = ArrayList<WorkTask>()
        cards.forEach { c ->
            val deadline = c.deadline
            val status = c.status
            // 已过期、又没有提交凭证的作业，服务端多半已经撤了入口，不再列进待办
            if (status == null && deadline != null && deadline <= now) return@forEach
            out.add(
                WorkTask(
                    courseId = "notice:" + c.id.ifBlank { c.key },
                    courseName = "来自学习通知",
                    workId = "",
                    answerId = "",
                    title = c.title.take(80),
                    // 关键：没有凭证就报「待确认」，绝不替用户断言「未交」
                    status = status ?: WorkTask.STATUS_UNDETERMINED,
                    // 留空，让 statusLabel 按 status 生成文案；
                    // 以前这里写死 "未交"，是这次显示错误的直接原因
                    statusText = "",
                    peerReview = status == WorkTask.STATUS_PEER,
                    remainText = "",
                    deadlineMs = deadline,
                    expired = deadline != null && deadline <= now,
                    detailUrl = c.detailUrl
                )
            )
        }
        return WorkTask.sort(out)
    }
}
