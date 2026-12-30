package com.yg.seedhub

import com.yg.seedhub.data.LibraryGrouper
import com.yg.seedhub.data.model.CloudFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** LibraryGrouper 同剧合并 / 分类 / 代表海报选取的回归单测。 */
class LibraryGrouperTest {

    private fun file(
        id: String,
        name: String,
        poster: String? = null,
        titleZh: String? = null,
        titleEn: String? = null,
        year: String? = null,
        rating: String? = null,
        category: String? = null,
        groupKey: String? = null,
    ) = CloudFile(
        id = id,
        name = name,
        isDir = false,
        size = 1L,
        pickCode = null,
        parentId = "0",
        isVideo = true,
        isSubtitle = false,
        titleZh = titleZh,
        titleEn = titleEn,
        year = year,
        rating = rating,
        posterUrl = poster,
        category = category,
        groupKey = groupKey,
    )

    @Test fun sameShowThreeEpisodesMergeIntoOneGroup() {
        val files = listOf(
            file("3", "权力的游戏 S01E03.mkv", poster = "p3", titleZh = "权力的游戏", category = "剧集", groupKey = "tmdb:tv:1399"),
            file("1", "权力的游戏 S01E01.mkv", poster = "p1", titleZh = "权力的游戏", category = "剧集", groupKey = "tmdb:tv:1399"),
            file("2", "权力的游戏 S01E02.mkv", poster = "p2", titleZh = "权力的游戏", category = "剧集", groupKey = "tmdb:tv:1399"),
        )
        val groups = LibraryGrouper.group(files)
        assertEquals(1, groups.size)
        assertEquals(3, groups[0].episodes.size)
        // E01 排第一 → 代表海报取 p1
        assertEquals("p1", groups[0].poster)
        assertEquals("权力的游戏", groups[0].title)
        assertEquals("剧集", groups[0].category)
        // 集内按文件名排序
        assertEquals(
            listOf("权力的游戏 S01E01.mkv", "权力的游戏 S01E02.mkv", "权力的游戏 S01E03.mkv"),
            groups[0].episodes.map { it.name }
        )
    }

    @Test fun differentShowsSplitIntoDifferentGroups() {
        val files = listOf(
            file("1", "沙丘.2021.2160p.mkv", poster = "p1", titleZh = "沙丘", category = "电影", groupKey = "tmdb:movie:438631"),
            file("2", "沙丘2.2024.2160p.mkv", poster = "p2", titleZh = "沙丘2", category = "电影", groupKey = "tmdb:movie:693134"),
        )
        val groups = LibraryGrouper.group(files)
        assertEquals(2, groups.size)
        assertEquals(listOf("沙丘", "沙丘2"), groups.map { it.title })
    }

    @Test fun categorySortsGroups() {
        val files = listOf(
            file("1", "某剧 S01E01.mkv", poster = "p1", titleZh = "某剧", category = "剧集", groupKey = "tmdb:tv:1"),
            file("2", "某电影.mkv", poster = "p2", titleZh = "某电影", category = "电影", groupKey = "tmdb:movie:2"),
            file("3", "某动漫 S01E01.mkv", poster = "p3", titleZh = "某动漫", category = "动漫", groupKey = "tmdb:tv:3"),
        )
        val groups = LibraryGrouper.group(files)
        assertEquals(3, groups.size)
        // 组间按 (category, title) 排序：category 序列自身必须单调不减
        val cats = groups.map { it.category }
        assertTrue(cats == cats.sorted())
        // 分类归组正确，每组各自分类不串
        assertEquals(setOf("剧集", "电影", "动漫"), cats.toSet())
    }

    @Test fun groupWithoutPosterUsesSecondPoster() {
        val files = listOf(
            file("1", "Bluey - S01E01.mkv", poster = null, titleZh = "布鲁伊", category = "动漫", groupKey = "tmdb:tv:9999"),
            file("2", "Bluey - S01E02.mkv", poster = "p2", titleZh = "布鲁伊", category = "动漫", groupKey = "tmdb:tv:9999"),
        )
        val groups = LibraryGrouper.group(files)
        assertEquals(1, groups.size)
        assertEquals("p2", groups[0].poster) // 第一集无海报 → 用第二张
    }

    @Test fun fallbackByQueryWordWhenNoGroupKeyAndCategoryDefaultsToOther() {
        // 未刮削（无 groupKey/category/poster），靠片名兜底归组；category 兜底为 "其他"
        val files = listOf(
            file("1", "The Terminal List S02E01.mkv"),
            file("2", "The Terminal List S02E02.mkv"),
        )
        val groups = LibraryGrouper.group(files)
        assertEquals(1, groups.size)
        assertEquals(2, groups[0].episodes.size)
        assertEquals("The Terminal List", groups[0].title)
        assertEquals("其他", groups[0].category)
        assertNull(groups[0].poster)
        assertEquals("q:the terminal list", groups[0].key)
    }

    @Test fun emptyInputReturnsEmpty() {
        assertEquals(0, LibraryGrouper.group(emptyList()).size)
    }
}
