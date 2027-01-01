package cn.aufe.campus.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 更新提示与下载进度。
 *
 * 用平台自带的 android.app.AlertDialog，而不是 androidx.appcompat 的：
 * 本项目是纯 Compose，Activity 主题是 android:Theme.Material.Light.NoActionBar，
 * 不是 AppCompat 主题，AppCompat 的 AlertDialog 在这种主题上会抛
 * "You need to use a Theme.AppCompat theme (or descendant) with this activity"。
 */
object UpdateDialog {

    private const val PREF = "app_update"
    private const val KEY_LAST_CHECK = "last_check_at"
    private const val KEY_LAST_VERSION = "last_check_version"
    private const val KEY_PROMPTED = "prompted_version"
    private const val KEY_PROMPTED_AT = "prompted_at"

    /**
     * 自动检查的最小间隔。
     * v1.27.1 之前是 6 小时，而且**先写时间戳再检查**，
     * 结果发完新版本立刻打开 App 会被这条节流挡住，表现就是「不弹更新」。
     * 现在改成 10 分钟，并且只有「真的问到结果」才写时间戳。
     */
    private const val CHECK_INTERVAL_MS = 10L * 60 * 1000

    /** 同一个版本点过「稍后」后，多久内不再自动弹（手动检查不受限制） */
    private const val PROMPT_COOLDOWN_MS = 6L * 60 * 60 * 1000

    /** 已下载好、只差用户开「安装未知应用」权限的包，避免重复下载 */
    private var cachedApk: File? = null
    private var cachedVersion: String = ""

    /**
     * 下载专用的作用域：不跟着某个页面走。
     * 「关于」页里点检查更新时，Compose 的 rememberCoroutineScope 会随页面销毁取消，
     * 用户点完「立即更新」返回上一页，下载就断了 —— 这里挂到进程级，只有用户主动取消才停。
     */
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 已经下载完、正等用户去开「安装未知应用」权限 */
    private var awaitingPermission = false

    /** 正在检查，防止 onCreate + onStart 同时进来打两次接口 */
    private var checking = false

    /** 本次进程是否还没检查过（第一次稍等一下，别盖住启动页） */
    private var firstCheckInProcess = true

    /** 静默检查：冷启动和每次回到前台都会调，有更新才弹 */
    fun checkSilently(activity: Activity, scope: CoroutineScope) {
        if (checking || !activityAlive(activity)) return
        if (!shouldCheck(activity)) return
        checking = true
        scope.launch {
            try {
                if (firstCheckInProcess) {
                    firstCheckInProcess = false
                    delay(800)
                }
                val current = versionName(activity)
                when (val r = AppUpdater.checkLatest(current)) {
                    is AppUpdater.Check.Newer -> {
                        markChecked(activity, current)
                        if (!activityAlive(activity)) return@launch
                        // 用户点过「稍后」的版本，6 小时内不再骚扰
                        if (shouldPrompt(activity, r.info.version)) {
                            markPrompted(activity, r.info.version)
                            showUpdateDialog(activity, r.info)
                        }
                    }

                    // 只有拿到明确结果才记时间，网络失败留给下次进前台重试
                    AppUpdater.Check.UpToDate -> markChecked(activity, current)
                    AppUpdater.Check.Failed -> Unit
                }
            } finally {
                checking = false
            }
        }
    }

    /**
     * 从「安装未知应用」授权页返回时调用：权限已开就自动接着装，
     * 省得用户再点一遍「立即更新」。
     */
    fun resumePendingInstall(activity: Activity) {
        if (!awaitingPermission || !activityAlive(activity)) return
        val apk = cachedApk?.takeIf { it.exists() } ?: return
        if (!AppUpdater.hasInstallPermission(activity)) return
        awaitingPermission = false
        handleInstallResult(activity, AppUpdater.install(activity, apk))
    }

    /**
     * 手动检查（关于页用）。
     * [onResult] 回传结果：`null` 表示有新版本（已经弹窗），否则是给人看的一句话。
     */
    fun checkManually(
        activity: Activity,
        scope: CoroutineScope,
        onResult: ((String?) -> Unit)? = null
    ) {
        if (checking) {
            onResult?.invoke("正在检查，请稍候")
            return
        }
        checking = true
        scope.launch {
            try {
                val current = versionName(activity)
                when (val r = AppUpdater.checkLatest(current)) {
                    is AppUpdater.Check.Newer -> {
                        markChecked(activity, current)
                        markPrompted(activity, r.info.version)
                        if (!activityAlive(activity)) {
                            onResult?.invoke("发现新版本 v${r.info.version}")
                            return@launch
                        }
                        onResult?.invoke(null)
                        showUpdateDialog(activity, r.info)
                    }

                    AppUpdater.Check.UpToDate -> {
                        markChecked(activity, current)
                        onResult?.invoke("已是最新版本 v$current")
                    }

                    AppUpdater.Check.Failed ->
                        onResult?.invoke("检查失败，请检查网络后重试")
                }
            } finally {
                checking = false
            }
        }
    }

    /**
     * 该不该现在查。
     *
     * 除了常规的时间间隔，还看「装的版本有没有变」：
     * 刚从 1.27.1 升上来，说明用户主动更新过，这时应当立刻再查一次有没有更新的版本，
     * 不能被上一次检查的时间戳挡住。
     */
    private fun shouldCheck(activity: Activity): Boolean {
        val sp = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val installed = versionName(activity)
        if (sp.getString(KEY_LAST_VERSION, "") != installed) return true
        val now = System.currentTimeMillis()
        return now - sp.getLong(KEY_LAST_CHECK, 0L) >= CHECK_INTERVAL_MS
    }

