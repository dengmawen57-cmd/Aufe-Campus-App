package cn.aufe.campus.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * GitHub Releases 在线更新（v1.27.2 起支持多镜像测速）。
 *
 * 发版时必须遵守两条约定，否则检查不到更新或装不上：
 *  1. Release 的 tag 写成 `v1.27.0`，与 app/build.gradle.kts 里的 versionName 对应；
 *  2. 附件里放一个以 `.apk` 结尾的安装包，且**用同一套签名**打出来，
 *     否则覆盖安装会报「应用未安装」（签名冲突）。
 */
object AppUpdater {

    private const val OWNER = "dengmawen57-cmd"
    private const val REPO = "Aufe-Campus-App"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    /** APK 落盘的子目录，对应 res/xml/file_paths.xml 里的 download/ 两条映射 */
    private const val DIR = "download"

    /** 测速时每条线路最多读这么多字节，够判断快慢了 */
    private const val PROBE_BYTES = 128 * 1024

    /** 读了不到这么多就当这条线路不可用（多半是被拦截后返回的错误页） */
    private const val MIN_PROBE_BYTES = 24 * 1024

    /**
     * 下载加速镜像：前缀 + 原始 GitHub 链接。
     * 空串是直连 GitHub；运行时会逐条测速，只留通的、按速度排序。
     *
     * 这些站点都是公益服务，哪天挂了很正常 —— 挂了也不影响使用，
     * 测速阶段会被判为失败并自动跳过。想加新站点，往这里补一行即可。
     */
    private val MIRRORS: List<Pair<String, String>> = listOf(
        "" to "直连 GitHub",
        "https://gh-proxy.com/" to "gh-proxy",
        "https://gh-proxy.org/" to "gh-proxy.org",
        "https://gh.nxnow.top/" to "nxnow",
        "https://ghproxy.net/" to "ghproxy",
        "https://ghfast.top/" to "ghfast"
    )

    data class UpdateInfo(val version: String, val notes: String, val apkUrl: String)

    /** 一条下载线路 */
    data class Source(val label: String, val url: String)

    /** 检查结果：三种状态必须分开，否则「网络失败」会被当成「已是最新」 */
    sealed class Check {
        data class Newer(val info: UpdateInfo) : Check()
        object UpToDate : Check()
        object Failed : Check()
    }

    enum class InstallResult { STARTED, NEED_PERMISSION, FAILED }

    // ---------------------------------------------------------------- 检查

    suspend fun checkLatest(currentVersion: String): Check = withContext(Dispatchers.IO) {
        val body = fetchReleaseJson() ?: return@withContext Check.Failed
        runCatching {
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            if (tag.isBlank()) return@runCatching Check.Failed

            val assets = json.optJSONArray("assets") ?: return@runCatching Check.Failed
            var url = ""
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk", true)) {
                    url = a.optString("browser_download_url")
                    break
                }
            }
            if (url.isBlank()) return@runCatching Check.Failed

