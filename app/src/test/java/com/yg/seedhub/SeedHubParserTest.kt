package com.yg.seedhub

import com.yg.seedhub.data.SeedHubParser
import com.yg.seedhub.data.model.ResourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 用真实抓取的页面 HTML 验证解析器（JVM 单元测试，无需设备）。 */
class SeedHubParserTest {

    private fun load(name: String): String =
        javaClass.getResourceAsStream("/$name")!!.bufferedReader().use { it.readText() }

    @Test
    fun parseHomeList() {
        val cards = SeedHubParser.parseMovieList(load("list_home.html"))
        assertTrue("应解析出多张卡片", cards.size >= 10)
        val first = cards.first()
        assertEquals("119791", first.id)
        assertEquals("奥德赛 The Odyssey", first.title)
        assertTrue(first.cover!!.startsWith("http"))
        assertTrue("类型应含动作", first.genres.contains("动作"))
        assertEquals("8.6", first.rating)
        println("首页卡片数=${cards.size}, 首张=${first}")
    }

    @Test
    fun parseCategoryList() {
        val cards = SeedHubParser.parseMovieList(load("list_cat.html"))
        assertTrue(cards.isNotEmpty())
        assertTrue(cards.all { it.id.matches(Regex("\\d+")) })
        println("分类页卡片数=${cards.size}")
    }

    @Test
    fun parseDetail() {
        val d = SeedHubParser.parseDetail(load("movie_119791.html"), "119791")
        assertEquals("奥德赛 The Odyssey", d.title)
        assertTrue("磁力数量应>0", d.magnetCount > 0)
        assertTrue("资源条数应>0", d.resources.size > 0)
        assertEquals("第一条资源标题", "[RU] / The Odyssey (2026) UHD BDRemux 2160p | 4K | HDR10 | D, P, P2, A | WinMedia, TVShows, HDRezka Studio, Jaskier, ViruseProject, [86.86G]", d.resources.first().title)
        assertEquals("86.86G", d.resources.first().sizeText)
        assertTrue("首条应含蓝光标签", d.resources.first().tags.contains("蓝光"))
        assertTrue("简介不应为空", d.intro.isNotBlank())
        // 磁力 tab 计数应为 129
        assertEquals(129, d.magnetCount)
        println("详情: title=${d.title} 磁力=${d.magnetCount} 资源=${d.resources.size} 首条=${d.resources.first()}")
        println("info=${d.info.take(4)}")
        println("intro=${d.intro.take(60)}")
    }

    @Test
    fun extractMagnetFromLinkStart() {
        val magnet = SeedHubParser.extractMagnet(load("link_start_781988.html"))
        assertNotNull("应解析出磁力", magnet)
        assertTrue(magnet!!.startsWith("magnet:?xt=urn:btih:"))
        println("磁力=$magnet")
    }

    @Test
    fun parsePanLinksFromDetail() {
        val links = SeedHubParser.parsePanLinks(load("movie_119791.html"))
        println("pan链接=${links.size} quark=${links.count { it.provider == ResourceKind.QUARK }}")
        assertTrue("应解析出大量 pan_id 链接", links.size >= 300)
        assertTrue("应含夸克", links.any { it.provider == ResourceKind.QUARK })
        assertTrue("应含百度", links.any { it.provider == ResourceKind.BAIDU })
        assertTrue("应含迅雷", links.any { it.provider == ResourceKind.XUNLEI })
        assertTrue(links.all { it.url.contains("redirect_to=pan_id_") })
    }

    @Test
    fun extractPanUrlFromRedirectPage() {
        val html = """<html><body><a href="https://pan.quark.cn/s/f830c8bb0787">go</a></body></html>"""
        assertEquals("https://pan.quark.cn/s/f830c8bb0787", SeedHubParser.extractPanUrl(html))
    }

    @Test fun categoryFiltersParsed() {
        val f = SeedHubParser.parseCategoryFilters(load("list_cat.html"), 1)
        assertTrue(f.types.any { it.label == "剧情" })
        assertTrue(f.types.any { it.label == "动作" })
        assertTrue(f.tags.any { it.label == "英语" })
        assertTrue(f.tags.any { it.label == "2025" })
        // 其它分类的筛选不应串进来
        val other = SeedHubParser.parseCategoryFilters(load("list_cat.html"), 2)
        assertTrue(other.types.isEmpty())
    }
}
