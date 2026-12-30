package com.yg.seedhub.data

import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.zip.ZipInputStream

/**
 * 一条 ASSRT（射手网·伪 / 字幕库）搜索结果。搜索阶段只有 id/标题/语言，没有下载直链。
 */
data class AssrtSub(
    val id: String,
    val title: String,
    val lang: String,
    val format: String = "srt",
    val downloadUrl: String? = null,
)

/**
 * 国内字幕源 ASSRT 官方 JSON API（优先源，SubtitleCat 兜底）。
 *
 * 端点：
 *  - 搜索：GET /v1/sub/search?token=TOKEN&q=关键词&cnt=15
 *  - 详情：GET /v1/sub/detail?token=TOKEN&id=ID   → 返回下载直链 url
 *  - 下载：url 直链（http://file1.assrt.net/download/.../xxx.rar?…），通常是 **RAR5 压缩包**，内含 .srt/.ass
 *  - 备用域名：api.makedie.me（api.assrt.net 不通时）
 *
 * 配额：每个 token+IP 共享 20 次/分 → 全局最小间隔 3s，命中 429 退避一次。
 *
 * 压缩包处理：
 *  - 魔数 "Rar!\x1a"（前 4 字节 "Rar!"）→ junrar 解压
 *  - 魔数 "PK\x03\x04" → java.util.zip.ZipInputStream 解压
 *  - 否则当成裸字幕直接用
 *  解压后只挑字幕文件（.srt/.ass/.ssa/.sub），优先文件名或内容含中文的，返回第一个的字节 + 语言标签。
 */
object AssrtService {

    private const val PRIMARY = "https://api.assrt.net"
    private const val BACKUP = "https://api.makedie.me"
    private const val REFERER = "https://assrt.net/"

    /** 全局最小调用间隔：20 次/分，保守留到 3s 一次。 */
    private const val MIN_GAP_MS = 3000L

    private val throttleLock = Any()

    @Volatile
    private var lastCallAt = 0L

    // ------------------------------------------------------------------ 网络

    /** 全局节流：保证 api 调用之间至少间隔 MIN_GAP_MS。 */
    private fun throttle() {
        synchronized(throttleLock) {
            val gap = System.currentTimeMillis() - lastCallAt
            if (gap in 0 until MIN_GAP_MS) {
                try {
                    Thread.sleep(MIN_GAP_MS - gap)
                } catch (_: InterruptedException) {
                }
            }
            lastCallAt = System.currentTimeMillis()
        }
    }

    /**
     * 依次尝试主域 / 备用域，每域最多 2 次（第二次为 429/失败后退避重试）。
     * 返回响应体字符串；全部失败返回 null。
     */
    private suspend fun apiGet(pathAndQuery: String): String? {
        for (host in listOf(PRIMARY, BACKUP)) {
            val url = host + pathAndQuery
            for (attempt in 0..1) {
                throttle()
                try {
                    val req = Request.Builder().url(url)
                        .header("User-Agent", Http.DESKTOP_UA)
                        .header("Referer", REFERER)
                        .header("Accept", "application/json, text/plain, */*")
                        .get().build()
                    Http.client.newCall(req).execute().use { r ->
                        if (r.isSuccessful) {
                            return r.body?.string()
                        }
                        // 429 限流 → 退避；其它 4xx/5xx 换下一个域
                        if (r.code != 429) return@use
                    }
                } catch (_: Exception) {
                    // 网络异常，进入退避/换域
                }
                // 退避一次（429 或异常）
                if (attempt == 0) delay(4000)
            }
        }
        return null
    }

