package com.aggapp.platform.api

/**
 * 日志脱敏：所有将要打印 / 落盘 / 导出的请求与响应文本，先过这里。
 *
 * 为什么放在最底层而不是每个调用点自觉：
 *  - [NetDebug] 会把表单字段、Set-Cookie、响应摘要写进 [AppLog]；
 *  - [AppLog] 有内存环 + logcat + `aggapp.log` 落盘，且「我的」页可一键复制导出；
 *  - 用户反馈问题时交出来的那份日志文件里，原本就带着密码、smsToken、pt_key 等凭据。
 *
 * 规则只做「值打码、结构保留」：键名、分隔符、非敏感字段都不动，导出的日志仍然
 * 能用来排查问题（能看出打了哪个接口、传了哪些字段名、响应码是多少）。
 *
 * 纯 Kotlin，无 Android 依赖，方便单测（见 `LogRedactTest`）。
 */
object LogRedact {

    private const val MASK = "***"

    /**
     * 敏感字段名（比较前统一小写并去掉 `_` / `-`）。
     *
     * 刻意收窄：像 `code`、`status`、`sign_time` 这类诊断必需字段不打码，
     * 只覆盖「拿到即等于拿到账号 / 会话」的凭据类字段。
     */
    private val SENSITIVE_KEYS = setOf(
        "password", "passwd", "pwd", "pass",
        "token", "accesstoken", "refreshtoken", "smstoken", "xauthtoken", "csrftoken",
        "ptkey", "ptpin",
        "cookie", "cookies", "setcookie",
        "authorization", "auth",
        "session", "sessionid", "jsessionid", "sessionkey",
        "ticket", "secret", "appsecret", "clientsecret",
        "sign", "signature",
        "vcode", "smscode", "verifycode", "captcha", "captchacode",
    )

    /** 键名是否属于凭据类字段。 */
    fun isSensitive(key: String): Boolean {
        val norm = key.trim().trim('"', '\'').lowercase()
            .replace("_", "").replace("-", "")
        if (norm.isEmpty()) return false
        return norm in SENSITIVE_KEYS ||
            norm.endsWith("token") ||
            norm.endsWith("password") ||
            norm.endsWith("secret")
    }

    /** 打码占位。 */
    const val MASK_VALUE: String = MASK

    // key=value（查询串 / 表单）：值到 & 空格 分号 引号 方括号 花括号 为止
    private val KV_RE = Regex(
        "(?i)([A-Za-z_][A-Za-z0-9_.-]*)(\\s*=\\s*)([^&\\s;,\"'\\]}]+)"
    )

    // JSON 字符串："key":"value"
    private val JSON_STR_RE = Regex(
        "(\"([A-Za-z_][A-Za-z0-9_.-]*)\"\\s*:\\s*)\"[^\"]*\""
    )

    // JSON 数字："key":123456（长数字才像凭据 / 验证码，避免把 1 / 0 这类标志位打码）
    private val JSON_NUM_RE = Regex(
        "(\"([A-Za-z_][A-Za-z0-9_.-]*)\"\\s*:\\s*)(-?\\d{4,})"
    )

    // 请求 / 响应头行：Cookie: ... / Set-Cookie: ... / Authorization: ...
    private val HEADER_RE = Regex(
        "(?i)\\b((?:set-)?cookie|authorization|x-auth-token|x-token)[ \\t]*:[ \\t]*[^\\r\\n]+"
    )

    /**
     * 对任意文本做脱敏，幂等（对已打码文本再跑一次结果不变）。
     */
    fun redact(text: String): String {
        if (text.isEmpty()) return text

        var out = HEADER_RE.replace(text) { m ->
            val name = m.value.substringBefore(':').trim()
            "$name: $MASK"
        }
        out = KV_RE.replace(out) { m ->
            if (isSensitive(m.groupValues[1])) {
                m.groupValues[1] + m.groupValues[2] + MASK
            } else {
                m.value
            }
        }
        out = JSON_STR_RE.replace(out) { m ->
            if (isSensitive(m.groupValues[2])) {
                m.groupValues[1] + "\"" + MASK + "\""
            } else {
                m.value
            }
        }
        out = JSON_NUM_RE.replace(out) { m ->
            if (isSensitive(m.groupValues[2])) {
                m.groupValues[1] + MASK
            } else {
                m.value
            }
        }
        return out
    }
}
