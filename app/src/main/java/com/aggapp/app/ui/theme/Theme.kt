package com.aggapp.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsFill
import com.schedule.rachelding.ui.theme.cds.CdsOn
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.updateThemeDark

/**
 * 配色整体交给 CDS：颜色令牌是动态 get()，明暗自动翻转，
 * 所以这里只需要一套 scheme，不用再写 Light/Dark 两份。
 */
private val CdsScheme = lightColorScheme(
    primary = CdsBrand.fill,
    onPrimary = CdsBrand.onFill,
    primaryContainer = CdsBrand.soft,
    onPrimaryContainer = CdsBrand.onSoft,
    secondary = CdsFill.accent,
    onSecondary = Color.White,
    secondaryContainer = CdsBrand.soft,
    onSecondaryContainer = CdsBrand.onSoft,
    tertiary = CdsRole.warning,
    onTertiary = CdsOn.warning,
    tertiaryContainer = CdsRole.warningSoft,
    error = CdsRole.danger,
    errorContainer = CdsRole.dangerSoft,
    background = CdsSurface.s0,
    onBackground = CdsText.primary,
    surface = CdsSurface.s2,
    onSurface = CdsText.primary,
    surfaceVariant = CdsSurface.s1,
    onSurfaceVariant = CdsText.secondary,
    outline = CdsText.muted,
    // M3 1.4 的 Card / Surface 默认取 surfaceContainer*，不补这些会从 primary 派生出发紫的底
    surfaceContainerLowest = CdsSurface.s0,
    surfaceContainerLow = CdsSurface.s1,
    surfaceContainer = CdsSurface.s1,
    surfaceContainerHigh = CdsSurface.s2,
    surfaceContainerHighest = CdsSurface.s3,
    surfaceDim = CdsSurface.s0,
    surfaceBright = CdsSurface.s3,
    inverseSurface = CdsText.primary,
    inverseOnSurface = CdsSurface.s0,
)

/** 重构后圆角体系：大卡 24dp，中卡 16dp，胶囊 full */
val CardShapeLarge = RoundedCornerShape(24.dp)
val CardShapeMedium = RoundedCornerShape(16.dp)

@Composable
fun AggTheme(content: @Composable () -> Unit) {
    // 配色与圆角走 CDS：CDS 的颜色令牌读全局 themeDark，这里必须跟随主 App 的
    // 全局深浅色设置（固定浅色/深色），不能只看手机系统深浅。
    val dark = cn.aufe.campus.ui.theme.rememberHostDarkMode()
    updateThemeDark(dark)
    MaterialTheme(
        colorScheme = CdsScheme,
        shapes = MaterialTheme.shapes.copy(
            large = RoundedCornerShape(CdsRadius.xl),
            medium = RoundedCornerShape(CdsRadius.md),
        ),
        content = content,
    )
}
