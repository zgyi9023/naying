package com.yg.seedhub.data

import com.yg.seedhub.data.model.DoubanCard
import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * 豆瓣浏览服务（v6.0，免费无 key，已实测可用）。
 *
 * 两个接口：
 *  1) 分类榜（带 rank）：GET /j/chart/top_list?type=<genreId>&interval_id=100:90&action=&start=&limit=
 *     返回 JSON 数组，每项有 rating:[score,votes] / rank / cover_url / id / types / regions / title / url / release_date / vote_count / actors。
 *  2) 热门/最新/高分（无 rank）：GET /j/search_subjects?type=movie|tv&tag=<热门>&page_limit=&page_start=
 *     返回 {"subjects":[{episodes_info, rate, cover, title, url, id, playable, ...}]}。
 *
 * ⚠️ 必须带浏览器 UA + Referer: https://movie.douban.com/，否则被拒。
 * ⚠️ 海报 doubanio 在 Coil 加载时需带同样 Referer（UI 层 ImageLoader 已有），这里只管返回 URL。
 *
 * 任一异常都返回空列表，绝不抛出，保证首页浏览不因豆瓣抖动而崩。
 */
object DoubanBrowseService {

    private const val UA = Http.DESKTOP_UA
    private const val REFERER = "https://movie.douban.com/"
    private const val CHART_URL = "https://movie.douban.com/j/chart/top_list"
    private const val SEARCH_URL = "https://movie.douban.com/j/search_subjects"

    /** 电影分类（豆瓣 chart 的 type id） */
    val MOVIE_GENRES: List<Pair<String, Int>> = listOf(
        "剧情" to 11, "喜剧" to 24, "动作" to 5, "爱情" to 13, "科幻" to 17, "动画" to 25,
        "悬疑" to 10, "惊悚" to 19, "恐怖" to 20, "纪录片" to 1, "犯罪" to 3, "战争" to 22,
        "冒险" to 15, "奇幻" to 16, "历史" to 4, "传记" to 2, "家庭" to 28, "音乐" to 14, "古装" to 30,
    )

    /**
     * 首页「豆瓣分类/排名」的默认展示配置。
     * @param name 展示名
     * @param type movie / tv
     * @param tag  search_subjects 的 tag（热门 / 最新 / 豆瓣高分）
     */
    data class BrowsePreset(val name: String, val type: String, val tag: String)

    /** 默认展示：电影/剧集的 热门 / 最新 / 高分。 */
    fun categoryPresets(): List<BrowsePreset> = listOf(
        BrowsePreset("电影热门榜", "movie", "热门"),
        BrowsePreset("电影最新", "movie", "最新"),
        BrowsePreset("电影高分", "movie", "豆瓣高分"),
        BrowsePreset("剧集热门榜", "tv", "热门"),
        BrowsePreset("剧集最新", "tv", "最新"),
        BrowsePreset("剧集高分", "tv", "豆瓣高分"),
    )

    // ---------------- 分类榜 ----------------

