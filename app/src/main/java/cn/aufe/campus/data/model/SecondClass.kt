package cn.aufe.campus.data.model

/**
 * 第二课堂（爱安财平台）活动条目。
 *
 * 字段与官方 App 的 `/User/Activity/DoGetPageList` 一一对应，
 * 但**没有**照搬它的 `Activity` 类：那边带了一堆首页推荐才用的字段
 * （clubId、addTime…），校园通只用列表卡片需要的这些，少一层噪音。
 */
data class SecondClassActivity(
    val id: String = "",
    val title: String = "",
    val typeName: String = "",
    val levelName: String = "",
    val hourNum: Double = 0.0,
    val state: Int = 0,
    val stateName: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val chargeUserName: String = "",
    val clubName: String = "",
    val memberNum: Int = 0,
    val isNeedApply: Boolean = false
) {
    /** 5 = 已完结 */
    val finished: Boolean get() = state == 5

    /** 3 = 审核通过（可正常报名/参加） */
    val approved: Boolean get() = state == 3

    /** 状态胶囊文案：接口没给 stateName 时按 state 兜一个，别显示「未知」 */
    val statusText: String
        get() = stateName.ifBlank {
            when (state) {
                1 -> "待审核"
                2 -> "审核中"
                3 -> "已通过"
                4 -> "进行中"
                5 -> "已完结"
                else -> "进行中"
            }
        }

    /** 学时：整数不带小数位，3.5 保留一位 */
    val hours: String
        get() = if (hourNum <= 0.0) "" else
            if (hourNum == hourNum.toLong().toDouble()) hourNum.toLong().toString()
            else String.format(java.util.Locale.CHINA, "%.1f", hourNum)

    /** 开始时间只保留到分钟：接口给的是 `2026-11-20 14:00:00`，秒没意义 */
    val startShort: String get() = startTime.take(16).ifBlank { "—" }
}

/** 一页活动 */
data class SecondClassPage(
    val items: List<SecondClassActivity> = emptyList(),
    val total: Int = 0,
    val pageIndex: Int = 1,
    val pageSize: Int = 10
) {
    /**
     * 还能不能翻下一页。
     *
     * 平台的 `pageInfo.TotalItemCount` 有时是 0（个别分类下不返回），
     * 所以不能只信它：total 不可用时用「这一页是不是满的」来判断。
     */
    val hasMore: Boolean
        get() = if (total > 0) items.size + (pageIndex - 1) * pageSize < total
        else items.size >= pageSize
}

/** 活动分类（一级） */
data class SecondClassType(val id: String = "", val name: String = "")

/** 活动详情里的一条动态字段（活动对象 / 活动地点 / 活动内容 …） */
data class SecondClassField(
    val name: String = "",
    val value: String = "",
    /** 1 = 单行信息，2 = 段落（活动内容那种整段文字） */
    val fieldType: Int = 1
) {
    /** 去掉网页标签：`formData` 里的「活动内容」常带 <p>/<br>，直接显示会露出尖括号 */
    val plainValue: String
        get() = value
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}

/** 活动详情 */
data class SecondClassDetail(
    val id: String = "",
    val title: String = "",
    val state: Int = 0,
    val typeName: String = "",
    val typeItemName: String = "",
    val levelName: String = "",
    val hourNum: Double = 0.0,
    val startTime: String = "",
    val endTime: String = "",
    val applyStartTime: String = "",
    val applyEndTime: String = "",
    val chargeUserName: String = "",
    val clubName: String = "",
    val className: String = "",
    val memberNum: Int = 0,
    /** -1 = 不限人数 */
    val peopleNum: Int = -1,
    val isMember: Boolean = false,
    val isNeedApply: Boolean = false,
    val applyIsNeedExam: Boolean = false,
    val fields: List<SecondClassField> = emptyList()
) {
    val hours: String
        get() = if (hourNum <= 0.0) "" else
            if (hourNum == hourNum.toLong().toDouble()) hourNum.toLong().toString()
            else String.format(java.util.Locale.CHINA, "%.1f", hourNum)

    val statusText: String
        get() = when (state) {
            1 -> "待审核"
            2 -> "审核中"
            3 -> "已通过"
            4 -> "进行中"
            5 -> "已完结"
            else -> "进行中"
        }

    val peopleText: String get() = if (peopleNum < 0) "不限" else "$peopleNum 人"

    val applyTimeText: String
        get() = if (!isNeedApply) "无需报名"
        else if (applyStartTime.isBlank() && applyEndTime.isBlank()) "—"
        else "${applyStartTime.ifBlank { "—" }} 至 ${applyEndTime.ifBlank { "—" }}"

    val timeText: String
        get() = if (startTime.isBlank() && endTime.isBlank()) "—"
        else "${startTime.ifBlank { "—" }} 至 ${endTime.ifBlank { "—" }}"

    /** 能不能点报名：需要报名、还没参加、活动没完结 */
    val canApply: Boolean get() = isNeedApply && !isMember && state != 5

    /** 段落型字段（活动内容、参与须知…） */
    val paragraphs: List<SecondClassField> get() = fields.filter { it.fieldType == 2 && it.plainValue.isNotBlank() }

    /** 单行字段（活动对象、活动地点…） */
    val infoFields: List<SecondClassField> get() = fields.filter { it.fieldType != 2 && it.plainValue.isNotBlank() }
}

