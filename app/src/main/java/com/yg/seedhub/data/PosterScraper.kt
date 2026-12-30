package com.yg.seedhub.data

/**
 * 统一的影视刮削入口（海报墙用）。
 *
 * v5.2 重写：多候选查询 + 年份硬约束 + 「包含匹配 / 唯一结果」判定，宁可留空不乱配。
 *
 * 关键教训（lead 实测）：TMDB 是**跨语言**解析的——查拉丁名 `Small Town Remedy` 直接返回中文名《小城良方》。
 * 所以绝不能「按候选语言挑中文字段/英文字段去比」或用 0.55 相似度阈值，那会把正确结果误杀。
 * 正确规则：
 *   1) year = yearOf(name)；cands = candidates(name, folder)
 *   2) 对每个候选查 TmdbScraper.searchCandidates（带海报 movie/tv 列表），先按年份硬过滤
 *      （year 非空时只留「结果年份为空 或 结果年份==year」，过滤后为空则该候选跳过）。
 *   3) 在过滤后的结果里找**包含匹配**：候选归一化(norm)后与结果的 title/name/original_title/original_name
 *      归一化后满足 `nq in nc || nc in nq` → 最高置信，立即采用并 return。
 *   4) 没有包含匹配时的兜底：某候选过滤后**只剩 1 条**结果 → 记为 fallback（信任 TMDB 唯一结果，跨语言正确率高）；
 *      多个候选都有 fallback 时取候选顺序最靠前的。
 *   5) 全部候选既无包含匹配、也无唯一结果 → null（宁可留空）。
 *  - TMDB 全落空后仍保留 TVmaze（英文）/ 豆瓣（中文）兜底，同样用「包含匹配 OR 唯一结果」。
 *
 * 兼容：旧调用点 `scrape(query, year, key)` 的 year 落在第 2 参数位。因 JVM 无法区分
 * `(String, String?, String)` 的两种语义（folder 和 year 同型），这里只有一个签名，
 * 运行时若第 2 参数是纯 4 位年份则判定为「年份」而非「文件夹」，旧调用点无需改动即可编译。
 */
object PosterScraper {

    data class Hit(
        val titleZh: String?,
        val titleEn: String?,
        val year: String?,
        val poster: String?,
        val rating: String?,
        // ---- 同剧合并 / 分类（v4.3）----
        val tmdbId: String? = null,
        val mediaType: String? = null,   // "movie" / "tv"
        val category: String? = null,    // 电影/剧集/动漫/综艺/纪录片/其他
        val groupKey: String? = null,    // tmdb:movie:123 / tmdb:tv:456
    )

    /**
     * 新主入口：多候选 + 年份硬约束 + 包含匹配优先 + 唯一结果兜底。
     * @param name   文件名（可含扩展名/季集/技术词/站名）
     * @param folder 所在文件夹（可更干净，可为 null）
     * @param apiKey 用户配置的 TMDB 密钥（空则用内置默认）
     */
    suspend fun scrape(name: String, folder: String?, apiKey: String): Hit? {
        // 兼容旧调用点 scrape(query, year, key)：旧签名把 year 塞在第 2 个参数位。
        // 若第 2 个参数是纯 4 位年份，则当作「年份」而非「文件夹」，且不参与候选生成。
        val yearLikeFolder = folder?.trim()?.takeIf { Regex("^(?:19|20)\\d{2}$").matches(it) }
        val folderForCandidates = if (yearLikeFolder != null) null else folder
        val year = ScrapeQuery.yearOf(name) ?: yearLikeFolder

        var cands = ScrapeQuery.candidates(name, folderForCandidates)
        if (cands.isEmpty()) {
            // 极端兜底：万一 candidates 为空，退回旧清洗
            val fallback = ScrapeQuery.fromFileName(name).first
            cands = if (fallback.isBlank()) return null else listOf(fallback)
        }
        return scrapeCandidates(cands, year, apiKey)
    }

    // ---------------------------------------------------------------- 核心

