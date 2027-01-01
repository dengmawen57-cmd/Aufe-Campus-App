package com.aggapp.core.network

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

/**
 * 共享 OkHttp 基础配置（README §3.2 :core:network）。
 * 各平台模块在此基础上自行追加签名拦截器。
 */
object Net {
    @Volatile
    var debugLogging: Boolean = false

    val client: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = if (debugLogging) HttpLoggingInterceptor.Level.BODY
            else HttpLoggingInterceptor.Level.NONE
            // header 走 OkHttp 自带的 redactHeader；
            // ★ BODY 级日志无法脱敏（会把表单 / 响应原文打进 logcat），
            //   只在临时排查时打开，并自行确认请求体里没有密码 / token。
            redactHeader("Cookie")
            redactHeader("Set-Cookie")
            redactHeader("Authorization")
        }
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }
}