    /**
     * 电影/剧集分类榜（返回带 rank 的排名列表）。
     * @param genreId 豆瓣 chart 的 type（见 [MOVIE_GENRES]）
     */
    suspend fun chartList(genreId: Int, start: Int = 0, limit: Int = 20): List<DoubanCard> =
        withContext(Dispatchers.IO) {
            val url = "$CHART_URL?type=$genreId&interval_id=100:90&action=&start=$start&limit=$limit"
            val body = get(url) ?: return@withContext emptyList()
            val arr: JSONArray = try {
                JSONArray(body)
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            parseChartArray(arr)
        }

    /**
     * 电影「热门榜」排行（首页默认榜，带 rank）。UI 层以 chartMovieRank(limit=30) 调用。
     * 豆瓣 chart 需要具体 type，默认取 11（剧情，最贴近大众总榜的近似口径）。
     */
    suspend fun chartMovieRank(genreId: Int = 11, start: Int = 0, limit: Int = 20): List<DoubanCard> =
        chartList(genreId, start, limit)

    /** 纯解析（供单测）：把 chart top_list 的 JSON 数组转成卡片列表。 */
    fun parseChartArray(arr: JSONArray): List<DoubanCard> {
        val out = ArrayList<DoubanCard>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            val title = o.optString("title", "").trim()
            if (id.isBlank() || title.isBlank()) continue
            out.add(
                DoubanCard(
                    id = id,
                    title = title,
                    cover = o.optString("cover_url", "").trim().takeIf { it.isNotBlank() },
                    score = ratingScore(o.optJSONArray("rating")),
                    rank = if (o.has("rank") && !o.isNull("rank")) o.optInt("rank", 0).takeIf { it > 0 } else null,
                    types = stringList(o.optJSONArray("types")),
                    regions = stringList(o.optJSONArray("regions")),
                    actors = stringList(o.optJSONArray("actors")),
                    year = yearFrom(o.optString("release_date", "")),
                    doubanUrl = o.optString("url", "").trim().takeIf { it.isNotBlank() },
                    episodesInfo = null,
                )
            )
        }
        return out
    }

    // ---------------- 热门 / 最新 / 高分 ----------------

    /**
     * 热门/最新/高分（type=movie/tv，返回无 rank 的列表）。
     * @param type movie / tv
     * @param tag 热门 / 最新 / 豆瓣高分
     */
    suspend fun searchSubjects(type: String, tag: String, start: Int = 0, limit: Int = 20): List<DoubanCard> =
        withContext(Dispatchers.IO) {
            val t = if (type.isBlank()) "movie" else type.trim()
            val tg = java.net.URLEncoder.encode(tag.trim(), "UTF-8")
            val url = "$SEARCH_URL?type=$t&tag=$tg&page_limit=$limit&page_start=$start"
            val body = get(url) ?: return@withContext emptyList()
            val root: JSONObject = try {
                JSONObject(body)
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            parseSubjects(root)
        }

    /** 纯解析（供单测）：把 search_subjects 的 JSON 对象（含 subjects 数组）转成卡片列表。 */
    fun parseSubjects(root: JSONObject): List<DoubanCard> {
        val arr = root.optJSONArray("subjects") ?: return emptyList()
        val out = ArrayList<DoubanCard>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            val title = o.optString("title", "").trim()
            if (id.isBlank() || title.isBlank()) continue
            val rate = o.optString("rate", "").trim().takeIf { it.isNotBlank() && it != "0" }
            out.add(
                DoubanCard(
                    id = id,
                    title = title,
                    cover = o.optString("cover", "").trim().takeIf { it.isNotBlank() },
                    score = rate,
                    rank = null,
                    types = emptyList(),
                    regions = emptyList(),
                    actors = emptyList(),
                    year = null,
                    doubanUrl = o.optString("url", "").trim().takeIf { it.isNotBlank() },
                    episodesInfo = o.optString("episodes_info", "").trim().takeIf { it.isNotBlank() },
                )
            )
        }
        return out
    }

    // ---------------- 内部工具 ----------------

    private fun get(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", REFERER)
                .get()
                .build()
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                r.body?.string() ?: ""
            }
        } catch (e: Exception) {
            null
        }
    }

    /** rating 是数组 [score, votes]，score 可能是字符串 "9.7" 或数字 9.7；空数组/0 -> null。 */
    private fun ratingScore(arr: JSONArray?): String? {
        if (arr == null || arr.length() == 0) return null
        val s = arr.optString(0, "").trim()
        return s.takeIf { it.isNotBlank() && it != "0" && it != "0.0" }
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }

    /** 从 "2023-01-01" / "2023" 抽年份。 */
    private fun yearFrom(releaseDate: String): String? {
        val m = Regex("(\\d{4})").find(releaseDate.trim()) ?: return null
        return m.groupValues[1]
    }
}
