package cn.aufe.campus.ujing.ui.scan

import android.Manifest
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.aufe.campus.ujing.ui.common.emilTap
import cn.aufe.campus.ujing.ui.theme.BrandGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 全 App 唯一的扫码页。
 *
 * 界面是「暗玻璃取景框」：背景压暗、留一个圆角取景洞、品牌绿四角 + 一条上下走的扫描线，
 * 取景洞下面写提示，底部手电筒 / 相册两枚圆形按钮。
 *
 * 识别用 CameraX + ZXing Core（不联网、不依赖 Play 服务在线能力），
 * 不走第三方扫码 Activity —— 这样座位签到和 U净 设备码的扫码页都是同一个，
 * 配色、圆角、动效跟 App 其余部分一致。
 */
class ScannerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TITLE = "scan_title"
        const val EXTRA_HINT = "scan_hint"
        const val EXTRA_SUB = "scan_sub"
        const val EXTRA_RESULT = "scan_result"
    }

    /** 结果只交付一次：一帧里可能连出好几个码 */
    private val delivered = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 锁竖屏：部分 ROM 会按物理方向起横屏，取景框横过来就废了
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        val title = intent.getStringExtra(EXTRA_TITLE) ?: "扫码"
        val hint = intent.getStringExtra(EXTRA_HINT) ?: "把二维码放进取景框"
        val sub = intent.getStringExtra(EXTRA_SUB).orEmpty()

        setContent {
            ScannerScreen(
                title = title,
                hint = hint,
                subHint = sub,
                onBack = { if (!isFinishing) finish() },
                onDecoded = { raw ->
                    if (delivered.compareAndSet(false, true)) {
                        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_RESULT, raw))
                        finish()
                    }
                },
            )
        }
    }
}

/** 调用侧统一用这个，别再各处 new ScanOptions */
class ScanContract : ActivityResultContract<ScanContract.Request, String?>() {

    data class Request(
        val title: String = "扫码",
        val hint: String = "把二维码放进取景框",
        val subHint: String = "",
    )

    override fun createIntent(context: Context, input: Request): Intent =
        Intent(context, ScannerActivity::class.java)
            .putExtra(ScannerActivity.EXTRA_TITLE, input.title)
            .putExtra(ScannerActivity.EXTRA_HINT, input.hint)
            .putExtra(ScannerActivity.EXTRA_SUB, input.subHint)

    override fun parseResult(resultCode: Int, intent: Intent?): String? =
        if (resultCode == Activity.RESULT_OK) {
            intent?.getStringExtra(ScannerActivity.EXTRA_RESULT)
        } else {
            null
        }
}

