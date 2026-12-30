package com.yg.seedhub.data

import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder

/**
 * 豆瓣刮削（免费、无需 API key，已实测可用）。
 *
 * 接口：GET https://movie.douban.com/j/subject_suggest?q=<关键词>
 *  - 必须带浏览器 UA，否则被拒。
 *  - 返回 JSON 数组，每项：title(中文名) / sub_title(英文名) / year / img(海报) / id(豆瓣id) / type。
 *
 * ⚠️ 海报坑（关键）：img 指向 img*.doubanio.com，直接 load 会返回 HTTP 418（被防盗链拦截）。
 *    交给 UI 层用 Coil 加载时必须给 ImageLoader 加请求头：
 *        Referer: https://movie.douban.com/
 *    （UA 也建议带上，同样按浏览器 UA 处理。）
 */
object DoubanScraper {

    data class ScrapeResult(
        val titleZh: String,
        val titleEn: String?,
        val year: String?,
        val poster: String?,
        val doubanId: String?,
        val type: String?,
        val rating: String? = null,
        val groupKey: String? = null,
        val category: String? = null,
    )

    private const val SUGGEST_URL = "https://movie.douban.com/j/subject_suggest"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    /**
     * 按关键词查豆瓣候选。
     * @param query 关键词（片名，可带年份）
     * @param year  若传入，则把 year 完全匹配的条目排到最前（其余保持原顺序）
     */
    suspend fun suggest(query: String, year: String? = null): List<ScrapeResult> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext emptyList()
            val url = "$SUGGEST_URL?q=" + URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", "https://movie.douban.com/")
                .get()
                .build()
            val body = try {
                Http.client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext emptyList()
                    r.body?.string() ?: ""
                }
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            val arr: JSONArray = try {
                JSONArray(body)
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            val out = ArrayList<ScrapeResult>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val titleZh = o.optString("title", "").trim()
                if (titleZh.isBlank()) continue
                out.add(
                    ScrapeResult(
                        titleZh = titleZh,
                        titleEn = o.optString("sub_title", "").trim().takeIf { it.isNotBlank() && it != titleZh },
                        year = o.optString("year", "").trim().takeIf { it.isNotBlank() },
                        poster = o.optString("img", "").trim().takeIf { it.isNotBlank() },
                        doubanId = o.optString("id", "").trim().takeIf { it.isNotBlank() },
                        type = o.optString("type", "").trim().takeIf { it.isNotBlank() },
                    )
                )
            }
            if (year.isNullOrBlank()) out
            else out.sortedWith(compareBy { if (it.year == year) 0 else 1 }) // 稳定排序：年份匹配者前置
        }

    /**
     * 从文件名/文件夹名抽出「片名 + 年份」作为豆瓣查询词。
     * 复用 MediaNaming 的去噪逻辑：去扩展名/清晰度/编码/语言等噪声，中文优先保留。
     * 例：`流浪地球2.2023.2160p.WEB-DL.x265.mkv` -> `流浪地球2 2023`
     */
    fun queryFromFileName(name: String): String {
        val raw = name.trim()
        if (raw.isBlank()) return ""
        val stem = MediaNaming.stem(raw)
        // 借 MediaNaming.suggest 拿到清洗后的「标题 (年份) 分辨率」（无扩展名）
        val suggested = MediaNaming.suggest(stem)
        val year = Regex("\\((\\d{4})\\)").find(suggested)?.groupValues?.get(1)
        var title = suggested
            .replace(Regex("\\s*\\(\\d{4}\\)"), "")
            .replace(Regex("(?i)\\s*\\b(2160p|1080p|1080i|720p|576p|480p|4k|8k|2k|1440p|4320p)\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (title.isBlank()) title = stem.trim()
        return listOfNotNull(title.ifBlank { null }, year).joinToString(" ").trim()
    }
}
