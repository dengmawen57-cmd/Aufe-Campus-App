package cn.aufe.campus.ui.curriculum

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.aufe.campus.CampusApp
import cn.aufe.campus.data.api.CurriculumApi
import cn.aufe.campus.data.model.ClassEntry
import cn.aufe.campus.data.model.KbLesson
import cn.aufe.campus.data.model.KbTerm
import cn.aufe.campus.data.model.SelectedCourse
import cn.aufe.campus.data.model.TeacherEntry
import cn.aufe.campus.data.model.TermItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 教师课表 / 班级课表查询（v1.25.0）。
 *
 * 教师走服务端关键字搜索（教师几千人，全量拉不现实）；
 * 班级一次拉全量再本地过滤（470 条左右，正好一个请求拿完，级联下拉反而不如直接搜）。
 */
class CurriculumQueryViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = (app as CampusApp).authManager
    private val api = CurriculumApi(auth.client)

    data class Detail(
        val title: String = "",
        val subtitle: String = "",
        val lessons: List<KbLesson> = emptyList()
    )

    data class UiState(
        /** 0 = 教师课表，1 = 班级课表，2 = 个人课表（历年学期课表） */
        val tab: Int = 0,
        val loading: Boolean = false,
        val error: String = "",
        val terms: List<KbTerm> = emptyList(),
        /** 当前选中的学期；-1 表示班级课表的「全部学期」 */
        val termIndex: Int = 0,
        /** 默认学期（2026-2027 秋），教师课表与切回班级课表时用 */
        val defaultTermIndex: Int = 0,
        val teachers: List<TeacherEntry> = emptyList(),
        val teacherTotal: Int = 0,
        val allClasses: List<ClassEntry> = emptyList(),
        /** 全部学期分页加载进度 */
        val classLoaded: Int = 0,
        val classTotal: Int = 0,
        val keyword: String = "",
        val searched: Boolean = false,
        val detail: Detail? = null,
        val detailLoading: Boolean = false,
        // ---- 个人课表（历年学期课表，独立学期列表避免影响教师/班级 tab） ----
        val pastTerms: List<TermItem> = emptyList(),
        val pastTermIndex: Int = 0,
        val pastLoading: Boolean = false,
        val pastLoaded: Boolean = false,
        val pastError: String = "",
        val pastCourses: List<SelectedCourse> = emptyList()
    )

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private val teacherFormCache = HashMap<String, CurriculumApi.PageForm>()
    /** 全部学期列表缓存：一次 1.5 万条，切来切去不必重复拉 79 页 */
    private var allClassesCache: List<ClassEntry>? = null
    private val classFormCache = HashMap<String, CurriculumApi.PageForm>()
    private val pastCourseCache = HashMap<String, List<SelectedCourse>>()

    init {
        refreshTerms()
    }

    val currentTerm: KbTerm?
        get() = _state.value.terms.getOrNull(_state.value.termIndex)

    /** 当前 tab 下按关键字过滤后的班级 */
    fun visibleClasses(s: UiState = _state.value): List<ClassEntry> {
        val kw = s.keyword.trim()
        if (kw.isBlank()) return s.allClasses
        return s.allClasses.filter {
            it.classNum.contains(kw, true) ||
                it.subject.contains(kw, true) ||
                it.dept.contains(kw, true) ||
                it.className.contains(kw, true) ||
                it.planName.contains(kw, true)
        }
    }

    fun selectTab(index: Int) {
        if (_state.value.tab == index) return
        val s = _state.value
        // 教师课表没有「全部学期」：从班级课表的全部学期切过来时回到默认学期
        if (index == 0 && s.termIndex < 0) {
            _state.update {
                it.copy(
                    tab = 0,
                    termIndex = it.defaultTermIndex,
                    allClasses = emptyList(),
                    classLoaded = 0,
                    classTotal = 0,
                    error = "",
                    searched = false
                )
            }
            return
        }
        _state.update { it.copy(tab = index, error = "", searched = false) }
        if (index == 1 && _state.value.allClasses.isEmpty()) loadClasses()
        if (index == 2) {
            if (_state.value.pastTerms.isEmpty()) loadPastTerms()
            else if (!_state.value.pastLoaded) loadPastSchedule()
        }
    }

    // ---------------- 个人课表（历年学期课表） ----------------

    fun loadPastTerms() {
        _state.update { it.copy(pastLoading = true, pastError = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { auth.jwApi.fetchTerms() }
            }
            r.onSuccess { terms ->
                if (terms.isEmpty()) {
                    _state.update { it.copy(pastLoading = false, pastError = "教务没有返回可选学期") }
                    return@onSuccess
                }
                val cur = terms.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
                _state.update {
                    it.copy(
                        pastTerms = terms,
                        pastTermIndex = if (it.pastTerms.isEmpty()) cur else it.pastTermIndex.coerceIn(0, terms.size - 1)
                    )
                }
                loadPastSchedule()
            }.onFailure { e ->
                _state.update { it.copy(pastLoading = false, pastError = friendly(e)) }
            }
        }
    }

    fun selectPastTerm(index: Int) {
        if (index !in _state.value.pastTerms.indices || index == _state.value.pastTermIndex) return
        _state.update { it.copy(pastTermIndex = index, pastLoaded = false, pastError = "") }
        loadPastSchedule()
    }

    fun loadPastSchedule(force: Boolean = false) {
        val s = _state.value
        val term = s.pastTerms.getOrNull(s.pastTermIndex) ?: return
        val key = term.termCode
        val cached = pastCourseCache[key]
        if (!force && cached != null) {
            _state.update {
                it.copy(pastCourses = cached, pastLoading = false, pastLoaded = true, pastError = "")
            }
            return
        }
        _state.update { it.copy(pastLoading = true, pastError = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    if (term.isCurrent) auth.jwApi.fetchCurriculumSchedule(null)
                    else auth.jwApi.fetchCurriculumSchedule(term.termCode)
                }.recoverCatching {
                    auth.jwApi.fetchCurriculumSchedule(term.termCode)
                }
            }
            // 用户可能已经切到别的学期：缓存照常存，界面只更新仍停留的学期
            if (r.isSuccess) {
                val list = r.getOrThrow()
                pastCourseCache[key] = list
            }
            val stillHere = _state.value.pastTerms.getOrNull(_state.value.pastTermIndex)?.termCode == key
            if (!stillHere) return@launch
            r.onSuccess { list ->
                _state.update {
                    it.copy(
                        pastCourses = list,
                        pastLoading = false,
                        pastLoaded = true,
                        pastError = ""
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(pastLoading = false, pastLoaded = true, pastError = friendly(e))
                }
            }
        }
    }

    fun setKeyword(text: String) {
        _state.update { it.copy(keyword = text) }
    }

    /** index = -1 表示班级课表的「全部学期」 */
    fun setTerm(index: Int) {
        if (index == _state.value.termIndex) return
        if (index < 0 && allClassesCache != null) {
            val cached = allClassesCache!!
            _state.update {
                it.copy(
                    termIndex = -1,
                    teachers = emptyList(),
                    teacherTotal = 0,
                    allClasses = cached,
                    classLoaded = cached.size,
                    classTotal = cached.size,
                    error = ""
                )
            }
            return
        }
        _state.update {
            it.copy(
                termIndex = index,
                teachers = emptyList(),
                teacherTotal = 0,
                allClasses = emptyList(),
                classLoaded = 0,
                classTotal = 0,
                error = ""
            )
        }
        if (_state.value.tab == 1) loadClasses(force = true)
    }

    fun refreshTerms() {
        _state.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { api.loadTeacherPage() } }
            r.onSuccess { form ->
                val current = form.terms.indexOfFirst { it.name.contains("2026-2027") && it.name.contains("秋") }
                    .takeIf { it >= 0 } ?: 0
                val safe = current.coerceIn(0, (form.terms.size - 1).coerceAtLeast(0))
                _state.update {
                    it.copy(
                        loading = false,
                        terms = form.terms,
                        termIndex = if (it.termIndex < 0) -1 else safe,
                        defaultTermIndex = safe
                    )
                }
                if (_state.value.tab == 1) loadClasses()
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = friendly(e)) }
            }
        }
    }

    /** 教师搜索（走服务端） */
    fun searchTeachers() {
        val s = _state.value
        val term = currentTerm?.code.orEmpty()
        if (term.isBlank()) {
            _state.update { it.copy(error = "还没有拿到学期列表，请先重试") }
            return
        }
        _state.update { it.copy(loading = true, error = "", searched = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val form = teacherFormCache.getOrPut(term) { api.loadTeacherPage() }
                    api.searchTeachers(form, term, s.keyword)
                }
            }
            r.onSuccess { (list, total) ->
                _state.update { it.copy(loading = false, teachers = list, teacherTotal = total) }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, error = friendly(e)) }
            }
        }
    }

    /** 班级全量拉取 + 本地过滤；选「全部学期」时分页拉全量 */
    fun loadClasses(force: Boolean = false) {
        val s = _state.value
        if (!force && s.allClasses.isNotEmpty()) return
        if (s.terms.isEmpty()) return
        val allTerms = s.termIndex < 0
        if (allTerms) {
            loadAllClasses()
            return
        }
        val term = currentTerm?.code.orEmpty()
        if (term.isBlank()) return
        _state.update { it.copy(loading = true, error = "") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val form = classFormCache.getOrPut(term) { api.loadClassPage() }
                    api.searchClasses(form, term)
                }
            }
            r.onSuccess { list ->
                if (_state.value.termIndex < 0 || _state.value.tab != 1) return@onSuccess
                _state.update {
                    it.copy(
                        loading = false,
                        allClasses = list,
                        classLoaded = list.size,
                        classTotal = list.size
                    )
                }
            }.onFailure { e ->
                if (_state.value.termIndex != -1 || _state.value.tab != 1) return@onFailure
                _state.update { it.copy(loading = false, error = friendly(e)) }
            }
        }
    }

    /** 全部学期：分页并发拉全量班级，带进度回流 */
    private fun loadAllClasses() {
        _state.update { it.copy(loading = true, error = "", classLoaded = 0, classTotal = 0) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val form = classFormCache.getOrPut("__ALL__") { api.loadClassPage() }
                    api.searchAllClasses(form) { loaded, total ->
                        _state.update { it.copy(classLoaded = loaded, classTotal = total) }
                    }
                }
            }
            r.onSuccess { list ->
                allClassesCache = list
                if (_state.value.termIndex >= 0 || _state.value.tab != 1) return@onSuccess
                _state.update {
                    it.copy(
                        loading = false,
                        allClasses = list,
                        classLoaded = list.size,
                        classTotal = list.size
                    )
                }
            }.onFailure { e ->
                if (_state.value.termIndex >= 0 || _state.value.tab != 1) return@onFailure
                _state.update { it.copy(loading = false, error = friendly(e)) }
            }
        }
    }

    fun openTeacher(t: TeacherEntry) {
        val term = currentTerm?.code.orEmpty()
        _state.update {
            it.copy(
                detailLoading = true,
                error = "",
                detail = Detail(title = t.label, subtitle = t.subtitle)
            )
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.teacherSchedule(term, t.number) }
            }
            r.onSuccess { lessons ->
                _state.update {
                    it.copy(
                        detailLoading = false,
                        detail = Detail(title = t.label, subtitle = t.subtitle, lessons = lessons)
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(detailLoading = false, error = friendly(e)) }
            }
        }
    }

    fun openClass(c: ClassEntry) {
        val fallback = _state.value.terms.getOrNull(_state.value.defaultTermIndex)?.code.orEmpty()
        val plan = c.planCode.ifBlank { currentTerm?.code?.takeIf { it.isNotBlank() } ?: fallback }
        _state.update {
            it.copy(
                detailLoading = true,
                error = "",
                detail = Detail(title = c.classNum, subtitle = c.subtitle)
            )
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { api.classSchedule(plan, c.classNum) }
            }
            r.onSuccess { lessons ->
                _state.update {
                    it.copy(
                        detailLoading = false,
                        detail = Detail(title = c.classNum, subtitle = c.subtitle, lessons = lessons)
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(detailLoading = false, error = friendly(e)) }
            }
        }
    }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun clearError() = _state.update { it.copy(error = "") }

    private fun friendly(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("登录") -> "教务会话已失效，请回首页重新登录一次"
            msg.contains("HTTP 500") -> "教务系统返回 500，通常是会话刚过期，重试一次"
            msg.contains("Unterminated string") || msg.contains("End of input") ->
                "教务返回的数据被截断了，重试一次即可"
            msg.isBlank() -> "查询失败：${e::class.java.simpleName}"
            else -> "查询失败：$msg"
        }
    }
}