    /** 下载直链内容：http 直链优先尝试 https 版本，再回退原始 URL。 */
    private fun downloadBytes(url: String): ByteArray {
        val urls = LinkedHashSet<String>()
        if (url.startsWith("http://")) urls.add("https://" + url.removePrefix("http://"))
        urls.add(url)
        var last: Exception? = null
        for (u in urls) {
            try {
                val req = Request.Builder().url(u)
                    .header("User-Agent", Http.DESKTOP_UA)
                    .header("Referer", REFERER)
                    .get().build()
                Http.client.newCall(req).execute().use { r ->
                    if (r.isSuccessful) return r.body?.bytes() ?: ByteArray(0)
                    last = RuntimeException("HTTP ${r.code}")
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: RuntimeException("字幕下载失败")
    }

    // ------------------------------------------------------------------ 公开 API

    /** 搜索：返回候选（含 id 与中文名/语言），不含下载链接。 */
    suspend fun search(query: String, token: String, cnt: Int = 15): List<AssrtSub> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank() || token.isBlank()) return@withContext emptyList()
            val enc = URLEncoder.encode(q, "UTF-8")
            val tok = URLEncoder.encode(token.trim(), "UTF-8")
            val body = apiGet("/v1/sub/search?token=$tok&q=$enc&cnt=$cnt") ?: return@withContext emptyList()
            parseSearch(body)
        }

    /** 详情：拿该 id 的下载直链。 */
    suspend fun detailDownloadUrl(id: String, token: String): String? = withContext(Dispatchers.IO) {
        if (id.isBlank() || token.isBlank()) return@withContext null
        val tok = URLEncoder.encode(token.trim(), "UTF-8")
        val sid = URLEncoder.encode(id.trim(), "UTF-8")
        val body = apiGet("/v1/sub/detail?token=$tok&id=$sid") ?: return@withContext null
        parseDetailUrl(body)
    }

    /** 下载 + 解压出第一个字幕文件字节（下载链路内部复用）。 */
    suspend fun downloadAndExtract(url: String): Pair<ByteArray, String>? = withContext(Dispatchers.IO) {
        try {
            val archive = downloadBytes(url)
            if (archive.isEmpty()) return@withContext null
            extractFirstSubtitle(archive)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 完整链路：搜索 + 取第一个可用下载 + 下载 + 解压出字幕字节。
     *
     * @param matchSeason/matchEpisode 若给出，则按集号过滤候选：候选标题含集号时必须与本集一致，
     *        不含集号的（整季合集）允许但记警告。为 null 时不做集号过滤（通用路径）。
     */
    suspend fun fetchBestSubtitle(
        query: String,
        token: String,
        matchSeason: Int? = null,
        matchEpisode: Int? = null,
    ): AssrtFetch? = withContext(Dispatchers.IO) {
        val cands = search(query, token)
        if (cands.isEmpty()) return@withContext null

        // 过滤候选（集号匹配）并记录警告
        val pool = ArrayList<Pair<AssrtSub, String?>>()
        for (c in cands) {
            if (matchSeason != null && matchEpisode != null) {
                when (matchAssrtEpisode(c.title, matchSeason, matchEpisode)) {
                    EpMatch.MATCH -> pool.add(c to null)
                    EpMatch.NO_TAG -> pool.add(c to "整季合集，未含集号")
                    EpMatch.CONFLICT -> Unit // 与本集冲突，跳过
                }
            } else {
                pool.add(c to null)
            }
        }
        if (pool.isEmpty()) return@withContext null

        // 中文/双语优先
        val ordered = pool.sortedBy { if (isChineseText(it.first.lang)) 0 else 1 }
        for ((c, warn) in ordered.take(6)) {
            val url = try {
                detailDownloadUrl(c.id, token)
            } catch (_: Exception) {
                null
            } ?: continue
            val picked = downloadAndExtract(url) ?: continue
            return@withContext AssrtFetch(picked.first, picked.second, warn)
        }
        null
    }

    /** [fetchBestSubtitle] 的简化返回形式：(字幕字节, 语言标签)。 */
    suspend fun fetchBestSubtitleBytes(query: String, token: String): Pair<ByteArray, String>? {
        val r = fetchBestSubtitle(query, token) ?: return null
        return r.bytes to r.lang
    }

    // ------------------------------------------------------------------ JSON 解析

    private fun parseSearch(json: String): List<AssrtSub> {
        return try {
            val root = JSONObject(json)
            if (root.optInt("status", -1) != 0) return emptyList()
            val sub = root.optJSONObject("sub") ?: return emptyList()
            val arr = sub.optJSONArray("subs") ?: return emptyList()
            val out = ArrayList<AssrtSub>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.opt("id")?.toString()?.trim().orEmpty()
                if (id.isEmpty() || id == "null") continue
                val native = o.optString("native_name", "").trim()
                val video = o.optString("videoname", "").trim()
                val title = native.ifBlank { video }.ifBlank { "ASSRT#$id" }
                val lang = o.optJSONObject("lang")?.optString("desc", "").orEmpty()
                    .ifBlank { o.optString("lang", "") }
                out.add(AssrtSub(id = id, title = title, lang = lang))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseDetailUrl(json: String): String? {
        return try {
            val root = JSONObject(json)
            if (root.optInt("status", -1) != 0) return null
            val sub = root.optJSONObject("sub") ?: return null
            val arr = sub.optJSONArray("subs") ?: return null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isNotEmpty()) return url
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ 压缩包 / 字幕挑选（纯逻辑，可单测）

    internal enum class ArchiveType { RAR, ZIP, RAW }

    internal data class NamedBytes(val name: String, val bytes: ByteArray)

    /** 依魔数判断压缩包类型。 */
    internal fun detectArchiveType(bytes: ByteArray): ArchiveType {
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            // "Rar!" = 52 61 72 21（第 5 字节 0x1A 是版本标记）
            if (b0 == 0x52 && b1 == 0x61 && b2 == 0x72 && b3 == 0x21) return ArchiveType.RAR
            // "PK\x03\x04" = 50 4B 03 04
            if (b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04) return ArchiveType.ZIP
        }
        return ArchiveType.RAW
    }

    /** 文件名是否字幕。 */
    internal fun isSubtitleName(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".srt") || n.endsWith(".ass") || n.endsWith(".ssa") || n.endsWith(".sub")
    }

    /** 用 ZipInputStream 解出所有非目录条目。 */
    internal fun unzipEntries(bytes: ByteArray): List<NamedBytes> {
        val out = ArrayList<NamedBytes>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (!e.isDirectory) {
                        val bos = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = zis.read(buf)
                            if (n < 0) break
                            if (n > 0) bos.write(buf, 0, n)
                        }
                        out.add(NamedBytes(e.name ?: "", bos.toByteArray()))
                    }
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            // 返回已解出的部分
        }
        return out
    }

    /** 用 junrar 解出 RAR 内所有非目录条目（junrar 8.0.0，支持 RAR4/RAR5）。 */
    internal fun unrarEntries(bytes: ByteArray): List<NamedBytes> {
        val out = ArrayList<NamedBytes>()
        try {
            com.github.junrar.Archive(ByteArrayInputStream(bytes)).use { ar ->
                for (fh in ar.fileHeaders) {
                    if (fh.isDirectory) continue
                    // 统一文件名访问器（内部已优先宽字符名，兼容中文）
                    val name = fh.fileName ?: ""
                    val bos = ByteArrayOutputStream()
                    try {
                        ar.extractFile(fh, bos)
                    } catch (_: Exception) {
                        continue
                    }
                    out.add(NamedBytes(name, bos.toByteArray()))
                }
            }
        } catch (_: Throwable) {
            // 老机型（API<26）junrar 内部 java.nio.file.attribute.FileTime 会抛 NoClassDefFoundError（属 Error 非 Exception），
            // 这里一并兜住 → 返回已解出的部分（通常为空），上层自动退回 SubtitleCat。
        }
        return out
    }

    /** 从条目列表里挑字幕：优先文件名或内容含中文的，其次第一个。 */
    internal fun pickBestSubtitle(entries: List<NamedBytes>): NamedBytes? {
        val subs = entries.filter { isSubtitleName(it.name) }
        if (subs.isEmpty()) return null
        val zh = subs.firstOrNull { MediaNaming.containsCJK(it.name) || containsCJK(it.bytes) }
        return zh ?: subs.first()
    }

    /**
     * 从压缩包字节里取出第一个字幕文件。返回 (字幕字节, 语言标签)。
     * 裸字幕（非压缩）直接按语言猜测返回。
     */
    internal fun extractFirstSubtitle(archive: ByteArray): Pair<ByteArray, String>? {
        return when (detectArchiveType(archive)) {
            ArchiveType.ZIP -> pickBestSubtitle(unzipEntries(archive))?.let { it.bytes to guessLang(it.bytes) }
            ArchiveType.RAR -> pickBestSubtitle(unrarEntries(archive))?.let { it.bytes to guessLang(it.bytes) }
            ArchiveType.RAW -> {
                // 裸字幕：需像文本字幕才接受（避免把 HTML 错误页当字幕）
                if (looksLikeSubtitleText(archive)) archive to guessLang(archive) else null
            }
        }
    }

    /** 语言猜测：内容含 CJK → "zh"，否则 "en"。UTF-8 解不出中文时再用 GBK 兜一次。 */
    internal fun guessLang(bytes: ByteArray): String {
        if (containsCJK(bytes)) return "zh"
        val gbk = try {
            String(bytes, charset("GBK"))
        } catch (_: Exception) {
            ""
        }
        if (gbk.isNotEmpty() && gbk.any { it in '\u4e00'..'\u9fff' }) return "zh"
        return "en"
    }

    private fun containsCJK(bytes: ByteArray): Boolean {
        val s = String(bytes, Charsets.UTF_8)
        return s.any { it in '\u4e00'..'\u9fff' }
    }

    /** 粗略判断是否是字幕文本（含时间轴箭头或 SRT/ASS 头），避免把二进制/HTML 当字幕。 */
    private fun looksLikeSubtitleText(bytes: ByteArray): Boolean {
        val n = minOf(bytes.size, 4096)
        val head = String(bytes, 0, n, Charsets.UTF_8)
        if (head.contains("-->") ) return true
        if (head.contains("[Script Info]") || head.contains("[V4")) return true
        if (head.contains("WEBVTT")) return true
        // 纯数字序号 + 时间轴的 srt 结构
        if (Regex("(?m)^\\d+\\s*$").containsMatchIn(head) && head.contains(":")) return true
        return false
    }

    private fun isChineseText(s: String): Boolean =
        s.contains("中") || s.contains("简体") || s.contains("繁体") || s.contains("双语") ||
            s.contains("简") || s.contains("繁") || s.contains("chi", ignoreCase = true) ||
            s.contains("zh", ignoreCase = true) || s.contains("chs", ignoreCase = true) ||
            s.contains("cht", ignoreCase = true)

    // ------------------------------------------------------------------ 集号匹配（可单测）

    internal enum class EpMatch { MATCH, CONFLICT, NO_TAG }

    /**
     * 判断一条 ASSRT 候选标题是否属于指定集：
     *  - 标题含季集号且与本集一致 → MATCH
     *  - 标题含季集号但不一致     → CONFLICT（应跳过）
     *  - 标题不含任何季集号       → NO_TAG（整季合集，可用但记警告）
     */
    internal fun matchAssrtEpisode(title: String, season: Int, episode: Int): EpMatch {
        val (s, e) = SeriesSubtitleService.parseEpisode(title)
        if (s == null || e == null) return EpMatch.NO_TAG
        return if (s == season && e == episode) EpMatch.MATCH else EpMatch.CONFLICT
    }
}

/** [AssrtService.fetchBestSubtitle] 的完整结果：字节 + 语言 + 警告（整季合集等）。 */
data class AssrtFetch(val bytes: ByteArray, val lang: String, val warning: String?)
