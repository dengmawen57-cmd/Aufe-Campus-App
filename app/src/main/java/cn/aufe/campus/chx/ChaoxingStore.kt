package cn.aufe.campus.chx

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.aufe.campus.util.AppLog
import com.dmw.chaoxinginbox.data.ChapterRepository
import com.dmw.chaoxinginbox.data.CourseTasks
import com.dmw.chaoxinginbox.data.Deadline
import com.dmw.chaoxinginbox.data.Notice
import com.dmw.chaoxinginbox.data.NoticeRepository
import com.dmw.chaoxinginbox.data.SessionManager
import com.dmw.chaoxinginbox.data.TaskSummary
import com.dmw.chaoxinginbox.data.WorkRepository
import com.dmw.chaoxinginbox.data.WorkSummary
import com.dmw.chaoxinginbox.data.WorkTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 学习通（超星）任务点抓取中枢（v1.13.0 移植自 ChaoxingInbox）。
 *
 * ## 为什么做成全局单例
 *
 * 「全部任务点完成进度」要显示在**课表页顶部**，而明细页在另一个路由里。
 * 抓取依赖一个隐藏 WebView（要真正挂在窗口上才会执行 JS），
 * 如果把它放在课表页里，切到明细页就断；放在明细页里，课表页又拿不到数据。
 *
 * 所以：宿主容器只建一份、挂在 [ChxHost] 这个常驻 1dp 的 Compose 节点上，
 * 数据落在 [state] 里，课表页与明细页都只是订阅者。
 *
 * ## 抓取口径
 *
 * - 课程清单：`mooc2-ans.chaoxing.com/visit/interaction`
 * - 章节任务点：对每门课同源 `fetch` 章节页，读顶部 `Tasks Completed: X/Y`
 *   （课程卡片上的 Progress 不完整，21 门课只有 5 门显示，不能用）
 * - 通知：`notice.chaoxing.com/pc/notice/myNotice`
 *
 * 学习通账号与学校统一认证是**两套独立凭据**，所以这里维护自己的登录态。
 */
object ChaoxingStore {

