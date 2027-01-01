package cn.aufe.campus.ujing.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.Backdrop
import cn.aufe.campus.ujing.ui.glass.GlassElevation
import cn.aufe.campus.ujing.ui.glass.liquidGlassSurface
import cn.aufe.campus.ujing.ui.theme.BarCenterVeil
import cn.aufe.campus.ujing.ui.theme.BarScrim
import cn.aufe.campus.ujing.ui.theme.BarTopGlint
import cn.aufe.campus.ujing.ui.theme.GlassEdge
import cn.aufe.campus.ujing.ui.theme.cds.CdsBorder
import cn.aufe.campus.ujing.ui.theme.cds.CdsButton
import cn.aufe.campus.ujing.ui.theme.cds.CdsButtonVariant
import cn.aufe.campus.ujing.ui.theme.cds.CdsLayout
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsReduceMotion
import cn.aufe.campus.ujing.ui.theme.cds.CdsShadow
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import cn.aufe.campus.ujing.ui.theme.cds.CdsSurface
import cn.aufe.campus.ujing.ui.theme.cds.CdsText
import cn.aufe.campus.ujing.ui.theme.cds.CdsType

/** 独立窗口使用磨砂底色，不从 Activity 采样背景。 */
@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit,
    title: String,
    description: String,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SyncSystemBarIcons()
        BoxWithConstraints(
            Modifier.fillMaxWidth().safeDrawingPadding().imePadding().padding(CdsSpace.lg),
            contentAlignment = Alignment.Center,
        ) {
            GlassDialogPanel(
                title = title,
                description = description,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .heightIn(max = maxHeight.coerceAtMost(640.dp)),
                actions = actions,
                content = content,
            )
        }
    }
}

/**
 * 表单滚动，操作区留在卡片底部。
 *
 * ── 两种材质 ────────────────────────────────────────────────────────────
 *
 * [liquidGlass] 为 null（默认）：磨砂近似 —— 97% 不透明语义底色 + 细高光边 + popover 投影。
 * 这是给「居中 Dialog」用的：`Dialog` 是独立窗口，页面的 `layerBackdrop` 采样层
 * 与弹窗窗口不在同一套坐标里，采不到背景，只剩「半透明色块」，所以退成磨砂。
 *
 * [liquidGlass] 非 null：和底栏 (`GlassTabBar`) 完全同一套 `liquidGlassSurface` ——
 * 真实背景采样（vibrancy + blur + SDF 折射）+ 受光面高光 + GlassEdge 细边。
 * 调用方负责传一个「和本弹层窗口原点一致」的 backdrop（见各调用点注释）。
 *
 * ※ 现状（课程编辑实机评估后回退）：`CourseEditDialog` 试过这条玻璃路径，
 *   实机看过之后决定回到磨砂，现在不传本参数。本分支作为组件能力保留，
 *   以后其他弹窗若要用，需重新在真机上确认观感（尤其表单密集的可读性）。
 */
