package cn.aufe.campus.zx

import android.content.Context
import java.security.SecureRandom

/**
 * 与小智服务端一致的 ID 生成规则。
 *
 * `chatId` / `responseChatItemId` 都是 24 位 nanoid（服务端只校验长度与字符集），
 * `outLinkUid` 形如 `shareChat-{毫秒时间戳}-{24 位随机}`，由访客本地生成并长期复用。
 * 也就是说：只要手里有一个有效 `shareId`，客户端可以自己造身份直接对话，
 * 这正是能在 App 内做原生小智、不必套网页的前提。
 */
object ZxIds {

    private const val ALPHABET =
        "useandom-26T198340PX75pxJACKVERYMINDBUSHWOLF_GQZbfghjklqvwyzrict"

    private val random = SecureRandom()

    fun nano(len: Int = 24): String {
        val sb = StringBuilder(len)
        repeat(len) { sb.append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    fun newUid(): String = "shareChat-${System.currentTimeMillis()}-${nano(24)}"
}

/**
 * 小智的连接参数（v1.16.0）。
 *
 * 三件事：服务器地址、分享 ID、访客标识。前两个来自分享链接，第三个本机生成。
 *
 * 之所以要能改：`shareId` 会随分享重新生成而失效，届时首页会提示连不上，
 * 用户把新链接整条粘进「分享 ID」框即可（[normalizeShareId] 会自己把 `shareId=`
 * 后面的部分截出来，不用手动拆）。
 */
object ZxPrefs {

    private const val PREFS = "aufe_zhixin"

    const val DEFAULT_BASE = "https://acxz.aufe.edu.cn:8080"
    const val DEFAULT_SHARE = "pQAptaIF7q6jvqzuG9o3Ni37"

    private const val KEY_BASE = "base_url"
    private const val KEY_SHARE = "share_id"
    private const val KEY_UID = "out_link_uid"
    private const val KEY_TLS = "allow_insecure_tls"

    /** 保存后 +1，界面靠它感知"参数变了，该重新拉一次配置" */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    private fun sp(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun baseUrl(context: Context): String =
        sp(context).getString(KEY_BASE, DEFAULT_BASE)?.trim().orEmpty()
            .trimEnd('/')
            .ifEmpty { DEFAULT_BASE }

    fun setBaseUrl(context: Context, value: String) {
        val v = value.trim().trimEnd('/')
        sp(context).edit().putString(KEY_BASE, v.ifEmpty { DEFAULT_BASE }).apply()
        version.value += 1
    }

    fun shareId(context: Context): String =
        sp(context).getString(KEY_SHARE, DEFAULT_SHARE)?.trim().orEmpty()
            .ifEmpty { DEFAULT_SHARE }

    fun setShareId(context: Context, value: String) {
        sp(context).edit().putString(KEY_SHARE, normalizeShareId(value)).apply()
        version.value += 1
    }

    /** 首次访问自动生成并落盘，之后一直复用同一个身份（否则服务端会把每轮对话当新访客） */
    fun uid(context: Context): String {
        val v = sp(context).getString(KEY_UID, "") ?: ""
        if (v.isNotBlank()) return v
        val fresh = ZxIds.newUid()
        sp(context).edit().putString(KEY_UID, fresh).apply()
        return fresh
    }

    fun resetUid(context: Context) {
        sp(context).edit().putString(KEY_UID, ZxIds.newUid()).apply()
        version.value += 1
    }

    /**
     * 校内站点的证书多由校内 CA 或自签，系统信任库里没有。
     * 开启后：严格校验失败**且判定为证书问题**才用兼容模式重试一次，
     * 主机名仍必须等于配置的域名（不做无差别信任）。
     */
    fun allowInsecureTls(context: Context): Boolean =
        sp(context).getBoolean(KEY_TLS, true)

    fun setAllowInsecureTls(context: Context, value: Boolean) {
        sp(context).edit().putBoolean(KEY_TLS, value).apply()
        version.value += 1
    }

    fun resetAll(context: Context) {
        sp(context).edit().clear().apply()
        version.value += 1
    }

    /** 允许直接粘贴整条分享链接，从中提取 shareId */
    fun normalizeShareId(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return DEFAULT_SHARE
        val marker = "shareId="
        val i = s.indexOf(marker)
        if (i >= 0) {
            s = s.substring(i + marker.length)
            val cut = s.indexOfAny(charArrayOf('&', '#', '?', ' '))
            if (cut > 0) s = s.substring(0, cut)
        }
        return s.trim()
    }
}
