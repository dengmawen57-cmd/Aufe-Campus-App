package cn.aufe.campus.ui.secondclass

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.aufe.campus.CampusApp
import cn.aufe.campus.data.api.DektCallException
import cn.aufe.campus.data.api.DektApi
import cn.aufe.campus.data.api.SessionExpiredException
import cn.aufe.campus.data.model.ScoreGroup
import cn.aufe.campus.data.model.ScoreReport
import cn.aufe.campus.data.model.SecondClassActivity
import cn.aufe.campus.data.model.SecondClassClub
import cn.aufe.campus.data.model.SecondClassClubDetail
import cn.aufe.campus.data.model.SecondClassNews
import cn.aufe.campus.data.model.SecondClassNewsDetail
import cn.aufe.campus.data.model.SecondClassType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 第二课堂其余入口的视图模型（v1.19.0）。
 *
 * 官方首页有八个宫格，v1.18.0 只落了「活动大厅 / 我的活动」两格，
 * 这一版把剩下的六个补齐。六个入口的数据形状都是「分页列表 + 详情」，
 * 但接口主机、参数名、分段语义各不相同，所以每个入口一个 VM，
 * 而不是硬塞进一个巨型 state —— 出问题时能一眼看出是哪个接口挂了。
 *
 * 所有请求都走 [DektApi] 里那套「CAS 换票 + token 兜底」，因此进板块不用再登录。
 */

/** 活动型列表的四种身份：大厅 / 我的 / 我发起 / 劳动俱乐部 */
enum class ActivityMode { HALL, MINE, MANAGE, LABOR }

/** 劳动实践分类。官方 App 在分类名匹配失败时也用这个兜底 ID */
private const val LABOR_TYPE_ID = "5df60e607e304c2fbf68dcf8fb594cde"

internal fun friendlyError(e: Throwable): String = when (e) {
    is DektCallException -> e.message.orEmpty()
    is SessionExpiredException -> e.message.orEmpty()
    is java.net.SocketTimeoutException ->
        "第二课堂服务器响应超时（高峰常见），请稍后再试"
    is java.net.UnknownHostException ->
        "域名解析失败（网络波动），可开关一次飞行模式后重试"
    is java.net.ConnectException ->
        "连不上第二课堂服务器，请稍后重试"
    else -> e.message?.take(80)?.ifBlank { null } ?: "网络异常，请稍后重试"
}

/** 拿 DektApi + 当前 token 的小工具，避免每个 VM 重复三行样板 */
abstract class DektViewModel(app: Application) : AndroidViewModel(app) {
    protected val auth = (app as CampusApp).authManager
    protected val api: DektApi get() = auth.dektApi
    protected fun token(): String = auth.dektToken()
}

// ---------------------------------------------------------------------------
// 活动大厅 / 我的活动 / 我发起的 / 劳动俱乐部
// ---------------------------------------------------------------------------

class ActivityListViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val mode: ActivityMode = ActivityMode.HALL,
        val types: List<SecondClassType> = emptyList(),
        val typeId: String? = null,
        /** 我的活动 / 我发起的：1 进行中 2 待完结 3 已完结 */
        val progress: Int = 1,
        val keyword: String = "",
        val items: List<SecondClassActivity> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = "",
        /** 劳动俱乐部实际命中的分类名，用于页面标题下面那行小字 */
        val laborName: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private var job: Job? = null
    private val pageSize = 10

    fun start(mode: ActivityMode) {
        if (_state.value.loaded || _state.value.loading) return
        _state.update { it.copy(mode = mode) }
        when (mode) {
            ActivityMode.HALL -> {
                loadTypes()
                load(refresh = true)
            }

            ActivityMode.LABOR -> loadLabor()

            else -> load(refresh = true)
        }
    }

    private fun loadTypes() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { api.fetchActivityTypes(token()) }.getOrDefault(emptyList())
            }
            _state.update { it.copy(types = list) }
        }
    }

    /**
     * 劳动俱乐部不是一个独立接口，而是「顶级分类里名字带劳动的那一支」下的活动列表。
     * 官方 App 也是这么取的（`getTopTypes()` 里筛 labor），所以这里保持一致：
     * 命中不到分类时退回全量列表，并在页面上说明一句，而不是给一个空白页。
     */
    private fun loadLabor() {
        viewModelScope.launch {
            val types = withContext(Dispatchers.IO) {
                runCatching { api.fetchActivityTypes(token()) }.getOrDefault(emptyList())
            }
            val labor = types.firstOrNull {
                it.name.contains("劳动") || it.name.contains("劳育")
            }
            // 分类名可能被学校改过，命中不到就用官方 App 里写死的那个分类 ID，
            // 否则这一格会变成"全部活动"，看着像功能坏了。
            _state.update {
                it.copy(
                    types = types,
                    typeId = labor?.id ?: LABOR_TYPE_ID,
                    laborName = labor?.name?.ifBlank { "劳动实践" } ?: "劳动实践"
                )
            }
            load(refresh = true)
        }
    }

    fun selectType(id: String?) {
        if (_state.value.typeId == id) return
        _state.update { it.copy(typeId = id, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun setProgress(p: Int) {
        if (_state.value.progress == p) return
        _state.update { it.copy(progress = p, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun search(keyword: String) {
        if (_state.value.keyword == keyword) return
        _state.update { it.copy(keyword = keyword, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    private fun load(refresh: Boolean) {
        val s = _state.value
        listJobCancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val t = token()
                    when (s.mode) {
                        ActivityMode.HALL -> api.fetchActivityPage(t, next, pageSize, s.typeId, s.keyword)
                        ActivityMode.MINE -> api.fetchMyActivityPage(t, next, pageSize, s.progress)
                        ActivityMode.MANAGE -> api.fetchManageActivityPage(t, next, pageSize, s.progress)
                        ActivityMode.LABOR -> api.fetchActivityPage(t, next, pageSize, s.typeId, null)
                    }
                }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }

    private fun listJobCancel() {
        job?.cancel()
    }
}

// ---------------------------------------------------------------------------
// 学生组织
// ---------------------------------------------------------------------------

class ClubViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        /** 0 全部 / 1 我加入的 / 2 我管理的 */
        val relation: Int = 0,
        val keyword: String = "",
        val items: List<SecondClassClub> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = "",
        val detail: SecondClassClubDetail? = null,
        val detailLoading: Boolean = false,
        val detailError: String = "",
        /** 加入/退出进行中：按钮转圈并禁用，防连点重复提交 */
        val actionBusy: Boolean = false,
        /** 本次会话内已提交过加入申请（平台不会立刻把 isMember 变 true） */
        val joinApplied: Boolean = false,
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val pageSize = 10

    fun start() {
        if (_state.value.loaded || _state.value.loading) return
        load(refresh = true)
    }

    fun setRelation(r: Int) {
        if (_state.value.relation == r) return
        _state.update { it.copy(relation = r, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun search(keyword: String) {
        if (_state.value.keyword == keyword) return
        _state.update { it.copy(keyword = keyword, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    private fun load(refresh: Boolean) {
        val s = _state.value
        job?.cancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    api.fetchClubPage(
                        token(), next, pageSize, s.relation,
                        s.keyword.ifBlank { null }
                    )
                }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }

    fun loadDetail(id: String, force: Boolean = false) {
        val s = _state.value
        if (!force && (s.detailLoading || s.detail?.id == id)) return
        _state.update { it.copy(detailLoading = true, detailError = "", detail = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchClubDetail(token(), id) }
            }
            r.onSuccess { d -> _state.update { it.copy(detail = d, detailLoading = false) } }
                .onFailure { e -> _state.update { it.copy(detailLoading = false, detailError = friendlyError(e)) } }
        }
    }

    /**
     * 申请加入：`clubID` + 理由。
     *
     * 平台对理由不做校验（空字符串也收），但审核的人看的就是这段话，
     * 所以界面仍然要求至少写一句。
     */
    fun join(clubId: String, reason: String) {
        if (_state.value.actionBusy) return
        _state.update { it.copy(actionBusy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.applyJoinClub(token(), clubId, reason) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(actionBusy = false, joinApplied = true, toast = msg) }
                loadDetail(clubId, force = true)
            }.onFailure { e ->
                _state.update { it.copy(actionBusy = false, toast = friendlyError(e)) }
            }
        }
    }

    /** 退出组织：成功后详情里的 isMember 会变回 false，按钮跟着切回「申请加入」 */
    fun quit(clubId: String) {
        if (_state.value.actionBusy) return
        _state.update { it.copy(actionBusy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.quitClub(token(), clubId) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(actionBusy = false, toast = msg) }
                loadDetail(clubId, force = true)
            }.onFailure { e ->
                _state.update { it.copy(actionBusy = false, toast = friendlyError(e)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

// ---------------------------------------------------------------------------
// 实践团队
// ---------------------------------------------------------------------------

class PracticeViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val sessions: List<cn.aufe.campus.data.model.SecondClassSession> = emptyList(),
        val sessionId: String = "",
        val sessionName: String = "",
        val joined: Boolean = false,
        val keyword: String = "",
        val teams: List<cn.aufe.campus.data.model.SecondClassTeam> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = "",
        val sessionsError: String = "",
        /** 正在撤回的团队 id，空表示没有进行中的撤回 */
        val returningId: String = "",
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val pageSize = 10

    private var resumeCount = 0

    /**
     * 页面回到前台时调用。
     *
     * 第一次交给 [start]；之后每次从「注册团队」页返回都静默刷新 ——
     * 否则刚暂存的草稿在列表里看不到，用户会以为没保存成功。
     */
    fun onScreenResume() {
        resumeCount++
        if (resumeCount == 1) {
            start()
        } else if (!_state.value.loading && !_state.value.loadingMore) {
            load(refresh = true)
        }
    }

    fun start() {
        if (_state.value.loaded || _state.value.loading) return
        viewModelScope.launch {            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val t = token()
                    // DoGetEnablePracticeSessionList 只返回"当前能申报"的批次，最准；
                    // 它挂了或为空时退回全量列表（全量里 IsEnable 常年是 true，不可靠）
                    val enabled = api.fetchPracticeSessions(t, onlyEnabled = true)
                    if (enabled.isNotEmpty()) enabled else api.fetchPracticeSessions(t)
                }
            }
            r.onSuccess { list ->
                // 全量时选结束时间最晚的那一批（字符串是 yyyy-MM-dd HH:mm，可直接比）
                val current = list.maxByOrNull { it.endTime }
                _state.update {
                    it.copy(
                        sessions = list,
                        sessionId = current?.id.orEmpty(),
                        sessionName = current?.name.orEmpty()
                    )
                }
                if (current != null) load(refresh = true)
                else _state.update { it.copy(loaded = true) }
            }.onFailure { e ->
                _state.update { it.copy(loaded = true, sessionsError = friendlyError(e)) }
            }
        }
    }

    fun setSession(id: String) {
        val name = _state.value.sessions.firstOrNull { it.id == id }?.name.orEmpty()
        if (_state.value.sessionId == id) return
        _state.update { it.copy(sessionId = id, sessionName = name, teams = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun setJoined(joined: Boolean) {
        if (_state.value.joined == joined) return
        _state.update { it.copy(joined = joined, teams = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun search(keyword: String) {
        if (_state.value.keyword == keyword) return
        _state.update { it.copy(keyword = keyword, teams = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    /**
     * 撤回已提交的申报，回到「待提交」。
     *
     * 网页端在「我的申报」列表里给已提交的记录一个红色撤销按钮，走 `DoReturn`。
     * 撤回成功后只刷新当前页，不跳详情 —— 用户多半就是想改一改再交回去。
     */
    fun returnTeam(id: String) {
        val s = _state.value
        if (id.isBlank() || s.returningId.isNotBlank()) return
        _state.update { it.copy(returningId = id) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.returnTeam(token(), id) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(returningId = "", toast = msg) }
                load(refresh = true)
            }.onFailure { e ->
                _state.update { it.copy(returningId = "", toast = friendlyError(e)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    private fun load(refresh: Boolean) {
        val s = _state.value
        if (s.sessionId.isBlank()) return
        job?.cancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                teams = if (refresh) emptyList() else it.teams
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    api.fetchPracticeTeams(
                        token(), s.sessionId, next, pageSize, s.joined,
                        s.keyword.ifBlank { null }
                    )
                }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.teams + page.items
                    cur.copy(
                        teams = merged,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 获奖记录
// ---------------------------------------------------------------------------

class PrizeViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val items: List<cn.aufe.campus.data.model.SecondClassPrize> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val pageSize = 20

    fun start() {
        if (_state.value.loaded || _state.value.loading) return
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    private fun load(refresh: Boolean) {
        val s = _state.value
        job?.cancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchPrizes(token(), next, pageSize) }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 通知公告
// ---------------------------------------------------------------------------

class NewsViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val items: List<SecondClassNews> = emptyList(),
        val total: Int = 0,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = "",
        val detail: SecondClassNewsDetail? = null,
        val detailLoading: Boolean = false,
        val detailError: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val pageSize = 20

    fun start() {
        if (_state.value.loaded || _state.value.loading) return
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    private fun load(refresh: Boolean) {
        val s = _state.value
        job?.cancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchNewsPage(token(), next, pageSize) }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        total = if (page.total > 0) page.total else merged.size,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }

    fun loadDetail(id: String, force: Boolean = false) {
        val s = _state.value
        if (!force && (s.detailLoading || s.detail?.id == id)) return
        _state.update { it.copy(detailLoading = true, detailError = "", detail = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchNewsDetail(token(), id) }
            }
            r.onSuccess { d -> _state.update { it.copy(detail = d, detailLoading = false) } }
                .onFailure { e -> _state.update { it.copy(detailLoading = false, detailError = friendlyError(e)) } }
        }
    }
}

// ---------------------------------------------------------------------------
// 学分明细
// ---------------------------------------------------------------------------

class ScoreDetailViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val groups: List<ScoreGroup> = emptyList(),
        val report: ScoreReport? = null,
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    fun start() {
        if (_state.value.loaded || _state.value.loading) return
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val t = token()
                    // 明细与认定分一起取：一个页面要同时说清「一共多少」和「学校认多少」
                    val groups = api.fetchScoreGroups(t)
                    val report = runCatching { api.fetchScoreOverview(t) }.getOrNull()
                    groups to report
                }
            }
            r.onSuccess { (groups, report) ->
                _state.update {
                    it.copy(groups = groups, report = report, loading = false, loaded = true)
                }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, loaded = true, error = friendlyError(e)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 报名审核（管理活动 → 某活动的申请列表）
// ---------------------------------------------------------------------------

class ApplyViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val activityId: String = "",
        val items: List<cn.aufe.campus.data.model.SecondClassApply> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val loaded: Boolean = false,
        val hasMore: Boolean = false,
        val page: Int = 1,
        val error: String = "",
        /** 正在提交的那条申请 ID，用来禁用按钮防重复点 */
        val busyId: String = "",
        val toast: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val pageSize = 20

    fun start(activityId: String) {
        if (_state.value.activityId == activityId && (_state.value.loaded || _state.value.loading)) return
        _state.update { it.copy(activityId = activityId, items = emptyList(), loaded = false, hasMore = false, page = 1) }
        load(refresh = true)
    }

    fun refresh() = load(refresh = true)

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        load(refresh = false)
    }

    private fun load(refresh: Boolean) {
        val s = _state.value
        if (s.activityId.isBlank()) return
        job?.cancel()
        val next = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                error = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        job = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchActivityApplies(token(), s.activityId, next, pageSize) }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        page = next,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        error = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(loading = false, loadingMore = false, loaded = true, error = friendlyError(e))
                }
            }
        }
    }

    fun exam(applyId: String, agree: Boolean, comment: String = "") {
        if (_state.value.busyId.isNotBlank()) return
        _state.update { it.copy(busyId = applyId) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.examActivityApply(token(), applyId, agree, comment) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(busyId = "", toast = msg) }
                // 审核完立刻刷一遍，状态胶囊就地变化，不用退出去重进
                load(refresh = true)
            }.onFailure { e ->
                _state.update { it.copy(busyId = "", toast = friendlyError(e)) }
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = "") }
    }
}

// ---------------------------------------------------------------------------
// 注册团队（v1.20.0）
// ---------------------------------------------------------------------------

/**
 * 团队申报表单。
 *
 * 表单不是固定字段：学校在后台随时会加「活动时间（天）」「成果形式」这类项，
 * 所以字段清单必须每次从 `DoGetFormList` 拉，界面上按 [SecondClassTeamField.fieldType]
 * 渲染成数字框 / 段落框 / 单选项。
 *
 * 新建与改稿共用一个 VM：`teamId` 为空就是新建（DoAdd），否则先拉详情回填再 DoUpdate。
 */
class TeamFormViewModel(app: Application) : DektViewModel(app) {

    data class UiState(
        val loading: Boolean = false,
        val error: String = "",
        /** 新建时由列表页带进来的批次（可空，用户还能在表单里改） */
        val sessionId: String = "",
        val sessions: List<cn.aufe.campus.data.model.SecondClassSession> = emptyList(),
        val types: List<cn.aufe.campus.data.model.SecondClassOption> = emptyList(),
        val themes: List<cn.aufe.campus.data.model.SecondClassOption> = emptyList(),
        val departs: List<cn.aufe.campus.data.model.SecondClassOption> = emptyList(),
        val provinces: List<cn.aufe.campus.data.model.SecondClassOption> = emptyList(),
        val cities: List<cn.aufe.campus.data.model.SecondClassOption> = emptyList(),
        val cityLoading: Boolean = false,
        /** 字段模板；已填的值放在 [values] 里，两者按字段 ID 对齐 */
        val fields: List<cn.aufe.campus.data.model.SecondClassTeamField> = emptyList(),
        val values: Map<String, String> = emptyMap(),
        val title: String = "",
        val themeId: String = "",
        val typeId: String = "",
        val departCode: String = "",
        val provinceId: String = "",
        val cityId: String = "",
        val phone: String = "",
        /** 编辑既有草稿时的 id / 状态，空表示新建 */
        val teamId: String = "",
        val editable: Boolean = true,
        val stateName: String = "",
        val saving: Boolean = false,
        val toast: String? = null,
        /** 保存或提交成功：页面据此返回上一页 */
        val finished: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    /** 新建入口：只带批次，字典与模板异步补 */
    fun startNew(sessionId: String) {
        if (_state.value.loading || _state.value.sessions.isNotEmpty()) return
        _state.update { it.copy(sessionId = sessionId) }
        loadDictionaries()
    }

    /** 编辑入口：先把草稿拉回来回填，再补字典 */
    fun startEdit(teamId: String, force: Boolean = false) {
        if (_state.value.loading) return
        if (!force && _state.value.teamId == teamId && _state.value.fields.isNotEmpty()) return
        _state.update { it.copy(loading = true, error = "", teamId = teamId) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchTeamDetail(token(), teamId) }
            }
            r.onSuccess { d ->
                _state.update {
                    it.copy(
                        loading = false,
                        sessionId = d.sessionId,
                        title = d.title,
                        themeId = d.themeId,
                        typeId = d.typeId,
                        departCode = d.departCode,
                        provinceId = d.provinceId,
                        cityId = d.cityId,
                        phone = d.phone,
                        fields = d.fields,
                        values = d.fields.associate { f -> f.id to f.value },
                        editable = d.editable,
                        stateName = d.statusText
                    )
                }
                if (d.provinceId.isNotBlank()) loadCities(d.provinceId)
                loadDictionaries(keepFields = true)
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = friendlyError(e)) }
            }
        }
    }

    private fun loadDictionaries(keepFields: Boolean = false) {
        _state.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { loadDictsNow() }
            }
            r.onSuccess { d ->
                _state.update { cur ->
                    cur.copy(
                        loading = false,
                        sessions = d.sessions,
                        types = d.types,
                        themes = d.themes,
                        departs = d.departs,
                        provinces = d.provinces,
                        // 编辑时详情里的字段已经带了值，别被模板覆盖
                        fields = if (keepFields && cur.fields.isNotEmpty()) cur.fields else d.fields,
                        values = if (keepFields) cur.values else d.fields.associate { f -> f.id to "" },
                        sessionId = cur.sessionId.ifBlank { d.sessions.firstOrNull()?.id.orEmpty() }
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = friendlyError(e)) }
            }
        }
    }

    private class Dicts(
        val sessions: List<cn.aufe.campus.data.model.SecondClassSession>,
        val types: List<cn.aufe.campus.data.model.SecondClassOption>,
        val themes: List<cn.aufe.campus.data.model.SecondClassOption>,
        val departs: List<cn.aufe.campus.data.model.SecondClassOption>,
        val provinces: List<cn.aufe.campus.data.model.SecondClassOption>,
        val fields: List<cn.aufe.campus.data.model.SecondClassTeamField>
    )

    /**
     * 六个接口逐个拉。
     *
     * 不用 `async` 并发：平台对同一个 ticket 的并发请求偶发返回登录页，
     * 串行慢一点（约 1 秒）但结果稳定。字段模板是硬依赖，失败就让整页报错；
     * 其余字典挂了只是某个下拉为空，用户能看出问题在哪。
     */
    private fun loadDictsNow(): Dicts {
        val t = token()
        val sessions = api.fetchPracticeSessions(t, onlyEnabled = true)
        val types = api.fetchTeamTypes(t)
        val themes = api.fetchTeamThemes(t)
        val departs = api.fetchDeparts(t)
        val provinces = api.fetchProvinces(t)
        val fields = api.fetchTeamFields(t)
        return Dicts(sessions, types, themes, departs, provinces, fields)
    }

    fun loadCities(provinceId: String) {
        _state.update { it.copy(provinceId = provinceId, cityId = "", cityLoading = true, cities = emptyList()) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchCities(token(), provinceId) }
            }
            r.onSuccess { list ->
                _state.update { it.copy(cities = list, cityLoading = false) }
            }.onFailure {
                _state.update { it.copy(cityLoading = false) }
            }
        }
    }

    fun setTitle(v: String) = _state.update { it.copy(title = v) }
    fun setTheme(id: String) = _state.update { it.copy(themeId = id) }
    fun setType(id: String) = _state.update { it.copy(typeId = id) }
    fun setDepart(code: String) = _state.update { it.copy(departCode = code) }
    fun setCity(id: String) = _state.update { it.copy(cityId = id) }
    fun setPhone(v: String) = _state.update { it.copy(phone = v.trim()) }
    fun setSession(id: String) = _state.update { it.copy(sessionId = id) }
    fun setField(id: String, v: String) =
        _state.update { it.copy(values = it.values + (id to v)) }

    /** 提交前逐项校验，返回第一条没填的项名；全通过返回 null */
    fun firstMissing(s: UiState): String? {
        if (s.sessionId.isBlank()) return "实践批次"
        if (s.title.isBlank()) return "团队名称"
        if (s.themeId.isBlank()) return "实践主题"
        if (s.typeId.isBlank()) return "团队类型"
        if (s.departCode.isBlank()) return "所属学院"
        if (s.provinceId.isBlank()) return "省份"
        if (s.cityId.isBlank()) return "城市"
        if (s.phone.length < 7) return "负责人手机"
        s.fields.forEach { f ->
            if (f.must && s.values[f.id].orEmpty().isBlank()) return f.name
        }
        return null
    }

    /**
     * 保存。`submit = true` 时先存再提交 —— 平台的 DoSubmit 只认已存在的 id，
     * 新建的必须先 DoAdd 拿到 id 才能提交。
     */
    fun save(submit: Boolean) {
        val s = _state.value
        if (s.saving || !s.editable) return
        val missing = firstMissing(s)
        if (missing != null) {
            _state.update { it.copy(toast = "请填写：$missing") }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val t = token()
                    val base = cn.aufe.campus.data.model.SecondClassTeamDraft(
                        id = s.teamId,
                        title = s.title.trim(),
                        sessionId = s.sessionId,
                        themeId = s.themeId,
                        typeId = s.typeId,
                        departCode = s.departCode,
                        cityId = s.cityId,
                        phone = s.phone
                    )
                    val filled = s.fields.map { f ->
                        f.copy(value = s.values[f.id].orEmpty().trim())
                    }
                    val created = s.teamId.isBlank()
                    var msg = api.saveTeam(t, base, filled, create = created)
                    var id = s.teamId
                    if (submit) {
                        if (created) {
                            // DoAdd 不回 id：先按标题搜（key 是模糊匹配），搜不到再翻第一页。
                            // 新建的排在 AddTime 倒序最前，两种方式组合基本不会失手
                            val byKey = api.fetchPracticeTeams(t, s.sessionId, 1, 20, keyword = base.title).items
                            id = byKey.firstOrNull { it.name == base.title }?.id.orEmpty()
                            if (id.isBlank()) {
                                id = api.fetchPracticeTeams(t, s.sessionId, 1, 10).items
                                    .firstOrNull { it.name == base.title }?.id.orEmpty()
                            }
                            if (id.isBlank()) {
                                throw DektCallException("申报已暂存，但没定位到刚创建的记录，请返回列表点开后再提交")
                            }
                        }
                        msg = api.submitTeam(t, id)
                    }
                    msg
                }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(saving = false, toast = msg, finished = true) }
            }.onFailure { e ->
                _state.update { it.copy(saving = false, toast = friendlyError(e)) }
            }
        }
    }

    fun delete() {
        val id = _state.value.teamId
        if (id.isBlank() || _state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.deleteTeam(token(), id) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(saving = false, toast = msg, finished = true) }
            }.onFailure { e ->
                _state.update { it.copy(saving = false, toast = friendlyError(e)) }
            }
        }
    }

    /**
     * 撤回申报（`DoReturn`）。
     *
     * 平台提交后（State=2）会锁死修改与删除，只能先撤回回到「待提交」。
     * 网页端在「我的申报」列表里有这个红色按钮，App 之前漏了。
     */
    fun returnBack() {
        val id = _state.value.teamId
        if (id.isBlank() || _state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.returnTeam(token(), id) }
            }
            r.onSuccess { msg ->
                _state.update {
                    it.copy(
                        saving = false,
                        toast = msg,
                        editable = true,
                        stateName = "待提交",
                        finished = true
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(saving = false, toast = friendlyError(e)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
