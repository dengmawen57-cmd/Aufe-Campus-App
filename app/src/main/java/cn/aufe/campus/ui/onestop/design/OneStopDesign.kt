package cn.aufe.campus.ui.onestop.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ui.theme.ExpressiveShapeKind

/**
 * 一站式页面的设计层适配（v1.23.0）。
 *
 * 原实现来自另一个安财 App（LoveACE），它自带一套「Expressive」设计语言：
 * 十八种形状、按钮组、下拉刷新、Shimmer 骨架…… 全部搬过来既没必要，
 * 也会和校园通现有视觉打架。
 *
 * 所以这里只做**同名同签名的薄适配**：参数一个不少（那 2000 行 UI 才能原样编译），
 * 内部统一落到 Material3 的圆角卡片 / 胶囊 / 进度条上。
 * 行为差异只有一处：下拉刷新降级成"顶部进度条"，因为 Material3 1.2 还没有
 * PullToRefreshBox —— 页面右上角的刷新按钮仍然可用。
 */

enum class ExpressiveTone {
    NEUTRAL, SURFACE_LOW, SURFACE, SURFACE_HIGH,
    PRIMARY, SECONDARY, TERTIARY,
    SUCCESS, WARNING, ERROR, INVERSE
}

enum class ExpressiveStateKind { LOADING, EMPTY, ERROR, OFFLINE, LOGIN }

val LocalIsWideScreen = compositionLocalOf { false }

fun ExpressiveShapeKind.asShape(size: Dp = 20.dp): Shape = when (this) {
    ExpressiveShapeKind.CIRCLE, ExpressiveShapeKind.OVAL, ExpressiveShapeKind.FLOWER ->
        CircleShape
    ExpressiveShapeKind.SQUARE, ExpressiveShapeKind.SLANTED, ExpressiveShapeKind.ARCH ->
        RoundedCornerShape(size / 4)
    else -> RoundedCornerShape(size)
}

@Composable
fun expressiveToneColors(tone: ExpressiveTone, filled: Boolean = false): Pair<Color, Color> {
    val s = MaterialTheme.colorScheme
    return when (tone) {
        ExpressiveTone.NEUTRAL -> s.surfaceVariant to s.onSurfaceVariant
        ExpressiveTone.SURFACE_LOW -> s.surfaceVariant.copy(alpha = 0.5f) to s.onSurface
        ExpressiveTone.SURFACE -> s.surfaceVariant to s.onSurface
        ExpressiveTone.SURFACE_HIGH -> s.surfaceVariant to s.onSurface
        ExpressiveTone.PRIMARY ->
            if (filled) s.primary to s.onPrimary else s.primaryContainer to s.onPrimaryContainer
        ExpressiveTone.SECONDARY ->
            if (filled) s.secondary to s.onSecondary else s.secondaryContainer to s.onSecondaryContainer
        ExpressiveTone.TERTIARY ->
            if (filled) s.tertiary to s.onTertiary else s.tertiaryContainer to s.onTertiaryContainer
        ExpressiveTone.SUCCESS -> Color(0xFF1B7F4B) to Color.White
        ExpressiveTone.WARNING -> Color(0xFFB26A00) to Color.White
        ExpressiveTone.ERROR -> s.errorContainer to s.onErrorContainer
        ExpressiveTone.INVERSE -> s.inverseSurface to s.inverseOnSurface
    }
}

@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    tone: ExpressiveTone = ExpressiveTone.SURFACE_LOW,
    filled: Boolean = false,
    radius: Dp = 28.dp,
    pressedRadius: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val (container, contentColor) = expressiveToneColors(tone, filled)
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(RoundedCornerShape(radius)).clickable { onClick() }
            else Modifier
        ),
        shape = RoundedCornerShape(radius),
        color = container,
        contentColor = contentColor,
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    tone: ExpressiveTone = ExpressiveTone.PRIMARY,
    filled: Boolean = true,
    shape: Shape = RoundedCornerShape(28.dp),
    contentPadding: PaddingValues = PaddingValues(22.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val (container, contentColor) = expressiveToneColors(tone, filled)
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(shape).clickable { onClick() } else Modifier
        ),
        shape = shape,
        color = container,
        contentColor = contentColor,
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun ExpressivePillTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: ExpressiveTone = ExpressiveTone.NEUTRAL,
    filled: Boolean = false,
    icon: ImageVector? = null,
    shape: Shape = RoundedCornerShape(10.dp),
) {
    val (bg, fg) = expressiveToneColors(tone, filled)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        }
        Text(text, fontSize = 11.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ExpressiveShapeBadge(
    shape: ExpressiveShapeKind,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tone: ExpressiveTone = ExpressiveTone.PRIMARY,
    filled: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    icon: ImageVector? = null,
    iconFraction: Float = 0.48f,
    startAngle: Int = 0,
    content: (@Composable () -> Unit)? = null,
) {
    val (bg, fg) = expressiveToneColors(tone, filled)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape.asShape(size * 0.32f))
            .background(containerColor ?: bg),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = contentColor ?: fg,
                modifier = Modifier.size(size * iconFraction)
            )
        }
    }
}

