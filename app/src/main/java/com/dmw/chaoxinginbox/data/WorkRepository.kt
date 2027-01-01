package com.dmw.chaoxinginbox.data

import android.os.Handler
import android.webkit.CookieManager
import android.os.Looper
import cn.aufe.campus.util.AppLog

/**
 * 学习通「作业」抓取的状态机（v1.16.3 重写）。
 *
 * v1.16.2 用它驱动一个隐藏 WebView 逐课导航，慢且进不去页面；现在只剩三件事：
 * 起一个后台线程调 [WorkHttp]、把增量进度转成 [State]、负责取消。
 * 网络与解析全部在 [WorkHttp] 里，这一层不碰 WebView，也不碰 HTML。
 *
 * 增量是关键：4 并发跑 23 门课，每完成一门就回调一次，界面几秒内就能显示
 * 前几门课的结果，而不是盯着空白页等到全部结束 —— 用户抱怨的「慢」有一半
 * 是「什么都没有，不知道在不在动」。
 */
class WorkRepository(
    private val onState: (State) -> Unit
) {
    sealed class State {
        object Loading : State()
        data class Progress(
            val done: Int,
            val total: Int,
            /** 已抓到的部分结果，界面可以直接先铺上去 */
            val partial: List<WorkTask>
        ) : State()

        data class Success(
            val tasks: List<WorkTask>,
            val failed: List<String>,
            /** 课程页里没有作业模块的课程（不是故障） */
            val noModule: List<String> = emptyList(),
            /** 每门课的诊断结论（v1.16.8） */
            val notes: List<String> = emptyList(),
            /** 是否被超星风控拦住（9010 验证码） */
            val blocked: Boolean = false
        ) : State()
        data class Error(val message: String) : State()
        object LoginRequired : State()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var http: WorkHttp? = null
    private var worker: Thread? = null

    /** 一次抓取从起到落全程有效；destroy 或新一轮 load 之后旧线程自行退出 */
    @Volatile
    private var running = false

    fun load(list: List<CourseTasks>) {
        if (running) {
            AppLog.i("Chaoxing", "作业抓取已在进行中，忽略重复请求")
            return
        }
        val courses = list.filter { it.courseid.isNotBlank() && it.clazzid.isNotBlank() }
        if (courses.isEmpty()) {
            onState(State.Success(emptyList(), emptyList()))
            return
        }

        // 主线程预热一次 CookieManager：它的首次初始化会给 WebView 工厂发消息，
        // 放在后台线程里首次调用有概率抛异常，之后所有 cookie 都会读成空。
        runCatching { CookieManager.getInstance() }

        running = true
        onState(State.Loading)
        AppLog.i("Chaoxing", "作业同步开始：${courses.size} 门课，HTTP 并发 2 + 480ms 节流")

        val h = WorkHttp { done, total, partial ->
            handler.post {
                if (!running) return@post
                onState(State.Progress(done, total, partial))
            }
        }
        http = h

        worker = Thread {
            val batch = try {
                h.fetch(courses)
            } catch (e: Exception) {
                AppLog.e("Chaoxing", "作业同步异常：${e.message}")
                WorkBatch(emptyList(), emptyList())
            }
            handler.post {
                if (!running) return@post
                running = false
                // 一门都没拿到、而且会话本身也掉了 → 让界面引导重新登录，
                // 而不是显示「有 23 门课取不到」这种让人放弃的文案
                if (batch.loginLost && batch.tasks.isEmpty() && !SessionManager.isLoggedIn()) {
                    onState(State.LoginRequired)
                } else {
                    onState(
                        State.Success(
                            batch.tasks, batch.failed, batch.noModule,
                            batch.notes, batch.blocked
                        )
                    )
                }
            }
        }.apply {
            name = "work-fetch"
            isDaemon = true
            start()
        }
    }

    fun destroy() {
        running = false
        http?.cancel()
        worker?.interrupt()
        http = null
        worker = null
        handler.removeCallbacksAndMessages(null)
    }
}
