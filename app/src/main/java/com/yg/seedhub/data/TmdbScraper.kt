package com.yg.seedhub.data

import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * TMDB 刮削（The Movie Database）。免费、覆盖中英文、海报带中文名/评分/年份。
 * 用户可在「我的 → TMDB API Key」里填/改密钥；默认内置一把，失效或想用自备 key 时替换即可。
 *
 * 接口：GET https://api.themoviedb.org/3/search/multi?api_key=KEY&query=..&language=zh-CN
 * 海报：https://image.tmdb.org/t/p/w500 + poster_path（可直接加载，无需 Referer）。
 */
object TmdbScraper {

    /** 内置默认密钥（YG 提供）。可在设置里覆盖。 */
    const val DEFAULT_KEY = "" // 在 App 设置里填自己的 TMDB API Key
    private const val IMG_BASE = "https://image.tmdb.org/t/p/w500"

    data class Result(
        val title: String,          // 展示名（zh-CN 优先，无中文翻译时回退原名）
        val originalTitle: String?, // 原名（英文）
        val year: String?,
        val poster: String?,
        val rating: String?,
        val tmdbId: String? = null,       // TMDB id（同剧分组的稳定键）
        val mediaType: String? = null,    // "movie" / "tv"
        val genres: List<Int> = emptyList(), // genre_ids（分类用）
    )

    /** (mediaType, genres) → 分类。movie→电影；tv 含 16 动画→动漫、含 10764 真人秀→综艺、含 99 纪录→纪录片；其余 tv→剧集；其它→其他。 */
    fun categoryOf(mediaType: String?, genres: List<Int>): String {
        return when (mediaType) {
            "movie" -> "电影"
            "tv" -> when {
                genres.contains(16) -> "动漫"
                genres.contains(10764) -> "综艺"
                genres.contains(99) -> "纪录片"
                else -> "剧集"
            }
            else -> "其他"
        }
    }

    /**
     * 返回所有带海报的 movie/tv 候选（不排序、不选单个）。
     * 复用原解析逻辑，把「只取第一个」改为返回整个列表，供上层做多候选打分。
     */
    suspend fun searchCandidates(query: String, apiKey: String): List<Result> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext emptyList()
            val key = apiKey.ifBlank { DEFAULT_KEY }
            val url = "https://api.themoviedb.org/3/search/multi?api_key=" + URLEncoder.encode(key, "UTF-8") +
                "&query=" + URLEncoder.encode(q, "UTF-8") + "&language=zh-CN&include_adult=false"
            val body = try {
                val req = Request.Builder().url(url).header("User-Agent", Http.DESKTOP_UA).get().build()
                Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext emptyList()
                    r.body?.string() ?: ""
                }
            } catch (_: Exception) {
                return@withContext emptyList()
            }
            val arr = try { JSONObject(body).optJSONArray("results") } catch (_: Exception) { null }
                ?: return@withContext emptyList()
            val out = ArrayList<Result>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val posterPath = o.optString("poster_path", "")
                // 注意：TMDB 的 poster_path 可能是 JSON null，optString 会返回字符串 "null"，
                // 必须一并排除，否则会拼出 ".../w500null" 的假海报（卡片空白却算已刮削）。
                if (posterPath.isBlank() || posterPath == "null") continue
                val mt = o.optString("media_type", "")
                if (mt != "movie" && mt != "tv") continue
                val name = o.optString("title", "").ifBlank { o.optString("name", "") }
                val orig = o.optString("original_title", "").ifBlank { o.optString("original_name", "") }
                val date = o.optString("release_date", "").ifBlank { o.optString("first_air_date", "") }
                val yr = date.take(4).takeIf { it.length == 4 && it.all { c -> c.isDigit() } }
                val vote = o.optDouble("vote_average", 0.0)
                val tid = o.optInt("id", 0).takeIf { it > 0 }?.toString()
                val genreArr = o.optJSONArray("genre_ids")
                val genreIds = ArrayList<Int>()
                if (genreArr != null) {
                    for (g in 0 until genreArr.length()) {
                        val gv = genreArr.optInt(g, 0)
                        if (gv > 0) genreIds.add(gv)
                    }
                }
                out.add(
                    Result(
                        title = name.ifBlank { orig },
                        originalTitle = orig.takeIf { it.isNotBlank() && it != name },
                        year = yr,
                        poster = IMG_BASE + posterPath,
                        rating = vote.takeIf { it > 0 }?.let {
                            if (it == it.toInt().toDouble()) it.toInt().toString() else String.format("%.1f", it)
                        },
                        tmdbId = tid,
                        mediaType = mt,
                        genres = genreIds
                    )
                )
            }
            out
        }

    /**
     * 用关键词查 TMDB（电影+剧集多类型），返回单个最佳（保留旧调用点语义）。
     * @param year 若给，匹配年份的结果排最前
     */
    suspend fun search(query: String, year: String?, apiKey: String): Result? {
        val list = searchCandidates(query, apiKey)
        if (list.isEmpty()) return null
        if (year == null) return list.first()
        return list.firstOrNull { it.year == year } ?: list.first()
    }
}
