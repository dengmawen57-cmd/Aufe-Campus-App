package com.aggapp.app.ui

import com.aggapp.app.di.AppGraph

import android.widget.Toast
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import cn.aufe.campus.R
import com.aggapp.platform.api.AppLog
import androidx.compose.material3.Switch
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 「我的」页（2026-09-29 布局重构）：
 * - 顶部一行 4 个平台登录态卡片（点击切换下方展开对应渠道的登录表单）；
 * - 登录表单区：手机号+验证码协议登录为主，兜底粘贴入口折叠；
 * - 平台登录态总览卡片（各平台协议直连登录/兜底粘贴）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(vm: MineViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppGraph.mineFactory())) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    var phone by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var jdPtKey by remember { mutableStateOf("") }
    var jdPin by remember { mutableStateOf("") }
    var sfToken by remember { mutableStateOf("") }

    // 当前展开登录表单的平台（默认淘宝）
    var expanded by remember { mutableStateOf(Platform.TAOBAO) }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    AggPage(
        title = "我的",
        subtitle = "平台登录与账号管理",
    ) { pagePad ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = pagePad.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            // ===== 顶部：5 平台登录态总览（点击展开对应登录表单）=====
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Platform.entries.filter { it.enabled }.forEach { p ->
                    val ls = state.loginStates[p]
                    val selected = expanded == p
                    val accent = com.aggapp.app.ui.theme.Brand.PlatformColor[p]
                        ?: CdsBrand.fill
                    CdsCard(
                        modifier = Modifier.weight(1f),
                        onClick = { expanded = p },
                        padding = 0.dp,
                        radius = CdsRadius.panel,
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                // 选中态整块换成品牌淡底，卡片外框和按压手感仍走 CdsCard
                                .background(if (selected) CdsBrand.soft else Color.Transparent)
                                .padding(vertical = CdsSpace.md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 平台品牌色圆点
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(accent, androidx.compose.foundation.shape.CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    p.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = com.schedule.rachelding.ui.theme.cds.CdsText.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when {
                                    ls == null -> "未检查"
                                    ls.loggedIn -> "已登录"
                                    ls.needRelogin -> "需重登"
                                    else -> "未登录"
                                },
                                fontSize = 11.sp,
                                color = when {
                                    ls?.loggedIn == true -> com.schedule.rachelding.ui.theme.cds.CdsRole.success
                                    ls?.needRelogin == true -> com.schedule.rachelding.ui.theme.cds.CdsRole.danger
                                    else -> com.schedule.rachelding.ui.theme.cds.CdsText.muted
                                },
                            )
                        }
                    }
                }
            }
            // 点「重新检查」要有即时反馈：文案先变「正在检查…」，最多 4 秒自动复位
            var checkingLogin by remember { mutableStateOf(false) }
            LaunchedEffect(checkingLogin) {
                if (checkingLogin) {
                    kotlinx.coroutines.delay(4000)
                    checkingLogin = false
                }
            }
            Text(
                if (checkingLogin) "正在检查…" else "重新检查所有登录态",
                fontSize = 13.sp,
                color = if (checkingLogin) {
                    com.schedule.rachelding.ui.theme.cds.CdsText.muted
                } else {
                    com.schedule.rachelding.ui.theme.cds.CdsFill.accent
                },
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(com.schedule.rachelding.ui.theme.cds.CdsRadius.md))
                    .clickable(enabled = !checkingLogin) {
                        checkingLogin = true
                        vm.refreshLoginStates(force = true)
                    }
                    .padding(vertical = 10.dp),
            )

            // ===== 展开的平台登录表单 =====
            when (expanded) {
                Platform.TAOBAO -> {
                    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                        Column(Modifier.padding(16.dp)) {
                            Text("淘宝（菜鸟驿站）· 短信登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "输入手机号获取短信验证码，协议直连登录",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            MineField(
                                value = phone,
                                onValueChange = { phone = it },
                                placeholder = "手机号",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                                MineField(
                                    value = smsCode,
                                    onValueChange = { smsCode = it },
                                    placeholder = "验证码",
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = { vm.sendTaobaoSms(phone) },
                                    modifier = Modifier.height(56.dp),
enabled = !state.busy,
                                ) { Text("获取验证码") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.loginTaobao(smsCode) },
                                enabled = !state.busy && state.smsSent && smsCode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("登录") }
                            LogoutRow(state.loginStates[Platform.TAOBAO]) { vm.logout(Platform.TAOBAO) }

                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = { vm.openTbWebLogin() },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("网页登录（H5）") }
                            Text(
                                "不想用短信验证码：在页面里用手机号/密码登录，成功后自动保存登录态",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                        }
                    }
                }

                Platform.JD -> {
                    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                        Column(Modifier.padding(16.dp)) {
                            Text("京东 · 短信验证码登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "手机号 + 短信验证码协议直连登录（滑块验证后发码）；pt_key 有效期约 1 年",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            MineField(
                                value = phone,
                                onValueChange = { phone = it },
                                placeholder = "手机号",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.jdPrepareSms(phone) },
                                enabled = !state.busy && phone.length == 11,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("获取验证码") }
                            if (state.jdSmsSent) {
                                Spacer(Modifier.height(8.dp))
                                MineField(
                                    value = smsCode,
                                    onValueChange = { smsCode = it },
                                    placeholder = "短信验证码",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { vm.jdVerifySms(smsCode) },
                                    enabled = !state.busy && smsCode.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("登录") }
                            }
                            state.jdCaptchaUrl?.let { url ->
                                // 2026-10-21：本设备 Compose 容器内 WebView 不出帧，改用
                                // 纯 View 原生 Activity 承载滑块，结果经静态回调回传 VM
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                LaunchedEffect(url) {
                                    CaptchaActivity.onResult = { json ->
                                        if (json == null) vm.jdDismissCaptcha() else vm.jdOnCaptchaResult(json)
                                    }
                                    ctx.startActivity(android.content.Intent(ctx, CaptchaActivity::class.java).putExtra(CaptchaActivity.EXTRA_URL, url))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            var showJdPaste by remember { mutableStateOf(false) }
                            TextButton(onClick = { showJdPaste = !showJdPaste }) {
                                Text(if (showJdPaste) "收起粘贴登录" else "粘贴 pt_key/pin 兜底")
                            }
                            if (showJdPaste) {
                                MineField(
                                    value = jdPtKey,
                                    onValueChange = { jdPtKey = it },
                                    placeholder = "pt_key",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                                    MineField(
                                        value = jdPin,
                                        onValueChange = { jdPin = it },
                                        placeholder = "pin",
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = { vm.loginJd(jdPtKey, jdPin) },
                                        enabled = !state.busy,
                                    ) { Text("保存") }
                                }
                            }
                            LogoutRow(state.loginStates[Platform.JD]) { vm.logout(Platform.JD) }
                        }
                    }
                }

                Platform.SF -> {
                    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                        Column(Modifier.padding(16.dp)) {
                            Text("顺丰 · 短信验证码登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "发码前需过极验滑块；身份码静态段一次获取、永久本地生成",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            MineField(
                                value = phone,
                                onValueChange = { phone = it },
                                placeholder = "手机号",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                                MineField(
                                    value = smsCode,
                                    onValueChange = { smsCode = it },
                                    placeholder = "验证码",
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = { vm.sfStartCaptcha(phone) },
                                    enabled = !state.busy,
                                    modifier = Modifier.height(56.dp),
                                ) { Text("获取验证码") }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.loginSfSms(smsCode) },
                                enabled = !state.busy && state.sfSmsSent && smsCode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("登录") }
                            Spacer(Modifier.height(4.dp))
                            var showSfPaste by remember { mutableStateOf(false) }
                            TextButton(onClick = { showSfPaste = !showSfPaste }) {
                                Text(if (showSfPaste) "收起粘贴登录" else "粘贴 YJY-Auth 兜底（旧驿收发链路）")
                            }
                            if (showSfPaste) {
                                MineField(
                                    value = sfToken,
                                    onValueChange = { sfToken = it },
                                    placeholder = "YJY-Auth",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { vm.loginSf(sfToken) },
                                    enabled = !state.busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("保存") }
                            }
                            LogoutRow(state.loginStates[Platform.SF]) { vm.logout(Platform.SF) }
                        }
                    }
                    // 顺丰极验滑块：改用原生 Activity（Compose 容器内 WebView 不出帧），成功后自动发码
                    val sfCtx = androidx.compose.ui.platform.LocalContext.current
                    LaunchedEffect(state.sfGeetestOpen) {
                        if (state.sfGeetestOpen) {
                            CaptchaActivity.onResult = { json ->
                                if (json == null) vm.sfDismissCaptcha() else vm.sfOnCaptchaResult(json)
                            }
                            sfCtx.startActivity(
                                android.content.Intent(sfCtx, CaptchaActivity::class.java)
                                    .putExtra(CaptchaActivity.EXTRA_URL, "")
                                    .putExtra(CaptchaActivity.EXTRA_ASSET, true),
                            )
                        }
                    }
                }

                Platform.PDD -> {
                    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                        Column(Modifier.padding(16.dp)) {
                            Text("拼多多（多多驿站）· 扫码登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "生成登录二维码保存到相册，拼多多 App 扫一扫相册识别（不踢 App 下线，token 约 1 年）",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.startPddQrLogin() },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("扫码登录") }
                            LogoutRow(state.loginStates[Platform.PDD]) { vm.logout(Platform.PDD) }
                        }
                    }
                }

                Platform.RYLL -> {
                    var ryllCaptcha by remember { mutableStateOf("") }
                    CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                        Column(Modifier.padding(16.dp)) {
                            Text("如意邻里（圆通）· 短信验证码登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "发短信需先输图形验证码；身份码为静态码，登录一次后永久本地生成",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            MineField(
                                value = phone,
                                onValueChange = { phone = it },
                                placeholder = "手机号",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            // 图形验证码：点图换一张（发短信前置，README §3.2）
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                state.ryllVcodeBase64?.let { dataUrl ->
                                    val bmp = remember(dataUrl) { decodeDataUrlBitmap(dataUrl) }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "图形验证码",
                                            modifier = Modifier
                                                .width(132.dp)
                                                .height(44.dp)
                                                .androidClickable { vm.ryllFetchVcode() },
                                        )
                                    } else {
                                        Text("图形码解码失败", fontSize = CdsType.bodySm, color = CdsText.secondary)
                                    }
                                } ?: run {
                                    OutlinedButton(
                                        onClick = { vm.ryllFetchVcode() },
                                        enabled = !state.busy,
                                    ) { Text("获取图形码") }
                                }
                                Spacer(Modifier.width(8.dp))
                                MineField(
                                    value = ryllCaptcha,
                                    onValueChange = { ryllCaptcha = it },
                                    placeholder = "图形验证码",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { vm.ryllSendSms(phone, ryllCaptcha) },
                                enabled = !state.busy && phone.length == 11 && ryllCaptcha.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("发送短信验证码") }
                            if (state.ryllSmsSent) {
                                Spacer(Modifier.height(8.dp))
                                MineField(
                                    value = smsCode,
                                    onValueChange = { smsCode = it },
                                    placeholder = "短信验证码",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { vm.ryllLogin(smsCode) },
                                    enabled = !state.busy && smsCode.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("登录") }
                            }
                            LogoutRow(state.loginStates[Platform.RYLL]) { vm.logout(Platform.RYLL) }
                        }
                    }
                }
            }

            // ===== 作者联系 / 赞助（按钮已按需求移除，弹窗代码保留但不再触发） =====
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                var showWx by remember { mutableStateOf(false) }
                var showSkm by remember { mutableStateOf(false) }

                // 居中弹窗：微信二维码
                if (showWx) {
                    AppAlertDialog(
                        onDismissRequest = { showWx = false },
                        confirmButton = {
                            CdsDialogButton("关闭", onClick = { showWx = false }, variant = CdsButtonVariant.Primary)
                        },
                        title = { Text("联系作者", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                        text = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    painterResource(R.drawable.wx_qr),
                                    contentDescription = "QQ群二维码",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "QQ扫码加入交流群",
                                    fontSize = CdsType.bodySm,
                                    color = CdsText.secondary,
                                )
                            }
                        },
                    )
                }
                // 居中弹窗：赞助码
                if (showSkm) {
                    AppAlertDialog(
                        onDismissRequest = { showSkm = false },
                        confirmButton = {
                            CdsDialogButton("关闭", onClick = { showSkm = false }, variant = CdsButtonVariant.Primary)
                        },
                        title = { Text("赞助作者", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                        text = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    painterResource(R.drawable.skm_qr),
                                    contentDescription = "赞助码",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "感谢每一份支持",
                                    fontSize = CdsType.bodySm,
                                    color = CdsText.secondary,
                                )
                            }
                        },
                    )
                }
            }

            // ===== 快递设置：两个开关（取件码提醒 / 短信取件） =====
            val qctx = LocalContext.current
            var notifyOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.notifyEnabled(qctx)) }
            var smsOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.smsEnabled(qctx)) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val smsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                smsOn = granted
                com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, granted)
                if (granted) {
                    scope.launch {
                        com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx)
                    }
                }
            }
            // Android 13+ 通知需要运行时权限：打开「取件码提醒」时顺带申请，避免开关开了却收不到通知
            val notifyPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                notifyOn = granted
                com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, granted)
            }
            CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("快递", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("取件码提醒", fontSize = 14.sp)
                            Text(
                                "每 60 分钟检查一次，只有出现新取件码才通知；夜间不打扰",
                                fontSize = 12.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = notifyOn,
                            onCheckedChange = { want ->
                                if (!want) {
                                    notifyOn = false
                                    com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, false)
                                } else {
                                    val granted = android.os.Build.VERSION.SDK_INT < 33 ||
                                        androidx.core.content.ContextCompat.checkSelfPermission(
                                            qctx, android.Manifest.permission.POST_NOTIFICATIONS,
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        notifyOn = true
                                        com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, true)
                                    } else {
                                        notifyPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = CdsBrand.onFill,
                                checkedTrackColor = CdsBrand.fill,
                            ),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("从短信读取取件码", fontSize = 14.sp)
                            Text(
                                "读取近 3 天短信里的取件码与驿站，仅存本机",
                                fontSize = 12.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = smsOn,
                            onCheckedChange = { want ->
                                if (want) {
                                    val ok = androidx.core.content.ContextCompat.checkSelfPermission(
                                        qctx, android.Manifest.permission.READ_SMS,
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (ok) {
                                        smsOn = true
                                        com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, true)
                                        scope.launch {
                                            com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx)
                                        }
                                    } else {
                                        smsPermLauncher.launch(android.Manifest.permission.READ_SMS)
                                    }
                                } else {
                                    smsOn = false
                                    com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, false)
                                }
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = CdsBrand.onFill,
                                checkedTrackColor = CdsBrand.fill,
                            ),
                        )
                    }
                }
            }

            // ===== 调试日志导出（debug 包：操作日志 + 请求日志 + 登录态） =====
            OutlinedButton(
                onClick = { vm.exportDebugLog() },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("导出日志", fontSize = 13.sp, maxLines = 1)
            }

            // 淘宝多账号选择弹窗（手机号绑定多个淘宝账号，登录前需选择）
            if (state.tbAccounts.isNotEmpty()) {
                AppAlertDialog(
                    onDismissRequest = { vm.tbDismissAccountSelect() },
                    confirmButton = {
                        CdsDialogButton("取消", onClick = { vm.tbDismissAccountSelect() })
                    },
                    title = { Text("选择淘宝账号", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "该手机号绑定了多个账号，请选择要登录的账号",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            state.tbAccounts.forEach { acc ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { vm.tbSelectAccount(acc.uniqId) }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        acc.nick.ifEmpty { "淘宝账号" },
                                        fontSize = CdsType.body,
                                        fontWeight = FontWeight.Medium,
                                        color = CdsText.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (acc.mostFrequent) {
                                        Text(
                                            "登录次数最多",
                                            fontSize = CdsType.caption,
                                            color = CdsBrand.fill,
                                        )
                                    } else if (acc.lastActiveTime.isNotEmpty()) {
                                        Text(
                                            "最近活跃 ${acc.lastActiveTime}",
                                            fontSize = CdsType.caption,
                                            color = CdsText.secondary,
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }

            // 淘宝 iv 风控 WebView 弹窗（多账号收尾命中风控：用户手动过风控，
            // 检测到登录态 Cookie（cookie2/unb）出现后自动重试协议收尾并关闭）
            val riskViewHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp.coerceIn(360.dp, 620.dp)
            if (state.tbRiskUrl != null) {
                AppAlertDialog(
                    onDismissRequest = { vm.tbDismissRiskCheck() },
                    confirmButton = {
                        CdsDialogButton("关闭", onClick = { vm.tbDismissRiskCheck() }, variant = CdsButtonVariant.Primary)
                    },
                    title = { Text("安全验证", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    text = {
                        androidx.compose.ui.viewinterop.AndroidView(
                            modifier = Modifier.fillMaxWidth().height(riskViewHeight),
                            factory = { ctx ->
                                android.webkit.WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.databaseEnabled = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                    settings.userAgentString = "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                                    val cm = android.webkit.CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(this, true)
                                    // 预置会话 Cookie（保持服务端上下文）
                                    state.tbWebviewCookies.forEach { (u, c) -> cm.setCookie(u, c) }
                                    cm.flush()
                                    // 基线快照：弹窗打开瞬间的 cookie2/unb 值。风控页放行后淘宝必然
                                    // 刷新登录态 Cookie，轮询只在检测到值「变化/新增」时才判成功，
                                    // 防止预置的旧/部分 Cookie 直接自证成功（用户未验证就关弹窗）。
                                    fun unbOf(ck: String): String? = Regex("(?:^|; )unb=([^;]*)").find(ck)?.groupValues?.get(1)
                                    val baseline = cm.getCookie("https://www.taobao.com/") ?: ""
                                    val baselineUnb = unbOf(baseline)
                                    AppLog.d("TB", "riskcheck webview open: riskUrl=${state.tbRiskUrl}")
                                    AppLog.d("TB", "riskcheck baseline cookie: unb=${baselineUnb ?: "-"} present=${baselineUnb != null}")
                                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                                    var checkRuns = 0
                                    // 页面跳离风控域（落到淘宝主站）= 验证完成铁证。同一账号二次验证时
                                    // unb 与基线相同不会"变化"，只靠轮询 Cookie 永远判不出成功，需此通路。
                                    var pageLeftRisk = false
                                    fun pass(why: String) {
                                        val ck = cm.getCookie("https://www.taobao.com/") ?: ""
                                        AppLog.d("TB", "riskcheck PASSED ($why) after $checkRuns polls: unb=${unbOf(ck) ?: "-"}")
                                        vm.tbRiskCheckPassed(ck)
                                    }
                                    val check = object : Runnable {
                                        override fun run() {
                                            checkRuns++
                                            val ck = cm.getCookie("https://www.taobao.com/") ?: ""
                                            val unb = unbOf(ck)
                                            val hasCookie2 = Regex("(?:^|; )cookie2=").containsMatchIn(ck)
                                            // 成功条件 1：cookie2 存在且 unb 为真实非空值且相对基线发生变化（新增或刷新）
                                            if (hasCookie2 && !unb.isNullOrBlank() && unb != baselineUnb) {
                                                pass("unb changed ${baselineUnb ?: "-"} -> $unb")
                                                return
                                            }
                                            // 成功条件 2：页面已跳到淘宝主站（风控域放行）
                                            if (pageLeftRisk) {
                                                pass("page left risk domain")
                                                return
                                            }
                                            if (checkRuns % 10 == 1) {
                                                // 每 ~15s 记一次心跳，避免日志被 1.5s 轮询刷屏；复盘时能看到等待时长
                                                AppLog.d("TB", "riskcheck waiting: poll#$checkRuns hasCookie2=$hasCookie2 unb=${unb ?: "-"} (baseline=${baselineUnb ?: "-"})")
                                            }
                                            handler.postDelayed(this, 1500)
                                        }
                                    }
                                    webChromeClient = object : android.webkit.WebChromeClient() {
                                        override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                                            AppLog.d("TB", "riskcheck console [${m.messageLevel()}] ${m.message()} @${m.sourceId()}:${m.lineNumber()}")
                                            return true
                                        }
                                    }
                                    webViewClient = object : android.webkit.WebViewClient() {
                                        override fun onReceivedError(
                                            view: android.webkit.WebView,
                                            request: android.webkit.WebResourceRequest,
                                            error: android.webkit.WebResourceError,
                                        ) {
                                            AppLog.w("TB", "riskcheck load failed: ${request.url} -> ${error.errorCode} ${error.description}")
                                        }
                                        override fun onReceivedHttpError(
                                            view: android.webkit.WebView,
                                            request: android.webkit.WebResourceRequest,
                                            errorResponse: android.webkit.WebResourceResponse,
                                        ) {
                                            if (request.isForMainFrame) {
                                                AppLog.w("TB", "riskcheck http ${errorResponse.statusCode}: ${request.url}")
                                            }
                                        }
                                        override fun onPageFinished(view: android.webkit.WebView, url: String) {
                                            AppLog.d("TB", "riskcheck page finished: $url")
                                            if (url.contains("login.m.taobao.com") || url.contains("/iv/")) {
                                                handler.postDelayed(check, 1500)
                                            } else {
                                                pageLeftRisk = true
                                                handler.postDelayed(check, 500)
                                            }
                                        }
                                    }
                                    loadUrl(state.tbRiskUrl!!)
                                    handler.postDelayed(check, 3000)
                                }
                            },
                        )
                    },
                )
            }

            // 拼多多扫码登录弹窗（二维码展示 + 保存相册 + Text 二次验证原生输码）
            if (state.pddQrOpen) {
                PddQrLoginDialog(
                    state = state,
                    onVerifySms = vm::pddVerifySms,
                    onAnswerQuiz = vm::pddAnswerQuiz,
                    onDismiss = vm::dismissPddQr,
                )
            }

            // 淘宝网页（H5）登录：WebView 里完成登录，Cookie 出现 cookie2+unb → 自动校验落库
            if (state.tbH5LoginOpen) {
                WebViewLoginDialog(
                    title = "淘宝 · 网页登录",
                    loginUrl = vm.tbWebLoginUrl(),
                    checkSuccess = vm::tbH5DetectLogin,
                    onCredential = vm::onTbH5Credential,
                    onDismiss = vm::dismissTbH5Login,
                    tip = "在页面中完成淘宝登录（手机号/密码），成功后自动保存登录态",
                    clearCookies = true,
                    cookieProbeUrls = listOf("https://www.taobao.com/", "https://m.taobao.com/"),
                    diag = false,
                )
            }

            // 拼多多二次验证：回到 App 内 WebView，但用 PC 桌面 Chrome UA（desktopUa）——
            // 老版本扫码登录页即此配置且正常渲染；移动 UA 下 PDD 风控做渲染层隐藏（白屏）。
            // Cookie 出现 PDDAccessToken 即自动落库；「收尾登录」按钮兜底。
            state.pddVerifyUrl?.let { url ->
                WebViewLoginDialog(
                    title = "拼多多 · 安全验证",
                    loginUrl = url,
                    checkSuccess = vm::pddDetectLogin,
                    onCredential = vm::onPddWebViewCredential,
                    onDismiss = vm::pddDismissVerifyUrl,
                    tip = null, // 动态显示页面提取的题目文字
                    desktopUa = true,
                    clearCookies = true,
                    actionLabel = "页面已提示通过？点此收尾登录",
                    onAction = vm::pddManualFinishVerify,
                )
            }

            }
        }
    }
}

/** 扁平输入框：跟作业模块同一套（s1 底 + 发丝边 + 占位文字），没有 Material 的浮动标签。 */
@Composable
private fun MineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Box(
        modifier
            .height(46.dp)
            .clip(shape)
            .background(CdsSurface.s1)
            .border(0.5.dp, CdsBorder.normal, shape)
            .padding(horizontal = CdsSpace.md),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = CdsType.body, color = CdsText.disabled)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = CdsText.primary, fontSize = CdsType.body),
            cursorBrush = SolidColor(CdsBrand.fill),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 已登录平台在表单底部展示「登出该账号」 */
@Composable
private fun LogoutRow(ls: com.aggapp.core.model.PlatformLoginState?, onLogout: () -> Unit) {
    if (ls != null && (ls.loggedIn || ls.needRelogin)) {
        TextButton(onClick = onLogout) { Text("登出该账号") }
    }
}

/** data:image/png;base64 → Bitmap（如意邻里图形验证码显示用） */
private fun decodeDataUrlBitmap(dataUrl: String): android.graphics.Bitmap? = try {
    val bytes = Base64.decode(dataUrl.substringAfter("base64,", ""), Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
} catch (_: Exception) {
    null
}

/** clickable 的简易别名（避免与 material3 语义冲突的私有扩展） */
private fun Modifier.androidClickable(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
