package com.aggapp.app.notify

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aggapp.core.model.Platform

/**
 * 「打开快递页」的跨入口请求。
 *
 * 取件码通知被点开时，冷启动会走 [com.schedule.rachelding.MainActivity]，
 * 进程里没有 Compose 状态可用 —— 所以由 Activity 读 intent extra 写这里，
 * 主界面组合起来后消费一次。
 */
object ExpressOpenRequest {
    var pending by mutableStateOf(false)

    /** 桌面 2×2 小组件点某个平台：直接落到「身份码」并选中该平台 */
    var pendingPlatform by mutableStateOf<Platform?>(null)
}
