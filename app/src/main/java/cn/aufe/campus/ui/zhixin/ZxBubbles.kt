package cn.aufe.campus.ui.zhixin

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.zx.ZxMd
import cn.aufe.campus.zx.ZxMdBlock
import cn.aufe.campus.zx.ZxMsg

/**
 * 消息气泡（v1.16.0）。
 *
 * 视觉沿用校园通现有的层级语言：**不用阴影，靠色阶分层**。
 * 用户消息是主色实心、左下角切平；AI 消息是浅底 + 1dp 描边、左上角切平，
 * 切线指向各自的头像 —— 这是聊天界面里"话是谁说的"最省事的视觉线索。
 */
@Composable
fun ZxUserBubble(msg: ZxMsg) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 56.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        ) {
            // 用户自己的提问也允许长按选中 —— 想复述问题重发时不用重新敲一遍
            SelectionContainer {
                Text(
                    text = msg.text,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)
                )
            }
        }
    }
}

/**
 * AI 气泡：头像 + 可选状态行 + 正文（Markdown 块）+ 错误行。
 *
 * [streaming] 为真时正文末尾挂一个闪烁光标，让"正在输出"这件事有实感 ——
 * 服务端逐字下发，没有光标的话会像卡住了。
 */
@Composable
fun ZxAiBubble(
    msg: ZxMsg,
    streaming: Boolean,
    status: String?,
    onLongPress: () -> Unit,
    onRetry: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 28.dp, top = 4.dp, bottom = 4.dp)
    ) {
        // 头像：主色渐变太抢眼，这里用浅色容器 + 主色字形，和"卡片"语言一致
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(28.dp)
                .background(scheme.primaryContainer, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(Modifier.width(9.dp))

        Column(modifier = Modifier.widthIn(max = 520.dp)) {
            if (!status.isNullOrBlank() && streaming) {
                Surface(
                    color = scheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .background(scheme.primary, CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = status,
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (msg.text.isNotBlank()) {
                Surface(
                    color = scheme.surface,
                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f))
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        // v1.17.0：回答文字支持自由长按选中复制。
                        // 之前只有底下一个"复制"按钮，想摘两句原文只能整段复制再删。
                        SelectionContainer {
                            ZxRichText(
                                text = msg.text,
                                showCursor = streaming
                            )
                        }
                    }
                }
            } else if (streaming && status.isNullOrBlank()) {
                // 还没收到第一个字：一条淡一点的"正在思考"，避免空白
                Text(
                    text = "正在思考…",
                    fontSize = 14.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            if (!msg.error.isNullOrBlank()) {
                // 错误行本身就是重试入口：出问题时用户唯一的念头是"再来一次"，
                // 不该让他回去重新敲一遍问题。
                Surface(
                    color = scheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    onClick = onRetry,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                        Text(
                            text = msg.error,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = scheme.onErrorContainer
                        )
                        Text(
                            text = "点此重试",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            if (!streaming && msg.text.isNotBlank()) {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ZxMiniAction("复制", Icons.Rounded.ContentCopy, onLongPress)
                }
            }
        }
    }
}

@Composable
private fun ZxMiniAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Icon(icon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
        }
    }
}

/**
 * Markdown 正文：普通段落用 Text，代码块拆成独立圆角卡片。
 *
 * 代码块单独画而不是塞进 AnnotatedString 的背景色里 —— 后者没法做内边距，
 * 代码会贴着色块边缘，看起来像脏了一角。
 */
@Composable
fun ZxRichText(
    text: String,
    showCursor: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val blocks = androidx.compose.runtime.remember(text, scheme) { ZxMd.blocks(text, scheme) }
    val uriHandler = LocalUriHandler.current

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is ZxMdBlock.Rich -> {
                    val isLast = index == blocks.lastIndex
                    // 布局结果要留着：点击时靠它把坐标换算成字符偏移，才知道点的是哪条链接
                    var layout by remember(block) { mutableStateOf<TextLayoutResult?>(null) }
                    val annotated = if (isLast && showCursor) {
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(block.text)
                            withStyle(androidx.compose.ui.text.SpanStyle(color = scheme.primary)) {
                                append(" ▍")
                            }
                        }
                    } else {
                        block.text
                    }
                    Text(
                        text = annotated,
                        style = ZxMd.bodyStyle(scheme),
                        onTextLayout = { layout = it },
                        modifier = Modifier.pointerInput(block) {
                            detectTapGestures { pos ->
                                val l = layout ?: return@detectTapGestures
                                val offset = runCatching { l.getOffsetForPosition(pos) }
                                    .getOrDefault(-1)
                                val link = block.links.firstOrNull {
                                    offset >= it.start && offset < it.end
                                } ?: return@detectTapGestures
                                // 链接打不开（没有浏览器 / 地址畸形）时静默失败，
                                // 总比抛异常把整屏聊天崩掉好
                                runCatching { uriHandler.openUri(link.url) }
                            }
                        }
                    )
                }

                is ZxMdBlock.Code -> {
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            scheme.outlineVariant.copy(alpha = 0.6f)
                        )
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            if (block.lang.isNotBlank()) {
                                Text(
                                    text = block.lang,
                                    fontSize = 10.5.sp,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 12.dp, top = 8.dp)
                                )
                            }
                            Text(
                                text = block.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                color = scheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 欢迎页的一条建议问题 */
@Composable
fun ZxSuggestChip(text: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        onClick = onClick
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = scheme.onPrimaryContainer,
            lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
        )
    }
}

/** 空态提示（连接失败时铺在欢迎页顶部） */
@Composable
fun ZxHintRow(
    text: String,
    tone: ZxHintTone,
    onClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when (tone) {
        ZxHintTone.Error -> scheme.errorContainer
        ZxHintTone.Info -> scheme.secondaryContainer
    }
    val fg = when (tone) {
        ZxHintTone.Error -> scheme.onErrorContainer
        ZxHintTone.Info -> scheme.onSecondaryContainer
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        onClick = { onClick?.invoke() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Text(
                text = text,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = fg,
                modifier = Modifier.weight(1f)
            )
            if (onClick != null) {
                Text("重试", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = fg)
            }
        }
    }
}

enum class ZxHintTone { Error, Info }

/** 居中占位文案 */
@Composable
fun ZxCenterNote(text: String, height: Int = 200) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

/** 供 Column 内部用的小间距常量，避免每处各写一个 dp */
val ZxGap = PaddingValues(bottom = 10.dp)
