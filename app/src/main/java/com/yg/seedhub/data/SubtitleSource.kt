package com.yg.seedhub.data

import android.content.Context

/**
 * 字幕统一出口：**优先 ASSRT（有 token 时）→ 兜底 SubtitleCat**。
 *
 * 上层（ViewModel / 整剧流程）只调 [fetch]，不关心具体来源；返回里带 source 名便于在结果里标注。
 */
data class SubtitleFetch(
    val bytes: ByteArray,
    val lang: String,
    val source: String,
    /** 附注（如 ASSRT 返回的是整季合集、未含本集集号）。可为空。 */
    val warning: String? = null,
)

object SubtitleSource {

    /**
     * 取一集/一个查询的字幕字节。
     *
     * @param ctx        上下文（保留给未来落盘相关扩展；字节链路本身不落盘）
     * @param query      搜索词，如 "The Agency S01E02" 或片名
     * @param assrtToken ASSRT Token；为空则跳过 ASSRT，直接走 SubtitleCat
     * @param season     集号-季（可选）。给出则两源都做「集号精确匹配」，绝不拿别的集硬凑
     * @param episode    集号-集（可选）
     * @return 成功返回 [SubtitleFetch]；两源都失败返回 null
     */
    suspend fun fetch(
        ctx: Context,
        query: String,
        assrtToken: String?,
        season: Int? = null,
        episode: Int? = null,
    ): SubtitleFetch? {
        // 1) 优先 ASSRT（国内源）
        if (!assrtToken.isNullOrBlank()) {
            // ASSRT 不支持集号精确匹配、主要靠片名/文件名搜 → 剥掉查询末尾的 SxxExx / 1x02，
            // 用干净片名搜索，再由 season/episode 在 AssrtService 内部做集号过滤（冲突跳过 / 整季合集记警告）。
            val assrtQuery = stripEpisodeTag(query)
            val a = try {
                AssrtService.fetchBestSubtitle(assrtQuery, assrtToken, season, episode)
            } catch (_: Exception) {
                null
            }
            if (a != null && a.bytes.isNotEmpty()) {
                return SubtitleFetch(a.bytes, a.lang, "ASSRT", a.warning)
            }
        }

        // 2) 兜底 SubtitleCat
        val c = try {
            SubtitleService.fetchBytes(
                query = query,
                season = season,
                episode = episode,
                matches = { t, s, e -> SeriesSubtitleService.matchesEpisode(t, s, e) },
            )
        } catch (_: Exception) {
            null
        }
        if (c != null && c.first.isNotEmpty()) {
            return SubtitleFetch(c.first, c.second, "SubtitleCat")
        }

        // 3) 全部失败
        return null
    }

    /** 剥掉查询末尾的季集号（S01E02 / 1x02 / 第02集 / EP02），保留干净片名给 ASSRT 搜索。 */
    internal fun stripEpisodeTag(query: String): String {
        var s = query.trim()
        s = s.replace(Regex("(?i)\\s*S\\d{1,2}\\s*E\\d{1,3}\\s*$"), "")
        s = s.replace(Regex("(?i)\\s*\\d{1,2}x\\d{1,3}\\s*$"), "")
        s = s.replace(Regex("\\s*第\\s*\\d{1,3}\\s*[集话]\\s*$"), "")
        s = s.replace(Regex("(?i)\\s*EP?\\s*\\d{1,3}\\s*$"), "")
        return s.trim().ifBlank { query.trim() }
    }
}
