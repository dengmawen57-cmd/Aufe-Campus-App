package cn.aufe.campus.ui.profile

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Grade
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.CampusApp
import cn.aufe.campus.data.local.FeaturePrefs
import cn.aufe.campus.ui.CampusViewModel
import cn.aufe.campus.ui.components.ScrollFade
import cn.aufe.campus.ui.components.CardDivider
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.HeroShape
import cn.aufe.campus.ui.components.SectionHeader
import cn.aufe.campus.ui.components.StatBlock
import cn.aufe.campus.util.WeChatLauncher
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 打开内嵌网页前，把 App 的会话 Cookie 交给系统的 CookieManager。
 *
 * 否则冷启动后 WebView 的 Cookie 桶是空的，一进去就被踢到 VPN 登录页 ——
 * "App 明明已经登录了"却要再登一次。
 *
 * 3 秒超时是兜底：个别 ROM 的 setCookie 回调不回来，不能因此卡住入口。
 */
private suspend fun syncSessionToWebView(context: android.content.Context) {
    val auth = runCatching { (context.applicationContext as CampusApp).authManager }.getOrNull()
        ?: return
    withTimeoutOrNull(3000) {
        suspendCancellableCoroutine { cont ->
            auth.importCookiesToWebView {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }
}

/**
 * 校园网办理页（校园网自助服务，v1.9.7 新增）。
 *
 * 这是学校的第三方 H5（uni-app 打包），**只在微信里才能正常登录**：
 * 走微信内置浏览器时才能拿到微信的授权/免密，外部浏览器打开会卡在登录引导上。
 * 所以这个入口不做内嵌 WebView，直接交给微信 —— 见 [WeChatLauncher]。
 */
private const val CAMPUS_NET_URL = "https://xqd.zocedu.com/pages/home/home"

/**
 * 「我的」页（v1.15.0 视觉重构）。
 *
 * ## 这一版改了什么
 *
 * 旧版是「一整块主色渐变大头图 + 一长串独立小卡片」：纵向信息密度低，
 * 十几项功能要滑好几屏，而且每张卡片自带 1dp 阴影，和页面底色拉不开层次。
 *
 * 新版按第二课堂 App 的做法重排：
 * - 顶部不再用渐变色块，改成「大标题 + 一张英雄卡」：头像、姓名、学号班级，
 *   底部一条三个数字（课程 / 二课分 / 学分），用 [StatBlock] 统一字号；
 * - 功能入口收进**两张分区卡片**（学业 / 校园服务），行与行之间用细线分隔，
 *   一屏就能看全，点哪行都有 0.972 的按压回弹；
 * - 设置入口放在大标题右侧，比原来夹在列表中间更好找。
 *
 * 逻辑没动：入口显隐仍然由「设置 → 界面自定义」控制，关掉的项直接不渲染。
 */
@Composable
fun ProfileScreen(
    vm: CampusViewModel,
    onOpenPlan: () -> Unit,
    onOpenScoreQuery: () -> Unit,
    onOpenGpa: () -> Unit,
    onOpenYkt: () -> Unit,
    onOpenElectric: () -> Unit,
    onOpenExam: () -> Unit,
    onOpenRepair: () -> Unit,
    onOpenCompetitionHub: () -> Unit,
    onOpenSmartCampus: () -> Unit = {},
    onOpenExpress: () -> Unit = {},
    onOpenUJing: () -> Unit = {},
    onOpenChaoxing: () -> Unit = {},
    onOpenZhixin: () -> Unit = {},
    onOpenWarehouse: () -> Unit = {},
    onOpenOneStop: () -> Unit = {},
    onOpenCurriculum: () -> Unit = {},
    onOpenFitness: () -> Unit = {},
    onOpenSecondClass: () -> Unit = {},
    onOpenEvaluation: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val score by vm.score.collectAsState()
    val schedule by vm.schedule.collectAsState()
    val user = score.report

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var openingHub by remember { mutableStateOf(false) }
    // 读 version 让"界面自定义"改完返回时列表立即更新
    val version by FeaturePrefs.version.collectAsState()
    val visible = remember(version) {
        FeaturePrefs.toggleable.associateWith { FeaturePrefs.isVisible(context, it) }
    }
    fun on(id: String): Boolean = visible[id] ?: true

    LaunchedEffect(Unit) {
        if (score.report == null && !score.loaded) vm.loadScore()
        if (!schedule.loaded) vm.loadSchedule()
    }

    val scheme = MaterialTheme.colorScheme

    val scrollState = rememberScrollState()
    // 上下滚动的边缘做虚化，别让内容在标题条下面被生硬切断
    ScrollFade(state = scrollState, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            // ---------- 大标题 ----------
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 52.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "我的",
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "安徽财经大学 · 校园通",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Filled.Settings, "设置",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Column(
                Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ---------- 第二课堂（v1.18.0 置顶入口） ----------
                SecondClassBanner(
                    score = score.report,
                    onClick = onOpenSecondClass
                )

                // ---------- 英雄卡：身份 + 三个数字 ----------
                ExpressiveCard(
                    shape = HeroShape,
                    color = scheme.primaryContainer,
                    padding = PaddingValues(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .background(scheme.onPrimaryContainer.copy(alpha = 0.10f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Person, null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                user?.userName?.ifBlank { "同学" } ?: "同学",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                                letterSpacing = (-0.3).sp
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                listOfNotNull(
                                    user?.userNo?.ifBlank { null },
                                    user?.className?.ifBlank { null },
                                    user?.college?.ifBlank { null }
                                ).joinToString(" · ").ifBlank { "登录后自动同步学籍信息" },
                                fontSize = 11.5.sp,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        StatBlock(
                            value = "${schedule.courses.size}",
                            label = "本学期课程",
                            valueColor = scheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(26.dp)
                                .background(scheme.onPrimaryContainer.copy(alpha = 0.15f))
                        )
                        StatBlock(
                            value = score.report?.totalScore?.let {
                                String.format(java.util.Locale.CHINA, "%.1f", it)
                            } ?: "—",
                            label = "二课总分",
                            valueColor = scheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f).padding(start = 16.dp)
                        )
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(26.dp)
                                .background(scheme.onPrimaryContainer.copy(alpha = 0.15f))
                        )
                        StatBlock(
                            value = fmtCredits(schedule.courses.sumOf { it.credit }),
                            label = "总学分",
                            valueColor = scheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f).padding(start = 16.dp)
                        )
                    }
                }

                // ---------- 学业 ----------
                val academic = buildList {
                    if (on(FeaturePrefs.SCORE_QUERY)) add(
                        MenuEntry(Icons.Filled.Grade, "成绩查询", "本科教务系统 · 全部成绩与学分明细", onOpenScoreQuery)
                    )
                    if (on(FeaturePrefs.GPA)) add(
                        MenuEntry(Icons.Filled.Insights, "绩点查询", "平均学分绩点 · 学期趋势", onOpenGpa)
                    )
                    if (on(FeaturePrefs.PLAN)) add(
                        MenuEntry(Icons.Filled.AccountTree, "我的培养方案", "查看课组学分完成情况", onOpenPlan)
                    )
                    if (on(FeaturePrefs.CURRICULUM)) add(
                        MenuEntry(Icons.Filled.GridView, "课表查询", "教师课表 · 班级课表 · 个人课表 · 可导出", onOpenCurriculum)
                    )
                    if (on(FeaturePrefs.FITNESS)) add(
                        MenuEntry(Icons.Filled.FitnessCenter, "体测计算", "国家体质健康标准 · 填成绩算总分", onOpenFitness)
                    )
                    if (on(FeaturePrefs.EXAM)) add(
                        MenuEntry(Icons.Filled.Schedule, "考试安排", "考试时间地点与座位号", onOpenExam)
                    )
                    if (on(FeaturePrefs.EVALUATION)) add(
                        MenuEntry(Icons.Filled.RateReview, "学生评教", "一键完成本学期待评课程", onOpenEvaluation)
                    )
                }
                if (academic.isNotEmpty()) {
                    SectionHeader("学业", subtitle = "成绩 · 绩点 · 考试")
                    MenuCard(academic)
                }

                // ---------- 校园服务 ----------
                val services = buildList {
                    if (on(FeaturePrefs.ZHIXIN)) add(
                        MenuEntry(
                            Icons.Filled.AutoAwesome, "安财小智", "校园问答 · 原生对话，不套网页", onOpenZhixin
                        )
                    )
                    if (on(FeaturePrefs.WAREHOUSE)) add(
                        MenuEntry(
                            Icons.Filled.Inventory2, "安心仓", "学校重要文件分享", onOpenWarehouse
                        )
                    )
                    if (on(FeaturePrefs.ONESTOP)) add(
                        MenuEntry(
                            Icons.Filled.SupportAgent, "一站式服务", "问题报修 · 学工/教务工单 · 直接提交学校", onOpenOneStop
                        )
                    )
                    if (on(FeaturePrefs.COMPETITION_HUB)) add(
                        MenuEntry(
                            Icons.Filled.WorkspacePremium, "学科竞赛", "申报 · 报名 · 学分认定（校内平台）"
                        ) {
                            if (!openingHub) {
                                openingHub = true
                                scope.launch {
                                    // 保留一份 Cookie 给"在网页中打开"兜底用
                                    syncSessionToWebView(context)
                                    openingHub = false
                                    onOpenCompetitionHub()
                                }
                            }
                        }
                    )
                    if (on(FeaturePrefs.SMART_CAMPUS)) add(
                        // 智慧校园只有网页版，而且是个电脑端门户，App 内 WebView 渲染不全，
                        // 既然浏览器里是好的，就交给系统浏览器
                        MenuEntry(Icons.Filled.School, "智慧校园", "一站式门户 · 用浏览器打开", onOpenSmartCampus)
                    )
                    if (on(FeaturePrefs.EXPRESS)) add(
                        MenuEntry(Icons.Filled.LocalShipping, "快递助手", "身份码 · 取件码 · 拼多多/淘宝/京东/顺丰", onOpenExpress)
                    )
                    if (on(FeaturePrefs.UJING)) add(
                        MenuEntry(Icons.Filled.LocalLaundryService, "U净洗衣", "扫码洗衣 · 附近洗衣房 · 洗衣进度提醒", onOpenUJing)
                    )
                    if (on(FeaturePrefs.CHAOXING)) add(
                        MenuEntry(Icons.AutoMirrored.Filled.MenuBook, "学习通任务点", "章节任务点进度 · 收件箱通知", onOpenChaoxing)
                    )
                    if (on(FeaturePrefs.YKT)) add(
                        MenuEntry(Icons.Filled.CreditCard, "一卡通", "校园卡余额与消费明细", onOpenYkt)
                    )
                    if (on(FeaturePrefs.ELECTRIC)) add(
                        MenuEntry(Icons.Filled.Bolt, "宿舍电费", "剩余电量 · 用电与缴费记录", onOpenElectric)
                    )
                    if (on(FeaturePrefs.REPAIR)) add(
                        MenuEntry(Icons.Filled.Build, "零星维修", "报修与工单进度查询", onOpenRepair)
                    )
                    if (on(FeaturePrefs.CAMPUS_NET)) add(
                        MenuEntry(Icons.Filled.Wifi, "校园网", "办理与充值 · 用微信打开") {
                            // 只跳微信：外面套一层 setPackage("com.tencent.mm")，
                            // 绝不弹系统选择框，避免落到浏览器（浏览器里登不上）
                            WeChatLauncher.toastFor(
                                context,
                                WeChatLauncher.open(context, CAMPUS_NET_URL)
                            )
                        }
                    )
                }
                if (services.isNotEmpty()) {
                    SectionHeader("校园服务", subtitle = "问答 · 竞赛 · 一卡通")
                    MenuCard(services)
                }

                Text(
                    "开课查询在「选课」板块的最后一个标签页；功能入口可以在「设置 → 界面自定义」里开关。",
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun fmtCredits(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString()
    else String.format(java.util.Locale.CHINA, "%.1f", v)

/**
 * 「第二课堂」置顶横幅（v1.18.0）。
 *
 * 放在身份卡**上面**：这是整页唯一一个「另一个完整应用」的入口，
 * 位置和分量都要和其它单项功能拉开，否则会淹没在学业/校园服务两排列表里。
 *
 * 点进去是校园通内部的原生板块（[cn.aufe.campus.ui.secondclass.SecondClassScreen]），
 * 不拉起第二课堂 App，也不套网页 —— 用户装一个 App 就够了。
 * 右侧徽章直接带上二课分，不用进去才知道自己够不够分。
 */
@Composable
private fun SecondClassBanner(score: cn.aufe.campus.data.model.ScoreReport?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // 主色渐变到 26% 的第三色：有一点走向，又不至于像两套主题拼起来
    val end = androidx.compose.ui.graphics.lerp(scheme.primary, scheme.tertiary, 0.26f)

    Row(
        Modifier
            .fillMaxWidth()
            .clip(HeroShape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(scheme.primary, end)))
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 15.dp, bottom = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(scheme.onPrimary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.WorkspacePremium, null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "第二课堂",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimary,
                    letterSpacing = (-0.2).sp
                )
                if (score != null) {
                    Spacer(Modifier.width(7.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(scheme.onPrimary.copy(alpha = 0.18f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            fmtCredits(score.displayScore) + " 分",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "学分认定 · 活动报名 · 学时查询",
                fontSize = 11.5.sp,
                color = scheme.onPrimary.copy(alpha = 0.8f),
                maxLines = 1
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "进入",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onPrimary.copy(alpha = 0.92f)
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = scheme.onPrimary.copy(alpha = 0.92f),
            modifier = Modifier.size(19.dp)
        )
    }
}

private data class MenuEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

/**
 * 一张卡里装多行入口。
 *
 * 相比每项一张卡：省掉 10 张卡片的阴影和 10 次圆角裁剪，
 * 视觉上是一块完整的"功能面板"，滚动距离短一半。
 */
@Composable
private fun MenuCard(entries: List<MenuEntry>) {
    ExpressiveCard(padding = PaddingValues(vertical = 2.dp)) {
        entries.forEachIndexed { index, e ->
            MenuRow(e)
            if (index != entries.lastIndex) CardDivider(inset = 16)
        }
    }
}

@Composable
private fun MenuRow(e: MenuEntry) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = e.onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(e.icon, null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                e.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1
            )
            Spacer(Modifier.height(1.dp))
            Text(
                e.subtitle,
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(20.dp)
        )
    }
}
