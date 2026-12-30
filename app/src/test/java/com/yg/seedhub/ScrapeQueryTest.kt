package com.yg.seedhub

import com.yg.seedhub.data.ScrapeQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ScrapeQuery 清洗规则的回归单测（5 条实测样例）。 */
class ScrapeQueryTest {

    @Test fun terminalListStripsSeasonEpisode() {
        val (title, year) = ScrapeQuery.fromFileName("The Terminal List S02E08 2160p.mkv")
        assertEquals("The Terminal List", title)
        assertTrue(year == null || year.isEmpty())
    }

    @Test fun chineseBracketsRemoved() {
        val (title, year) = ScrapeQuery.fromFileName("醉梦[60帧率版本][全18集][国语配音].mkv")
        assertEquals("醉梦", title)
        assertNull(year)
    }

    @Test fun yearExtractedAndRemoved() {
        val (title, year) = ScrapeQuery.fromFileName("沙丘.2021.2160p.mkv")
        assertEquals("沙丘", title)
        assertEquals("2021", year)
    }

    @Test fun promoBracketAndSiteRemoved() {
        val (title, year) = ScrapeQuery.fromFileName(
            "【高清影视之家发布 www.HDBTHD.com】燃烧吧！爸爸[高码版].mkv"
        )
        assertEquals("燃烧吧！爸爸", title)
        assertNull(year)
    }

    @Test fun blueyDashSeasonEpisode() {
        val (title, year) = ScrapeQuery.fromFileName("Bluey - S01E38 - Copycat.mkv")
        assertEquals("Bluey", title)
        assertNull(year)
    }

    @Test fun weakCandidatesDropped() {
        // 纯数字集号不该拿去刮削（189/202 误配同名电影的根源）
        assertTrue(ScrapeQuery.isWeakCandidate("189"))
        assertTrue(ScrapeQuery.isWeakCandidate("202"))
        assertTrue(ScrapeQuery.isWeakCandidate("ab"))
        assertTrue(!ScrapeQuery.isWeakCandidate("罗小黑战记"))
        assertTrue(!ScrapeQuery.isWeakCandidate("Dune"))
        // 文件名只有集号、文件夹有片名时，只剩文件夹候选
        val cands = ScrapeQuery.candidates("189.mkv", "凡人修仙传 年番4")
        assertTrue(cands.none { it == "189" })
        assertTrue(cands.isNotEmpty())
    }
}
