package com.schedule.rachelding.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 界面风格。
 *
 * Classic 经典      改造前的现状：圆角 16、正文 13sp、课程色低饱和、空态纯文字
 * Minimal 克制极简  中性画布 + 品牌蓝只给关键操作、课程色缩成文字/色点、
 *                   字号上调一档、留白拉开、空态用轻量线条图形
 * Texture 质感强化  画布纵向渐变、卡片更亮更立体（柔阴影 + 描边加强）、圆角略大
 * Lively  活泼校园风 圆角最大、课程色最饱和、标题字号略大、空态带彩色插画
 *
 * 令牌层都通过 [StylePreference.pick] 四路取值，切换风格不需要改任何页面代码。
 */
enum class StyleMode(val stored: String, val label: String) {
    Classic("classic", "经典"),
    Minimal("minimal", "克制极简"),
    Texture("texture", "质感强化"),
    Lively("lively", "活泼校园风");

    companion object {
        fun of(stored: String?): StyleMode = entries.firstOrNull { it.stored == stored } ?: Lively
    }
}

object StylePreference {
    var mode by mutableStateOf(StyleMode.Lively)

    val lively: Boolean get() = mode == StyleMode.Lively
    val minimal: Boolean get() = mode == StyleMode.Minimal
    val texture: Boolean get() = mode == StyleMode.Texture

    /** 令牌层统一走这里：按当前风格在四个候选里取一个 */
    fun <T> pick(classic: T, minimal: T, texture: T, lively: T): T = when (mode) {
        StyleMode.Classic -> classic
        StyleMode.Minimal -> minimal
        StyleMode.Texture -> texture
        StyleMode.Lively -> lively
    }
}
