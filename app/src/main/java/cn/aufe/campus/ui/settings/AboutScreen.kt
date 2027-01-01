package cn.aufe.campus.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ui.components.FadeLazyColumn
import cn.aufe.campus.update.UpdateDialog
import cn.aufe.campus.ui.components.FeatureScaffold
import cn.aufe.campus.util.AppLog
import cn.aufe.campus.util.CompetitionProbe
import cn.aufe.campus.util.LogExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「关于」页（v1.11.2）。
 *
 * ## 为什么把日志和页面采集搬到这里
 *
 * 这两块本质上是**排查问题**时才用的东西，以前混在「外观与工具」里：
 * 想换个主题色的人会先看到"诊断日志""页面结构采集"两个看不懂的按钮，
 * 而真想反馈问题的人又想不到要去"外观"里找。
 *
 * 现在按"用户想干什么"重新归位：
 * - 「外观与工具」只留**能看见外观变化**的东西（主题色 / 背景 / 图标）
 * - 「关于」= 这个应用是谁做的 + 出问题了怎么找我（日志、采集、邮箱）
 *
 * 页面采集保留在这里而不是藏进 debug 构建：它只读页面、只切标签，
 * 不提交任何东西，普通用户误点也不会造成影响。
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var checkingUpdate by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var probeMsg by remember { mutableStateOf("") }
    // v1.14.8：详细日志开关（默认开）。关掉后只保留关键事件，不记请求明细。
    var verboseLog by remember { mutableStateOf(AppLog.isVerbose(context)) }

    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    FeatureScaffold(title = "关于", subtitle = "安财校园通 v$appVersion", onBack = onBack) { padding ->
        FadeLazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { HeroCard(appVersion) }

            // ---------- 检查更新（v1.27.1）----------
            item {
                AboutCard(
                    icon = Icons.Filled.SystemUpdate,
                    title = "检查更新",
                    subtitle = "当前版本 v$appVersion · 有新版本会直接下载安装"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            enabled = !checkingUpdate,
                            contentPadding = PaddingValues(0.dp),
                            onClick = {
                                val act = context.findActivity()
                                if (act == null) {
                                    Toast.makeText(context, "当前页面无法检查更新", Toast.LENGTH_SHORT).show()
                                    return@TextButton
                                }
                                checkingUpdate = true
                                UpdateDialog.checkManually(act, scope) { msg ->
                                    checkingUpdate = false
                                    // null 表示发现新版本，弹窗由 UpdateDialog 负责
                                    if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            if (checkingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在检查…")
                            } else {
                                Icon(Icons.Filled.SystemUpdate, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("检查更新")
                            }
                        }
                    }
                }
            }

            item { GroupTitle("出问题了？先导一份日志") }

            // ---------- 诊断日志 ----------
            item {
                AboutCard(
                    icon = Icons.Filled.Description,
                    title = "诊断日志",
                    subtitle = "版本、机型，以及按板块归类的网络请求与解析过程。不含密码，但会带课程名与接口路径"
                ) {
                    // 详细日志开关：打开后各板块的请求明细都会记录下来
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("详细日志", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "记录各板块请求、解析结果与耗时",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = verboseLog,
                            onCheckedChange = {
                                verboseLog = it
                                AppLog.setVerbose(context, it)
                            }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            scope.launch {
                                val path = withContext(Dispatchers.IO) {
                                    LogExporter.saveToDownloads(context)
                                }
                                Toast.makeText(
                                    context,
                                    if (path.isBlank()) "导出失败，请检查存储空间" else "已导出：$path",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }) {
                            Icon(Icons.Filled.Save, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("保存到下载")
                        }
                        TextButton(onClick = {
                            val ok = LogExporter.share(context)
                            if (!ok) Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("直接分享")
                        }
                    }
                }
            }

            // ---------- 学科竞赛页面结构采集 ----------
            item {
                AboutCard(
                    icon = Icons.Filled.BugReport,
                    title = "学科竞赛页面结构采集",
                    subtitle = "把校内竞赛平台的四个标签页抓下来打包，用来修原生界面。只读页面、只切标签"
                ) {
                    TextButton(
                        enabled = !probing,
                        onClick = {
                            if (probing) return@TextButton
                            probing = true
                            probeMsg = "正在准备…"
                            scope.launch {
                                val r = CompetitionProbe.collect(context) { probeMsg = it }
                                probing = false
                                probeMsg = ""
                                if (r.ok) {
                                    Toast.makeText(context, "已采集：${r.message}", Toast.LENGTH_SHORT).show()
                                    CompetitionProbe.share(context, r.zipFile!!)
                                } else {
                                    Toast.makeText(context, "采集失败：${r.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (probing) probeMsg.ifBlank { "正在采集…" } else "采集并分享")
                    }
                }
            }

            item { GroupTitle("反馈与说明") }

            // ---------- 反馈邮箱 ----------
            item {
                AboutCard(
                    icon = Icons.Filled.Mail,
                    title = "问题反馈",
                    subtitle = "1964689817@qq.com · 附上诊断日志能省很多来回"
                ) {
                    TextButton(
                        contentPadding = PaddingValues(0.dp),
                        onClick = {
                            val intent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:1964689817@qq.com")
                                putExtra(Intent.EXTRA_SUBJECT, "安财校园通问题反馈")
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    ) { Text("发送邮件") }
                }
            }

            // ---------- 免责声明 ----------
            item {
                AboutCard(
                    icon = Icons.Filled.Shield,
                    title = "使用说明",
                    subtitle = "本应用由 26 信工 1 班完成，非学校官方出品"
                ) {
                    Text(
                        "聚合课程表、选课、成绩查询、第二课堂成绩单、考试安排、竞赛获奖、" +
                            "零星维修与评教等校园数据，所有信息仅存储于本机，不上传任何服务器。" +
                            "数据来自学校官方系统，请遵守学校规定使用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------- 快递助手 / U净洗衣（v1.31.0）----------
            item {
                AboutCard(
                    icon = Icons.Filled.LocalShipping,
                    title = "快递助手（第三方）",
                    subtitle = "身份码 · 取件码 · 拼多多 / 淘宝 / 京东 / 顺丰"
                ) {
                    Text(
                        "「快递助手」由原独立版快递助手合并进校园通，替代旧版取件码：" +
                            "拼多多、淘宝、京东、顺丰的身份码与待取包裹、短信取件码提醒都在这里完成。" +
                            "账号登录在对应官方页面 / 官方接口完成，凭据仅加密保存在本机，" +
                            "不会上传到任何第三方服务器，也不在应用外分享。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                AboutCard(
                    icon = Icons.Filled.LocalLaundryService,
                    title = "U净洗衣（第三方）",
                    subtitle = "仅保留洗衣业务 · 扫码 / 预约 / 进度提醒"
                ) {
                    Text(
                        "「U净洗衣」合并自独立版 U净，已去掉饮水、洗浴、吹风三项，只保留洗衣：" +
                            "扫码选择洗衣机、查看附近洗衣房与空闲机位、下单支付、查看洗衣进度与到点提醒。" +
                            "登录态与订单信息仅保存在本机，支付通过支付宝官方 SDK 完成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------- 学习通（v1.13.0）----------
            item {
                AboutCard(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = "学习通任务点（第三方）",
                    subtitle = "移植自 ChaoxingInbox · 仅供个人学习使用"
                ) {
                    Text(
                        "任务点进度与收件箱来自超星学习通的网页版：应用在后台用一个不可见的 " +
                            "WebView 打开课程页，读取页面上公开显示的任务点完成统计，再在本地整理展示。" +
                            "整个过程不调用非公开接口、不破解、不代刷，也不修改学习通里的任何数据；" +
                            "账号密码只在学习通官方登录页里输入，本应用不读取、不保存、不上传。\n\n" +
                            "学习通账号与学校统一认证是两套账号，需要单独登录一次；" +
                            "退出学习通账号不会影响校园通的登录状态。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/** 顶部信息卡：图标 + 名字 + 版本 + 作者 */
@Composable
private fun HeroCard(appVersion: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary
                        )
                    ),
                    RoundedCornerShape(20.dp)
                )
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.School, null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "安财校园通",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "v$appVersion · 26 信工 1 班",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
    )
}

/** 带图标标题的卡片，和设置页的观感保持一致 */
@Composable
private fun AboutCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

/** Compose 的 LocalContext 可能是 ContextWrapper，逐层往上找到承载它的 Activity */
private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
