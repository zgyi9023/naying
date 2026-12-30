package com.yg.seedhub.data

import com.yg.seedhub.data.model.MovieCard
import com.yg.seedhub.data.model.MovieDetail
import com.yg.seedhub.data.model.ResourceKind
import com.yg.seedhub.data.model.CloudShare
import com.yg.seedhub.data.net.CloudflareBlockedException
import com.yg.seedhub.data.net.Http
import com.yg.seedhub.data.net.NetworkException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jsoup.Jsoup

/**
 * SeedHub 数据访问层。所有请求携带 WebView 里拿到的 Cookie（含 cf_clearance），
 * 从而绕过 Cloudflare 的 403 挑战。
 *
 * 站点常换域名，请求会依次尝试：生效域名(siteHost) → baseUrl → 已知镜像域名，
 * 谁返回 200 就用谁，并把该域名与最新 Cookie 写回，便于下次直接用。
 *
 * @param cookieProvider 返回形如 "cf_clearance=...; PHPSESSID=..." 的 Cookie 头，可为空
 * @param baseUrlProvider 站点根地址（优先返回 WebView 判定出的生效域名）
 * @param cookieSink 收到服务端下发的更新 Cookie 时回写（用于自动续期 cf_clearance 等）
 */
class SeedHubRepository(
    private val cookieProvider: () -> String?,
    private val baseUrlProvider: () -> String,
    private val cookieSink: (String) -> Unit = {},
    private val webViewCtx: android.content.Context? = null,
) {
    private fun norm(u: String) = u.trim().trimEnd('/')

    // 一旦 OkHttp 被 Cloudflare 拦过，后续优先走 WebView（避免反复 403 拖慢）
    @Volatile private var preferWebView = false

    /** 调试用：强制走 WebView 抓取（验证 WebView 通道是否可用）。 */
    fun forceWebViewFetcher() { preferWebView = true }

    /** 候选站点根地址（去重，保持顺序） */
    private fun candidateBases(): List<String> {
        val primary = norm(baseUrlProvider())
        val host = runCatching { java.net.URI(primary).host }.getOrNull()
        val set = LinkedHashSet<String>()
        set.add(primary)
        if (!host.isNullOrBlank() && host != "sidhub.cc" && host != "www.sidhub.cc") {
            set.add("https://$host")
        }
        set.add("https://sidhub.cc")
        set.add("https://www.sidhub.cc")
        set.add("https://www.seedhub.cc")
        return set.toList()
    }

    private fun buildRequest(base: String, path: String): Request {
        val b = Request.Builder()
            .url(if (path.startsWith("http")) path else base + path)
            .header("User-Agent", Http.SITE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Referer", base + "/")
        cookieProvider()?.takeIf { it.isNotBlank() }?.let { b.header("Cookie", it) }
        return b.build()
    }

    /**
     * 抓取 HTML：优先 OkHttp（快）；若被 Cloudflare 403，则改用 WebView 浏览器内核抓取（最稳，
     * 指纹/Cookie/IP 与通过验证的浏览器一致）。成功后记住走 WebView，避免反复 403。
     */
    private suspend fun getHtml(path: String): String {
        val primary = norm(baseUrlProvider())
        val fullUrl = if (path.startsWith("http")) path else primary + path
        // 若已确定 OkHttp 会 403，直接走 WebView
        if (preferWebView && webViewCtx != null) {
            return fetchViaWebView(fullUrl)
        }
        try {
            return getHtmlOkHttp(path)
        } catch (e: CloudflareBlockedException) {
            if (webViewCtx == null) throw e
            preferWebView = true
            return fetchViaWebView(fullUrl)
        }
    }

    private suspend fun fetchViaWebView(fullUrl: String): String {
        val ctx = webViewCtx ?: throw CloudflareBlockedException(fullUrl)
        val body = try {
            WebViewFetcher.fetch(ctx, fullUrl)
        } catch (e: Exception) {
            throw NetworkException("WebView 抓取失败：${e.message}", e)
        }
        if (body.contains("Just a moment") || body.contains("cf-mitigated") ||
            body.length < 500 && body.contains("Performing security verification")
        ) {
            throw CloudflareBlockedException(fullUrl)
        }
        // WebView 已自动过验证：把 cf_clearance 等 Cookie 回写，后续 OkHttp 可直接复用
        runCatching {
            android.webkit.CookieManager.getInstance().getCookie(fullUrl)
                ?.takeIf { it.isNotBlank() }?.let { cookieSink(it) }
        }
        return body
    }

    /**
     * 依次尝试候选域名抓取；命中 200 就返回，并把实际使用的域名与（若有更新）Cookie 回写。
     * 全部失败时抛出最后一次的真实异常（403 -> CloudflareBlockedException）。
     */
    private suspend fun getHtmlOkHttp(path: String): String = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        var sawCloudflare = false
        for (base in candidateBases()) {
            val req = buildRequest(base, path)
            val resp = try {
                Http.client.newCall(req).execute()
            } catch (e: Exception) {
                lastError = NetworkException("网络请求失败：${e.message}", e)
                continue
            }
            resp.use { r ->
                val body = r.body?.string() ?: ""
                if (r.code == 403 || body.contains("cf-mitigated") || body.contains("Just a moment")) {
                    sawCloudflare = true
                    lastError = CloudflareBlockedException(req.url.toString())
                    return@use
                }
                if (!r.isSuccessful) {
                    lastError = NetworkException("HTTP ${r.code}")
                    return@use
                }
                // 成功：回写最新 Cookie（服务端可能刷新 cf_clearance），并记住可用域名交给上层
                val setCookies = r.headers.values("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    val prev = cookieProvider().orEmpty()
                    val map = LinkedHashMap<String, String>()
                    prev.split(";").forEach { part ->
                        val kv = part.trim()
                        if (kv.contains("=")) map[kv.substringBefore("=").trim()] = kv.substringAfter("=")
                    }
                    setCookies.forEach { sc ->
                        val first = sc.substringBefore(";").trim()
                        if (first.contains("=")) map[first.substringBefore("=").trim()] = first.substringAfter("=")
                    }
                    if (map.isNotEmpty()) cookieSink(map.entries.joinToString("; ") { "${it.key}=${it.value}" })
                }
                return@withContext body
            }
        }
        if (sawCloudflare) throw CloudflareBlockedException("sidhub")
        throw lastError ?: NetworkException("请求失败")
    }



    suspend fun fetchHome(page: Int = 1, order: String? = null): List<MovieCard> {
        val q = buildString {
            append("/?page=").append(page)
            if (!order.isNullOrBlank()) append("&order=").append(order)
        }
        return SeedHubParser.parseMovieList(getHtml(q))
    }

    suspend fun fetchCategory(catId: Int, page: Int = 1, typeId: Int? = null, order: String? = null): List<MovieCard> =
        fetchCategoryPage(catId, page, typeId, null, order).first

    /** 分类页：返回 (片单, 侧边栏筛选)。type 与 tag 二选一（网站路径结构决定）。 */
    suspend fun fetchCategoryPage(
        catId: Int, page: Int = 1, typeId: Int? = null, tagId: Int? = null, order: String? = null
    ): Pair<List<MovieCard>, SeedHubParser.CategoryFilters> {
        val path = buildString {
            append("/categories/").append(catId)
            if (typeId != null) append("/types/").append(typeId)
            else if (tagId != null) append("/tags/").append(tagId)
            append("/movies/?page=").append(page)
            if (!order.isNullOrBlank()) append("&order=").append(order)
        }
        val html = getHtml(path)
        return SeedHubParser.parseMovieList(html) to SeedHubParser.parseCategoryFilters(html, catId)
    }

    suspend fun search(keyword: String, page: Int = 1): List<MovieCard> {
        // SeedHub 的搜索结果是 /s/<关键词>/ 页面（不是 ?s=，后者只会返回首页）
        val enc = java.net.URLEncoder.encode(keyword.trim(), "UTF-8").replace("+", "%20")
        // 分页：第 1 页 /s/<kw>/，后续页尝试 /s/<kw>/page/N/（站点若忽略分页会返回重复内容，
        // 上层按 id 去重后 addedCount=0 -> 判定没有更多，不会死循环）。
        val path = if (page <= 1) "/s/$enc/" else "/s/$enc/page/$page/"
        return SeedHubParser.parseMovieList(getHtml(path))
    }

    suspend fun fetchDetail(id: String): MovieDetail {
        val html = getHtml("/movies/$id/")
        return SeedHubParser.parseDetail(html, id)
    }

    /** 解析 link_start 页面得到 magnet 链接 */
    suspend fun resolveMagnet(seedId: String): String {
        val html = getHtml("/link_start/?seed_id=$seedId")
        return SeedHubParser.extractMagnet(html)
            ?: throw NetworkException("未能解析出磁力链接（seed_id=$seedId）")
    }

    /**
     * 解析详情页网盘分享（夸克/百度/迅雷/UC/阿里）：先 parsePanLinks 拿到 pan_id 跳转链接，
     * 再逐个请求 link_start 页解析真实分享地址。每类最多解析 5 条，避免几百条链接打爆站点；
     * 解析失败的保留 link_start 完整地址，点开仍可跳转。直链（页面直接露出的 pan 地址）也一并收。
     */
    /** 按需解析一条网盘跳转链接为真实分享地址（详情页点转存/复制时用） */
    suspend fun resolvePanLink(link: CloudShare): CloudShare {
        if (!link.url.contains("link_start")) return link
        val html = getHtml(link.url)
        val resolved = SeedHubParser.extractPanUrl(html)
            ?: throw NetworkException("未能解析出分享链接，站点可能需要验证")
        return link.copy(url = resolved)
    }

    suspend fun fetchCloudShares(id: String): List<CloudShare> {
        val html = getHtml("/movies/$id/")
        val panLinks = SeedHubParser.parsePanLinks(html)
        val perKind = HashMap<ResourceKind, Int>()
        val out = ArrayList<CloudShare>()
        for (link in panLinks) {
            val n = perKind.getOrDefault(link.provider, 0)
            if (n >= 5) continue
            perKind[link.provider] = n + 1
            val resolved = try {
                SeedHubParser.extractPanUrl(getHtml(link.url))
            } catch (_: Exception) { null }
            out.add(
                if (resolved != null) link.copy(url = resolved)
                else link.copy(url = norm(baseUrlProvider()) + link.url)
            )
        }
        // 页面上直接露出的分享直链（兜底，去重）
        val doc = Jsoup.parse(html)
        doc.select("a[href]").forEach { a ->
            val href = a.attr("href")
            val kind = when {
                href.contains("pan.baidu.com") -> ResourceKind.BAIDU
                href.contains("pan.quark.cn") -> ResourceKind.QUARK
                href.contains("aliyundrive.com") || href.contains("alipan.com") -> ResourceKind.ALI
                href.contains("drive.uc.cn") -> ResourceKind.UC
                href.contains("pan.xunlei.com") -> ResourceKind.XUNLEI
                else -> null
            } ?: return@forEach
            if (out.none { it.url == href }) {
                out.add(CloudShare(kind, href, null, a.text().trim()))
            }
        }
        return out
    }
}
