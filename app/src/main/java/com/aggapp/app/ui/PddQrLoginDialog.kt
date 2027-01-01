package com.aggapp.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.schedule.rachelding.ui.common.CdsSheetHandle
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonSize
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsField
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 拼多多扫码登录弹窗（2026-09-29 去短信登录，扫码不踢 App 下线）：
 * - 展示 AUTH_LOGIN 二维码（VM 3s 轮询，过期自动重刷），「保存到相册」→ 拼多多 App 扫一扫相册识别；
 * - 扫码确认后若触发 54002 二次验证：Text(短信码) 原生输码框直调协议（不展示官方页）；
 * - 其他验证类型由 VM 转 WebView 官方验证页（pddVerifyUrl），本弹窗自动关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PddQrLoginDialog(
    state: com.aggapp.app.ui.MineUiState,
    onVerifySms: (String) -> Unit,
    onAnswerQuiz: (List<String>) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var smsCode by remember { mutableStateOf("") }

    // 二维码内容 → Bitmap（zxing core，与身份码条码渲染同库）
    val qrBitmap: Bitmap? = remember(state.pddQrContent) {
        state.pddQrContent?.let { content ->
            try {
                val size = 560
                val matrix = QRCodeWriter().encode(
                    content, BarcodeFormat.QR_CODE, size, size,
                    mapOf(EncodeHintType.MARGIN to 2),
                )
                Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { bmp ->
                    for (x in 0 until size) for (y in 0 until size) {
                        bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CdsSurface.s2,
        shape = RoundedCornerShape(topStart = CdsRadius.xxl, topEnd = CdsRadius.xxl),
        dragHandle = { CdsSheetHandle() },
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg).padding(bottom = CdsSpace.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "拼多多 · 扫码登录",
                    fontSize = CdsType.titleLg,
                    fontWeight = FontWeight.SemiBold,
                    color = CdsText.primary,
                )
                CdsButton(
                    text = "关闭",
                    onClick = onDismiss,
                    size = CdsButtonSize.SM,
                    variant = CdsButtonVariant.Ghost,
                )
            }
            Text(
                state.pddQrHint ?: "",
                fontSize = CdsType.bodySm,
                color = CdsText.secondary,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(CdsSpace.md))
            // 进入二次验证（短信/答题）后不再显示登录二维码，聚焦验证操作
            if (!state.pddSmsVerifySent && state.pddQuiz == null) {
                qrBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "登录二维码",
                        modifier = Modifier.size(240.dp).background(androidx.compose.ui.graphics.Color.White),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.height(CdsSpace.md))
                    CdsButton(
                        text = "保存到相册",
                        onClick = {
                            scope.launch {
                                val ok = saveQrToGallery(context, bmp)
                                Toast.makeText(
                                    context,
                                    if (ok) "已保存到相册，请打开拼多多 App 扫一扫 → 相册选择本图并确认登录"
                                    else "保存到相册失败",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                    )
                } ?: run {
                    Text("正在生成二维码…", fontSize = CdsType.body, color = CdsText.secondary)
                }
            }

            // 二次验证为短信码：原生输码（协议直调，不展示官方页面）
            if (state.pddSmsVerifySent) {
                Spacer(Modifier.height(CdsSpace.lg))
                CdsField(
                    value = smsCode,
                    onValueChange = { smsCode = it.take(6) },
                    placeholder = "短信验证码",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(CdsSpace.sm))
                CdsButton(
                    text = "验证并登录",
                    onClick = { onVerifySms(smsCode) },
                    enabled = smsCode.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // type=101 知识验证：原生选择题（challenge_captcha/challenge_verify，2026-10-21 实测协议）
            state.pddQuiz?.let { q ->
                val multi = q.correctAnswerCnt > 1
                var single by remember(q.questionId) { mutableStateOf<String?>(null) }
                var multiSet by remember(q.questionId) { mutableStateOf(setOf<String>()) }
                Spacer(Modifier.height(CdsSpace.lg))
                Text(
                    q.desc.ifBlank { "请选择正确答案" } + if (multi) "（需选 ${q.correctAnswerCnt} 项）" else "（单选）",
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.SemiBold,
                    color = CdsText.primary,
                )
                if (state.pddQuizMsg != null) {
                    Spacer(Modifier.height(CdsSpace.xs))
                    Text(state.pddQuizMsg, color = CdsRole.danger, fontSize = CdsType.bodySm)
                }
                Spacer(Modifier.height(CdsSpace.sm))
                val selected: List<String> = if (multi) multiSet.toList() else listOfNotNull(single)
                val canSubmit = selected.isNotEmpty() && (!multi || selected.size == q.correctAnswerCnt) && !state.busy
                val allImages = q.options.values.all { it.startsWith("http") }
                if (allImages) {
                    // 图片选项：3 列网格排布（9 宫格），点击整格切换选中，右上角打勾角标
                    val cols = 3
                    val rows = q.options.entries.chunked(cols)
                    for (row in rows) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                            for (entry in row) {
                                val key = entry.key
                                val url = entry.value
                                val checked = if (multi) key in multiSet else single == key
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(CdsRadius.lg))
                                        .border(
                                            width = if (checked) 2.dp else 0.5.dp,
                                            color = if (checked) CdsBrand.fill else CdsBorder.normal,
                                            shape = RoundedCornerShape(CdsRadius.lg),
                                        )
                                        .clickable {
                                            if (multi) {
                                                multiSet = if (key in multiSet) multiSet - key
                                                else if (multiSet.size < q.correctAnswerCnt) multiSet + key else multiSet
                                            } else single = key
                                        },
                                ) {
                                    coil.compose.AsyncImage(
                                        model = url,
                                        contentDescription = "选项图片",
                                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                        contentScale = ContentScale.Crop,
                                    )
                                    if (checked) {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(CdsSpace.xs)
                                                .size(20.dp)
                                                .background(CdsBrand.fill, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("✓", color = CdsBrand.onFill, fontSize = CdsType.caption)
                                        }
                                    }
                                }
                            }
                            // 补齐空位保持网格对齐
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Spacer(Modifier.height(CdsSpace.xs))
                    }
                } else {
                    for ((key, text) in q.options) {
                        val checked = if (multi) key in multiSet else single == key
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .clickable {
                                    if (multi) {
                                        multiSet = if (key in multiSet) multiSet - key
                                        else if (multiSet.size < q.correctAnswerCnt) multiSet + key else multiSet
                                    } else single = key
                                }
                                .padding(vertical = CdsSpace.sm, horizontal = CdsSpace.xs),
                        ) {
                            if (multi) {
                                androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null)
                            } else {
                                RadioButton(selected = checked, onClick = null)
                            }
                            Spacer(Modifier.width(CdsSpace.sm))
                            if (text.startsWith("http")) {
                                coil.compose.AsyncImage(
                                    model = text,
                                    contentDescription = "选项图片",
                                    modifier = Modifier.fillMaxWidth().height(96.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                Text(text, fontSize = CdsType.body, color = CdsText.primary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(CdsSpace.sm))
                CdsButton(
                    text = if (state.busy) "提交中…" else if (multi) "提交答案（${selected.size}/${q.correctAnswerCnt}）" else "提交答案",
                    onClick = { onAnswerQuiz(selected) },
                    enabled = canSubmit,
                    loading = state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 二维码存入系统相册（MediaStore Pictures），成功返回 true */
private suspend fun saveQrToGallery(context: android.content.Context, bmp: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val name = "pdd_login_qr_${System.currentTimeMillis()}.png"
            MediaStore.Images.Media.insertImage(
                context.contentResolver, bmp, name, "拼多多登录二维码",
            ) != null
        } catch (_: Exception) {
            false
        }
    }
