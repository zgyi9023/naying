package com.yg.seedhub

import com.yg.seedhub.data.ScrapeQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ScrapeQuery 多候选 / 年份 的纯逻辑回归单测（不联网）。
 *
 * 覆盖真实脏文件名的清洗、中文段/拉丁段抽取、垃圾名优先取文件夹、年份抽取，
 * 以及 strongClean / extractChinese / extractLatin 的纯函数断言。
 */
class ScrapeCandidatesTest {

    private val BURN =
        "【高清影视之家发布 www.HDBTHD.com】燃烧吧！爸爸[60帧率版本][国语配音].2026.2160p.HQ.WEB-DL.H265.DV.60fps.DTS5.1-DreamHD"
    private val FURIOUS =
        "The.Furious.2026.iNTERNAL.BluRay.2160p.UHD.MULTi.REMUX.HEVC.(10bit).DV.Atmos-GPTHD"
    private val FROST =
        "冰雪猴.The.Frost-Monkey.2026.2160p.iQIYI.WEB-DL.H265.HDR.DDP5.1-QuickIO"

    // ---------------------------------------------------------------- 1) 站名噪声 + 中文片名

    @Test fun candidatesExtractChineseTitleFromDirtyName() {
        val cands = ScrapeQuery.candidates(BURN)
        assertTrue("应有候选包含「燃烧吧！爸爸」：$cands", cands.any { it.contains("燃烧吧！爸爸") })
        // 不含站名/技术词/发布组
        assertTrue("不应含 www：$cands", cands.none { it.lowercase().contains("www") })
        assertTrue("不应含 2160p：$cands", cands.none { it.lowercase().contains("2160p") })
        assertTrue("不应含 DreamHD：$cands", cands.none { it.lowercase().contains("dreamhd") })
        assertTrue("不应含 60fps：$cands", cands.none { it.lowercase().contains("60fps") })
    }

    // ---------------------------------------------------------------- 2) 拉丁片名 + 版本标签清理

    @Test fun candidatesExtractLatinTitleAndDropVersionTags() {
        val cands = ScrapeQuery.candidates(FURIOUS)
        assertTrue("应有候选包含「The Furious」：$cands", cands.any { it.contains("The Furious") })
        assertTrue("不应含 iNTERNAL：$cands", cands.none { it.lowercase().contains("internal") })
        assertTrue("不应含 REPACK：$cands", cands.none { it.lowercase().contains("repack") })
        assertTrue("不应含年份 2026：$cands", cands.none { it.contains("2026") })
    }

    // ---------------------------------------------------------------- 3) 中英双候选

    @Test fun candidatesHaveBothChineseAndLatinSegments() {
        val cands = ScrapeQuery.candidates(FROST)
        assertTrue("应有中文候选「冰雪猴」：$cands", cands.any { it.contains("冰雪猴") })
        assertTrue("应有英文候选「The Frost Monkey」：$cands", cands.any { it == "The Frost Monkey" })
    }

    // ---------------------------------------------------------------- 4) 垃圾名 → 文件夹优先

    @Test fun garbageStemPrefersFolderName() {
        val cands = ScrapeQuery.candidates(
            "00005.m2ts",
            "影视/Night King 2026 BluRay 1080p AVC TrueHD5.1-OurBits/BDMV/STREAM"
        )
        assertTrue("候选不应为空：$cands", cands.isNotEmpty())
        assertEquals("首选候选应为文件夹清洗后的 Night King：$cands", "Night King", cands.first())
    }

    // ---------------------------------------------------------------- 5) 年份抽取

    @Test fun yearOfExtractsFirstYear() {
        assertEquals("2026", ScrapeQuery.yearOf(BURN))
        assertEquals("2026", ScrapeQuery.yearOf("Small.Town.Remedy.S01E10.2026.2160p.WEB-DL"))
        assertEquals("2021", ScrapeQuery.yearOf("沙丘.2021.2160p.mkv"))
    }

    // ---------------------------------------------------------------- 6) 纯函数：强清洗 / 分段

    @Test fun strongCleanIsPureAndCorrect() {
        assertEquals("The Furious", ScrapeQuery.strongClean(FURIOUS))
        // 站名/域名/技术词全部去除
        val b = ScrapeQuery.strongClean(BURN)
        assertEquals("燃烧吧！爸爸", b)
        assertFalse(b.lowercase().contains("hdbthd"))
    }

    @Test fun extractChineseAndLatinSegments() {
        val a = "冰雪猴 The Frost-Monkey"
        assertEquals("冰雪猴", ScrapeQuery.extractChinese(a))
        assertEquals("The Frost Monkey", ScrapeQuery.extractLatin(a))
        // 纯中文无拉丁段 / 纯拉丁无中文段
        assertEquals("", ScrapeQuery.extractLatin("燃烧吧！爸爸"))
        assertEquals("", ScrapeQuery.extractChinese("The Furious"))
    }

    // ---------------------------------------------------------------- 7) 去重保序

    @Test fun candidatesAreDistinctAndOrdered() {
        for (input in listOf(BURN, FURIOUS, FROST)) {
            val cands = ScrapeQuery.candidates(input)
            assertTrue("候选不应为空：$input -> $cands", cands.isNotEmpty())
            val keys = cands.map { it.lowercase() }
            assertEquals("候选应去重保序：$cands", keys.distinct(), keys)
            assertTrue("候选不应有空串：$cands", cands.all { it.isNotBlank() })
        }
    }

    // ---------------------------------------------------------------- 8) 垃圾名判定边界

    @Test fun garbageAndNonGarbageStems() {
        // 纯数字 + folder 含片名 → folder 前置
        val g1 = ScrapeQuery.candidates("01.mkv", "Movie/Dune 2021 2160p")
        assertNotNull(g1.firstOrNull())
        assertEquals("Dune", g1.first())
        // 正常片名不受 folder 抢占首位
        val g2 = ScrapeQuery.candidates("Dune.2021.2160p.mkv", "随便/Other Folder 2019")
        assertEquals("Dune", g2.first())
    }

    // ---------------------------------------------------------------- 9) 文件夹补足中文名（跨语言样本）

    @Test fun folderSuppliesChineseTitleForLatinFileName() {
        // 拉丁文件名 + 中文文件夹 → 候选里要有中文名（让 TMDB 能跨语言命中）
        val c1 = ScrapeQuery.candidates("Small.Town.Remedy.S01E10.2026.2160p.WEB-DL", "小城良方")
        assertTrue("应含「小城良方」：$c1", c1.any { it.contains("小城良方") })
        assertEquals("Small Town Remedy", c1.first())

        val c2 = ScrapeQuery.candidates("The.Great.Skull.2026.2160p.HQ.WEB-DL.H265", "燃烧吧！爸爸")
        assertTrue("应含「The Great Skull」：$c2", c2.any { it == "The Great Skull" })
        assertTrue("应含「燃烧吧！爸爸」：$c2", c2.any { it.contains("燃烧吧！爸爸") })
    }
}
