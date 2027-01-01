package cn.aufe.campus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.aufe.campus.data.local.AppearancePrefs

/**
 * 读取主 App 的全局深浅色设置（跟随系统 / 浅色 / 深色）。
 *
 * U净洗衣、快递助手是独立 Activity，原先直接调用 isSystemInDarkTheme()，
 * 导致主 App 里固定成浅色时它们仍跟着手机系统变深色。
 * 这里统一从 AppearancePrefs 解析，并在页面回到前台时重新读取一次，
 * 用户在主 App 改完设置切回来立刻生效。
 */
@Composable
fun rememberHostDarkMode(): Boolean {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(AppearancePrefs.darkMode(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mode = AppearancePrefs.darkMode(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return when (mode) {
        AppearancePrefs.DARK_LIGHT -> false
        AppearancePrefs.DARK_DARK -> true
        else -> isSystemInDarkTheme()
    }
}