            val remote = normalize(tag)
            if (compareVersion(remote, currentVersion) > 0) {
                Check.Newer(UpdateInfo(remote, json.optString("body"), url))
            } else {
                Check.UpToDate
            }
        }.getOrElse { Check.Failed }
    }

    /**
     * 依次尝试直连和镜像拉 release JSON。
     * 校园网直连 api.github.com 经常超时，几条代理都能转发它（ghproxy.net / ghfast 之类
     * 只转发 raw 与 release 附件，对 api 会回 403，所以这里要求响应体确实是 JSON）。
     */
    private fun fetchReleaseJson(): String? {
        // 总预算 20 秒：校园网里 api.github.com 经常是「连不上也不报错」，
        // 逐条等到超时会把启动后的弹窗拖到一分钟以后
        val deadline = System.currentTimeMillis() + 20_000
        for ((prefix, _) in MIRRORS) {
            if (System.currentTimeMillis() > deadline) break
            val text = runCatching { getText(prefix + API) }.getOrNull() ?: continue
            if (text.trimStart().startsWith("{")) return text
        }
        return null
    }

    private fun getText(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 5_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/vnd.github+json")
            // GitHub API 强制要求 UA，缺了会直接 403
            setRequestProperty("User-Agent", "AufeCampus")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** 返回 >0 表示 a 比 b 新。只比数字段，`v1.27.0`、`1.27`、`app-1.27.1` 都能认 */
    fun compareVersion(a: String, b: String): Int {
        val pa = numbers(a)
        val pb = numbers(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x - y
        }
        return 0
    }

    /** 去掉前缀 v / 其它杂字，只留数字和点，便于展示 */
    private fun normalize(tag: String): String {
        val m = Regex("\\d+(?:\\.\\d+)*").find(tag)
        return m?.value ?: tag
    }

    private fun numbers(s: String): List<Int> =
        Regex("\\d+").findAll(s).map { it.value.toIntOrNull() ?: 0 }.toList()

    // ---------------------------------------------------------------- 测速

    /** 原始链接展开成「直连 + 各镜像」的候选列表（纯函数，方便单测） */
    fun sourcesFor(apkUrl: String): List<Source> =
        MIRRORS.map { (prefix, label) -> Source(label, prefix + apkUrl) }

    private data class Probe(val source: Source, val bytes: Long, val millis: Long) {
        /** 字节/毫秒，数值越大越快 */
        val speed: Double get() = bytes.toDouble() / millis.toDouble()
    }

    /**
     * 并发测速，返回按速度从快到慢排好的线路。
     * 全都不通时把全部候选原样返回，让下载阶段逐个报错，至少能给用户一个具体原因。
     */
    suspend fun rankSources(apkUrl: String): List<Source> {
        val all = sourcesFor(apkUrl)
        if (all.size <= 1) return all

        val probes = withContext(Dispatchers.IO) {
            coroutineScope {
                all.map { s -> async(Dispatchers.IO) { probe(s) } }.awaitAll()
            }
        }.filterNotNull().sortedByDescending { it.speed }

        if (probes.isEmpty()) return all

        val ranked = probes.map { it.source }
        // 没测通的排后面，万一测速时的「快线路」下载中途抽风，还能退回去试
        val failed = all.filter { s -> ranked.none { it.url == s.url } }
        return ranked + failed
    }

    private fun probe(source: Source): Probe? {
        val conn = (URL(source.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "AufeCampus")
            // 只取前 128KB；有的代理不认 Range，会整包返回，读够就断开
            setRequestProperty("Range", "bytes=0-${PROBE_BYTES - 1}")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val start = System.nanoTime()
            var read = 0
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                while (read < PROBE_BYTES) {
                    val n = input.read(buf, 0, minOf(buf.size, PROBE_BYTES - read))
                    if (n < 0) break
                    read += n
                }
            }
            val millis = maxOf(1L, (System.nanoTime() - start) / 1_000_000)
            if (read < MIN_PROBE_BYTES) null else Probe(source, read.toLong(), millis)
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------------- 下载

    /**
     * 按 [sources] 的顺序下载，失败就换下一条。
     * 下载完会做「这真是 APK 吗」的校验：被运营商/代理拦截时常见返回 200 + 一页 HTML，
     * 不校验的话要到安装阶段才报「解析包错误」。
     */
    suspend fun download(
        context: Context,
        sources: List<Source>,
        onSource: (Source, Int) -> Unit = { _, _ -> },
        onProgress: (Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for ((index, source) in sources.withIndex()) {
            coroutineContext.ensureActive()
            onSource(source, index)
            try {
                return@withContext fetch(context, source, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("没有可用的下载线路")
    }

    private suspend fun fetch(context: Context, source: Source, onProgress: (Int) -> Unit): File {
        // 外部存储不可用（未挂载 / 被清理）时退回私有缓存，file_paths 里两条都配了
        val base = context.getExternalFilesDir(null) ?: context.cacheDir
        val dir = base.resolve(DIR).apply { mkdirs() }
        val apk = File(dir, "update.apk")

        val conn = (URL(source.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "AufeCampus")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) error("【${source.label}】HTTP $code")

            if (apk.exists()) apk.delete()
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                FileOutputStream(apk).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        // 用户点「取消」时协程被 cancel，这里及时跳出，不留半截文件
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done * 100 / total).toInt().coerceIn(0, 100))
                    }
                }
            }

            if (apk.length() < 100 * 1024) error("【${source.label}】下载内容不完整")
            val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
                ?: error("【${source.label}】下载的安装包无法解析，可能被网络拦截")
            if (info.packageName != context.packageName) {
                error("【${source.label}】下载的安装包不是本应用（${info.packageName}）")
            }

            onProgress(100)
            return apk
        } catch (e: Exception) {
            runCatching { apk.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------------- 安装

    /** Android 8.0+ 才有「安装未知应用」这个开关，以下版本直接算有权限 */
    fun hasInstallPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** 跳到本应用的「安装未知应用」授权页 */
    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * 拉起系统安装器。
     * 没开「安装未知应用」时只返回 NEED_PERMISSION，跳授权页交给调用方决定，
     * 这样提示语能先于系统页面出现，不会出现「先跳走、回来才看到说明」。
     */
    fun install(context: Context, apk: File): InstallResult {
        if (!hasInstallPermission(context)) return InstallResult.NEED_PERMISSION

        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallResult.STARTED
        } catch (e: Exception) {
            InstallResult.FAILED
        }
    }
}
