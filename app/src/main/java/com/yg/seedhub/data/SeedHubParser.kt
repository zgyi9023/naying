package com.yg.seedhub.data

import com.yg.seedhub.data.model.MovieCard
import com.yg.seedhub.data.model.CloudShare
import com.yg.seedhub.data.model.MovieDetail
import com.yg.seedhub.data.model.ResourceItem
import com.yg.seedhub.data.model.ResourceKind
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * 纯解析逻辑（不依赖网络），便于单元测试。
 * 页面结构来自 sidhub.cc（SeedHub，VuePress 静态站）。
 */
object SeedHubParser {

    data class FilterOption(val id: Int, val label: String)
    data class CategoryFilters(val types: List<FilterOption>, val tags: List<FilterOption>)

    /** 解析侧边栏筛选：当前分类的「热门分类」(types) 与「常用标签」(tags，语言/年份)。 */
    fun parseCategoryFilters(html: String, catId: Int): CategoryFilters {
        val doc = Jsoup.parse(html)
        val types = LinkedHashMap<Int, String>()
        val tags = LinkedHashMap<Int, String>()
        val typeRe = Regex("^/categories/$catId/types/(\\d+)/movies/?$")
        val tagRe = Regex("^/categories/$catId/tags/(\\d+)/movies/?$")
        for (a in doc.select("li.sidebar-sub-header a[href]")) {
            val href = a.attr("href").trim()
            val label = a.text().trim()
            if (label.isBlank()) continue
            typeRe.find(href)?.let { types.putIfAbsent(it.groupValues[1].toInt(), label) }
            tagRe.find(href)?.let { tags.putIfAbsent(it.groupValues[1].toInt(), label) }
        }
        return CategoryFilters(
            types.map { FilterOption(it.key, it.value) },
            tags.map { FilterOption(it.key, it.value) }
        )
    }