@Composable
internal fun GlassDialogPanel(
    title: String,
    description: String,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(CdsRadius.composer),
    handle: (@Composable () -> Unit)? = null,
    /**
     * 真实液态玻璃的采样源：传与底栏同一个 `Backdrop`，材质就与底栏一致。
     *
     * 能不能传，取决于弹层是不是「和页面同窗口原点」：
     *  · `ModalBottomSheet` 虽然也是独立 Dialog 窗口，但它铺满屏幕
     *    （M3 `ModalBottomSheetDialogWrapper` 里 `window.setLayout(-1, -1)`），
     *    窗口原点与 Activity 内容区重合，`drawBackdrop` 的跨窗口坐标回退
     *    （`positionInWindow` 相减）算出来的位移是对的 → 可以传；
     *  · 居中 `Dialog`（本文件的 [GlassDialog]）不保证这个前提 → 不传。
     */
    liquidGlass: Backdrop? = null,
    /**
     * 内容区是否保留平台 overscroll（Android 12+ 滚到底的橡皮筋拉伸）。
     *
     * 贴 `ModalBottomSheet` 的弹层必须关掉：见 CourseEditDialog 里的诊断注释 ——
     * 滚到底后继续上滑，位移既不被内容消费也不被 sheet 消费（sheet 已在 Expanded 锚点），
     * 只剩橡皮筋在拉，观感就是「抽搐」。
     */
    contentOverscroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = rememberEmilEnter(0)
    val enter = if (CdsReduceMotion.enabled) Modifier.emilEnter(progress, riseDp = 6f) else Modifier

    if (liquidGlass == null) {
        Surface(
            modifier = modifier
                .then(enter)
                .then(CdsShadow.popover(shape)),
            shape = shape,
            color = CdsSurface.s2.copy(alpha = 0.97f),
            contentColor = CdsText.primary,
            border = BorderStroke(
                0.5.dp,
                Brush.verticalGradient(listOf(GlassEdge, CdsBorder.hairline)),
            ),
        ) {
            GlassDialogPanelBody(
                title = title,
                description = description,
                handle = handle,
                actions = actions,
                contentOverscroll = contentOverscroll,
                content = content,
            )
        }
    } else {
        Box(
            modifier
                .then(enter)
                .liquidGlassSurface(
                    backdrop = liquidGlass,
                    // ★ 和底栏 / 底栏功能面板同档：Chrome（这一档自己不带垫层色）。
                    //   试过 Elevated —— 本仓库自己的经验（BottomSheetPanel 顶部注释）就是
                    //   「只传 Elevated + corner，结果看起来是半透明白块，不是玻璃」，
                    //   0.88 的垫层会把折射全压掉。所以垫层改由下面的 onSurface 手画，
                    //   厚度按「表单要读字」取到 0.59 左右（灰画布上仍看得见模糊与折射）。
                    elevation = GlassElevation.Chrome,
                    lensDp = 24.dp,
                    corner = CdsRadius.composer,
                    // 大卡片压在画布上，外投影与高光都收着（同 BottomSheetPanel 的口径）
                    shadowAlpha = 0.10f,
                    highlightAlpha = 0.55f,
                    edgeColor = GlassEdge,
                    onSurface = {
                        // ① 基础遮罩：与底栏功能面板完全同一个基数（BarScrim + 0.10）
                        drawRect(BarScrim.copy(alpha = BarScrim.alpha + 0.10f))
                        // ② 通铺垫层：面板内部铺满表单，不能像底栏那样两端透明，
                        //    所以把 BarCenterVeil 从「中间 80% 渐变」改成整块通铺
                        drawRect(BarCenterVeil)
                        // ③ 顶缘 2dp 高光条（底栏 ③ 同一口径）
                        drawRect(
                            Brush.verticalGradient(
                                listOf(BarTopGlint, Color.Transparent),
                                startY = 0f,
                                endY = 2.dp.toPx(),
                            ),
                        )
                    },
                )
                // 玻璃本体不裁子节点，圆角裁切交给这里（边框/投影画在这层之外，不受影响）
                .clip(shape),
        ) {
            GlassDialogPanelBody(
                title = title,
                description = description,
                handle = handle,
                actions = actions,
                contentOverscroll = contentOverscroll,
                content = content,
            )
        }
    }
}

/** [GlassDialogPanel] 的内容骨架：把手 + 可滚表单 + 分割线 + 固定操作区。 */
@Composable
private fun GlassDialogPanelBody(
    title: String,
    description: String,
    handle: (@Composable () -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
    contentOverscroll: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        handle?.invoke()
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .then(
                    if (contentOverscroll) {
                        Modifier.verticalScroll(scrollState)
                    } else {
                        // overscrollEffect 显式传 null：不走 LocalOverscrollFactory，
                        // 滚到底就干脆「消费不掉」，把位移整个留给 sheet 的 nested scroll。
                        Modifier.verticalScroll(scrollState, overscrollEffect = null)
                    }
                )
                .padding(CdsSpace.xl),
            verticalArrangement = Arrangement.spacedBy(CdsSpace.lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                Text(title, fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
                Text(description, fontSize = CdsType.bodySm, color = CdsText.secondary)
            }
            content()
        }
        HorizontalDivider(color = CdsBorder.normal, thickness = 0.5.dp)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) { actions() }
    }
}

@Composable
internal fun GlassDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    CdsButton(
        text = text,
        onClick = onClick,
        modifier = modifier.heightIn(min = CdsLayout.touchMin),
        variant = if (primary) CdsButtonVariant.Primary else CdsButtonVariant.Secondary,
        enabled = enabled || loading,
        loading = loading,
    )
}
