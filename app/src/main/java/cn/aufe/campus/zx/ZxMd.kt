package cn.aufe.campus.zx

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/** 一段可点击链接在 [ZxMdBlock.Rich.text] 里的字符区间 */
data class ZxLink(val start: Int, val end: Int, val url: String)

/** 一个渲染单元：普通富文本段落，或一个独立成块的代码 */
sealed interface ZxMdBlock {
    data class Rich(
        val text: AnnotatedString,
        val links: List<ZxLink> = emptyList()
    ) : ZxMdBlock

    data class Code(val lang: String, val code: String) : ZxMdBlock
}

/**
 * 轻量 Markdown 渲染（v1.16.0）。
 *
 * 目标不是做完整解析器，而是把大模型回答里**真会出现**的那几种语法变得可读：
 * 标题、列表、引用、分隔线、代码块、粗体、斜体、行内代码、链接。
 *
 * 为什么不直接复用独立版的 Spannable 实现：那边是 View 体系（`SpannableString` +
 * `TextView`），校园通整屏是 Compose。硬塞 `AndroidView` 会让气泡宽度测量失真、
 * 文字选中与滚动也不受控。这里输出 `AnnotatedString`，代码块则拆成独立块，
 * 由 UI 用圆角卡片画，跟校园通的卡片风格对得上。
 */
object ZxMd {

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val BULLET = Regex("^\\s*([-*+•])\\s+(.*)$")
    private val ORDERED = Regex("^\\s*(\\d{1,2})[.)]\\s+(.*)$")
    private val DIVIDER = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val TABLE_ROW = Regex("^\\s*\\|.*\\|\\s*$")
    private val TABLE_SEP = Regex("^\\s*\\|[\\s:|-]+\\|\\s*$")

    /**
     * 行内标记。顺序有意义：行内代码优先（里面的星号不该被当成粗体），
     * 其次是粗体、删除线、链接，最后才是单星号/单下划线斜体。
     */
    private val INLINE = Regex(
        "(?<code>`[^`\\n]+`)" +
            "|(?<bold>\\*\\*[^*\\n]+\\*\\*)" +
            "|(?<bold2>__[^_\\n]+__)" +
            "|(?<strike>~~[^~\\n]+~~)" +
            "|(?<link>\\[[^\\]\\n]+\\]\\([^)\\n]+\\))" +
            "|(?<italic>\\*[^*\\n]+\\*)" +
            "|(?<italic2>_[^_\\n]+_)"
    )

