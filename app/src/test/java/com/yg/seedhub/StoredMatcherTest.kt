package com.yg.seedhub

import com.yg.seedhub.data.StoredMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoredMatcherTest {

    @Test
    fun keywordsFromTitle() {
        val k = StoredMatcher.keywordsFromTitle("奥德赛 The Odyssey")
        assertTrue(k.contains("奥德赛"))
        assertTrue(k.any { it.contains("Odyssey") })
        println("keywords=$k")
    }

    @Test
    fun resolutionClassDetect() {
        assertEquals("4k", StoredMatcher.resolutionClass("...[2160p]..."))
        assertEquals("4k", StoredMatcher.resolutionClass("Movie.4K.HDR.mkv"))
        assertEquals("1080", StoredMatcher.resolutionClass("Movie.1080p.BluRay"))
        assertEquals("720", StoredMatcher.resolutionClass("Movie.720p"))
    }

    @Test
    fun storedWhenSameResExists() {
        val existing = setOf("奥德赛.The.Odyssey.2026.2160p.UHD.BluRay.x265.mkv")
        // 4K 资源，网盘里有 4K -> 已存
        assertTrue(StoredMatcher.isStored("奥德赛", "奥德赛[简繁英].2026.2160p.UHD.BluRay.x265", existing))
        // 1080p 资源，网盘只有 4K -> 未存（清晰度不一致）
        assertFalse(StoredMatcher.isStored("奥德赛", "奥德赛.2026.1080p.BluRay.x264", existing))
    }

    @Test
    fun notStoredWhenNoMatch() {
        val existing = setOf("欢迎来龙餐馆.2026.1080p.mkv")
        assertFalse(StoredMatcher.isStored("奥德赛", "奥德赛.2026.1080p.BluRay", existing))
    }

    @Test
    fun storedWhenUnknownResolution() {
        val existing = setOf("奥德赛.The.Odyssey.2026.BluRay.Remux.mkv")
        // 资源无清晰度标签，网盘文件名也无 -> 按标题命中即已存
        assertTrue(StoredMatcher.isStored("奥德赛", "奥德赛.BluRay.Remux", existing))
    }

    @Test
    fun notStoredWhenYearDiffers() {
        // v4.0：两边都带年份但不同（2026 版资源 vs 网盘只有 2024 版）-> 不判已存
        val existing = setOf("奥德赛.The.Odyssey.2024.2160p.mkv")
        assertFalse(StoredMatcher.isStored("奥德赛", "奥德赛.2026.2160p.BluRay", existing))
        // 同一年 -> 已存
        val existing2 = setOf("奥德赛.The.Odyssey.2026.2160p.mkv")
        assertTrue(StoredMatcher.isStored("奥德赛", "奥德赛.2026.2160p.BluRay", existing2))
    }

    @Test
    fun infohashExtractAndMatch() {
        val magnet = "magnet:?xt=urn:btih:3F1A1BD7ABCDEF0123456789ABCDEF0123456789&dn=movie"
        val h = StoredMatcher.infohashOf(magnet)
        assertEquals("3f1a1bd7abcdef0123456789abcdef0123456789", h)
        assertTrue(StoredMatcher.isStoredByInfohash(magnet, setOf("3f1a1bd7abcdef0123456789abcdef0123456789")))
        assertFalse(StoredMatcher.isStoredByInfohash(magnet, setOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")))
    }
}
