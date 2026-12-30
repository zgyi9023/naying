package com.yg.seedhub.data

import com.yg.seedhub.data.model.CloudFile

/**
 * 影视文件名清洗与智能改名。
 */
object MediaNaming {

    private val EXT_VIDEO = setOf(
        "mkv", "mp4", "avi", "ts", "m2ts", "mov", "wmv", "flv", "rmvb",
        "webm", "mpg", "mpeg", "iso", "rm", "3gp"
    )
    private val EXT_SUB = setOf("srt", "ass", "ssa", "sub", "idx", "vtt")

    fun ext(name: String): String = name.substringAfterLast('.', "").lowercase()
    fun isVideo(name: String): Boolean = ext(name) in EXT_VIDEO
    fun isSubtitle(name: String): Boolean = ext(name) in EXT_SUB

    private val NOISE_WORDS = listOf(
        "uhd", "bluray", "blu-ray", "bdremux", "remux", "web-dl", "webdl", "webrip", "web",
        "bdrip", "brrip", "dvdrip", "hdrip", "hdtv", "x264", "x265", "h264", "h265", "hevc", "avc",
        "10bit", "8bit", "hdr10", "hdr", "dv", "dolby", "vision", "sdr", "atmos", "dts", "dts-hd",
        "truehd", "aac", "ac3", "ddp", "dd", "5.1", "7.1", "2.0", "dtsx", "flac",
        "amzn", "nf", "netflix", "dsnp", "hmax", "hulu", "atvp", "max",
        "internal", "proper", "repack", "extended", "unrated", "remastered", "complete",
        "multi", "dual", "chs", "cht", "eng", "jpn", "kor", "简体", "繁体", "中字", "双语", "国英",
        "国语", "粤语", "英语", "日语", "韩语", "原盘", "蓝光", "无损", "杜比", "60fps", "30fps"
    )
    // 推广/广告文件关键词（用于一键清理，保守）
    private val PROMO_WORDS = listOf(
        "推广", "加群", "微信群", "qq群", "最新网址", "最新地址", "永久网址", "防失联",
        "扫码", "关注公众号", "公众号", "更多资源", "更多无水印", "福利", "公告",
        "点我", "必看", "收藏本站", "广告", "www.", "http", "下载说明", "使用说明", "解压密码"
    )

    private val RES_RE = Regex("(?i)\\b(2160p|1080p|1080i|720p|576p|480p|4k|8k|2k)\\b")
    private val YEAR_RE = Regex("(?<![0-9])(19[0-9]{2}|20[0-9]{2})(?![0-9])")
    private val CJK_RE = Regex("[\\u4e00-\\u9fff]")

    fun containsCJK(s: String): Boolean = CJK_RE.containsMatchIn(s)

    private fun isNoiseToken(tok: String): Boolean {
        val t = tok.lowercase().trim()
        if (t.isBlank()) return true
        if (t in NOISE_WORDS) return true
        if (RES_RE.matches(t)) return true
        if (Regex("^\\d+(\\.\\d+)?(gb|mb|g|m)$", RegexOption.IGNORE_CASE).matches(t)) return true
        if (Regex("^[a-z0-9]{8,}$", RegexOption.IGNORE_CASE).matches(t) && t.any { it.isDigit() }) return true
        return false
    }

