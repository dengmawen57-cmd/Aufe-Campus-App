package cn.aufe.campus.ui.login

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import cn.aufe.campus.CampusApp
import cn.aufe.campus.ui.components.ExpressiveCard
import cn.aufe.campus.ui.components.GridPulseDots
import cn.aufe.campus.auth.AuthState
import cn.aufe.campus.auth.CaptchaChallenge
import cn.aufe.campus.auth.LoginController
import cn.aufe.campus.auth.RestoreResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val STEPS = listOf(
    "VPN 门户" to "正在连接校园 VPN…",
    "统一身份认证" to "正在登录统一身份认证…",
    "教务系统" to "正在验证本科教务系统…",
    "爱安财" to "正在获取第二课堂授权…"
)

@Composable
fun LoginScreen(onLoggedIn: () -> Unit) {
    val context = LocalContext.current
    val auth = (context.applicationContext as CampusApp).authManager
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var vpnUser by remember { mutableStateOf(auth.lastUsedUser()) }
    var vpnPass by remember { mutableStateOf(auth.savedVpnPass()) }
    var sameAccount by remember { mutableStateOf(true) }
    var jwUser by remember { mutableStateOf(auth.savedJwUser()) }
    var jwPass by remember { mutableStateOf(auth.savedJwPass()) }
    var rememberPass by remember { mutableStateOf(auth.hasRemembered()) }
    var showPass by remember { mutableStateOf(false) }

    // WebView 登录覆盖层状态
    var webLoginActive by remember { mutableStateOf(false) }
    var currentStep by remember { mutableStateOf(0) }

    /** 覆盖层从哪一步开始：结构化通道已完成 VPN+CAS 时直接跳到教务验证 */
    var loginStartFrom by remember { mutableStateOf(LoginController.STEP_VPN) }
    var webError by remember { mutableStateOf("") }

    /** 会话恢复进行中（启动页已展示，此处用于登录页再次触发恢复时的反馈） */
    val restoring by auth.restoring.collectAsState()

    /** 当前登录态（决定是否自动补一次静默恢复） */
    val authState by auth.authState.collectAsState()

    /** 是否具备一键快速登录条件（本地存有加密凭据 / 记住密码） */
    val canQuickLogin = auth.hasCredentials()

    /** 本次登录提交的账号密码快照：**只有登录成功后才落盘** */
    var pendingCreds by remember { mutableStateOf<Array<String>?>(null) }

    /** 待输入的登录验证码（v1.14.6，学校给 VPN 门户加了图形验证码） */
    val captcha by auth.captcha.collectAsState()
    var captchaInput by remember { mutableStateOf("") }
    var captchaBusy by remember { mutableStateOf(false) }

    /**
     * 验证码弹窗里要显示的原因（v1.14.7）。
     *
     * 不能再只靠 Snackbar：弹窗是 AlertDialog，会把底部 Snackbar 盖住，
     * 等于"什么都没提示"。这里把原因写进弹窗正文，用户一定看得见。
     */
    var captchaHint by remember { mutableStateOf("") }

    /**
     * 结构化通道（OkHttp）拿到 VPN + CAS 会话之后：灌 Cookie，再跑一遍可见 WebView 流程。
     *
     * 为什么还要跑 WebView：爱安财的 token 只能从页面 localStorage 里读。
     * 前两步在 WebView 里会因为"已登录"直接通过，实际只做教务验证 + 取 token，
     * 用户看到的就是进度条快速走完。
     */
    fun afterSso() {
        auth.importCookiesToWebView(replace = true) {
            webError = ""
            // VPN 和 CAS 已经由结构化通道做完，直接从教务验证开始，
            // 避免拿同一个账号再登一次（网关会记风控，还多花十几秒）
            currentStep = LoginController.STEP_JW
            loginStartFrom = LoginController.STEP_JW
            webLoginActive = true
        }
    }

    /**
     * 提交验证码后又回到"要验证码"时，给用户一句说得清的话（v1.14.7）。
     *
     * 三种情况必须分开说，否则用户完全无从下手：
     * - 验证码本身错 → 让他重看一眼图片再输
     * - 码对了、但后面的统一认证没过 → 问题在密码，不在验证码
     * - 码对了、但网络/网关抖动 → 换张图重试即可
     */
    fun captchaFailHint(wrong: Boolean): String {
        if (wrong) return "验证码错误，请重新输入"
        val raw = auth.lastLoginFailure()
        when {
            // 必须排在"密码"之前：它的 message 里也含"密码"两个字
            raw.contains("PasswordChange") ->
                return "验证码已通过，但学校要求先修改统一认证密码"
            raw.contains("密码") || raw.contains("Invalid username", true) ->
                return "验证码已通过，但账号或密码错误，请检查后重新登录"
            raw.contains("CAS") || raw.contains("统一认证") || raw.contains("教务") ->
                return "验证码已通过，但统一身份认证未通过，请检查教务密码"
            raw.contains("超时", true) || raw.contains("timeout", true) ||
                raw.contains("Socket") -> return "网络超时，验证码已换新，请重试"
        }
        return "验证码未通过，已换成新图，请重新输入"
    }

    /** 提交验证码：复用上一次发图时的认证上下文，只补一次密码提交 */
    fun submitCaptcha() {
        val code = captchaInput.trim()
        if (code.isBlank() || captchaBusy) return
        val c = pendingCreds
        captchaBusy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                auth.loginViaOkHttp(
                    vpnUser = c?.get(0).orEmpty(),
                    vpnPass = c?.get(1).orEmpty(),
                    jwUser = c?.get(2).orEmpty(),
                    jwPass = c?.get(3).orEmpty(),
                    captcha = code
                )
            }
            captchaBusy = false
            if (r.isSuccess) {
                captchaInput = ""
                captchaHint = ""
                auth.clearCaptcha()
                afterSso()
                return@launch
            }
            val ch = auth.captcha.value
            if (ch != null) {
                // 又要求验证码：图片已经换成新的一张，清空输入让用户重输
                captchaInput = ""
                // v1.14.7：原因写进弹窗正文（Snackbar 会被 AlertDialog 盖住）
                captchaHint = captchaFailHint(ch.wrong)
            } else {
                captchaHint = ""
                auth.clearCaptcha()
                snackbar.showSnackbar(r.exceptionOrNull()?.message ?: "登录失败，请重试")
            }
        }
    }

    /**
     * 进入登录页时自动重试一次静默恢复。
     *
     * 启动恢复偶尔会因为"网络刚就绪/校园网还没连上"失败，这时用户看到登录页
     * 并不代表凭据失效。自动补一次，能救回绝大多数"明明存了密码还要输一遍"的场景。
     */
    var autoRetried by remember { mutableStateOf(false) }
    LaunchedEffect(authState) {
        // 主动退出登录后不要自动再登回来，否则"退出"就形同虚设
        if (!autoRetried && authState == AuthState.Unauthenticated &&
            canQuickLogin && !auth.hasLoggedOut()
        ) {
            autoRetried = true
            val ok = withContext(Dispatchers.IO) { auth.restoreSessionBlocking(force = true) }
            if (!ok) {
                val hint = when (auth.lastRestore.value) {
                    RestoreResult.BadCredentials -> "保存的密码已失效，请重新输入密码"
                    RestoreResult.PasswordChangeRequired -> "学校要求先修改统一身份认证密码"
                    else -> ""
                }
                if (hint.isNotBlank()) snackbar.showSnackbar(hint)
            }
        }
    }

    /** 一键快速登录：用本地加密凭据静默重登（对齐参考 app 的 QuickLogin） */
    fun quickLogin() {
        if (restoring) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) { auth.restoreSessionBlocking(force = true) }
            if (!ok) {
                snackbar.showSnackbar(
                    when (auth.lastRestore.value) {
                        RestoreResult.BadCredentials -> "登录状态已失效，请重新输入密码"
                        RestoreResult.PasswordChangeRequired -> "学校要求先修改统一认证密码后再登录"
                        else -> "网络异常，请检查校园网络后重试"
                    }
                )
            }
        }
    }

    fun startLogin() {
        val u = vpnUser.trim()
        val p = vpnPass
        val ju = if (sameAccount) u else jwUser.trim()
        val jp = if (sameAccount) p else jwPass
        if (u.isBlank() || p.isBlank()) {
            scope.launch { snackbar.showSnackbar("请输入 VPN 账号和密码") }
            return
        }
        if (ju.isBlank() || jp.isBlank()) {
            scope.launch { snackbar.showSnackbar("请输入教务系统账号和密码") }
            return
        }
        // 注意：这里只记录本次输入的快照，**不写盘**。
        // 写盘放在登录成功之后，避免一次输错密码就把原本可用的凭据覆盖掉
        //（那会导致之后每次开机静默恢复都失败，用户被迫反复手动登录）。
        pendingCreds = arrayOf(u, p, ju, jp)
        webError = ""

        /**
         * v1.14.6：先走结构化通道（OkHttp），再决定要不要开可见 WebView。
         *
         * 学校加验证码之后，WebView 里"自动填表 + 自动点登录"是走不通的（没人填码）。
         * OkHttp 这条路能把"需要验证码"这件事明确回报上来，再把图片给用户输。
         * 只有 OkHttp 走不下去（比如统一认证那边也出了验证码）才回退到可见 WebView，
         * 让用户在页面上自己完成。
         */
        scope.launch {
            val r = withContext(Dispatchers.IO) { auth.loginViaOkHttp(u, p, ju, jp) }
            if (r.isSuccess) {
                afterSso()
                return@launch
            }
            if (auth.captcha.value != null) {
                // 需要验证码：弹框等用户输入
                captchaInput = ""
                return@launch
            }
            val msg = r.exceptionOrNull()?.message.orEmpty()
            // 密码明确是错的：别拿同一份密码再去 WebView 里跑一遍，白等 90 秒
            if (msg.contains("账号或密码错误")) {
                snackbar.showSnackbar(msg)
                return@launch
            }
            // 其它情况（CAS 出验证码 / 门户改版 / 网络抖动）→ 回退到可见 WebView
            currentStep = LoginController.STEP_VPN
            loginStartFrom = LoginController.STEP_VPN
            webLoginActive = true
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // ---------- 登录表单 ----------
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(64.dp))

                // 品牌块：大圆角渐变方块。M3E 的做法是「一个实心块 + 图标」，
                // 比原来那种圆形浅底更像一枚印章，也更衬得住下面 30sp 的大标题。
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = 22.dp, topEnd = 30.dp,
                                bottomStart = 22.dp, bottomEnd = 22.dp
                            )
                        )
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.School, null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "安财校园通",
                    fontSize = 30.sp,
                    fontWeight = FontWeight(800),
                    letterSpacing = (-0.8).sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "课表 · 选课 · 成绩 · 一卡通",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(26.dp))

                // 表单：整块卡片包住，输入框改成「填充式」，
                // 描边式在深色模式下边框几乎看不见，用户分不清哪里能点。
                ExpressiveCard(padding = PaddingValues(16.dp)) {
                    LoginField(
                        value = vpnUser,
                        onChange = { vpnUser = it },
                        label = "VPN 账号（学号）",
                        icon = Icons.Filled.Person,
                        imeAction = ImeAction.Next
                    )
                    Spacer(Modifier.height(10.dp))
                    LoginField(
                        value = vpnPass,
                        onChange = { vpnPass = it },
                        label = "VPN 密码",
                        icon = Icons.Filled.Lock,
                        secret = true,
                        showToggle = true,
                        shown = showPass,
                        onToggle = { showPass = !showPass },
                        imeAction = ImeAction.Done,
                        onDone = { startLogin() }
                    )

                    AnimatedVisibility(visible = !sameAccount) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            LoginField(
                                value = jwUser,
                                onChange = { jwUser = it },
                                label = "教务系统账号",
                                icon = Icons.Filled.Person,
                                imeAction = ImeAction.Next
                            )
                            Spacer(Modifier.height(10.dp))
                            LoginField(
                                value = jwPass,
                                onChange = { jwPass = it },
                                label = "教务系统密码",
                                icon = Icons.Filled.Lock,
                                secret = true,
                                shown = showPass,
                                imeAction = ImeAction.Done,
                                onDone = { startLogin() }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sameAccount, onCheckedChange = { sameAccount = it })
                        Text(
                            "教务系统使用相同账号",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = rememberPass, onCheckedChange = { rememberPass = it })
                        Text(
                            "记住密码",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // 快速登录：本地有加密凭据时免去重复输入
                if (canQuickLogin) {
                    FilledTonalButton(
                        onClick = { quickLogin() },
                        enabled = !restoring,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        if (restoring) {
                            GridPulseDots(boxSize = 18.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("正在恢复登录…", fontSize = 15.sp)
                        } else {
                            Icon(
                                Icons.Filled.Bolt, contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("快速登录", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Button(
                    onClick = { startLogin() },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text("登 录", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "登录一次即可长期保持：会话过期会在后台自动重新登录\n账号密码加密保存在本机，不会上传到任何第三方",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(28.dp))
            }

            // ---------- WebView 登录覆盖层 ----------
            AnimatedVisibility(visible = webLoginActive) {
                WebLoginOverlay(
                    vpnUser = vpnUser.trim(),
                    vpnPass = vpnPass,
                    jwUser = if (sameAccount) vpnUser.trim() else jwUser.trim(),
                    jwPass = if (sameAccount) vpnPass else jwPass,
                    currentStep = currentStep,
                    startFrom = loginStartFrom,
                    onStepChange = { currentStep = it },
                    onSuccess = {
                        webLoginActive = false
                        // 登录成功才提交凭据：此后启动走静默恢复、运行期走心跳与掉线自愈
                        pendingCreds?.let { c ->
                            auth.commitLogin(
                                vpnUser = c[0],
                                vpnPass = c[1],
                                jwUser = c[2],
                                jwPass = c[3],
                                remember = rememberPass,
                                dektToken = auth.dektToken()
                            )
                        }
                        onLoggedIn()
                    },
                    onError = { msg ->
                        webError = msg
                        webLoginActive = false
                        scope.launch { snackbar.showSnackbar(msg) }
                    },
                    onCancel = { webLoginActive = false }
                )
            }
        }

        // ---------- 登录验证码 ----------
        // 学校给 VPN 门户加了图形验证码（v1.14.6）：结构化通道把图片交到这里，
        // 用户输一次就完成 VPN 登录，比在网页里自己点更省事。
        val challenge = captcha
        if (challenge != null) {
            LoginCaptchaDialog(
                challenge = challenge,
                hint = captchaHint,
                input = captchaInput,
                busy = captchaBusy,
                onInput = { captchaInput = it },
                onSubmit = { submitCaptcha() },
                onRefresh = {
                    captchaInput = ""
                    captchaHint = ""
                    scope.launch {
                        val c = pendingCreds
                        withContext(Dispatchers.IO) {
                            auth.loginViaOkHttp(
                                vpnUser = c?.get(0).orEmpty(),
                                vpnPass = c?.get(1).orEmpty(),
                                jwUser = c?.get(2).orEmpty(),
                                jwPass = c?.get(3).orEmpty(),
                                captcha = ""
                            )
                        }
                    }
                },
                onDismiss = {
                    if (!captchaBusy) {
                        auth.clearCaptcha()
                        captchaInput = ""
                        captchaHint = ""
                    }
                }
            )
        }
    }
}

/** 登录验证码对话框：显示图片、可换一张、提交后复用同一次认证上下文 */
@Composable
private fun LoginCaptchaDialog(
    challenge: CaptchaChallenge,
    hint: String,
    input: String,
    busy: Boolean,
    onInput: (String) -> Unit,
    onSubmit: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val bitmap = remember(challenge) {
        runCatching {
            if (challenge.image.isEmpty()) null
            else BitmapFactory.decodeByteArray(challenge.image, 0, challenge.image.size)
        }.getOrNull()
    }

    // 具体原因优先（"验证码已通过，但账号密码错误"这种），其次是默认引导语
    val tip = hint.ifBlank {
        if (challenge.wrong) "验证码不正确，已换了一张，请重新输入"
        else "学校 VPN 门户要求输入图形验证码"
    }
    val isError = hint.isNotBlank() || challenge.wrong

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("输入登录验证码") },
        text = {
            Column {
                Text(
                    tip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "验证码",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .height(48.dp)
                                    .width(150.dp)
                                    .padding(4.dp)
                            )
                        } else {
                            Box(
                                Modifier.height(48.dp).width(150.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("图片加载失败", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = onRefresh, enabled = !busy) { Text("换一张") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 8) onInput(it) },
                    label = { Text("验证码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = !busy && input.isNotBlank()) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebLoginOverlay(
    vpnUser: String,
    vpnPass: String,
    jwUser: String,
    jwPass: String,
    currentStep: Int,
    startFrom: Int,
    onStepChange: (Int) -> Unit,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val auth = (context.applicationContext as CampusApp).authManager
    val scope = rememberCoroutineScope()
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // 顶栏
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
            }
            Text("正在登录", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(8.dp))

        // 步骤进度
        STEPS.forEachIndexed { idx, (name, _) ->
            val done = idx < currentStep
            val active = idx == currentStep
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 3.dp)
            ) {
                Box(
                    modifier = Modifier.size(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (done) {
                        Icon(
                            Icons.Filled.Check,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (active) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            Icons.Filled.Lock,
                            null,
                            tint = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    STEPS[idx].first + if (active) " · ${STEPS[idx].second}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        done -> MaterialTheme.colorScheme.primary
                        active -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.outline
                    },
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = (currentStep + 1f) / STEPS.size,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        // WebView（登录页面）
        Card(
            shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 13; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        webViewClient = WebViewClient()
                        webViewRef.value = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    // 启动登录状态机（等待 WebView 就绪，仅一次）
    androidx.compose.runtime.LaunchedEffect(Unit) {
        var wv = webViewRef.value
        var waited = 0
        while (wv == null && waited < 100) {
            kotlinx.coroutines.delay(50)
            wv = webViewRef.value
            waited++
        }
        val webView = wv ?: run {
            onError("登录组件初始化失败，请重试")
            return@LaunchedEffect
        }
        LoginController(
            authManager = auth,
            onStep = { step, _ -> onStepChange(step) },
            onSuccess = { onSuccess() },
            onError = { onError(it) }
        ).run(webView, vpnUser, vpnPass, jwUser, jwPass, startFrom)
    }
}

/**
 * 登录输入框：填充式（不是描边式）。
 *
 * 描边式在深色模式下边框和底色几乎同色，用户看不出「这里能输入」；
 * 填充式用 surfaceContainerHigh 一块底色，边界靠明度差拉出来，深浅色都清楚。
 */
@Composable
private fun LoginField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    showToggle: Boolean = false,
    shown: Boolean = false,
    onToggle: () -> Unit = {},
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        leadingIcon = {
            Icon(icon, null, modifier = Modifier.size(19.dp))
        },
        trailingIcon = {
            if (showToggle) {
                IconButton(onClick = onToggle) {
                    Icon(
                        if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        null,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        },
        visualTransformation =
            if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = RoundedCornerShape(20.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        modifier = modifier.fillMaxWidth()
    )
}