@Composable
private fun ScannerScreen(
    title: String,
    hint: String,
    subHint: String,
    onBack: () -> Unit,
    onDecoded: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var asked by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted && !asked) {
            asked = true
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scope = rememberCoroutineScope()
    var camera by remember { mutableStateOf<Camera?>(null) }
    var hasFlash by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableStateOf(1f) }
    var providerRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(granted, lifecycleOwner) {
        if (!granted) return@LaunchedEffect
        val provider = runCatching { ctx.cameraProvider() }.getOrNull() ?: return@LaunchedEffect
        providerRef = provider
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val decoder = QrDecoder()
        var nextFrame = 0L
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(analysisExecutor) { proxy ->
            try {
                // 单线程复用亮度缓冲区，每秒最多分析 8 帧，预览不降帧。
                val now = SystemClock.elapsedRealtime()
                if (now < nextFrame) return@setAnalyzer
                nextFrame = now + 125L
                val y = proxy.planes.firstOrNull() ?: return@setAnalyzer
                val value = decoder.frame(y.buffer, proxy.width, proxy.height, y.rowStride, y.pixelStride)
                if (value != null) scope.launch { onDecoded(value) }
            } finally {
                proxy.close()
            }
        }
        runCatching {
            provider.unbindAll()
            val cam = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis,
            )
            camera = cam
            hasFlash = cam.cameraInfo.hasFlashUnit()
            zoomRatio = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { providerRef?.unbindAll() }
            runCatching { analysisExecutor.shutdown() }
        }
    }

    // 相册里的码：截图、别人发来的图也能扫
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    ctx.decodePhoto(uri)
                } catch (_: Exception) {
                    null // 相册可在选中后撤回权限，或返回损坏的图片。
                }
            }
            if (text != null) onDecoded(text)
            else Toast.makeText(ctx, "未识别到二维码，请换张图片重试", Toast.LENGTH_SHORT).show()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    // 双指捏合变焦：码贴得远 / 字太小时能直接拉近，不用把手机怼上去
                    .pointerInput(camera) {
                        detectTransformGestures { _, _, scale, _ ->
                            val cam = camera ?: return@detectTransformGestures
                            val st = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                            val next = (zoomRatio * scale).coerceIn(st.minZoomRatio, st.maxZoomRatio)
                            zoomRatio = next
                            runCatching { cam.cameraControl.setZoomRatio(next) }
                        }
                    },
            )
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val holeSide: Dp = (maxWidth - 124.dp).coerceAtMost(330.dp)
            val holeTop: Dp = maxHeight * 0.30f

            val line = rememberInfiniteTransition(label = "scan")
            val t by line.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2800, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "line",
            )

            Canvas(Modifier.fillMaxSize()) {
                val side = holeSide.toPx()
                val left = (size.width - side) / 2f
                val top = holeTop.toPx()
                val hole = Rect(left, top, left + side, top + side)
                val radius = 28.dp.toPx()

                // 压暗：EvenOdd 一次画完，取景洞里是透出来的画面
                val mask = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addRoundRect(RoundRect(hole, CornerRadius(radius)))
                }
                drawPath(mask, Color.Black.copy(alpha = 0.66f))

                // 四角：只画角，不画整框
                val ln = 38.dp.toPx()
                val sw = 5.dp.toPx()
                val pad = 2.dp.toPx()
                val corners = listOf(
                    Offset(hole.left + pad, hole.top + pad) to (1f to 1f),
                    Offset(hole.right - pad, hole.top + pad) to (-1f to 1f),
                    Offset(hole.left + pad, hole.bottom - pad) to (1f to -1f),
                    Offset(hole.right - pad, hole.bottom - pad) to (-1f to -1f),
                )
                corners.forEach { (p, dir) ->
                    val (dx, dy) = dir
                    drawLine(BrandGreen, p, Offset(p.x + dx * ln, p.y), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(BrandGreen, p, Offset(p.x, p.y + dy * ln), strokeWidth = sw, cap = StrokeCap.Round)
                }

                // 扫描线：一条 1.5dp 的细线，两头渐隐，下面一层很淡的柔光。
                // 之前是一条 28dp 高的渐变带，粗、糊、抢视线。
                val inset = 12.dp.toPx()
                val y = hole.top + inset + t * (hole.height - inset * 2)
                val lw = 1.5.dp.toPx()
                val glow = 5.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.5f to BrandGreen.copy(alpha = 0.20f),
                        1f to Color.Transparent,
                        startY = y - glow,
                        endY = y + glow,
                    ),
                    topLeft = Offset(hole.left + inset, y - glow),
                    size = Size(hole.width - inset * 2, glow * 2),
                )
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.14f to BrandGreen.copy(alpha = 0.30f),
                        0.5f to BrandGreen,
                        0.86f to BrandGreen.copy(alpha = 0.30f),
                        1f to Color.Transparent,
                    ),
                    topLeft = Offset(hole.left + inset, y - lw / 2f),
                    size = Size(hole.width - inset * 2, lw),
                )
            }

            // 顶部：返回 + 标题
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .emilTap(onTap = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CdsIcons.ArrowBack, "返回", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(CdsSpace.md))
                Text(title, fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold, color = Color.White)
            }

            // 取景洞下面的提示
            Column(
                Modifier.fillMaxWidth().padding(top = holeTop + holeSide + CdsSpace.xxl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(hint, fontSize = CdsType.title, color = Color.White.copy(alpha = 0.94f))
                if (subHint.isNotBlank()) {
                    Spacer(Modifier.height(CdsSpace.xs))
                    Text(subHint, fontSize = CdsType.bodySm, color = Color.White.copy(alpha = 0.55f))
                }
            }

            // 底部：手电筒 + 相册
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = CdsSpace.huge),
                horizontalArrangement = Arrangement.spacedBy(56.dp),
            ) {
                ScanRoundButton(
                    label = if (torchOn) "关灯" else "开灯",
                    enabled = hasFlash,
                ) {
                    val cam = camera ?: return@ScanRoundButton
                    torchOn = !torchOn
                    runCatching { cam.cameraControl.enableTorch(torchOn) }
                }
                ScanRoundButton(label = "相册") { pickImage.launch("image/*") }
            }
        }

        if (!granted) {
            PermissionCard(
                onGrant = { permLauncher.launch(Manifest.permission.CAMERA) },
                onBack = onBack,
            )
        }
    }
}

@Composable
private fun PermissionCard(onGrant: () -> Unit, onBack: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(horizontal = CdsSpace.xxl)
                .clip(RoundedCornerShape(CdsRadius.composer))
                .background(cn.aufe.campus.ujing.ui.theme.TintNeutral)
                .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("需要相机权限才能扫码", fontSize = CdsType.title, color = Color.White)
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                "第一次拒绝之后，也可以在系统设置里重新打开",
                fontSize = CdsType.bodySm,
                color = Color.White.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(CdsSpace.lg))
            Box(
                Modifier
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(BrandGreen)
                    .emilTap(onTap = onGrant)
                    .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
            ) {
                Text("去授权", fontSize = CdsType.body, color = Color.White)
            }
            Spacer(Modifier.height(CdsSpace.sm))
            Box(
                Modifier
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .background(Color.White.copy(alpha = 0.10f))
                    .emilTap(onTap = onBack)
                    .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
            ) {
                Text("返回", fontSize = CdsType.body, color = Color.White)
            }
        }
    }
}

@Composable
private fun ScanRoundButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (enabled) 0.14f else 0.06f))
                .emilTap(enabled = enabled, onTap = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (label) {
                    "相册" -> CdsIcons.PhotoLibrary
                    "关灯" -> CdsIcons.FlashOn
                    else -> CdsIcons.FlashOff
                },
                label,
                tint = Color.White.copy(alpha = if (enabled) 0.95f else 0.35f),
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            label,
            fontSize = CdsType.caption,
            color = Color.White.copy(alpha = if (enabled) 0.72f else 0.3f),
        )
    }
}

/** 先读尺寸再采样，避免把原尺寸大图和像素数组一起留在内存。 */
private fun Context.decodePhoto(uri: Uri): String? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = QrDecoder.sampleSize(options.outWidth, options.outHeight)
    val bitmap = contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    val width = bitmap.width
    val height = bitmap.height
    val pixels = try {
        IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
    } finally {
        bitmap.recycle()
    }
    return QrDecoder().photo(pixels, width, height)
}

/** ProcessCameraProvider 的 Future → 挂起函数 */
private suspend fun Context.cameraProvider(): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWithException(it) }
            },
            ContextCompat.getMainExecutor(this),
        )
    }