    private fun markChecked(activity: Activity, version: String) {
        activity.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
            .putString(KEY_LAST_VERSION, version)
            .apply()
    }

    private fun shouldPrompt(activity: Activity, version: String): Boolean {
        val sp = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (sp.getString(KEY_PROMPTED, "") != version) return true
        val now = System.currentTimeMillis()
        return now - sp.getLong(KEY_PROMPTED_AT, 0L) >= PROMPT_COOLDOWN_MS
    }

    private fun markPrompted(activity: Activity, version: String) {
        activity.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_PROMPTED, version)
            .putLong(KEY_PROMPTED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun activityAlive(activity: Activity): Boolean =
        !activity.isFinishing && !activity.isDestroyed

    private fun showUpdateDialog(activity: Activity, info: AppUpdater.UpdateInfo) {
        if (!activityAlive(activity)) return
        val notes = info.notes.trim().ifBlank { "建议更新到最新版本" }.let {
            if (it.length > 600) it.take(600) + "…" else it
        }
        AlertDialog.Builder(activity)
            .setTitle("发现新版本 v${info.version}")
            .setMessage(notes)
            .setPositiveButton("立即更新") { d, _ ->
                d.dismiss()
                startDownload(activity, info)
            }
            .setNegativeButton("稍后", null)
            .show()
    }

    private fun startDownload(activity: Activity, info: AppUpdater.UpdateInfo) {
        // 上次已经下好了，只是没授权安装：直接再拉一次安装器，不再浪费流量
        cachedApk?.takeIf { it.exists() && cachedVersion == info.version }?.let { apk ->
            handleInstallResult(activity, AppUpdater.install(activity, apk))
            return
        }

        val density = activity.resources.displayMetrics.density
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val h = (20 * density).toInt()
            setPadding(h, (10 * density).toInt(), h, 0)
        }
        val tvStatus = TextView(activity).apply {
            text = "正在测速，选一条最快的线路…"
            textSize = 13f
            maxLines = 2
        }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
        }
        box.addView(tvStatus, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        box.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, (6 * density).toInt()
        ).apply { topMargin = (12 * density).toInt() })

        var finished = false
        var job: Job? = null
        val dialog = AlertDialog.Builder(activity)
            .setTitle("正在下载更新")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("取消", null)
            .create()

        dialog.setOnDismissListener {
            // 用户点「取消」或返回键才能真正中断；下载完成后的 dismiss 不算
            if (!finished) job?.cancel()
        }
        dialog.show()

        job = downloadScope.launch {
            try {
                val sources = AppUpdater.rankSources(info.apkUrl)
                val total = sources.size
                var current = sources.firstOrNull()?.label ?: "GitHub"
                val apk = AppUpdater.download(
                    context = activity,
                    sources = sources,
                    onSource = { s, index ->
                        current = s.label
                        // 测速结果按快慢排好，第一条就是选中的线路
                        val speedHint = if (index == 0 && total > 1) "（测速最快）" else ""
                        activity.runOnUiThread {
                            if (!finished) {
                                bar.progress = 0
                                tvStatus.text = "线路：$current$speedHint · 正在连接…"
                            }
                        }
                    },
                    onProgress = { p ->
                        activity.runOnUiThread {
                            if (!finished) {
                                bar.progress = p
                                tvStatus.text = "线路：$current · 下载中 $p%"
                            }
                        }
                    }
                )
                finished = true
                dialog.dismiss()
                // 先记下来：即使这时页面已经被销毁，下次进来还能直接用这份包
                cachedApk = apk
                cachedVersion = info.version
                if (!activityAlive(activity)) return@launch
                handleInstallResult(activity, AppUpdater.install(activity, apk))
            } catch (e: CancellationException) {
                finished = true
                runCatching { if (dialog.isShowing) dialog.dismiss() }
                throw e
            } catch (e: Exception) {
                finished = true
                runCatching { if (dialog.isShowing) dialog.dismiss() }
                if (activityAlive(activity)) {
                    AlertDialog.Builder(activity)
                        .setTitle("下载失败")
                        .setMessage("${e.message ?: "未知错误"}\n\n所有线路都试过了，请换个网络再试。")
                        .setPositiveButton("知道了", null)
                        .show()
                }
            }
        }
    }

    private fun handleInstallResult(activity: Activity, result: AppUpdater.InstallResult) {
        when (result) {
            AppUpdater.InstallResult.STARTED -> Unit

            // 安装包已下好，只差「安装未知应用」这个开关
            AppUpdater.InstallResult.NEED_PERMISSION -> {
                awaitingPermission = true
                AlertDialog.Builder(activity)
                    .setTitle("还需要一个权限")
                    .setMessage(
                        "要安装新版本，需要允许本应用「安装未知应用」。\n\n" +
                            "安装包已经下载好了，开启权限返回后会自动继续安装。"
                    )
                    .setPositiveButton("去开启") { _, _ ->
                        AppUpdater.openInstallPermission(activity)
                    }
                    .setNegativeButton("稍后", null)
                    .show()
            }

            AppUpdater.InstallResult.FAILED ->
                AlertDialog.Builder(activity)
                    .setTitle("无法启动安装")
                    .setMessage("安装包已下载，但系统没能打开安装程序。请稍后重试。")
                    .setPositiveButton("知道了", null)
                    .show()
        }
    }

    private fun versionName(context: Context): String = try {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }
}
