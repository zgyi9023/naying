package com.yg.seedhub.data

import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder

/**
 * TVmaze 刮削（免费、无需 API key，覆盖英文剧名；豆瓣对纯英文剧名基本搜不到时的兜底）。
 *
 * 接口：GET https://api.tvmaze.com/search/shows?q=<urlencoded>
 *  - 返回 JSON 数组，每项形如 { score, show: { name, premiered, image:{original,medium}, rating:{average}, ... } }
 *  - 取第 1 个 result 的 show：
 *      name          -> title（英文名）
 *      premiered     -> year（取前 4 位）
 *      image.original（或 medium）-> poster（static.tvmaze.com 直链，真 JPEG，无需 Referer）
 *      rating.average -> rating
 *  - 无结果或任何异常返回 null（永不抛，交给上层兜底）。
 */
object TvmazeScraper {

    data class Result(
        val title: String,
        val year: String?,
        val poster: String?,
        val rating: String?,
    )

    private const val SEARCH_URL = "https://api.tvmaze.com/search/shows"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    /** 按关键词查 TVmaze 剧集，返回最佳一条；无结果或异常返回 null。 */
    suspend fun search(query: String): Result? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext null
        val url = "$SEARCH_URL?q=" + URLEncoder.encode(q, "UTF-8")
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .get()
            .build()
        val body = try {
            Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                r.body?.string() ?: ""
            }
        } catch (e: Exception) {
            return@withContext null
        }
        val arr: JSONArray = try {
            JSONArray(body)
        } catch (e: Exception) {
            return@withContext null
        }
        if (arr.length() == 0) return@withContext null

        val show = arr.optJSONObject(0)?.optJSONObject("show") ?: return@withContext null
        val name = show.optString("name", "").trim()
        if (name.isBlank()) return@withContext null

        val year = show.optString("premiered", "").trim()
            .takeIf { it.length >= 4 }?.substring(0, 4)?.takeIf { it.all(Char::isDigit) }

        val img = show.optJSONObject("image")
        val poster = img?.optString("original", "")?.trim()?.takeIf { it.isNotBlank() }
            ?: img?.optString("medium", "")?.trim()?.takeIf { it.isNotBlank() }

        val rating = show.optJSONObject("rating")?.optDouble("average", Double.NaN)
            ?.takeIf { !it.isNaN() }?.let { r ->
                if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
            }

        Result(title = name, year = year, poster = poster, rating = rating)
    }
}
