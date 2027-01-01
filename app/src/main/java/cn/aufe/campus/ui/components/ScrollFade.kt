package cn.aufe.campus.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 滚动区两端的「虚化渐隐」。
 *
 * 在这之前，列表滚到标题条下方时是被**硬切**一刀的：内容边缘一整条直线，
 * 看着像布局断了，尤其在自定义背景图下更明显。
 *
 * 这里不用「盖一层白色渐变」的老办法——页面底色可能是图片，盖白色会糊成一片雾。
 * 改用 [BlendMode.DstOut] 直接擦掉内容的 alpha：越靠边越透明，露出来的就是
 * 页面自己的背景，无论纯色、渐变还是照片都对得上。
 *
 * 顶部/底部的虚化高度跟随滚动状态：已经滚到顶就没有顶部虚化，
 * 否则标题正下方会白白淡掉 30dp，反而更怪。高度用 260ms 过渡，不会闪。
 */
@Composable
fun ScrollFade(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    modifier: Modifier = Modifier,
    fade: Dp = 30.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val top by animateDpAsState(
        targetValue = if (canScrollBackward) fade else 0.dp,
        animationSpec = tween(260),
        label = "fadeTop"
    )
    val bottom by animateDpAsState(
        targetValue = if (canScrollForward) fade else 0.dp,
        animationSpec = tween(260),
        label = "fadeBottom"
    )

    Box(
        modifier
            // DstOut 必须离屏合成，否则会连带擦掉父层
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val cap = size.height / 2f
                if (top > 0.dp) {
                    val h = top.toPx().coerceAtMost(cap)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startY = 0f,
                            endY = h
                        ),
                        size = Size(size.width, h),
                        blendMode = BlendMode.DstOut
                    )
                }
                if (bottom > 0.dp) {
                    val h = bottom.toPx().coerceAtMost(cap)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startY = size.height - h,
                            endY = size.height
                        ),
                        topLeft = Offset(0f, size.height - h),
                        size = Size(size.width, h),
                        blendMode = BlendMode.DstOut
                    )
                }
            },
        content = content
    )
}

/** LazyColumn / LazyRow 版本 */
@Composable
fun ScrollFade(
    state: LazyListState,
    modifier: Modifier = Modifier,
    fade: Dp = 30.dp,
    content: @Composable BoxScope.() -> Unit
) = ScrollFade(
    canScrollBackward = state.canScrollBackward,
    canScrollForward = state.canScrollForward,
    modifier = modifier,
    fade = fade,
    content = content
)

/** Column(verticalScroll) 版本 */
@Composable
fun ScrollFade(
    state: ScrollState,
    modifier: Modifier = Modifier,
    fade: Dp = 30.dp,
    content: @Composable BoxScope.() -> Unit
) = ScrollFade(
    canScrollBackward = state.canScrollBackward,
    canScrollForward = state.canScrollForward,
    modifier = modifier,
    fade = fade,
    content = content
)

/**
 * 带两端虚化的 LazyColumn。
 *
 * 参数与原生 LazyColumn 最常用的那几个对齐，页面里把 `LazyColumn(` 换成
 * `FadeLazyColumn(` 就能拿到虚化，不用每处自己管 `LazyListState`。
 */
@Composable
fun FadeLazyColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    fade: Dp = 30.dp,
    content: LazyListScope.() -> Unit
) {
    val state = rememberLazyListState()
    ScrollFade(state = state, modifier = modifier, fade = fade) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}