    /** 从原始文件名建议一个更直观的名字（保留扩展名）；中文优先保留。 */
    fun suggest(rawName: String): String {
        val ext = ext(rawName)
        val base0 = if (ext.isNotEmpty()) rawName.dropLast(ext.length + 1) else rawName
        var s = base0.replace(Regex("\\[[^\\]]*\\]"), " ")
        s = s.replace(Regex("\\(([^)]*)\\)"), " $1 ")
        s = s.replace(Regex("[._]+"), " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        val tokens = s.split(" ").filter { it.isNotBlank() }

        var year: String? = null
        for (tk in tokens) YEAR_RE.find(tk)?.let { year = it.value }

        val titleParts = ArrayList<String>()
        for (tk in tokens) {
            if (YEAR_RE.matches(tk) || tk.equals(year, true)) break
            if (isNoiseToken(tk)) { if (titleParts.isNotEmpty()) break else continue }
            titleParts.add(tk)
        }
        var title = titleParts.joinToString(" ").trim()
        if (title.isBlank()) title = tokens.filter { !isNoiseToken(it) }.take(3).joinToString(" ").trim()
        if (title.isBlank()) title = base0.trim()

        val res = RES_RE.find(base0)?.value?.let { normRes(it) }
        val sb = StringBuilder(title)
        if (year != null) sb.append(" (").append(year).append(")")
        if (res != null) sb.append(" ").append(res)
        var result = sb.toString().trim()
        if (result.isBlank()) result = base0.trim()
        return if (ext.isNotEmpty()) "$result.$ext" else result
    }

    /**
     * 用「网站里的中文名」作为主标题，拼上原文件的年份/分辨率/扩展名。
     * @param webTitle 网站展示的中文名（如「奥德赛 The Odyssey」）
     * @param originalName 原文件名（用于取年份/分辨率/扩展名）
     */
    fun nameFromWebsite(webTitle: String, originalName: String): String {
        val ext = ext(originalName)
        val base0 = if (ext.isNotEmpty()) originalName.dropLast(ext.length + 1) else originalName
        val year = YEAR_RE.find(base0)?.value
        val res = RES_RE.find(base0)?.value?.let { normRes(it) }
        val t = webTitle.trim().ifBlank { suggest(originalName).let { if (ext.isNotEmpty()) it.dropLast(ext.length + 1) else it } }
        val sb = StringBuilder(t)
        // 若网站名里没有年份就补上
        if (year != null && !YEAR_RE.containsMatchIn(t)) sb.append(" (").append(year).append(")")
        if (res != null && !RES_RE.containsMatchIn(t)) sb.append(" ").append(res)
        return if (ext.isNotEmpty()) "$sb.$ext" else sb.toString()
    }

    /** 文件夹名（无扩展名）：网站名优先，其次从名称抽片名。 */
    fun folderName(webTitle: String?, folderName: String): String {
        webTitle?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val s = folderName.replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("[._]+"), " ").replace(Regex("\\s+"), " ").trim()
        val tokens = s.split(" ").filter { it.isNotBlank() }
        val tp = ArrayList<String>()
        for (tk in tokens) {
            if (YEAR_RE.matches(tk)) break
            if (isNoiseToken(tk)) { if (tp.isNotEmpty()) break else continue }
            tp.add(tk)
        }
        return tp.joinToString(" ").ifBlank { folderName }
    }

    /** 看起来像“视频文件”的无扩展名主干（用于识别文件夹里的视频条目名，如 xxx.1080p.mkv 去掉扩展名后）。 */
    fun looksLikeVideoName(name: String): Boolean {
        if (isVideo(name)) return true
        val low = name.lowercase()
        if (RES_RE.containsMatchIn(low)) return true
        if (listOf("bluray", "web-dl", "webrip", "bdrip", "remux", "x264", "x265", "hevc").any { low.contains(it) }) return true
        if (YEAR_RE.containsMatchIn(low) && low.any { it == '.' || it == ' ' }) return true
        return false
    }

    /** 是否是推广/广告类文件（保守：命中推广关键词，且多为小文件/文本/短名）。 */
    fun isPromo(f: CloudFile): Boolean {
        if (f.isDir) return false
        val n = f.name.lowercase()
        val hit = PROMO_WORDS.any { n.contains(it) }
        if (!hit) return false
        // 视频命中关键词但体积很大时，可能误伤正片，谨慎：仅当体积较小或无体积才判为推广
        if (f.isVideo) return f.size in 1..(300L * 1024 * 1024)
        return true
    }

    private fun normRes(r: String): String = when (r.lowercase()) {
        "4k" -> "2160p"; "8k" -> "4320p"; "2k" -> "1440p"; else -> r.lowercase()
    }

    fun stem(name: String): String {
        val e = ext(name)
        return if (e.isNotEmpty() && name.endsWith(".$e", ignoreCase = true)) name.dropLast(e.length + 1) else name
    }
}
