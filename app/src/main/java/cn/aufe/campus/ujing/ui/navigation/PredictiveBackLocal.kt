package cn.aufe.campus.ujing.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 独立版里没有宿主的多页 PageStack，固定按「非预测返回」处理：
 * U净 子页的 BackHandler 会照常拦截返回键并收起子页。
 */
val LocalPredictiveBack = staticCompositionLocalOf { false }
