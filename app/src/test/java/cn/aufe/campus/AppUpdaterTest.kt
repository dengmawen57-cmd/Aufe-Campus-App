package cn.aufe.campus

import cn.aufe.campus.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在线更新的版本比较（v1.27.0）。
 *
 * 只测纯逻辑：GitHub 的 tag 写法五花八门（v1.27.0 / V1.27 / app-1.27.1），
 * 比错了要么永远提示更新，要么永远不提示。
 */
class AppUpdaterTest {

    @Test
    fun sameVersionIsZero() {
        assertEquals(0, AppUpdater.compareVersion("1.26.0", "1.26.0"))
        assertEquals(0, AppUpdater.compareVersion("v1.26.0", "1.26.0"))
    }

    @Test
    fun higherPatchWins() {
        assertTrue(AppUpdater.compareVersion("1.26.1", "1.26.0") > 0)
        assertTrue(AppUpdater.compareVersion("1.27.0", "1.26.9") > 0)
        assertTrue(AppUpdater.compareVersion("2.0.0", "1.99.99") > 0)
    }

    @Test
    fun lowerVersionLoses() {
        assertTrue(AppUpdater.compareVersion("1.26.0", "1.27.0") < 0)
    }

    @Test
    fun differentSegmentCount() {
        assertEquals(0, AppUpdater.compareVersion("1.27", "1.27.0"))
        assertTrue(AppUpdater.compareVersion("1.27.1", "1.27") > 0)
    }

    @Test
    fun messyTagStillParses() {
        assertTrue(AppUpdater.compareVersion("app-v1.27.1", "1.27.0") > 0)
        assertTrue(AppUpdater.compareVersion("release 1.28", "1.27.9") > 0)
    }

    @Test
    fun emptyTagNeverTriggersUpdate() {
        assertTrue(AppUpdater.compareVersion("", "1.26.0") < 0)
    }

    @Test
    fun sourcesStartWithDirectGithub() {
        val url = "https://github.com/o/r/releases/download/v1.0/app.apk"
        val list = AppUpdater.sourcesFor(url)
        // 第一条必须是直连：镜像全挂时还能退回原始地址
        assertEquals(url, list.first().url)
        assertTrue(list.size > 1)
    }

    @Test
    fun mirrorSourcesArePrefixGlued() {
        val url = "https://github.com/o/r/releases/download/v1.0/app.apk"
        val list = AppUpdater.sourcesFor(url)
        // 镜像形式统一是「前缀 + 原始链接」，不能改写/编码原始链接，否则 404
        list.drop(1).forEach { s ->
            assertTrue(s.label.isNotBlank())
            assertTrue(s.url.endsWith(url))
            assertTrue(s.url.startsWith("https://"))
        }
        assertEquals(list.size, list.map { it.url }.distinct().size)
    }
}