    data class State(
        val inited: Boolean = false,
        val loading: Boolean = false,
        val loggedIn: Boolean = false,
        val courses: List<CourseTasks> = emptyList(),
        val summary: TaskSummary? = null,
        /** 抓取进度：已完成课程数 / 总课程数 */
        val fetchDone: Int = 0,
        val fetchTotal: Int = 0,
        val notices: List<Notice> = emptyList(),
        val noticeLoading: Boolean = false,
        val noticeMore: Boolean = false,
        /** 通知已自动翻到第几页（1 起，0 = 还没开始） */
        val noticePage: Int = 0,
        val error: String = "",
        val noticeError: String = "",
        val updatedAt: Long = 0L,

        // ---------- 作业（v1.16.2） ----------
        val works: List<WorkTask> = emptyList(),
        val workSummary: WorkSummary? = null,
        val workLoading: Boolean = false,
        val workError: String = "",
        /** 取不到作业的课程名（课程页没令牌 / 被风控挡住） */
        val workFailed: List<String> = emptyList(),
        /** 课程页里没有作业模块的课程名（不是故障，只是这些课没开作业） */
        val workNoModule: List<String> = emptyList(),
        /** 每门课的抓取结论，用于界面上那个「诊断」面板（v1.16.8） */
        val workNotes: List<String> = emptyList(),
        /** 被超星风控拦下（9010 验证码）：重试没用，得先过验证码 */
        val workBlocked: Boolean = false,
        /** 作业抓取进度 */
        val workDone: Int = 0,
        val workTotal: Int = 0,
        val workUpdatedAt: Long = 0L,
        val workInited: Boolean = false
    ) {
        val percent: Int get() = summary?.percent ?: 0
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 隐藏容器：由 [ChxHost] 提供并挂在 Activity 的 Compose 树上 */
    private var container: FrameLayout? = null
    private var chapterRepo: ChapterRepository? = null
    private var noticeRepo: NoticeRepository? = null
    private var workRepo: WorkRepository? = null

    // ---------------------------------------------------------------- 宿主

    /**
     * Compose 侧的隐藏宿主。整个 App 只应存在一个（放在 MainActivity 的
     * NavHost 旁边，不在任何路由内部），这样切页面时 WebView 不会被回收。
     */
    @Composable
    fun ChxHost() {
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                val c = FrameLayout(ctx)
                c.visibility = android.view.View.VISIBLE
                container = c
                c
            },
            onRelease = {
                // 视图树被拆掉（Activity 销毁）时把引用清掉，
                // 免得下一次抓取往一个没有 window 的容器里塞 WebView
                if (container?.parent == null) container = null
            }
        )
    }

    /** 主线程调用；清掉旧会话并重新开始 */
    fun logout() {
        destroyRepos()
        runCatching { SessionManager.logout() }
        _state.value = State(inited = true, loggedIn = false)
    }

    private fun destroyRepos() {
        chapterRepo?.destroy()
        chapterRepo = null
        noticeRepo?.destroy()
        noticeRepo = null
        workRepo?.destroy()
        workRepo = null
    }

    /** 只在主线程调用（WebView 的硬性要求） */
    fun refresh(force: Boolean = false) {
        val cur = _state.value
        if (cur.loading && !force) return
        if (!SessionManager.isLoggedIn()) {
            _state.value = cur.copy(
                inited = true,
                loading = false,
                loggedIn = false,
                error = "",
                courses = emptyList(),
                summary = null
            )
            return
        }
        val c = container
        if (c == null) {
            // 宿主还没挂上（例如冷启动时课表页比 MainActivity 先组合），
            // 不报错，等 [ChxHost] 挂好后页面会再触发一次。
            _state.value = cur.copy(inited = true, loggedIn = true)
            return
        }
        _state.value = cur.copy(
            inited = true,
            loading = true,
            loggedIn = true,
            error = "",
            fetchDone = 0,
            fetchTotal = 0
        )
        chapterRepo().load()
        // 通知列表与任务点互不依赖，但共用一个容器里的两个 WebView，
        // 同时加载会互相抢带宽，这里只在首次进页面时（notices 为空）一起拉
        if (_state.value.notices.isEmpty()) loadNotices()
    }

    /**
     * 距上次成功统计超过 [intervalMs] 才重抓。
     * 课表页每次切 tab 回来都会触发，不加这个节流就会反复跑 20 多门课的请求。
     */
    fun autoRefreshIfStale(intervalMs: Long = 5 * 60_000) {
        val cur = _state.value
        if (cur.loading) return
        if (cur.updatedAt > 0 && System.currentTimeMillis() - cur.updatedAt < intervalMs) return
        refresh()
    }

    /** 单独刷新任务点（课表页顶部那个进度环点一下就走这里） */
    fun refreshTasks() {
        val cur = _state.value
        if (cur.loading) return
        if (!SessionManager.isLoggedIn()) {
            _state.value = cur.copy(inited = true, loggedIn = false)
            return
        }
        if (container == null) {
            _state.value = cur.copy(inited = true)
            return
        }
        _state.value = cur.copy(loading = true, loggedIn = true, error = "", fetchDone = 0, fetchTotal = 0)
        chapterRepo().load()
        // 用户主动点刷新时把作业也重抓一遍：作业列表和任务点一样会变（新布置 / 批改）
        loadWorks(force = true)
    }

    /**
     * 拉通知。
     *
     * v1.16.5 起不再是「一次一页」：[NoticeRepository] 会自己一路翻到底，
     * 每翻一页回调一次，这里只负责把增量并进 state。
     * [append] = true 表示用户点了底部的「继续加载」，从当前页继续翻。
     */
    fun loadNotices(append: Boolean = false) {
        if (container == null) return
        val cur = _state.value
        if (cur.noticeLoading) return
        _state.value = cur.copy(
            noticeLoading = true,
            noticeError = "",
            noticePage = if (append) cur.noticePage else 0
        )
        noticeRepo().load(append)
    }

    // ---------------------------------------------------------------- 回调

    private fun chapterRepo(): ChapterRepository {
        chapterRepo?.let { return it }
        val c = container!!
        return ChapterRepository(c) { st -> handleChapter(st) }.also { chapterRepo = it }
    }

    /**
     * 抓作业（v1.16.2）。
     *
     * 依赖任务点抓出来的课程参数（courseid / clazzid / cpi），所以必须在
     * [handleChapter] 成功之后才启动。默认 15 分钟节流：每次都要 20 多门课的请求，
     * 跟着页面来回切就重抓会把学习通风控惹出来。
     */
    fun loadWorks(force: Boolean = false) {
        val cur = _state.value
        if (cur.workLoading) return
        if (cur.courses.isEmpty()) return
        if (container == null) return
        if (!force && cur.workUpdatedAt > 0 &&
            System.currentTimeMillis() - cur.workUpdatedAt < WORK_STALE_MS
        ) return
        _state.value = cur.copy(
            workLoading = true,
            workInited = true,
            workError = "",
            workDone = 0,
            workTotal = cur.courses.size
        )
        // v1.16.4：作业列表读空时要用「通知里的作业提醒」兜底，
        // 所以这里顺手把通知备好。已经拉过就不重复拉。
        if (_state.value.notices.isEmpty() && !_state.value.noticeLoading) loadNotices()
        workRepo().load(cur.courses)
    }

    private fun workRepo(): WorkRepository {
        workRepo?.let { return it }
        return WorkRepository { st -> handleWork(st) }.also { workRepo = it }
    }

    private fun handleWork(st: WorkRepository.State) {
        val cur = _state.value
        when (st) {
            is WorkRepository.State.Loading -> _state.value = cur.copy(workLoading = true)

            // 增量：每抓完一门就把已有结果铺上去（v1.16.3）。
            // 旧版要等 23 门全部结束才出第一行，用户看到的就是「一直转圈」。
            is WorkRepository.State.Progress -> _state.value = cur.copy(
                workLoading = true,
                workDone = st.done,
                workTotal = st.total,
                works = st.partial,
                workSummary = if (st.partial.isEmpty()) cur.workSummary
                else WorkTask.summary(st.partial, 0)
            )

            is WorkRepository.State.Success -> {
                _state.value = cur.copy(
                    workLoading = false,
                    workError = "",
                    works = st.tasks,
                    workSummary = WorkTask.summary(st.tasks, st.failed.size),
                    workFailed = st.failed,
                    workNoModule = st.noModule,
                    workNotes = st.notes,
                    workBlocked = st.blocked,
                    workInited = true,
                    workUpdatedAt = System.currentTimeMillis(),
                    workDone = cur.courses.size,
                    workTotal = cur.courses.size
                )
            }

            is WorkRepository.State.Error -> _state.value =
                cur.copy(workLoading = false, workError = st.message, workInited = true)

            WorkRepository.State.LoginRequired -> _state.value =
                cur.copy(workLoading = false, loggedIn = false)
        }
    }

    private fun noticeRepo(): NoticeRepository {
        noticeRepo?.let { return it }
        val c = container!!
        return NoticeRepository(c) { st -> handleNotice(st) }.also { noticeRepo = it }
    }

    private fun handleChapter(st: ChapterRepository.State) {
        val cur = _state.value
        when (st) {
            is ChapterRepository.State.Loading -> Unit
            is ChapterRepository.State.Progress ->
                _state.value = cur.copy(fetchDone = st.done, fetchTotal = st.total)

            is ChapterRepository.State.Success -> {
                _state.value = cur.copy(
                    loading = false,
                    loggedIn = true,
                    courses = st.courses,
                    summary = st.summary,
                    error = "",
                    fetchDone = st.courses.size,
                    fetchTotal = st.courses.size,
                    updatedAt = System.currentTimeMillis()
                )
                // v1.14.2 诊断：学习通有没有给任务点设截止时间，导出日志时能直接看出来
                runCatching {
                    val all = st.courses.flatMap { c -> c.chapters.flatMap { it.items } }
                    val withDl = all.count { it.deadlineMs != null }
                    val pendingDl = all.count { it.isPending && it.deadlineMs != null }
                    AppLog.i(
                        "Chaoxing",
                        "任务点同步：${all.size} 节，带截止时间 $withDl 节（其中未完成 $pendingDl 节）"
                    )
                    st.courses.mapNotNull { it.nearestDeadline() }.take(3).forEach { n ->
                        AppLog.i(
                            "Chaoxing",
                            "  最近截止 ${n.courseName} ${n.sectionTitle} @${Deadline.fullText(n.deadlineMs)}"
                        )
                    }
                }
                // 课程参数齐了，顺手把作业也抓了（内部有节流，不会每切一次页面就重跑）
                loadWorks()
            }

            is ChapterRepository.State.Error -> _state.value =
                cur.copy(loading = false, error = st.message)

            ChapterRepository.State.LoginRequired -> _state.value = cur.copy(
                loading = false,
                loggedIn = false,
                error = "学习通登录状态已失效，请重新登录"
            )
        }
    }

    /**
     * 通知排序（v1.14.4）：**剩余时间少的排在最前面**。
     *
     * - 未过期：按截止时间升序，最快到的第一条；
     * - 已过期：排在所有未过期之后，最近过期的在前（陈年旧通知不占首屏）；
     * - 没有截止时间：排最后，保持原顺序（[sortedWith] 是稳定排序）。
     *
     * 判据是「绝对截止时间」而不是「剩余时长」，两者顺序等价，
     * 但用截止时间可以直接比较，不必每 30 秒重排一次。
     */
    private fun sortByRemaining(list: List<Notice>): List<Notice> {
        val now = System.currentTimeMillis()
        return list.sortedWith(Comparator { a, b ->
            val da = a.deadlineMs
            val db = b.deadlineMs
            when {
                da == null && db == null -> 0
                da == null -> 1
                db == null -> -1
                else -> {
                    val ea = da <= now
                    val eb = db <= now
                    when {
                        !ea && !eb -> da.compareTo(db)
                        ea && !eb -> 1
                        !ea && eb -> -1
                        else -> db.compareTo(da)
                    }
                }
            }
        })
    }

    private fun handleNotice(st: NoticeRepository.State) {
        val cur = _state.value
        when (st) {
            is NoticeRepository.State.Loading -> Unit
            is NoticeRepository.State.Success -> {
                // 「加载更多」时 JS 回传的是整页 li（含首页），必须按 id 去重，
                // 否则第二页会把第一页再拼一遍
                val merged = if (st.append) {
                    val have = cur.notices.mapTo(HashSet()) { it.key }
                    cur.notices + st.notices.filterNot { it.key in have }
                } else {
                    st.notices
                }
                // v1.14.4：按剩余时间升序（快到的排最前）
                val sorted = sortByRemaining(merged)
                _state.value = cur.copy(
                    // 还在自动翻页时保持 loading：一是遮住「继续加载」按钮，
                    // 二是挡住 [loadNotices] 的重入，免得两条链路同时注入 JS
                    noticeLoading = st.auto,
                    noticeError = "",
                    notices = sorted,
                    // 「服务端还有、但这轮已经停了」才给手动按钮（撞页数上限时）
                    noticeMore = st.hasMore && !st.auto,
                    noticePage = st.page
                )
                // v1.14.3 诊断：截止时间有没有解析出来，导出日志即可判断。
                // v1.16.5：改成「翻完之后」再统计一次 —— 中途每页都打会刷屏，
                // 而且首页那 20 条不是用户真正关心的分母。
                if (!st.auto) runCatching {
                    val withDl = sorted.count { it.deadlineMs != null }
                    AppLog.i(
                        "Chaoxing",
                        "通知同步：${sorted.size} 条（${st.page} 页），带截止时间 $withDl 条"
                    )
                    sorted.filter { it.deadlineMs != null }
                        .take(3)
                        .forEach { n ->
                            AppLog.i(
                                "Chaoxing",
                                "  截止 ${Deadline.fullText(n.deadlineMs)} ${n.title.take(24)}"
                            )
                        }
                }
            }

            is NoticeRepository.State.Error -> _state.value =
                cur.copy(noticeLoading = false, noticeError = st.message)

            NoticeRepository.State.LoginRequired -> _state.value = cur.copy(
                noticeLoading = false,
                loggedIn = false
            )
        }
    }

    /** 供页面判断：容器是否已经能用了（Compose 首次组合后才会 true） */
    fun hostReady(): Boolean = container != null

    /** 作业结果的保鲜期：15 分钟内反复进出页面不重抓 */
    private const val WORK_STALE_MS = 15 * 60_000L

    /** 未登录时给 UI 用的常量（避免各页面重复写字符串） */
    const val LOGIN_HINT = "学习通账号与学校统一认证是两套账号，需要单独登录一次"

    fun contextOrNull(): Context? = container?.context
}
