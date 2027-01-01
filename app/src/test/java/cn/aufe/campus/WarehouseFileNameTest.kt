package cn.aufe.campus

import cn.aufe.campus.ui.warehouse.fileNameFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `Content-Disposition` 解析（v1.22.0）。
 *
 * 站点真实的响应头长这样：
 * `attachment; filename="file.pdf"; filename*=UTF-8''%E5%85%A5...pdf`
 * —— `filename` 是占位、`filename*` 才是原名。v1.21.0 没解这个头，
 * 于是所有文件都被存成 `download.php`，这是本组用例要盯住的回归点。
 */
class WarehouseFileNameTest {

    private val real = "attachment; filename=\"file.pdf\"; " +
        "filename*=UTF-8''%E5%85%A5%E5%85%9A%E7%94%B3%E8%AF%B7%E4%B9%A6%E7%BA%B8%E5%BC%A0%EF%BC%88%E5%89%8D%EF%BC%89.pdf"

    @Test
    fun `优先取 filename 星号的中文原名`() {
        assertEquals("入党申请书纸张（前）.pdf", fileNameFrom(real))
    }

    @Test
    fun `只有 filename 时把 ISO-8859-1 的中文还原回来`() {
        // HttpURLConnection 按 ISO-8859-1 解头，中文会变成一堆单字节字符
        val raw = String("东校地图.png".toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertEquals("东校地图.png", fileNameFrom("attachment; filename=\"$raw\""))
    }

    @Test
    fun `纯英文文件名不受影响`() {
        assertEquals("campus-map.pdf", fileNameFrom("attachment; filename=\"campus-map.pdf\""))
    }

    @Test
    fun `没有附件头时返回空`() {
        assertNull(fileNameFrom(null))
        assertNull(fileNameFrom(""))
        assertNull(fileNameFrom("inline"))
    }

    @Test
    fun `引号包裹与百分号编码都能解`() {
        assertEquals("a b.txt", fileNameFrom("attachment; filename*=UTF-8''a%20b.txt"))
    }
}
