package com.yg.seedhub

import com.yg.seedhub.data.SmallFileScanner
import com.yg.seedhub.data.model.CloudFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallFileScannerTest {

    private fun file(
        id: String,
        name: String,
        size: Long,
        isDir: Boolean = false,
        isVideo: Boolean = false,
        isSubtitle: Boolean = false,
    ) = CloudFile(
        id = id,
        name = name,
        isDir = isDir,
        size = size,
        pickCode = null,
        parentId = "0",
        isVideo = isVideo,
        isSubtitle = isSubtitle,
    )

    private val MB = 1024L * 1024L

    @Test fun smallNonSubtitleIsDeletable() {
        val f = file("1", "推广说明.txt", 2 * MB)
        assertTrue(SmallFileScanner.isSmallDeletable(f, 100))
    }

    @Test fun subtitleIsNeverDeletable() {
        // 即使很小也算字幕，必须排除
        val srt = file("2", "movie.zh.srt", 1024)
        val ass = file("3", "movie.ass", 10 * 1024)
        val sup = file("4", "movie.sup", 2048)
        assertFalse(SmallFileScanner.isSmallDeletable(srt, 100))
        assertFalse(SmallFileScanner.isSmallDeletable(ass, 100))
        assertFalse(SmallFileScanner.isSmallDeletable(sup, 100))
        assertTrue(SmallFileScanner.isSubtitleName("a.SRT"))
    }

    @Test fun biggerThanThresholdIsNotDeletable() {
        val f = file("5", "big.mkv", 200 * MB, isVideo = true)
        assertFalse(SmallFileScanner.isSmallDeletable(f, 100))
    }

    @Test fun unknownSizeIsNotDeletable() {
        // size<=0 视为未知大小，不删（安全）
        val zero = file("6", "unknown.bin", 0)
        val neg = file("7", "bad.bin", -1)
        assertFalse(SmallFileScanner.isSmallDeletable(zero, 100))
        assertFalse(SmallFileScanner.isSmallDeletable(neg, 100))
    }

    @Test fun directoryIsNotDeletable() {
        val dir = file("8", "folder", 0, isDir = true)
        assertFalse(SmallFileScanner.isSmallDeletable(dir, 100))
    }

    @Test fun includeVideosToggleWorks() {
        val smallVideo = file("9", "sample.mkv", 50 * MB, isVideo = true)
        assertTrue(SmallFileScanner.isSmallDeletable(smallVideo, 100, includeVideos = true))
        assertFalse(SmallFileScanner.isSmallDeletable(smallVideo, 100, includeVideos = false))
    }

    @Test fun scanSumsTotalBytesAndFilters() {
        val all = listOf(
            file("a", "广告.txt", 1 * MB),                    // 可删
            file("b", "封面.jpg", 3 * MB),                    // 可删（非视频，非字幕）
            file("c", "small.sample.mkv", 5 * MB, isVideo = true), // 可删（默认 includeVideos=true）
            file("d", "movie.zh.srt", 512 * 1024),            // 字幕，排除
            file("e", "big.mkv", 5000 * MB, isVideo = true),  // 超阈值，排除
            file("f", "folder", 0, isDir = true),             // 目录，排除
            file("g", "unknown.bin", 0),                       // 未知大小，排除
        )
        val r = SmallFileScanner.scan(all, 100, includeVideos = true)
        assertEquals(3, r.files.size)
        assertEquals(9 * MB, r.totalBytes)
    }
}
