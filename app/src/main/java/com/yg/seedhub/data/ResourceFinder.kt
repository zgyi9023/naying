package com.yg.seedhub.data

import com.yg.seedhub.data.model.MovieDetail
import com.yg.seedhub.data.model.PanSouItem
import com.yg.seedhub.data.model.ResourceItem
import com.yg.seedhub.data.model.ResourceKind
import com.yg.seedhub.data.net.CloudflareBlockedException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 「找资源」统一入口（v6.0，供 UI 层调用）：
 *  1) 先走 SeedHub：搜索 -> 取第一个 -> 详情 -> 拿 MAGNET 资源；
 *  2) SeedHub 无磁力（或搜索空 / 抛异常 / Cloudflare 拦截）时，用 PanSou 盘搜兜底；
 *  3) 都空 -> Empty(reason)。
 *
 * 全部 try/catch 包住，任何异常都转成盘搜兜底，绝不把异常抛给 UI。
 */
object ResourceFinder {

    sealed class FindResult {
        /** SeedHub 有磁力 */
        data class SeedHub(val detail: MovieDetail, val magnets: List<ResourceItem>) : FindResult()

        /** 盘搜兜底 */
        data class PanSou(val items: List<PanSouItem>) : FindResult()

        /** 都没有 */
        data class Empty(val reason: String) : FindResult()
    }

    /**
     * 找资源。
     * @param repo  SeedHub 仓库（只读其公开方法 search / fetchDetail）
     * @param title 片名（原始，直接用于搜索关键词）
     * @param year  年份（预留，当前不改搜索关键词）
     */
    suspend fun find(repo: SeedHubRepository, title: String, year: String? = null, allowSeedHub: Boolean = true): FindResult {
        val kw = title.trim()
        if (kw.isBlank()) return FindResult.Empty("片名为空")

        // 无站内 Cookie（未过 CF 验证）时直接走盘搜，避免卡在 WebView 验证上干等
        if (!allowSeedHub) {
            val pan = PanSouService.search(kw)
            return if (pan.isNotEmpty()) FindResult.PanSou(pan) else FindResult.Empty("SeedHub 未验证，盘搜也无结果")
        }

        var detail: MovieDetail? = null
        // SeedHub 尝试加 8s 超时：一旦被 Cloudflare/WebView 拖住，超时即转盘搜兜底，避免用户干等。
        val seedAttempt: List<ResourceItem>? = withTimeoutOrNull(6_000L) {
            try {
                val first = repo.search(kw).firstOrNull() ?: return@withTimeoutOrNull emptyList()
                val d = repo.fetchDetail(first.id)
                detail = d
                d.resources.filter { it.kind == ResourceKind.MAGNET }
            } catch (e: CloudflareBlockedException) {
                emptyList() // Cloudflare 拦截 -> 走盘搜
            } catch (e: Exception) {
                emptyList() // 任何网络/解析异常 -> 走盘搜
            }
        }
        val magnets: List<ResourceItem> = seedAttempt ?: emptyList() // 超时 -> 空（走盘搜）

        // SeedHub 有磁力且有详情 -> 直接返回
        val d = detail
        if (magnets.isNotEmpty() && d != null) {
            return FindResult.SeedHub(d, magnets)
        }

        // PanSou 兜底
        val panItems = PanSouService.search(kw)
        if (panItems.isNotEmpty()) return FindResult.PanSou(panItems)

        // 都空
        return FindResult.Empty("SeedHub 无磁力，盘搜也无结果")
    }
}