    /** 解析列表页卡片：div.cover-container > div.cover */
    fun parseMovieList(html: String): List<MovieCard> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<MovieCard>()
        for (cover in doc.select("div.cover-container div.cover")) {
            val a = cover.selectFirst("a.image[href^=/movies/]") ?: continue
            val href = a.attr("href")
            val id = Regex("/movies/(\\d+)").find(href)?.groupValues?.get(1) ?: continue
            val img = a.selectFirst("img")
            val title = (a.attr("title").ifBlank { img?.attr("alt") ?: "" }).trim()
            val lis = cover.select("ul > li")
            val meta = lis.getOrNull(1)?.text()?.trim() ?: ""
            val genres = lis.getOrNull(2)?.select("a")?.map { it.text().trim() } ?: emptyList()
            val rating = lis.getOrNull(3)?.selectFirst("a")?.text()?.trim()
            out.add(
                MovieCard(
                    id = id,
                    title = title,
                    cover = img?.attr("src")?.takeIf { it.isNotBlank() },
                    meta = meta,
                    genres = genres,
                    rating = rating?.takeIf { it.matches(Regex("[0-9.]+")) && it != "0" }
                )
            )
        }
        return out
    }

    /** 解析详情页 */
    fun parseDetail(html: String, id: String): MovieDetail {
        val doc = Jsoup.parse(html)
        val title = doc.selectFirst("h1#cover")?.text()?.replaceFirst(Regex("^#\\s*"), "")?.trim()
            ?: doc.title().replace(" - SeedHub*", "").trim()

        val cover = doc.selectFirst("div.cover-container img")?.attr("src")?.takeIf { it.isNotBlank() }

        // 元信息：详情页在 div.cover-container 下的第一个 ul
        val info = ArrayList<Pair<String, String>>()
        doc.select("div.cover-container > ul > li").forEach { li ->
            val txt = li.text().trim()
            val idx = txt.indexOf(':')
            if (idx in 1..12) {
                info.add(txt.substring(0, idx).trim() to txt.substring(idx + 1).trim())
            }
        }

        // 简介
        val intro = doc.selectFirst("h2#description")?.let { h ->
            Regex("<h2[^>]*id=\"description\"[^>]*>.*?</h2>(.*?)(?:<h2|$)", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.get(1)?.let { Jsoup.parse(it).text().trim() }
        } ?: ""

        // 资源 tab 计数：磁力(129) 百度(0) ...
        val counts = HashMap<ResourceKind, Int>()
        doc.select("nav.nav-links .nav-item a").forEach { a ->
            val m = Regex("(磁力|百度|夸克|迅雷|UC|阿里)\\s*\\((\\d+)\\)").find(a.text())
            if (m != null) {
                val kind = kindOfLabel(m.groupValues[1])
                counts[kind] = m.groupValues[2].toInt()
            }
        }

        val resources = parseSeedList(html)
        return MovieDetail(
            id = id,
            title = title,
            cover = cover,
            info = info,
            intro = intro,
            magnetCount = counts[ResourceKind.MAGNET] ?: resources.size,
            cloudCounts = counts.filterKeys { it != ResourceKind.MAGNET },
            resources = resources,
            cloudShares = parsePanLinks(html)
        )
    }

    /** 解析磁力资源列表：div.seed-list ul.seeds > li */
    fun parseSeedList(html: String): List<ResourceItem> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<ResourceItem>()
        for (li in doc.select("div.seed-list ul.seeds > li")) {
            val a = li.selectFirst("a[href*=/link_start/]") ?: continue
            val seedId = Regex("seed_id=(\\d+)").find(a.attr("href"))?.groupValues?.get(1) ?: continue
            val fullTitle = a.attr("title").ifBlank { a.text() }.trim()
            val size = li.selectFirst("code.size")?.text()?.trim() ?: ""
            val tags = li.select("code.seed-feature").map { it.text().trim() }
            val updated = li.selectFirst("span.create-time")?.text()?.trim()
                ?: li.selectFirst("span[style*=float]")?.text()?.trim() ?: ""
            out.add(ResourceItem(seedId, fullTitle, size, tags, updated, ResourceKind.MAGNET))
        }
        return out
    }

    private fun kindOfLabel(label: String): ResourceKind = when (label) {
        "磁力" -> ResourceKind.MAGNET
        "百度" -> ResourceKind.BAIDU
        "夸克" -> ResourceKind.QUARK
        "迅雷" -> ResourceKind.XUNLEI
        "UC" -> ResourceKind.UC
        "阿里" -> ResourceKind.ALI
        else -> ResourceKind.MAGNET
    }

    /**
     * link_start 页面把磁力以 base64 形式内嵌在 <script> 的 data 变量里：
     *   const data = "bWFnbmV0Oj94dD11cm46YnRpaDozZjFh...";
     * 解码即为 magnet:?xt=urn:btih:xxxx
     */
    fun extractMagnet(linkStartHtml: String): String? {
        // 1) 优先取 const data = "...."，也兼容 JSON 的 "data": "...."
        val m = Regex("const data\\s*=\\s*\"([A-Za-z0-9+/=]+)\"").find(linkStartHtml)
            ?: Regex("\"data\"\\s*:\\s*\"([A-Za-z0-9+/=]+)\"").find(linkStartHtml)
        val b64 = m?.groupValues?.get(1)
            // 2) 兜底：直接找以 bWFnbmV0O 开头（"magnet:" 的 base64）的串
            ?: Regex("bWFnbmV0O[A-Za-z0-9+/=]+").find(linkStartHtml)?.value
            ?: return null
        val decoded = decodeBase64(b64) ?: return null
        return if (decoded.startsWith("magnet:", ignoreCase = true)) decoded.trim() else null
    }


    /**
     * 解析详情页网盘分享链接：站点把分享藏在 /link_start/?redirect_to=pan_id_N 跳转里，
     * a 标签带 data-link="pan.quark.cn" 等域名标明类型（思路借鉴 CaliCastle/seedhub-cli，MIT）。
     * 返回的 CloudShare.url 暂为 link_start 相对路径，需再请求该页解析真实分享地址。
     */
    fun parsePanLinks(html: String): List<CloudShare> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<CloudShare>()
        val seen = HashSet<String>()
        for (a in doc.select("a[href*=/link_start/]")) {
            val href = a.attr("href")
            if (!href.contains("redirect_to=pan_id_")) continue
            if (!seen.add(href)) continue
            val kind = kindOfDomain(a.attr("data-link")) ?: continue
            val title = a.attr("title").ifBlank { a.text() }.trim()
            val code = Regex("提取码[:：\\s]*([A-Za-z0-9]{4})").find(title)?.groupValues?.get(1)
            out.add(CloudShare(kind, href, code, title))
        }
        return out
    }

    private fun kindOfDomain(domain: String): ResourceKind? = when {
        domain.contains("quark") -> ResourceKind.QUARK
        domain.contains("baidu") -> ResourceKind.BAIDU
        domain.contains("xunlei") -> ResourceKind.XUNLEI
        domain.contains("uc.cn") || domain.contains("ucdrive") -> ResourceKind.UC
        domain.contains("alipan") || domain.contains("aliyundrive") -> ResourceKind.ALI
        else -> null
    }

    /** 从 link_start 跳转页 HTML 里提取真实网盘分享地址。 */
    fun extractPanUrl(html: String): String? =
        Regex("""https?://(?:pan\.quark\.cn|pan\.baidu\.com|pan\.xunlei\.com|drive\.uc\.cn|www\.alipan\.com|www\.aliyundrive\.com)[^\s"'<>]+""")
            .find(html)?.value?.trimEnd(')', ']', '}', ',', ';')

    /** 纯 Kotlin base64 解码（避免 android.util 依赖，便于 JVM 单测）。 */
    private fun decodeBase64(input: String): String? = try {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = input.trim().trimEnd('=')
        val bytes = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val v = table.indexOf(c)
            if (v < 0) continue
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                bytes.write((buffer shr bits) and 0xFF)
            }
        }
        String(bytes.toByteArray(), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}
