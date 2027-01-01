package cn.aufe.campus.ui.settings

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.data.local.AppearancePrefs
import cn.aufe.campus.data.local.AppearanceState
import cn.aufe.campus.data.local.FeaturePrefs
import cn.aufe.campus.data.local.ScheduleSourcePrefs
import cn.aufe.campus.data.local.SplitScreenPrefs
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.widget.ScheduleWidgetConfigActivity
import cn.aufe.campus.widget.ScheduleWidgetSync
import cn.aufe.campus.widget.YktWidgetConfigActivity

/**
 * 设置板块（v1.9.1 新增）。
 *
 * 背景：以前「上课提醒」「后台常驻」「外观与工具」「关于」「退出登录」
 * 全跟在「我的」页面的一串功能入口里，一眼看不出哪些是"功能"、哪些是"设置"。
 * 现在所有设置项收进这一页，我的页面只留真正的功能入口。
 *
 * 分组逻辑按"用户想干什么"：
 * - 界面：长什么样（自定义入口、外观）
 * - 通知与后台：怎么提醒我、能不能一直跑
 * - 桌面小卡片：独立的一块（有自己的配置页）
 * - 其他：关于、退出
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenFeatureCustomize: () -> Unit,
    onOpenAbout: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    // 隐藏了几项：读 version 触发重组，用户拨完开关回来数字就是新的
    val version by FeaturePrefs.version.collectAsState()
    val hidden = remember(version) { FeaturePrefs.hiddenCount(context) }

    var showRemind by remember { mutableStateOf(false) }
    var showKeepAlive by remember { mutableStateOf(false) }
    var showLogout by remember { mutableStateOf(false) }
    // v1.17.0：深浅色三态（跟随系统 / 浅色 / 深色）
    var showDark by remember { mutableStateOf(false) }
    // v1.14.0：课表数据源
    val sourceVersion by ScheduleSourcePrefs.version.collectAsState()
    val sourceLabel = remember(sourceVersion) { ScheduleSourcePrefs.label(context) }
    var showSource by remember { mutableStateOf(false) }
    // v1.28.0：选课中心横屏左右分屏
    val splitVersion by SplitScreenPrefs.version.collectAsState()
    val splitEnabled = remember(splitVersion) { SplitScreenPrefs.isEnabled(context) }
    val splitPane = remember(splitVersion) { SplitScreenPrefs.pane(context) }
    var showSplitPane by remember { mutableStateOf(false) }

    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    FeatureScaffold(title = "设置", onBack = onBack) { padding ->
        FadeLazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { SectionTitle("界面") }
            item {
                SettingItem(
                    icon = Icons.Filled.Tune,
                    title = "界面自定义",
                    subtitle = if (hidden == 0) "所有功能都显示中" else "已隐藏 $hidden 个功能入口",
                    onClick = onOpenFeatureCustomize
                )
            }
            item {
                SettingSwitchItem(
                    icon = Icons.Filled.ScreenRotation,
                    title = "横屏分屏",
                    subtitle = if (splitEnabled) "已开启 · 选课中心横屏时左侧选课、右侧培养方案"
                    else "已关闭 · 横屏仍按竖屏样式单栏显示",
                    checked = splitEnabled,
                    onCheckedChange = { SplitScreenPrefs.setEnabled(context, it) }
                )
            }
            item {
                SettingItem(
                    icon = Icons.Filled.ViewColumn,
                    title = "分屏内容",
                    subtitle = "当前：${splitPaneLabel(splitPane)}" +
                        if (splitEnabled) " · 横屏时右半边显示的内容" else " · 需先开启「横屏分屏」",
                    onClick = { showSplitPane = true }
                )
            }
            item {
                SettingItem(
                    icon = Icons.Filled.DarkMode,
                    title = "深色模式",
                    subtitle = "当前：${darkModeLabel(AppearanceState.darkMode)} · 可选跟随系统",
                    onClick = { showDark = true }
                )
            }
            item {
                SettingItem(
                    icon = Icons.Filled.Palette,
                    title = "外观与工具",
                    subtitle = "主题色 · 背景图 · 应用图标",
                    onClick = onOpenAppearance
                )
            }

            item { SectionTitle("课表") }
            item {
                SettingItem(
                    icon = Icons.Filled.CalendarMonth,
                    title = "课表数据源",
                    subtitle = "当前：$sourceLabel · 课表页与桌面小卡片一起切换",
                    onClick = { showSource = true }
                )
            }

            item { SectionTitle("通知与后台") }
            item {
                SettingItem(
                    icon = Icons.Filled.NotificationsActive,
                    title = "上课提醒",
                    subtitle = "按课表在上课前推送通知",
                    onClick = { showRemind = true }
                )
            }
            item {
                SettingItem(
                    icon = Icons.Filled.BatteryChargingFull,
                    title = "后台常驻",
                    subtitle = "减少系统冻结，提醒和小组件更准时",
                    onClick = { showKeepAlive = true }
                )
            }

            item { SectionTitle("桌面小卡片") }
            item {
                SettingItem(
                    icon = Icons.Filled.Widgets,
                    title = "余额小卡片",
                    subtitle = "背景图 · 文字颜色 · 压暗程度",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(context, YktWidgetConfigActivity::class.java)
                            )
                        }
                    }
                )
            }
            item {
                SettingItem(
                    icon = Icons.Filled.CalendarMonth,
                    title = "课程表小卡片",
                    subtitle = "背景图 · 文字颜色 · 压暗程度（今日 / 一周共用）",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(context, ScheduleWidgetConfigActivity::class.java)
                            )
                        }
                    }
                )
            }

            item { SectionTitle("其他") }
            item {
                SettingItem(
                    icon = Icons.Filled.Info,
                    title = "关于应用",
                    subtitle = "版本信息 · 诊断日志 · 问题反馈（v$appVersion）",
                    onClick = onOpenAbout
                )
            }
            item {
                SettingItem(
                    icon = Icons.AutoMirrored.Filled.Logout,
                    title = "退出登录",
                    subtitle = "清除本机保存的账号会话",
                    danger = true,
                    onClick = { showLogout = true }
                )
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    "安财校园通 · 数据来自学校官方系统\n仅用于个人学习查询，请遵守学校规定",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    if (showRemind) RemindSettingDialog(onDismiss = { showRemind = false })
    if (showKeepAlive) KeepAliveDialog(onDismiss = { showKeepAlive = false })

    // ---------- v1.17.0：深色模式 ----------
    if (showDark) {
        val current = AppearanceState.darkMode
        AlertDialog(
            onDismissRequest = { showDark = false },
            title = { Text("深色模式") },
            text = {
                Column {
                    Text(
                        "默认跟随系统，手机切到深色时这里一起变；也可以固定成浅色或深色。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    SourceOption(
                        title = "跟随系统",
                        desc = "推荐。跟手机的深色模式同步切换",
                        selected = current == AppearancePrefs.DARK_SYSTEM
                    ) {
                        AppearanceState.setDarkMode(context, AppearancePrefs.DARK_SYSTEM)
                        showDark = false
                    }
                    Spacer(Modifier.height(6.dp))
                    SourceOption(
                        title = "浅色",
                        desc = "始终亮色，白天户外看得更清楚",
                        selected = current == AppearancePrefs.DARK_LIGHT
                    ) {
                        AppearanceState.setDarkMode(context, AppearancePrefs.DARK_LIGHT)
                        showDark = false
                    }
                    Spacer(Modifier.height(6.dp))
                    SourceOption(
                        title = "深色",
                        desc = "始终深色，夜里看屏幕不刺眼",
                        selected = current == AppearancePrefs.DARK_DARK
                    ) {
                        AppearanceState.setDarkMode(context, AppearancePrefs.DARK_DARK)
                        showDark = false
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDark = false }) { Text("关闭") }
            }
        )
    }

    // ---------- v1.28.0：分屏内容 ----------
    if (showSplitPane) {
        val current = splitPane
        AlertDialog(
            onDismissRequest = { showSplitPane = false },
            title = { Text("分屏内容") },
            text = {
                Column {
                    Text(
                        "横屏时选课中心在左半边，右半边可以放「我的培养方案」对照着选课，" +
                            "也可以放「开课查询」边看全校开课边选。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    SourceOption(
                        title = "我的培养方案",
                        desc = "对照培养方案看还缺哪些课、哪些课组还没修满",
                        selected = current == SplitScreenPrefs.PANE_PLAN
                    ) {
                        SplitScreenPrefs.setPane(context, SplitScreenPrefs.PANE_PLAN)
                        showSplitPane = false
                    }
                    Spacer(Modifier.height(6.dp))
                    SourceOption(
                        title = "开课查询",
                        desc = "右半边直接查全校这学期开了哪些课、余量多少",
                        selected = current == SplitScreenPrefs.PANE_QUERY
                    ) {
                        SplitScreenPrefs.setPane(context, SplitScreenPrefs.PANE_QUERY)
                        showSplitPane = false
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSplitPane = false }) { Text("关闭") }
            }
        )
    }

    // ---------- v1.14.0：课表数据源 ----------
    if (showSource) {
        val current = ScheduleSourcePrefs.source(context)
        AlertDialog(
            onDismissRequest = { showSource = false },
            title = { Text("课表数据源") },
            text = {
                Column {
                    Text(
                        "两份课表的周次口径一致，只是内容来源不同。切换后课表页、课程明细、" +
                            "桌面课程表小卡片和上课提醒都会用新的一份。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    SourceOption(
                        title = "教务系统课表",
                        desc = "学分 · 课程性质 · 考试方式齐全，学校教务系统同步",
                        selected = current == ScheduleSourcePrefs.SOURCE_JW
                    ) {
                        if (current != ScheduleSourcePrefs.SOURCE_JW) {
                            ScheduleSourcePrefs.setSource(context, ScheduleSourcePrefs.SOURCE_JW)
                            // 教务课表在课表页加载时刷新；这里只要让小卡片重读教务那份缓存
                            ScheduleWidgetSync.requestUpdate(context)
                        }
                        showSource = false
                    }
                    Spacer(Modifier.height(6.dp))
                    SourceOption(
                        title = "学习通课表",
                        desc = "老师实际排课的那份，调课/停课更新更及时；需要先登录学习通",
                        selected = current == ScheduleSourcePrefs.SOURCE_CHX
                    ) {
                        if (current != ScheduleSourcePrefs.SOURCE_CHX) {
                            ScheduleSourcePrefs.setSource(context, ScheduleSourcePrefs.SOURCE_CHX)
                            // 立刻同步一次：用户回到课表页时数据已经在了，小卡片也会一起换过来
                            runCatching { cn.aufe.campus.chxtt.ChxTimetableStore.refresh(force = true) }
                        }
                        showSource = false
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSource = false }) { Text("关闭") }
            }
        )
    }

    if (showLogout) {
        AlertDialog(
            onDismissRequest = { showLogout = false },
            title = { Text("退出登录") },
            text = { Text("退出后将清除本机保存的登录会话，下次打开需要重新登录。") },
            confirmButton = {
                TextButton(onClick = {
                    showLogout = false
                    onLogout()
                }) { Text("退出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLogout = false }) { Text("取消") }
            }
        )
    }
}


/** 分屏内容偏好 → 界面上的一行中文 */
private fun splitPaneLabel(pane: String): String =
    if (pane == SplitScreenPrefs.PANE_QUERY) "开课查询" else "我的培养方案"

/** 深色模式偏好 → 界面上的一行中文 */
private fun darkModeLabel(mode: String): String = when (mode) {
    AppearancePrefs.DARK_LIGHT -> "浅色"
    AppearancePrefs.DARK_DARK -> "深色"
    else -> "跟随系统"
}

/** 数据源单选行：标题 + 说明 + 右侧单选圈 */
@Composable
private fun SourceOption(
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
    )
}

/** 带开关的设置条目：整行可点切换，和普通条目保持同样的卡片样式 */
@Composable
private fun SettingSwitchItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

/** 设置条目：图标 + 标题 + 说明 + 箭头，整块可点 */
@Composable
internal fun SettingItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon, null,
                tint = if (danger) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (danger) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}