@Composable
fun ExpressiveIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: ExpressiveShapeKind = ExpressiveShapeKind.COOKIE_7,
    tone: ExpressiveTone = ExpressiveTone.SURFACE_HIGH,
    filled: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 40.dp,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(size)) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    flexible: Boolean = false,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        title = {
            Column {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        scrollBehavior = scrollBehavior,
    )
}

@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    countText: String? = count?.toString(),
    countTone: ExpressiveTone = ExpressiveTone.PRIMARY,
    prominent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = if (prominent) 16.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!countText.isNullOrBlank()) {
            ExpressivePillTag(countText, tone = countTone)
            Spacer(Modifier.width(6.dp))
        }
        trailing?.invoke()
    }
}

@Composable
fun ExpressiveSegmentedRow(
    index: Int,
    count: Int,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    overline: String? = null,
    icon: ImageVector? = null,
    badgeShape: ExpressiveShapeKind = ExpressiveShapeKind.COOKIE_9,
    badgeTone: ExpressiveTone = ExpressiveTone.PRIMARY,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    dimmed: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled) { onClick() } else Modifier),
        shape = RoundedCornerShape(18.dp),
        color = if (selected == true) MaterialTheme.colorScheme.primaryContainer else containerColor,
        contentColor = contentColor,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingContent != null) {
                leadingContent()
            } else if (icon != null) {
                ExpressiveShapeBadge(shape = badgeShape, size = 42.dp, tone = badgeTone, icon = icon)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (!overline.isNullOrBlank()) {
                    Text(
                        overline,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingContent != null) {
                Spacer(Modifier.width(8.dp))
                trailingContent()
            }
        }
    }
}

@Composable
fun <T> ExpressiveSegmentedSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconFor: ((T) -> ImageVector?)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { onSelect(value) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    iconFor?.invoke(value)?.let {
                        Icon(it, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun <T> ExpressiveFilterStrip(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { (value, label) ->
            val active = value == selected
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(value) },
                shape = RoundedCornerShape(10.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ExpressiveStateView(
    kind: ExpressiveStateKind,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (kind) {
            ExpressiveStateKind.LOADING ->
                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
            ExpressiveStateKind.EMPTY ->
                Icon(
                    Icons.Rounded.Inbox,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
            ExpressiveStateKind.ERROR ->
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(36.dp)
                )
            else -> Icon(
                Icons.Rounded.Inbox,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )
        }
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!description.isNullOrBlank()) {
            Text(
                description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (actionText != null && onAction != null) {
            Button(onClick = onAction) { Text(actionText) }
        }
    }
}

@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    contained: Boolean = false,
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    CircularProgressIndicator(
        modifier = modifier.size(28.dp),
        color = color,
        strokeWidth = 2.5.dp
    )
}

/**
 * 下拉刷新：Material3 1.2 还没有 PullToRefreshBox，
 * 这里退化成"刷新中在顶部压一条进度条"，页面右上角的刷新按钮照常可用。
 */
@Composable
fun ExpressivePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(modifier) {
        if (isRefreshing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = state,
    ) {
        content()
    }
}

@Composable
fun ReadableContentBox(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 760.dp,
    contentAlignment: Alignment = Alignment.TopCenter,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = contentAlignment) {
        Box(Modifier.fillMaxWidth().widthIn(max = maxWidth), content = content)
    }
}

@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    leftWeight: Float = 0.42f,
    rightWeight: Float = 0.58f,
    horizontalGap: Dp = 20.dp,
    verticalGap: Dp = 16.dp,
    isWide: Boolean = LocalIsWideScreen.current,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
) {
    if (isWide) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(horizontalGap)) {
            Box(Modifier.weight(leftWeight)) { first() }
            Box(Modifier.weight(rightWeight)) { second() }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(verticalGap)) {
            first()
            second()
        }
    }
}

@Composable
fun HeroAndListSkeleton(
    modifier: Modifier = Modifier,
    heroHeight: Dp = 156.dp,
    rows: Int = 4,
) {
    val tint = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clip(RoundedCornerShape(24.dp))
                .background(tint)
        )
        repeat(rows) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tint)
            )
        }
    }
}

@Composable
fun expressiveListBottomPadding(hasBottomNav: Boolean = false): Dp =
    if (hasBottomNav && !LocalIsWideScreen.current) 108.dp else 28.dp

object ListItemDefaults {
    val SegmentedGap: Dp = 2.dp
}

/**
 * LazyColumn 的分段列表扩展：保持 2dp 间隙。
 */
inline fun <T> LazyListScope.expressiveSegmentedItems(
    items: List<T>,
    noinline key: ((index: Int, item: T) -> Any)? = null,
    crossinline itemContent: @Composable (index: Int, count: Int, item: T) -> Unit,
) {
    val count = items.size
    itemsIndexed(items = items, key = key) { index, item ->
        Column(
            modifier = Modifier.padding(bottom = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp)
        ) {
            itemContent(index, count, item)
        }
    }
}
