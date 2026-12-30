package com.yg.seedhub.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yg.seedhub.data.model.SubtitleCandidate
import com.yg.seedhub.data.model.SubtitleSaved
import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File

/**
 * 在线字幕：从 SubtitleCat 搜索并按语言列出可下载字幕，下载后保存到手机。
 *
 * 关于“下载到视频所在文件夹并改名成视频同名”：115 网盘里的文件无法由本 App 直接写入同目录
 * （那需要 115 上传 + 目录写权限，且只能走 App 登录链路的 ECDH 上传）。因此本 App 的做法是：
 * 下载后把字幕**改成与视频同名**（`视频名.zh.srt`），保存到手机 `Download/纳影字幕/`，
 * 并可在系统文件/播放器里与同名视频放在一起使用。文件名严格 = 视频去掉扩展名 + 语言 + .srt。
 */
object SubtitleService {

    private const val SITE = "https://www.subtitlecat.com"

    private fun langRank(lang: String): Int = when (lang.lowercase()) {
        "zh", "zh-cn", "zh-tw", "chi", "chs", "cht", "cn", "zh-hans", "zh-hant" -> 0
        "en", "eng" -> 1
        else -> 2
    }

    private fun langLabel(lang: String): String = when (lang.lowercase()) {
        "zh", "zh-cn", "zh-tw", "chi", "chs", "cht", "cn", "zh-hans", "zh-hant" -> "中文"
        "en", "eng" -> "英文"
        "ar" -> "阿拉伯语"; "bg" -> "保加利亚语"; "ja", "jpn" -> "日语"; "ko", "kor" -> "韩语"
        "fr" -> "法语"; "de" -> "德语"; "es" -> "西班牙语"; "ru" -> "俄语"; "pt" -> "葡语"
        else -> lang.uppercase()
    }

    /** 用（尽量英文的）片名搜索 SubtitleCat，取前若干条结果页，聚合出各语言字幕直链。 */
    suspend fun search(query: String, maxPages: Int = 4): List<SubtitleCandidate> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val searchUrl = "$SITE/index.php?search=" + java.net.URLEncoder.encode(q, "UTF-8")
        val html = try { getText(searchUrl) } catch (e: Exception) { return@withContext emptyList() }
        val doc = Jsoup.parse(html, SITE)
        // 结果页链接形如 subs/1797/The.Odyssey.2026.1080p.html
        val pageLinks = doc.select("a[href^=subs/]")
            .map { it.attr("href") }
            .filter { it.endsWith(".html") }
            .distinct()
            .take(maxPages)