    fun blocks(src: String, scheme: ColorScheme): List<ZxMdBlock> {
        if (src.isBlank()) return emptyList()
        val out = mutableListOf<ZxMdBlock>()
        val buf = StringBuilder()

        fun flushText() {
            if (buf.isEmpty()) return
            val text = buf.toString().trimEnd('\n')
            buf.setLength(0)
            if (text.isNotBlank()) out.add(decorate(text, scheme))
        }

        val lines = src.replace("\r\n", "\n").split("\n")
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trimEnd()

            // 代码块：整段交给 UI 画卡片，不再参与行内解析
            if (line.trimStart().startsWith("```")) {
                flushText()
                val lang = line.trim().removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                if (i < lines.size) i++
                out.add(ZxMdBlock.Code(lang, code.toString()))
                continue
            }

            when {
                HEADING.matches(line) -> {
                    flushText()
                    val m = HEADING.find(line)!!
                    val level = m.groupValues[1].length
                    out.add(decorate(m.groupValues[2], scheme, headingLevel = level))
                }

                DIVIDER.matches(line) -> {
                    flushText()
                    out.add(
                        ZxMdBlock.Rich(
                            AnnotatedString("· · · · · · · ·")
                        )
                    )
                }

                TABLE_SEP.matches(line) -> Unit // 表格分隔行不显示

                TABLE_ROW.matches(line) -> {
                    // 表格退化成对齐文本：Compose 里画真表格收益远小于成本，
                    // 而大模型表格两列居多，转成空格分隔读起来并不差
                    val cells = line.trim().trim('|').split("|").map { it.trim() }
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(cells.joinToString("   "))
                    i++
                    continue
                }

                BULLET.matches(line) -> {
                    if (buf.isNotEmpty()) buf.append('\n')
                    val m = BULLET.find(line)!!
                    buf.append("•  ").append(m.groupValues[2])
                    i++
                    continue
                }

                ORDERED.matches(line) -> {
                    if (buf.isNotEmpty()) buf.append('\n')
                    val m = ORDERED.find(line)!!
                    buf.append(m.groupValues[1]).append(".  ").append(m.groupValues[2])
                    i++
                    continue
                }

                line.trimStart().startsWith(">") -> {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append("│ ").append(line.trimStart().removePrefix(">").trimStart())
                    i++
                    continue
                }

                else -> {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(line)
                }
            }
            i++
        }
        flushText()
        return out
    }

    /** 把一段纯 Markdown 文本转成带样式的 AnnotatedString（含行级样式） */
    private fun decorate(
        src: String,
        scheme: ColorScheme,
        headingLevel: Int = 0
    ): ZxMdBlock.Rich {
        val links = mutableListOf<ZxLink>()
        val text = buildAnnotatedString {
            val lines = src.split("\n")
            lines.forEachIndexed { idx, line ->
                if (idx > 0) append('\n')
                val isQuote = line.startsWith("│ ")
                val isList = line.startsWith("•  ") || ORDERED_PREFIX.containsMatchIn(line.take(4))
                val start = length
                val style = when {
                    headingLevel == 1 -> SpanStyle(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    headingLevel == 2 -> SpanStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    headingLevel >= 3 -> SpanStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface
                    )
                    isQuote -> SpanStyle(color = scheme.onSurfaceVariant)
                    else -> SpanStyle(color = scheme.onSurface)
                }
                withStyle(style) { appendInline(line, scheme, links) }
                // 列表项换行时让续行缩进，否则长条目会顶回最左边，
                // 和上一条混成一段。ParagraphStyle 必须落在整行区间上才生效。
                if (isList && length > start) {
                    addStyle(
                        ParagraphStyle(textIndent = TextIndent(firstLine = 0.sp, restLine = 15.sp)),
                        start,
                        length
                    )
                }
            }
        }
        return ZxMdBlock.Rich(text, links)
    }

    private val ORDERED_PREFIX = Regex("^\\d{1,2}\\.\\s\\s")

    /**
     * 裸链接：大模型经常把地址直接甩出来（`详见 https://…`），不包 `[]()`。
     * 中文不当链接的一部分（否则「见https://x.cn查询」会把「查询」也吞掉）。
     */
    private val BARE_URL = Regex(
        "(https?://[^\\s<>\"'）)，。；、)]+|www\\.[^\\s<>\"'）)，。；、)]+)",
        RegexOption.IGNORE_CASE
    )

    /** 行内标记 → Span。不处理嵌套（大模型输出里几乎不出现，处理它会显著复杂化） */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.appendInline(
        line: String,
        scheme: ColorScheme,
        links: MutableList<ZxLink>
    ) {
        var last = 0
        INLINE.findAll(line).forEach { m ->
            if (m.range.first > last) {
                appendPlain(line.substring(last, m.range.first), scheme, links)
            }
            val g = m.groups
            when {
                g["code"] != null -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = scheme.surfaceContainerHighest,
                        color = scheme.onSurface
                    )
                ) { append(m.value.trim('`')) }

                g["bold"] != null || g["bold2"] != null -> withStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, color = scheme.onSurface)
                ) {
                    appendPlain(
                        m.value.removeSurrounding("**").removeSurrounding("__"),
                        scheme,
                        links
                    )
                }

                g["strike"] != null -> withStyle(
                    SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                ) { append(m.value.trim('~')) }

                g["link"] != null -> {
                    val label = m.value.substringAfter('[').substringBefore(']')
                    val url = normalizeUrl(m.value.substringAfter("](").substringBeforeLast(")"))
                    val start = length
                    withStyle(
                        SpanStyle(
                            color = scheme.primary,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        )
                    ) { append(label) }
                    links.add(ZxLink(start, length, url))
                }

                g["italic"] != null || g["italic2"] != null -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic)
                ) {
                    appendPlain(m.value.trim('*').trim('_'), scheme, links)
                }
            }
            last = m.range.last + 1
        }
        if (last < line.length) appendPlain(line.substring(last), scheme, links)
    }

    /** 追加一段没有任何 Markdown 标记的文字，顺手把裸链接标成可点 */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.appendPlain(
        s: String,
        scheme: ColorScheme,
        links: MutableList<ZxLink>
    ) {
        var last = 0
        BARE_URL.findAll(s).forEach { m ->
            if (m.range.first > last) append(s.substring(last, m.range.first))
            val start = length
            withStyle(
                SpanStyle(
                    color = scheme.primary,
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                )
            ) { append(m.value) }
            links.add(ZxLink(start, length, normalizeUrl(m.value)))
            last = m.range.last + 1
        }
        if (last < s.length) append(s.substring(last))
    }

    /** `www.xxx` / `xxx.cn` 这类没写协议头的地址补上 https://，否则系统打不开 */
    private fun normalizeUrl(raw: String): String {
        val u = raw.trim().trimEnd('.', ',', '，', '。', '；', ';', ')', '）')
        return if (u.startsWith("http://", true) || u.startsWith("https://", true)) u
        else "https://$u"
    }

    /** 气泡正文的基础样式（供 UI 侧统一取用，避免各处各写一套字号） */
    fun bodyStyle(scheme: ColorScheme): TextStyle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 23.sp,
        color = scheme.onSurface
    )
}
