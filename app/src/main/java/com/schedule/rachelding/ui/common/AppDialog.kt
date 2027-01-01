package com.schedule.rachelding.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.ui.theme.GlassEdge
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonSize
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsShadow
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * App 自己的弹窗，全 App 居中弹窗只走这一个。
 *
 * 材质与 [GlassDialogPanel] 的磨砂档同源：s2 底 + 顶缘高光到发丝边的渐变描边 + popover 投影。
 *
 * ── 为什么不用平台默认宽度 ────────────────────────────────────────
 * 平台默认宽度（约 280dp）会把带表单的弹窗挤成两三字一行；这里关掉后自己限宽 480dp，
 * 矮屏上限高 640dp，超出的正文在标题与按钮之间滚动，按钮始终留在卡片底部。
 *
 * ── 为什么自己包一层 AnimatedVisibility ──────────────────────────
 * `Dialog` 本身只有窗口级的出现与消失，没有内容动效，退出时是硬切。
 * 这里把「请求关闭 → 播完退场 → 回调」串起来，调用方无需改任何状态管理；
 * 若调用方没有真的移除本弹窗（例如加载中拒绝关闭），它会自己重新进场。
 */
@Composable
fun CdsDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = CdsRadius.shapeComposer,
    containerColor: Color = CdsSurface.s2,
    iconContentColor: Color = CdsText.secondary,
    titleContentColor: Color = CdsText.primary,
    textContentColor: Color = CdsText.secondary,
    /** 兼容 Material 的签名；本实现用发丝边 + 投影表达层级，不用色调抬升 */
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
    /** 置 false 时返回键与点击遮罩都不关闭，用于提交中、不可打断的弹窗 */
    dismissEnabled: Boolean = true,
) {
    val visibleState = remember { MutableTransitionState(false).apply { targetState = true } }
    var dismissing by remember { mutableStateOf(false) }

    fun requestDismiss() {
        if (!dismissEnabled || dismissing) return
        dismissing = true
        visibleState.targetState = false
    }

    LaunchedEffect(visibleState.currentState, visibleState.targetState) {
        if (dismissing && !visibleState.currentState && !visibleState.targetState) {
            onDismissRequest()
            dismissing = false
            visibleState.targetState = true
        }
    }

    Dialog(
        onDismissRequest = ::requestDismiss,
        properties = DialogProperties(
            dismissOnBackPress = dismissEnabled && properties.dismissOnBackPress,
            dismissOnClickOutside = dismissEnabled && properties.dismissOnClickOutside,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 弹层自己的 Window 里同步系统栏图标明暗
        SyncSystemBarIcons()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                // ★ 上下留白写死，不用 safeDrawingPadding()
                //   弹层是新建的 Window，系统栏 inset 有时晚一两帧才到（状态栏到了、导航栏还没到）。
                //   留白一变，窗口高度跟着变，系统重新居中，卡片就被整体往下挪一截 ——
                //   表现出来就是「弹窗已经展开了，又突然向下平移一点」。
                //   写死之后位置只取决于窗口尺寸，inset 什么时候到都不影响。
                .padding(horizontal = CdsSpace.lg, vertical = 56.dp)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            val enterSpec = tween<Float>(
                durationMillis = CdsReduceMotion.scale(CdsMotion.durBase),
                easing = CdsMotion.EaseOut,
            )
            val exitSpec = tween<Float>(
                durationMillis = CdsReduceMotion.scale(CdsMotion.durSnap),
                easing = CdsMotion.EaseSnap,
            )
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(enterSpec) + scaleIn(initialScale = 0.96f, animationSpec = enterSpec),
                exit = fadeOut(exitSpec) + scaleOut(targetScale = 0.96f, animationSpec = exitSpec),
            ) {
                Surface(
                    shape = shape,
                    color = containerColor,
                    border = BorderStroke(
                        0.5.dp,
                        Brush.verticalGradient(listOf(GlassEdge, CdsBorder.hairline)),
                    ),
                    modifier = modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight.coerceAtMost(640.dp))
                        .then(CdsShadow.popover(shape)),
                ) {
                    Column {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(CdsSpace.xl),
                            verticalArrangement = Arrangement.spacedBy(CdsSpace.md),
                        ) {
                            icon?.let {
                                ProvideTextStyle(TextStyle(color = iconContentColor)) { it() }
                            }
                            title?.let {
                                ProvideTextStyle(
                                    TextStyle(
                                        color = titleContentColor,
                                        fontSize = CdsType.titleLg,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                ) { it() }
                            }
                            text?.let {
                                ProvideTextStyle(
                                    TextStyle(color = textContentColor, fontSize = CdsType.bodySm),
                                ) { it() }
                            }
                        }
                        HorizontalDivider(color = CdsBorder.normal, thickness = 0.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
                            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/**
 * 弹窗按钮。危险操作传 [CdsButtonVariant.Danger]，不要自己拼 TextButton。
 */
@Composable
fun CdsDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: CdsButtonVariant = CdsButtonVariant.Secondary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    CdsButton(
        text = text,
        onClick = onClick,
        modifier = modifier.heightIn(min = CdsLayout.touchMin),
        size = CdsButtonSize.MD,
        variant = variant,
        enabled = enabled,
        loading = loading,
    )
}

/**
 * 底部弹层的拖拽把手。
 *
 * 走 CDS 口径的细短条，不用 Material 的圆角胶囊 —— 全 App 的 sheet 顶部都长这一个样。
 */
@Composable
fun CdsSheetHandle(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(top = CdsSpace.sm, bottom = CdsSpace.xs),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(RoundedCornerShape(CdsRadius.pill))
                .background(CdsBorder.normal),
        )
    }
}