        val out = LinkedHashMap<String, SubtitleCandidate>()
        for (href in pageLinks) {
            val pageUrl = if (href.startsWith("http")) href else "$SITE/$href"
            val pageTitle = href.substringAfterLast('/').removeSuffix(".html")
                .let { java.net.URLDecoder.decode(it, "UTF-8") }
                .replace('-', ' ').trim()
            val detailHtml = try { getText(pageUrl) } catch (e: Exception) { continue }
            val d = Jsoup.parse(detailHtml, SITE)
            d.select("a[href]").forEach { a ->
                val h = a.attr("href")
                if (!h.endsWith(".srt", ignoreCase = true)) return@forEach
                val lang = Regex("-([A-Za-z-]+)\\.srt$").find(h)?.groupValues?.get(1) ?: "srt"
                val url = if (h.startsWith("http")) h else "$SITE$h"
                val key = url
                if (!out.containsKey(key)) {
                    out[key] = SubtitleCandidate(
                        title = "$pageTitle  ·  ${langLabel(lang)}",
                        lang = lang,
                        downloadUrl = url,
                        detailUrl = pageUrl,
                        ext = "srt",
                    )
                }
            }
        }
        // 中文优先，其次英文，再其它；同类按标题
        out.values.sortedWith(compareBy({ langRank(it.lang) }, { it.title }))
    }

    /**
     * 下载字幕并保存。saveName 由调用方给出（通常是“视频去扩展名 + 语言 + .srt”）。
     * 同时写入 MediaStore 的 Download/纳影字幕 目录，便于系统文件管理器可见。
     */
    suspend fun download(ctx: Context, url: String, saveName: String): SubtitleSaved = withContext(Dispatchers.IO) {
        val bytes = getBytes(url)
        if (bytes.isEmpty()) throw RuntimeException("字幕下载为空")
        saveBytesInternal(ctx, bytes, saveName)
    }

    /**
     * 直接把**已解出的字节**落盘（供 ASSRT 解压后的字幕保存）。
     * 落盘逻辑与 [download] 完全一致：应用专属目录 + MediaStore 公共目录各一份。
     */
    suspend fun saveBytes(ctx: Context, bytes: ByteArray, saveName: String): SubtitleSaved = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) throw RuntimeException("字幕内容为空")
        saveBytesInternal(ctx, bytes, saveName)
    }

    private fun saveBytesInternal(ctx: Context, bytes: ByteArray, saveName: String): SubtitleSaved {
        val safeName = saveName.replace(Regex("[\\\\/:*?\"<>|]"), "_")

        // 1) 应用专属外部目录（一定可写，绝对路径回传）
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "subtitles").apply { mkdirs() }
        val f = File(dir, safeName)
        f.writeBytes(bytes)

        // 2) 尽量再放一份到 公共 Download/纳影字幕（MediaStore，Android 10+）
        var publicPath: String? = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // MIME 必须与扩展名匹配：ASS 用 x-ass 时系统不会再追加 .srt；
                // 之前统一用 x-subrip 导致 .ass 被 MediaStore 改名成 .ass.srt。
                val mime = when {
                    safeName.endsWith(".ass", true) || safeName.endsWith(".ssa", true) -> "text/x-ssa"
                    safeName.endsWith(".vtt", true) -> "text/vtt"
                    else -> "application/x-subrip"
                }
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/纳影字幕")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    publicPath = "Download/纳影字幕/$safeName"
                }
            } else {
                val pubDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "纳影字幕").apply { mkdirs() }
                val pf = File(pubDir, safeName); pf.writeBytes(bytes); publicPath = pf.absolutePath
            }
        } catch (_: Exception) { /* 公共目录失败不影响主存 */ }

        return SubtitleSaved(fileName = safeName, localPath = publicPath ?: f.absolutePath)
    }

    /**
     * 只取字幕**字节**（不落盘）：搜索 → 中文优先第一条 → getBytes(downloadUrl)。
     * 供 [SubtitleSource] 与整剧流程复用；与 [download] 的落盘版并存，不改动既有行为。
     *
     * @param season/episode + matches 若给出，则按集号精确过滤候选（绝不拿别的集硬凑）；
     *        不给则退化为原 search 的中文优先首条（通用路径）。
     * 内含节流 + 重试（全局最小间隔 ~1.2s，最多重试 3 次），避免 SubtitleCat 连续请求被限流。
     * @return (字幕字节, 语言标签)；全部失败返回 null。
     */
    suspend fun fetchBytes(
        query: String,
        season: Int? = null,
        episode: Int? = null,
        matches: ((String, Int, Int) -> Boolean)? = null,
    ): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext null

        var cands: List<SubtitleCandidate> = emptyList()
        val delays = longArrayOf(0, 1200, 2500, 4500)
        for (d in delays) {
            if (d > 0) kotlinx.coroutines.delay(d)
            synchronized(searchLock) {
                val gap = System.currentTimeMillis() - lastSearchAt
                if (gap in 0 until 1200) {
                    try { Thread.sleep(1200 - gap) } catch (_: InterruptedException) {}
                }
                lastSearchAt = System.currentTimeMillis()
            }
            cands = try { search(q) } catch (_: Exception) { emptyList() }
            if (cands.isNotEmpty()) break
        }
        if (cands.isEmpty()) return@withContext null

        // 集号精确过滤（有给出 season/episode/matches 时）
        val filtered = if (season != null && episode != null && matches != null)
            cands.filter { matches(it.title, season, episode) } else cands
        if (filtered.isEmpty()) return@withContext null

        // 中文优先，其次英文，再其它；同类按标题
        val ordered = filtered.sortedWith(compareBy({ langRank(it.lang) }, { it.title }))
        for (c in ordered) {
            try {
                val bytes = getBytes(c.downloadUrl)
                if (bytes.isNotEmpty()) return@withContext bytes to c.lang
            } catch (_: Exception) {
                // 单条失败继续下一条
            }
        }
        null
    }

    /** 依内容探测字幕扩展名：ASS/SSA（含 [Script Info]/[V4… 头）→ "ass"，其余 → "srt"。 */
    fun subtitleExt(bytes: ByteArray): String {
        val n = minOf(bytes.size, 256)
        val head = String(bytes, 0, n, Charsets.UTF_8)
        return if (head.contains("[Script Info]") || head.contains("[V4")) "ass" else "srt"
    }

    // 节流状态（fetchBytes / SeriesSubtitleService 共享的最小间隔）
    @Volatile private var lastSearchAt = 0L
    private val searchLock = Any()

    private fun getText(url: String): String {
        val req = Request.Builder().url(url)
            .header("User-Agent", Http.SITE_UA)
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .get().build()
        Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    private fun getBytes(url: String): ByteArray {
        val req = Request.Builder().url(url)
            .header("User-Agent", Http.SITE_UA)
            .header("Referer", "$SITE/")
            .get().build()
        Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
            return r.body?.bytes() ?: ByteArray(0)
        }
    }
}
