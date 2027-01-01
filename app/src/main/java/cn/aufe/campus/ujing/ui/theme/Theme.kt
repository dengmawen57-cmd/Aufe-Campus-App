package cn.aufe.campus.ujing.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.Context

/**
 * ★ 必须是函数，不能是顶层 val。
 *
 *   InkDark / CardWhite / SageBg 这些 getter 读的是全局 themeDark，
 *   如果写成顶层 `val`，它只会初始化一次 —— 而且很可能在 themeDark
 *   还是 false 的
 *   首次组合里就初始化了，于是 onSurface 被固化成浅色主题的黑色，
 *   深色模式下输入框文字就是黑的（主人截图里那个）。
 *   改成函数后每次组合都按当前 themeDark 重新取色。
 */
private fun lightScheme() = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = BrandGreenSoft,
    onPrimaryContainer = BrandGreen,
    secondary = Color(0xFF5A6172),  // ux:ignore
    background = SageBg,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFE6ECFA),  // ux:ignore
    onSurfaceVariant = InkMid,
    outlineVariant = Color(0xFFD8E0F2),  // ux:ignore
    error = Color(0xFFD64541),  // ux:ignore
)

private fun darkScheme() = darkColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = BrandGreenSoft,
    onPrimaryContainer = Color(0xFFA8CFFF),  // ux:ignore
    secondary = Color(0xFF9AA1B0),  // ux:ignore
    background = SageBg,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = Color(0xFF23262E),  // ux:ignore
    onSurfaceVariant = InkMid,
    outlineVariant = Color(0xFF2A2D36),  // ux:ignore
    error = Color(0xFFFF6B61),  // ux:ignore
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** 外观模式：跟随系统 / 固定浅色 / 固定深色。 */
enum class ThemeMode(val stored: String, val label: String) {
    System("system", "跟随系统"),
    Light("light", "浅色"),
    Dark("dark", "深色");

    companion object {
        fun of(stored: String?): ThemeMode = entries.firstOrNull { it.stored == stored } ?: System
    }
}

/** 当前外观偏好，由设置页写入，TimetableTheme 读取。 */
object ThemePreference {
    var mode by mutableStateOf(ThemeMode.System)
}

/**
 * 把 App 内的主题偏好告诉系统（Android 12+）。
 *
 * ★ 这是让「启动遮罩跟随 App 内主题」的正解，Eta 就是这么做的。
 *
 *   系统在 App 进程起来之前就要画启动窗口，那时只能用 manifest 主题 + 系统 uiMode。
 *   但 `UiModeManager.setApplicationNightMode()` 会在 system_server 侧给**这个包**
 *   记一个夜间模式，之后该包的资源解析（包括启动窗口的 values / values-night 选择）
 *   都按这个值走 —— 于是 App 内选浅色，splash 就是浅色；选深色，splash 就是深色，
 *   与系统设置无关。
 *
 *   Android 11 及以下没有这个 API，只能继续按系统走。
 */
fun applyApplicationNightMode(context: Context, mode: ThemeMode) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return
    runCatching {
        val um = context.getSystemService(android.app.UiModeManager::class.java) ?: return
        um.setApplicationNightMode(
            when (mode) {
                ThemeMode.Light -> android.app.UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> android.app.UiModeManager.MODE_NIGHT_YES
                ThemeMode.System -> android.app.UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }
}

@Composable
fun TimetableTheme(content: @Composable () -> Unit) {
    // 跟随主 App 的全局深浅色设置（设置里固定浅色时，即使用户手机开了深色也保持浅色）
    val hostDark = cn.aufe.campus.ui.theme.rememberHostDarkMode()
    val systemDark = hostDark
    val targetDark = when (ThemePreference.mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> systemDark
    }
    // ── 深浅切换别「闪」：淡出 → 换色 → 淡入 ─────────────────────────
    // 颜色令牌都是读全局 themeDark 的 getter，targetDark 一变整屏同帧硬切，
    // 看起来像闪一下。这里保留一个 appliedDark，先让内容淡到页面底色，
    // 再把 themeDark 换掉并淡回来；系统关掉动效时直接瞬时切换。
    var appliedDark by remember { mutableStateOf(targetDark) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(targetDark) {
        if (targetDark == appliedDark) return@LaunchedEffect
        if (!cn.aufe.campus.ujing.ui.theme.cds.CdsReduceMotion.enabled) {
            appliedDark = targetDark
            fade.snapTo(1f)
            return@LaunchedEffect
        }
        fade.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
        appliedDark = targetDark
        fade.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
    }
    val dark = appliedDark
    val view = LocalView.current
    val context = LocalContext.current

    // ★ 必须在构造配色之前把 themeDark 同步过来。
    //   InkDark / CardWhite / SageBg 这些 getter 读的就是它，
    //   晚一步（比如只在 LaunchedEffect 里更新）会让首次组合拿到上一轮的颜色。
    //   这里同步写是幂等的：值相等时不会触发重组。
    updateThemeDark(dark)

    // ── reduce-motion 双轨：第 1 轨读系统动画缩放 ──────────────────
    // Settings.Global.ANIMATOR_DURATION_SCALE 为 0 表示用户在开发者选项
    // 或无障碍设置里关掉了动画。原版明确要求「系统设置」与「应用内开关」
    // 两条都要看，只做一条会在「系统没开但用户在本应用关了」时漏降级。
    val animScale = remember {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    LaunchedEffect(animScale) {
        cn.aufe.campus.ujing.ui.theme.cds.CdsReduceMotion.appLevelDisabled = animScale == 0f
    }

    LaunchedEffect(dark) {
        updateThemeDark(dark)
        // 强制浅色/深色时同步系统栏图标明暗，避免深色页面配深色状态栏文字。
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = if (dark) darkScheme() else lightScheme(),
        typography = AppTypography,
        shapes = AppShapes,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(if (dark) Color(0xFF0B0B0B) else Color(0xFFEDEDF1)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = fade.value },
            ) {
                content()
            }
        }
    }
}