// ---------------------------------------------------------------------------
// v1.19.0：补齐官方第二课堂首页的八个入口
// （实践团队 / 学生组织 / 劳动俱乐部 / 获奖记录 / 学分明细 / 管理活动 / 通知公告）
// ---------------------------------------------------------------------------

/** 通用分页壳：团队、社团、公告、获奖都用它，省得每个模块各写一个 */
data class SecondClassPaged<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val pageIndex: Int = 1,
    val pageSize: Int = 10
) {
    /** 同 [SecondClassPage.hasMore]：TotalItemCount 为 0 时退回「本页是否满」 */
    val hasMore: Boolean
        get() = if (total > 0) items.size + (pageIndex - 1) * pageSize < total
        else items.size >= pageSize
}

/** 通知公告（列表条目） */
data class SecondClassNews(
    val id: String = "",
    val title: String = "",
    val typeName: String = "",
    val addTime: String = "",
    val addUserName: String = ""
) {
    /** 2021-12-18 11:05:00 → 2021-12-18 */
    val date: String get() = addTime.take(10).ifBlank { "—" }
}

/** 通知公告正文 */
data class SecondClassNewsDetail(
    val id: String = "",
    val title: String = "",
    val addTime: String = "",
    val addUserName: String = "",
    val typeName: String = "",
    val content: String = ""
) {
    /** 正文是富文本，剥掉标签再上屏；顺带把连续空行收一收 */
    val plainContent: String
        get() = content
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
            .replace(Regex("(?i)</div>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}

/**
 * 学生组织（社团）。
 *
 * [relation]：0 = 全部组织，1 = 我加入的，2 = 我管理的 —— 官方 App 用三个分段切换，
 * 用的却是三个不同接口（DoGetPageList / DoGetJoinList / DoGetManageList）。
 */
data class SecondClassClub(
    val id: String = "",
    val name: String = "",
    val typeName: String = "",
    val departName: String = "",
    val managerName: String = "",
    val chairmanNo: String = "",
    val memberNum: Int = 0,
    val stateName: String = "",
    val addTime: String = "",
    val desc: String = "",
    val relation: Int = 0
)

/** 学生组织详情 */
data class SecondClassClubDetail(
    val id: String = "",
    val name: String = "",
    val typeName: String = "",
    val departName: String = "",
    val chairman: String = "",
    val desc: String = "",
    val isEnable: Boolean = true,
    /** 接口在详情里单独给了 isMember / isManager，用来决定显示「申请加入」还是「退出」 */
    val isMember: Boolean = false,
    val isManager: Boolean = false
)

/** 获奖记录 */
data class SecondClassPrize(
    val id: String = "",
    val title: String = "",
    val typeName: String = "",
    val levelName: String = "",
    val addTime: String = "",
    val stateName: String = ""
) {
    val date: String get() = addTime.take(10).ifBlank { "—" }
}

/** 寒暑假社会实践批次 */
data class SecondClassSession(
    val id: String = "",
    val name: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val typeName: String = "",
    val enabled: Boolean = false
)

/** 实践团队 */
data class SecondClassTeam(
    val id: String = "",
    val name: String = "",
    val themeName: String = "",
    val chargeUserName: String = "",
    val teamTypeName: String = "",
    val practiceThemeName: String = "",
    val departName: String = "",
    val address: String = "",
    val stateName: String = "",
    val state: Int = 0,
    val memberNum: Int = 0,
    val addTime: String = ""
) {
    /** 驳回/待审/通过三档，接口没给名字时按 state 兜底（0 待审，1 通过，2 驳回） */
    val statusText: String
        get() = stateName.ifBlank {
            when (state) {
                0 -> "待审核"
                1 -> "已通过"
                2 -> "已驳回"
                else -> "已提交"
            }
        }

    val approved: Boolean get() = state == 1 || stateName.contains("通过")

    /** 草稿（还能改、能删）：平台 State=1 时叫「待提交」 */
    val draft: Boolean
        get() = state == 1 || stateName.contains("待提交") || stateName.contains("草稿")

    /** 已提交（只读，只能撤回）：State=2 起平台会拒掉 DoUpdate / DoDelete */
    val submitted: Boolean
        get() = !draft && state >= 2
}

/** 实践团队的一名成员（`/User/PracticeTeamMember/DoGetPageList`） */
data class TeamMember(
    val id: String = "",
    val userNo: String = "",
    val name: String = "",
    val captain: Boolean = false,
    val addTime: String = ""
) {
    val displayName: String get() = name.ifBlank { userNo }
}

/**
 * 一条活动报名申请（管理活动 → 报名审核）。
 *
 * [isAgree]：0 待审 / 1 通过 / 2 拒绝。平台在不同接口里把状态叫 IsAgree、
 * State、GetConfirmState，解析时已经统一成这个字段。
 */
data class SecondClassApply(
    val id: String = "",
    val name: String = "",
    val userNo: String = "",
    val memberTypeName: String = "",
    val reason: String = "",
    val addTime: String = "",
    val isAgree: Int = 0,
    val replyComment: String = ""
) {
    val statusText: String
        get() = when (isAgree) {
            1 -> "已通过"
            2 -> "已拒绝"
            else -> "待审核"
        }

    val pending: Boolean get() = isAgree != 1 && isAgree != 2
}

/**
 * 下拉选项：`ID` 是接口主键，`Code` 是学院那种编码（提交时要的是 Code，不是 ID），
 * `Name` 是显示文本。同一个类同时给学院、省份、城市、主题、类型用。
 */
data class SecondClassOption(
    val id: String = "",
    val code: String = "",
    val name: String = ""
) {
    /** 提交时优先用 Code（学院），没有就用 ID */
    val key: String get() = code.ifBlank { id }
}

/**
 * 团队申报表单里的一个字段（`/User/PracticeTeam/DoGetFormList`）。
 *
 * 提交时**字段 ID 直接当参数名**——这是平台的非常规做法，
 * 试出来的：`489cba06…=5` 能被识别，而 `Form[489c…]` 不行。
 */
data class SecondClassTeamField(
    val id: String = "",
    val name: String = "",
    /** 2 多行文本 / 3 数字 / 4 金额 / 9 单选（选项在 [regular] 里，逗号分隔） */
    val fieldType: Int = 2,
    val must: Boolean = false,
    val regular: String = "",
    val value: String = ""
) {
    val options: List<String>
        get() = regular.split(',', '，').map { it.trim() }.filter { it.isNotBlank() }

    val multiline: Boolean get() = fieldType == 2

    val numeric: Boolean get() = fieldType == 3 || fieldType == 4

    val placeholder: String
        get() = when (fieldType) {
            3 -> "请输入数字"
            4 -> "请输入金额"
            9 -> "请选择"
            else -> "请输入$name"
        }
}

/**
 * 团队申报草稿（`/User/PracticeTeam/DoGetDetail`）。
 *
 * `State`：1 待提交 / 2 已提交 / 其余按平台给的 [stateName] 显示。
 * 只有待提交能改、能删；已提交平台直接拒绝（"当前状态不允许修改"）。
 */
data class SecondClassTeamDraft(
    val id: String = "",
    val no: String = "",
    val title: String = "",
    val sessionId: String = "",
    val sessionName: String = "",
    val themeId: String = "",
    val themeName: String = "",
    val typeId: String = "",
    val typeName: String = "",
    val departCode: String = "",
    val departName: String = "",
    val provinceId: String = "",
    val cityId: String = "",
    val cityName: String = "",
    val phone: String = "",
    val state: Int = 1,
    val stateName: String = "",
    val memberNum: Int = 0,
    val fields: List<SecondClassTeamField> = emptyList()
) {
    val editable: Boolean get() = state == 1 || stateName.contains("待提交")

    val statusText: String
        get() = stateName.ifBlank {
            when (state) {
                1 -> "待提交"
                2 -> "已提交"
                else -> "已保存"
            }
        }
}