    private suspend fun scrapeCandidates(cands: List<String>, year: String?, apiKey: String): Hit? {
        // 1) TMDB：先扫全部候选找包含匹配（最高置信，命中即返回），同时记录「唯一结果」兜底。
        var tmdbFallback: Hit? = null
        for (cand in cands) {
            val results = try { TmdbScraper.searchCandidates(cand, apiKey) } catch (_: Exception) { emptyList() }
            if (results.isEmpty()) continue
            val filtered = filterByYear(results, year) { it.year }
            if (filtered.isEmpty()) continue
            // 包含匹配 → 立即采用
            val exact = filtered.firstOrNull { r -> containsMatch(cand, r.title, r.originalTitle) }
            if (exact != null) return exact.toHit()
            // 唯一结果兜底（候选顺序最靠前优先）；弱候选不兜底
            if (filtered.size == 1 && tmdbFallback == null && !ScrapeQuery.isWeakCandidate(cand)) tmdbFallback = filtered[0].toHit()
        }
        if (tmdbFallback != null) return tmdbFallback

        // 2) TVmaze 兜底（英文名）：search 本身返回单条，即「唯一结果」。
        var tvmazeFallback: Hit? = null
        for (cand in cands) {
            val t = try { TvmazeScraper.search(cand) } catch (_: Exception) { null } ?: continue
            if (t.poster.isNullOrBlank()) continue // v5.2.1：无海报不留（避免空白卡）
            if (year != null && t.year != null && t.year != year) continue // 年份硬过滤
            if (containsMatch(cand, t.title)) {
                return Hit(titleZh = null, titleEn = t.title, year = t.year, poster = t.poster, rating = t.rating)
            }
            if (tvmazeFallback == null) {
                tvmazeFallback = Hit(titleZh = null, titleEn = t.title, year = t.year, poster = t.poster, rating = t.rating)
            }
        }
        if (tvmazeFallback != null) return tvmazeFallback

        // 3) 豆瓣兜底（中文名）
        var doubanFallback: Hit? = null
        for (cand in cands) {
            val list = try { DoubanScraper.suggest(cand, year) } catch (_: Exception) { emptyList() }
            val withPoster = list.filter { it.poster != null }
            if (withPoster.isEmpty()) continue
            val filtered = filterByYear(withPoster, year) { it.year }
            if (filtered.isEmpty()) continue
            val exact = filtered.firstOrNull { d -> containsMatch(cand, d.titleZh, d.titleEn) }
            if (exact != null) {
                return Hit(titleZh = exact.titleZh, titleEn = exact.titleEn, year = exact.year, poster = exact.poster, rating = exact.rating)
            }
            if (filtered.size == 1 && doubanFallback == null) {
                val d = filtered[0]
                doubanFallback = Hit(titleZh = d.titleZh, titleEn = d.titleEn, year = d.year, poster = d.poster, rating = d.rating)
            }
        }
        if (doubanFallback != null) return doubanFallback

        return null
    }

    /** 年份硬过滤：year 非空时只留「结果年份为空 或 结果年份==year」。 */
    private inline fun <T> filterByYear(list: List<T>, year: String?, yearOf: (T) -> String?): List<T> {
        if (year == null) return list
        return list.filter { val y = yearOf(it); y == null || y == year }
    }

    /**
     * 包含匹配：候选归一化后与任一字段归一化后满足 `nq in nc || nc in nq`。
     * 归一化 = 小写、只留字母/数字/CJK。任一方过短（<2）无法可靠判断，跳过该字段。
     */
    private fun containsMatch(cand: String, vararg fields: String?): Boolean {
        // v5.2.1：改为「相等 / 前缀」匹配，杜绝短名子串误配
        // （旧版 `nq in nc || nc in nq` 会把 "A Prophet" 误配到 "Childhood of a Prophet"/"Jesiah - Portrait of a Prophet"）。
        // 变长季集/副标题靠前缀命中：The Furious ⊂ The Furious: Pertaruhan；Monster Hunter 本身就是前缀。
        val nq = norm(cand)
        if (nq.length < 2) return false
        for (f in fields) {
            val nc = norm(f)
            if (nc.length < 2) continue
            if (nq == nc) return true
            // 前缀匹配要求短边至少 4 字符，杜绝 "189"⊂"1890"、"202"⊂"2024" 这类误配
            if (minOf(nq.length, nc.length) >= 4 && (nc.startsWith(nq) || nq.startsWith(nc))) return true
        }
        return false
    }

    /** 归一化：小写，只留字母/数字/CJK。 */
    private fun norm(s: String?): String {
        if (s == null) return ""
        val sb = StringBuilder()
        for (c in s.lowercase()) if (c.isLetterOrDigit()) sb.append(c)
        return sb.toString()
    }

    private fun TmdbScraper.Result.toHit(): Hit {
        val gk = if (!mediaType.isNullOrBlank() && !tmdbId.isNullOrBlank()) "tmdb:$mediaType:$tmdbId" else null
        return Hit(
            titleZh = title, titleEn = originalTitle, year = year,
            poster = poster, rating = rating,
            tmdbId = tmdbId, mediaType = mediaType,
            category = TmdbScraper.categoryOf(mediaType, genres),
            groupKey = gk
        )
    }
}
