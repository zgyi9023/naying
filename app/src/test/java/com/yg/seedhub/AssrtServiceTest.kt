package com.yg.seedhub

import com.yg.seedhub.data.AssrtService
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * AssrtService 纯逻辑单测（**不联网**）：
 *  - 压缩包魔数判断（RAR / ZIP / RAW）
 *  - 内存 ZIP 解压 + 字幕挑选（中文优先）
 *  - 语言猜测（含 CJK → zh，纯 ASCII → en）
 *  - ASSRT 候选集号匹配（MATCH / CONFLICT / NO_TAG）
 */
class AssrtServiceTest {

    private val cjkSrt: ByteArray =
        "1\n00:00:01,000 --> 00:00:03,000\n你好，世界\n".toByteArray(Charsets.UTF_8)
    private val enSrt: ByteArray =
        "1\n00:00:01,000 --> 00:00:03,000\nHello world\n".toByteArray(Charsets.UTF_8)

    /** 造一个内存 ZIP，包含若干条目。 */
    private fun makeZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    // ---------------- 魔数判断 ----------------

    @Test fun detectRarMagic() {
        // RAR5 头前 8 字节 "Rar!\x1a\x07\x01\x00"
        val rar = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00, 0x00)
        assertEquals(AssrtService.ArchiveType.RAR, AssrtService.detectArchiveType(rar))
    }

    @Test fun detectZipMagic() {
        val zip = makeZip("a.srt" to enSrt)
        assertEquals(AssrtService.ArchiveType.ZIP, AssrtService.detectArchiveType(zip))
    }

    @Test fun detectRawForPlainSrt() {
        assertEquals(AssrtService.ArchiveType.RAW, AssrtService.detectArchiveType(cjkSrt))
    }

    // ---------------- ZIP 解压 + 挑选 ----------------

    @Test fun unzipReturnsEntries() {
        val zip = makeZip("movie.en.srt" to enSrt, "readme.txt" to "hi".toByteArray())
        val entries = AssrtService.unzipEntries(zip)
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.name == "movie.en.srt" })
        assertTrue(entries.any { it.name == "readme.txt" })
    }

    @Test fun pickBestPrefersChineseName() {
        val zip = makeZip(
            "movie.en.srt" to enSrt,
            "movie.简体中字.srt" to cjkSrt,
        )
        val picked = AssrtService.pickBestSubtitle(AssrtService.unzipEntries(zip))
        assertNotNull(picked)
        assertEquals("movie.简体中字.srt", picked!!.name)
    }

    @Test fun pickBestSkipsNonSubtitleEntries() {
        // 只有 txt / 图片，没有字幕 → null
        val zip = makeZip(
            "cover.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte()),
            "info.txt" to "x".toByteArray(),
        )
        assertNull(AssrtService.pickBestSubtitle(AssrtService.unzipEntries(zip)))
    }

    @Test fun extractFromZipReturnsBytesAndZhLang() {
        val zip = makeZip("the.agency.s01e02.chs.srt" to cjkSrt)
        val out = AssrtService.extractFirstSubtitle(zip)
        assertNotNull(out)
        assertArrayEquals(cjkSrt, out!!.first)
        assertEquals("zh", out.second)
    }

    // ---------------- 语言猜测 ----------------

    @Test fun guessLangDetectsCjkAsZh() {
        assertEquals("zh", AssrtService.guessLang(cjkSrt))
    }

    @Test fun guessLangAsciiIsEn() {
        assertEquals("en", AssrtService.guessLang(enSrt))
    }

    // ---------------- 裸字幕直用 ----------------

    @Test fun rawSubtitleUsedDirectly() {
        val out = AssrtService.extractFirstSubtitle(cjkSrt)
        assertNotNull(out)
        assertArrayEquals(cjkSrt, out!!.first)
        assertEquals("zh", out.second)
    }

    @Test fun rawNonSubtitleRejected() {
        // HTML 错误页不应被当成裸字幕
        val html = "<html><body>404 not found</body></html>".toByteArray()
        assertNull(AssrtService.extractFirstSubtitle(html))
    }

    // ---------------- ASSRT 集号匹配 ----------------

    @Test fun assrtEpisodeMatch() {
        assertEquals(AssrtService.EpMatch.MATCH, AssrtService.matchAssrtEpisode("The Agency S01E02", 1, 2))
        assertEquals(AssrtService.EpMatch.CONFLICT, AssrtService.matchAssrtEpisode("The Agency S01E03", 1, 2))
        assertEquals(AssrtService.EpMatch.NO_TAG, AssrtService.matchAssrtEpisode("The Agency 第一季 全集", 1, 2))
        assertEquals(AssrtService.EpMatch.MATCH, AssrtService.matchAssrtEpisode("某剧 1x02 中字", 1, 2))
    }

    @Test fun assrtEpisodeNoTagForBareTitle() {
        assertEquals(AssrtService.EpMatch.NO_TAG, AssrtService.matchAssrtEpisode("The Agency", 1, 2))
    }

    // ---------------- 查询去掉集号（给 ASSRT 用干净片名） ----------------

    @Test fun stripEpisodeTagRemovesSxxExx() {
        assertEquals("The Agency", com.yg.seedhub.data.SubtitleSource.stripEpisodeTag("The Agency S01E02"))
        assertEquals("The Agency", com.yg.seedhub.data.SubtitleSource.stripEpisodeTag("The Agency 1x02"))
        assertEquals("某剧", com.yg.seedhub.data.SubtitleSource.stripEpisodeTag("某剧 第02集"))
        // 无集号保持原样
        assertEquals("The Agency", com.yg.seedhub.data.SubtitleSource.stripEpisodeTag("The Agency"))
    }

    // ---------------- 真实 RAR 解压（RAR4 / RAR5，验证 junrar 版本真能解 RAR5） ----------------

    private fun resource(path: String): ByteArray {
        val ins = javaClass.getResourceAsStream(path)
            ?: throw IllegalStateException("missing test resource: $path")
        return ins.use { it.readBytes() }
    }

    @Test fun unrarRealRar5Entries() {
        val rar5 = resource("/rar/sample.rar5.rar")
        // 确认确实是 RAR5（第 7 字节 0x01）
        assertEquals(AssrtService.ArchiveType.RAR, AssrtService.detectArchiveType(rar5))
        val entries = AssrtService.unrarEntries(rar5)
        // junrar 8.0.0 才能解出（7.5.x 会抛 UnsupportedRarV5Exception → 这里会是空）
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.name.equals("FILE1.TXT", ignoreCase = true) })
        assertTrue(entries.all { it.bytes.size == 7 })
    }

    @Test fun unrarRealRar4Entries() {
        val rar4 = resource("/rar/sample.rar4.rar")
        val entries = AssrtService.unrarEntries(rar4)
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.name.equals("FILE2.TXT", ignoreCase = true) })
    }
}
