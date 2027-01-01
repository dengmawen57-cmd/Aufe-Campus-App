package cn.aufe.campus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * M3E 组件库（移植自第二课堂 App）。
 *
 * 这一套的目的很单一：把「卡片 + 大标题 + 药丸标签 + 浮动导航」这四件事做统一，
 * 让 20 多个功能页不用各写各的样式，也不会出现「有的页面 12dp 圆角、有的 16dp」。
 *
 * 所有颜色都取自 MaterialTheme.colorScheme，所以切换主题、深色模式、背景图
 * 都能自动跟随，不需要在组件里再判断一次深浅。
 */

// ---------------------------------------------------------------------------
// 形状
// ---------------------------------------------------------------------------

/** 通用大圆角卡片：右上角切大一点，是 M3E 最省事也最出效果的一招 */
val CardShape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 28.dp, bottomStart = 24.dp, bottomEnd = 24.dp)

/** 英雄卡：右上 56dp，其余 26dp（GPA、本周课表这类主卡用它） */
val HeroShape: Shape = RoundedCornerShape(topStart = 26.dp, topEnd = 56.dp, bottomStart = 26.dp, bottomEnd = 26.dp)

// ---------------------------------------------------------------------------
// 卡片
// ---------------------------------------------------------------------------

/**
 * 带按压回弹的卡片。onClick 为空时纯展示，不拦截点击。
 * 按压用 0.972 缩放 + MediumBouncy 弹簧：比水波纹更「有实体感」，
 * 也不会在长列表里刷出一片灰影。
 */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape: Shape = CardShape,
    padding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.972f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cardPress"
    )
    val clickModifier = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(color)
            .then(clickModifier)
            .padding(padding),
        content = content
    )
}

/** 卡片内分隔线：比 1dp 实线更轻，宽度可内缩 */
@Composable
fun CardDivider(modifier: Modifier = Modifier, inset: Int = 0) {
    Box(
        modifier
            .padding(horizontal = inset.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    )
}

// ---------------------------------------------------------------------------
// 标题
// ---------------------------------------------------------------------------

/** 章节标题：左侧一小段品牌色圆角条 + 标题 + 可选右侧动作 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (action != null && onAction != null) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onAction)
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(action, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    Icons.Rounded.ChevronRight, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 标签
// ---------------------------------------------------------------------------

enum class PillTone { Success, Warning, Neutral, Brand }

/** 圆角药丸标签：状态、类型、级别统一用这个 */
@Composable
fun Pill(
    text: String,
    tone: PillTone = PillTone.Neutral,
    modifier: Modifier = Modifier,
    filled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val (fg, bg) = when (tone) {
        PillTone.Success -> scheme.tertiary to scheme.tertiaryContainer
        PillTone.Warning -> scheme.secondary to scheme.secondaryContainer
        PillTone.Neutral -> scheme.onSurfaceVariant to scheme.surfaceContainerHigh
        PillTone.Brand -> scheme.primary to scheme.primaryContainer
    }
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) bg else Color.Transparent)
            .then(if (filled) Modifier else Modifier.border(1.dp, bg, RoundedCornerShape(50)))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text.ifBlank { "—" },
            color = fg,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 小图标 + 文字，用于元信息（时间、地点、教师） */
