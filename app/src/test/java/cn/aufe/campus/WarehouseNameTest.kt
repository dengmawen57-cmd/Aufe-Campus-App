package cn.aufe.campus

import cn.aufe.campus.ui.warehouse.safeFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 安心仓下载文件名清洗（v1.21.0）。
 *
 * 名字来自服务端的 `Content-Disposition` 或 URL 末段，属于外部输入：
 * 中文要原样保留，路径分隔符必须去掉（否则 DownloadManager 会拒绝或写到别处），
 * 超长要截断但不能把扩展名截没 —— 否则系统认不出类型，点了打不开。
 */
class WarehouseNameTest {

    @Test
    fun `中文与括号原样保留`() {
        assertEquals("安财校园通需求文档(1).docx", safeFileName("安财校园通需求文档(1).docx"))
    }

    @Test
    fun `路径分隔符与非法字符替换成下划线`() {
        val n = safeFileName("../../etc/passwd.txt")
        assertFalse("不能还有斜杠: $n", n.contains("/"))
        assertFalse("不能还有反斜杠: $n", n.contains("\\"))

        val bad = safeFileName("""a:b*c?d"e<f>g|h.txt""")
        listOf(':', '*', '?', '"', '<', '>', '|').forEach {
            assertFalse("残留非法字符 $it: $bad", bad.contains(it))
        }
        assertTrue(bad.endsWith(".txt"))
    }

    @Test
    fun `超长名字截断但保留扩展名`() {
        val long = "安".repeat(200) + ".pdf"
        val n = safeFileName(long)
        assertTrue("长度要收住: ${n.length}", n.length <= 80)
        assertTrue("扩展名要留住: $n", n.endsWith(".pdf"))
    }

    @Test
    fun `空名字给一个可用的兜底`() {
        val n = safeFileName("")
        assertTrue(n.isNotBlank())
        assertFalse(n.contains("/"))
        // 全是点或空白时也要能落盘
        assertTrue(safeFileName("...").isNotBlank())
    }
}
