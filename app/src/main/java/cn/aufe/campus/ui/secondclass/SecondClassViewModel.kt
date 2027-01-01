package cn.aufe.campus.ui.secondclass

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.aufe.campus.CampusApp
import cn.aufe.campus.data.api.DektCallException
import cn.aufe.campus.data.api.SessionExpiredException
import cn.aufe.campus.data.model.ScoreReport
import cn.aufe.campus.data.model.SecondClassActivity
import cn.aufe.campus.data.model.SecondClassDetail
import cn.aufe.campus.data.model.SecondClassPage
import cn.aufe.campus.data.model.SecondClassType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 第二课堂板块的视图模型（v1.18.0）。
 *
 * 为什么单独一个 VM：板块里有两类数据（学分总览、活动列表），
 * 而且列表有「分类 / 分段 / 分页」三个正交维度，塞进 [cn.aufe.campus.ui.CampusViewModel]
 * 会和课表、选课那些状态纠缠在一起。独立 VM 更好改，也不影响主流程。
 *
 * 数据来自爱安财平台的 JSON 接口，鉴权走 [cn.aufe.campus.data.api.DektApi] 里
 * 那套「CAS 换票 + 本地 token 兜底」，与成绩页完全一致 —— 所以**不需要再登一次**。
 */
class SecondClassViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = (app as CampusApp).authManager
    private val api get() = auth.dektApi

    data class UiState(
        // ---------- 学分总览 ----------
        val score: ScoreReport? = null,
        val scoreLoading: Boolean = false,
        val scoreError: String = "",

        // ---------- 活动列表 ----------
        /** 0 = 活动大厅，1 = 我的活动 */
        val tab: Int = 0,
        /** 我的活动：1 进行中 / 2 待完结 / 3 已完结 */
        val progress: Int = 1,
        val typeId: String? = null,
        val types: List<SecondClassType> = emptyList(),
        val items: List<SecondClassActivity> = emptyList(),
        val total: Int = 0,
        val page: Int = 0,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val listError: String = "",
        /** 列表至少成功加载过一次（用来区分"还没开始"和"确实没活动"） */
        val loaded: Boolean = false,
        val hasMore: Boolean = false,

        // ---------- 详情 ----------
        val detail: SecondClassDetail? = null,
        val detailLoading: Boolean = false,
        val detailError: String = "",
        val applying: Boolean = false,
        /** 一次性提示（报名结果），消费后由 UI 清掉 */
        val toast: String = ""
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private var listJob: Job? = null
    private var scoreJob: Job? = null

    private val pageSize = 10

    // ---------------- 入口 ----------------

    /** 页面第一次显示时调用：学分和列表并行拉，谁先回来谁先渲染 */
    fun ensureLoaded() {
        val s = _state.value
        if (s.score == null && !s.scoreLoading && s.scoreError.isBlank()) loadScore()
        if (!s.loaded && !s.loading) {
            if (s.types.isEmpty()) loadTypes()
            loadList(refresh = true)
        }
    }

    fun loadScore(force: Boolean = false) {
        val s = _state.value
        if (!force && (s.scoreLoading || s.score != null)) return
        scoreJob?.cancel()
        _state.update { it.copy(scoreLoading = true, scoreError = "") }
        scoreJob = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchScoreOverview(auth.dektToken()) }
            }
            r.onSuccess { report ->
                _state.update { it.copy(score = report, scoreLoading = false) }
            }.onFailure { e ->
                _state.update {
                    it.copy(scoreLoading = false, scoreError = friendly(e))
                }
            }
        }
    }

    fun loadTypes() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { api.fetchActivityTypes(auth.dektToken()) }.getOrDefault(emptyList())
            }
            _state.update { it.copy(types = list) }
        }
    }

    // ---------------- 列表 ----------------

    fun openTab(index: Int) {
        if (_state.value.tab == index) return
        _state.update {
            it.copy(tab = index, items = emptyList(), total = 0, page = 0, loaded = false, listError = "", hasMore = false)
        }
        loadList(refresh = true)
    }

    fun setProgress(p: Int) {
        if (_state.value.progress == p) return
        _state.update {
            it.copy(progress = p, items = emptyList(), total = 0, page = 0, loaded = false, listError = "", hasMore = false)
        }
        loadList(refresh = true)
    }

    /** 分类筛选；传 null 表示"全部" */
    fun selectType(id: String?) {
        if (_state.value.typeId == id) return
        _state.update {
            it.copy(typeId = id, items = emptyList(), total = 0, page = 0, loaded = false, listError = "", hasMore = false)
        }
        loadList(refresh = true)
    }

    fun refresh() {
        loadScore(force = true)
        loadList(refresh = true)
    }

    fun loadList(refresh: Boolean) {
        val s = _state.value
        if (!refresh && (s.loading || s.loadingMore || !s.hasMore)) return
        listJob?.cancel()
        val nextPage = if (refresh) 1 else s.page + 1
        _state.update {
            it.copy(
                loading = refresh,
                loadingMore = !refresh,
                listError = "",
                page = if (refresh) 0 else it.page,
                items = if (refresh) emptyList() else it.items
            )
        }
        listJob = viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val token = auth.dektToken()
                    if (s.tab == 0) {
                        api.fetchActivityPage(token, nextPage, pageSize, s.typeId, null)
                    } else {
                        api.fetchMyActivityPage(token, nextPage, pageSize, s.progress)
                    }
                }
            }
            r.onSuccess { page ->
                _state.update { cur ->
                    val merged = if (refresh) page.items else cur.items + page.items
                    cur.copy(
                        items = merged,
                        total = if (page.total > 0) page.total else merged.size,
                        page = nextPage,
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        hasMore = page.hasMore,
                        listError = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        loading = false,
                        loadingMore = false,
                        loaded = true,
                        listError = friendly(e)
                    )
                }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasMore) return
        loadList(refresh = false)
    }

    // ---------------- 详情 ----------------

    fun loadDetail(id: String, force: Boolean = false) {
        val s = _state.value
        if (!force && (s.detailLoading || s.detail?.id == id)) return
        _state.update { it.copy(detailLoading = true, detailError = "", detail = if (force) it.detail else null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.fetchActivityDetail(auth.dektToken(), id) }
            }
            r.onSuccess { d ->
                _state.update { it.copy(detail = d, detailLoading = false) }
            }.onFailure { e ->
                _state.update { it.copy(detailLoading = false, detailError = friendly(e)) }
            }
        }
    }

    /**
     * 报名。
     *
     * 平台的成功提示语本身就带信息（"报名成功，等待审核"），直接透出；
     * 失败也照原话显示（"名额已满"），别改写成"操作失败"。
     */
    fun apply(id: String) {
        if (_state.value.applying) return
        _state.update { it.copy(applying = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.applyJoinActivity(auth.dektToken(), id) }
            }
            r.onSuccess { msg ->
                _state.update { it.copy(applying = false, toast = msg) }
                // 报名后人数和 IsMember 都变了，静默刷新一次详情与列表
                loadDetail(id, force = true)
                loadList(refresh = true)
            }.onFailure { e ->
                _state.update { it.copy(applying = false, toast = friendly(e)) }
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = "") }
    }

    /** 把异常翻成人话；平台原话优先 */
    private fun friendly(e: Throwable): String = when (e) {
        is DektCallException -> e.message.orEmpty()
        is SessionExpiredException -> e.message.orEmpty()
        else -> e.message?.take(80)?.ifBlank { null } ?: "网络异常，请稍后重试"
    }
}
