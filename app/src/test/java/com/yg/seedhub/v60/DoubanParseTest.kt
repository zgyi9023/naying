package com.yg.seedhub.v60

import com.yg.seedhub.data.DoubanBrowseService
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DoubanBrowseService 纯解析单测（**不联网**）：写死 JSON，验证
 *  - chart top_list（数组）解析出 DoubanCard（id/title/score/rank/types/regions/actors/year/url 齐全）
 *  - search_subjects（对象 -> subjects）解析出 DoubanCard（rate/cover/title/url/id/episodes_info）
 *  - rating 为 [score,votes]；空/0 -> null；release_date -> year
 */
class DoubanParseTest {

    private val chartJson = """
    [
      {
        "rating": ["9.7", 2890123],
        "rank": 1,
        "cover_url": "https://img1.doubanio.com/view/photo/s_ratio_poster/public/p111.jpg",
        "id": "1292052",
        "types": ["剧情", "犯罪"],
        "regions": ["美国"],
        "title": "肖申克的救赎",
        "url": "https://movie.douban.com/subject/1292052/",
        "release_date": "1994-09-10",
        "vote_count": 2890123,
        "actors": ["蒂姆·罗宾斯", "摩根·弗里曼"]
      },
      {
        "rating": [],
        "rank": 2,
        "cover_url": "https://img1.doubanio.com/view/photo/s_ratio_poster/public/p222.jpg",
        "id": "1291546",
        "types": ["剧情", "爱情"],
        "regions": ["中国香港"],
        "title": "霸王别姬",
        "url": "https://movie.douban.com/subject/1291546/",
        "release_date": "1993-01-01",
        "vote_count": 2000000,
        "actors": ["张国荣"]
      }
    ]
    """.trimIndent()

    private val subjectsJson = """
    {
      "subjects": [
        {
          "episodes_info": "24集全",
          "rate": "8.9",
          "cover": "https://img2.doubanio.com/view/photo/s_ratio_poster/public/p333.jpg",
          "title": "某热门剧",
          "url": "https://movie.douban.com/subject/333/",
          "id": "333",
          "playable": true
        },
        {
          "episodes_info": "",
          "rate": "0",
          "cover": "https://img2.doubanio.com/view/photo/s_ratio_poster/public/p444.jpg",
          "title": "未评分新片",
          "url": "https://movie.douban.com/subject/444/",
          "id": "444",
          "playable": false
        }
      ]
    }
    """.trimIndent()

    @Test
    fun parseChartArrayFields() {
        val cards = DoubanBrowseService.parseChartArray(JSONArray(chartJson))
        assertEquals(2, cards.size)

        val first = cards[0]
        assertEquals("1292052", first.id)
        assertEquals("肖申克的救赎", first.title)
        assertEquals("9.7", first.score)
        assertEquals(1, first.rank)
        assertEquals(listOf("剧情", "犯罪"), first.types)
        assertEquals(listOf("美国"), first.regions)
        assertEquals(listOf("蒂姆·罗宾斯", "摩根·弗里曼"), first.actors)
        assertEquals("1994", first.year)
        assertEquals("https://movie.douban.com/subject/1292052/", first.doubanUrl)
        assertTrue(first.cover!!.startsWith("https://img1.doubanio.com"))

        // 空 rating -> null；rank 仍解析
        val second = cards[1]
        assertNull(second.score)
        assertEquals(2, second.rank)
        assertEquals("1993", second.year)
    }

    @Test
    fun parseSubjectsFields() {
        val cards = DoubanBrowseService.parseSubjects(JSONObject(subjectsJson))
        assertEquals(2, cards.size)

        val first = cards[0]
        assertEquals("333", first.id)
        assertEquals("某热门剧", first.title)
        assertEquals("8.9", first.score)
        assertNull(first.rank)                    // search_subjects 无 rank
        assertEquals("24集全", first.episodesInfo)
        assertEquals("https://movie.douban.com/subject/333/", first.doubanUrl)
        assertTrue(first.types.isEmpty())         // search_subjects 无 types

        // rate "0" -> null；空 episodes_info -> null
        val second = cards[1]
        assertNull(second.score)
        assertNull(second.episodesInfo)
    }

    @Test
    fun categoryPresetsNotEmpty() {
        val presets = DoubanBrowseService.categoryPresets()
        assertTrue(presets.isNotEmpty())
        assertTrue(presets.any { it.type == "tv" })
        assertTrue(DoubanBrowseService.MOVIE_GENRES.any { it.first == "剧情" && it.second == 11 })
    }
}
