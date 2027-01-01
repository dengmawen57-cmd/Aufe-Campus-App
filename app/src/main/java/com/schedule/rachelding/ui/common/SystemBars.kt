package com.schedule.rachelding.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.ViewCompat
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText

/**
 * 让弹层的状态栏 / 导航栏图标跟随深色模式。
 *
 * ★ 为什么需要单独一份
 *
 *   Activity 主窗口的同步在 `Theme.kt` 的 `LaunchedEffect(dark)` 里做，
 *   但 Compose 的 `Dialog`、`AlertDialog`、`ModalBottomSheet` **各自持有一个新 Window**，
 *   它们不继承 Activity 的 insets controller 状态 ——
 *   于是深色模式下弹层顶部仍然是黑色图标，压在深色底上看不清。
 *
 * ★ 取 controller 的方式
 *
 *   `ViewCompat.getWindowInsetsController(view)` 会返回**这个 View 所在窗口**的控制器，
 *   所以在弹层内部调用拿到的就是弹层自己的那个。
 *   不用 `android.view.DialogWindowProvider`：它在当前 compileSdk 的公开 SDK 里不可见，
 *   引用会直接编译失败（实测 Actions 报 Unresolved reference）。
 *
 * 用法：放在 `Dialog { }` / `ModalBottomSheet { }` 的 content 第一行。
 * 关闭弹层时不需要恢复：它改的是弹层自己的 Window，随窗口一起销毁。
 */
@Composable
fun SyncSystemBarIcons() {
    val view = LocalView.current
    val dark = IsDark
    SideEffect {
        val controller = ViewCompat.getWindowInsetsController(view) ?: return@SideEffect
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

/**
 * 与 Material3 `AlertDialog` 参数一致的包装，默认值走 CDS 令牌。
 *
 * ★ 默认值不能写 `AlertDialogDefaults.*`：那会把 Material 的底色与圆角透传给
 *   [CdsDialog]，把它换好的 CDS 材质整个覆盖掉（这是之前弹窗看起来不统一的原因）。
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = CdsRadius.shapeComposer,
    containerColor: Color = CdsSurface.s2,
    iconContentColor: Color = CdsText.secondary,
    titleContentColor: Color = CdsText.primary,
    textContentColor: Color = CdsText.secondary,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
    dismissEnabled: Boolean = true,
) {
    CdsDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
        dismissEnabled = dismissEnabled,
    )
}