@Composable
fun MetaText(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(
                icon, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------
// 顶栏
// ---------------------------------------------------------------------------

/**
 * 页面顶栏：返回键 + 大标题 + 右侧动作。
 * 不用 M3 TopAppBar 的原因：它的高度和标题字号在 expressive 语境下偏小，
 * 而且自带一条主色底，跟「卡片浮在底色上」的观感打架。
 */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = if (onBack == null) 25.sp else 19.sp,
                    fontWeight = if (onBack == null) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

// ---------------------------------------------------------------------------
// 底部导航：浮动胶囊
// ---------------------------------------------------------------------------

data class NavItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

/**
 * 浮动胶囊导航栏。
 *
 * 相比标准 NavigationBar：
 * - 整条不是通到底边的色块，而是浮在内容之上的一颗胶囊，页面底色能透上来；
 * - 选中项是一颗实心药丸（图标 + 文字），未选中只有图标；
 * - 每项等宽均分整条胶囊，图标在自己的格子里居中 —— 之前每项是写死 54dp/84dp
 *   从左侧排起，右侧空出一大截，看着像「四个图标挤在左边」。
 */
@Composable
fun PillNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.94f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            val active = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (active) scheme.primaryContainer else Color.Transparent,
                label = "navPillBg"
            )
            val contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant
            // 外层整格可点（比只有 21dp 的图标好点太多），内容垂直+水平居中
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(index) }
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .padding(horizontal = if (active) 11.dp else 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (active) item.selectedIcon else item.icon,
                        item.label,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                    if (active) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            item.label,
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 分段切换
// ---------------------------------------------------------------------------

/** 胶囊分段控件：替代 TabRow，选中块带描边位移 */
@Composable
fun SegmentedPills(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHigh)
            .padding(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val bg by animateColorAsState(
                targetValue = if (active) scheme.surface else Color.Transparent,
                label = "segBg"
            )
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** 圆角图标底：快捷入口、列表头图都用它 */
@Composable
fun IconBubble(
    icon: ImageVector,
    tint: Color,
    bg: Color,
    size: Int = 44,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .size(size.dp)
            .clip(if (size >= 40) RoundedCornerShape(size.dp / 2.8f) else CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size((size * 0.46f).dp))
    }
}

/** 大数字块：标签在上、数值在下（GPA、学分、学时都用它） */
@Composable
fun StatBlock(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    align: Alignment.Horizontal = Alignment.Start
) {
    Column(modifier, horizontalAlignment = align) {
        Text(
            value,
            fontSize = 22.sp,
            fontWeight = FontWeight(800),
            color = valueColor,
            letterSpacing = (-0.4).sp,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.3.sp,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// 加载动画
// ---------------------------------------------------------------------------

/**
 * 3×3 九宫格脉冲加载动画（对应 AVLoadingIndicatorView 的 BallGridPulseIndicator）。
 *
 * 九个点的时长、延迟逐点不同，负延迟表示动画「已经跑了一段」，
 * 这是原版看起来乱中有序的关键 —— 如果九点同步，就是一个普通的呼吸灯。
 */
private val PULSE_DURATIONS = intArrayOf(720, 1020, 1280, 1420, 1450, 1180, 870, 1450, 1060)
private val PULSE_DELAYS = intArrayOf(-60, 250, -170, 480, 310, 30, 460, 780, 450)

@Composable
fun GridPulseLoader(
    modifier: Modifier = Modifier,
    boxSize: Dp = 42.dp,
    color: Color = Color.Unspecified
) {
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    val scales = remember { List(9) { Animatable(1f) } }
    val alphas = remember { List(9) { Animatable(1f) } }

    LaunchedEffect(Unit) {
        for (i in 0 until 9) {
            val d = PULSE_DURATIONS[i]
            val offset = StartOffset(PULSE_DELAYS[i])
            launch {
                scales[i].animateTo(
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = keyframes {
                            durationMillis = d
                            1f at 0 using FastOutSlowInEasing
                            0.5f at d / 2
                            1f at d
                        },
                        initialStartOffset = offset
                    )
                )
            }
            launch {
                alphas[i].animateTo(
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = keyframes {
                            durationMillis = d
                            1f at 0 using FastOutSlowInEasing
                            210f / 255f at d / 3
                            122f / 255f at d * 2 / 3
                            1f at d
                        },
                        initialStartOffset = offset
                    )
                )
            }
        }
    }

    Canvas(modifier.size(boxSize)) {
        val w = size.width
        val spacing = w / 11f
        val radius = (w - spacing * 4f) / 6f
        val start = w / 2f - (radius * 2f + spacing)
        for (i in 0 until 3) {
            for (j in 0 until 3) {
                val idx = i * 3 + j
                drawCircle(
                    color = tint,
                    radius = radius * scales[idx].value,
                    center = Offset(
                        start + (radius * 2f) * j + spacing * j,
                        start + (radius * 2f) * i + spacing * i
                    ),
                    alpha = tint.alpha * alphas[idx].value
                )
            }
        }
    }
}

/** 按钮内 / 行内的小号版本 */
@Composable
fun GridPulseDots(
    modifier: Modifier = Modifier,
    boxSize: Dp = 18.dp,
    color: Color = Color.Unspecified
) = GridPulseLoader(modifier = modifier, boxSize = boxSize, color = color)
