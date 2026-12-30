package com.yg.seedhub

import com.yg.seedhub.data.MediaNaming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNamingTest {

    @Test fun stemStripsExtension() {
        assertEquals("某电影.2026.1080p", MediaNaming.stem("某电影.2026.1080p.mkv"))
        assertEquals("movie", MediaNaming.stem("movie.MKV"))
    }

    @Test fun isVideoSubtitle() {
        assertTrue(MediaNaming.isVideo("a.MKV"))
        assertTrue(MediaNaming.isVideo("b.mp4"))
        assertTrue(MediaNaming.isSubtitle("c.srt"))
        assertTrue(MediaNaming.isSubtitle("d.ass"))
    }

    @Test fun suggestDotSeparated() {
        val out = MediaNaming.suggest("The.Odyssey.2026.1080p.BluRay.x264-GROUP.mkv")
        assertTrue(out.endsWith(".mkv"))
        assertTrue(out.contains("Odyssey"))
        assertTrue(out.contains("2026"))
        assertTrue(out.contains("1080p"))
        // 噪声词应被清理
        assertTrue(!out.contains("x264", ignoreCase = true))
        assertTrue(!out.contains("BluRay", ignoreCase = true))
    }

    @Test fun suggestChineseTitle() {
        val out = MediaNaming.suggest("奥德赛.The.Odyssey.2026.2160p.HDR.mkv")
        assertTrue(out.endsWith(".mkv"))
        assertTrue(out.contains("奥德赛"))
        assertTrue(out.contains("2026"))
        assertTrue(out.contains("2160p"))
    }

    @Test fun suggestKeepsExtensionOnly() {
        val out = MediaNaming.suggest("Interstellar.2014.1080p.BluRay.mkv")
        assertTrue(out.contains("Interstellar"))
        assertTrue(out.contains("2014"))
        assertEquals("mkv", MediaNaming.ext(out))
    }

    @Test fun nameFromWebsiteUsesChineseTitle() {
        val out = com.yg.seedhub.data.MediaNaming.nameFromWebsite(
            "奥德赛 The Odyssey", "The.Odyssey.2026.2160p.UHD.BDRemux.x265-GROUP.mkv")
        assertTrue(out.startsWith("奥德赛 The Odyssey"))
        assertTrue(out.contains("2026"))
        assertTrue(out.contains("2160p"))
        assertTrue(out.endsWith(".mkv"))
    }

    @Test fun nameFromWebsiteKeepsYearIfInTitle() {
        val out = com.yg.seedhub.data.MediaNaming.nameFromWebsite("奥德赛 (2026)", "abc.2026.1080p.mkv")
        // 标题里已有年份则不再重复
        assertTrue(out.count { it == '(' } == 1)
    }

    @Test fun folderNamePrefersWebTitle() {
        assertEquals("奥德赛 The Odyssey",
            com.yg.seedhub.data.MediaNaming.folderName("奥德赛 The Odyssey", "The.Odyssey.2026.2160p.x265-GROUP"))
    }

    @Test fun folderNameFallsBackToCleaned() {
        val r = com.yg.seedhub.data.MediaNaming.folderName(null, "The.Odyssey.2026.2160p.BluRay")
        assertTrue(r.startsWith("The Odyssey") || r.contains("Odyssey"))
    }

    @Test fun looksLikeVideoName() {
        assertTrue(com.yg.seedhub.data.MediaNaming.looksLikeVideoName("movie.2026.1080p"))
        assertTrue(com.yg.seedhub.data.MediaNaming.looksLikeVideoName("a.mkv"))
        assertTrue(!com.yg.seedhub.data.MediaNaming.looksLikeVideoName("推广说明.txt"))
    }

    @Test fun isPromoDetectsAds() {
        val ad = com.yg.seedhub.data.model.CloudFile("9","最新网址加群.txt",false,1024,"p","0",false,false)
        assertTrue(com.yg.seedhub.data.MediaNaming.isPromo(ad))
        val movie = com.yg.seedhub.data.model.CloudFile("10","movie.2026.1080p.mkv",false,8_000_000_000,"p","0",true,false)
        assertTrue(!com.yg.seedhub.data.MediaNaming.isPromo(movie))
        val dir = com.yg.seedhub.data.model.CloudFile("11","somefolder",true,0,null,"0",false,false)
        assertTrue(!com.yg.seedhub.data.MediaNaming.isPromo(dir))
    }
}
