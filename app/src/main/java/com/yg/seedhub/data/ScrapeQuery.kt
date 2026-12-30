package com.yg.seedhub.data

/**
 * 影视文件名的强清洗：产出「片名 + 年份(可选)」以及**多候选查询词**，专供刮削使用。
 *
 * 背景（v4.2 关键修复）：整盘刮削 0 命中的根因是查询词没去季集号。
 * 实测 TMDB 对 "The Terminal List S02E08" 返回 0，对 "The Terminal List" 返回 3。
 *
 * v5.2 新增：网盘文件名很脏（站名噪声/多语言/技术词堆叠），单一查询词召回不足。
 * 借鉴 fnOS / 爆米花(Emby+TMDb) 的做法：多候选 + 分语言匹配 + 年份硬约束 + 打分。
 * `fromFileName` 保留不动（别处仍在用）；新增 `candidates` / `yearOf` 供新刮削链路使用。
 *
 * 纯函数、无副作用，可单测（不依赖网络/Android）。
 */
object ScrapeQuery {

    private val RE_EXT = Regex(
        "(?i)\\.(mkv|mp4|avi|ts|m2ts|mov|wmv|flv|rmvb|webm|mpg|mpeg|iso|rm|3gp)$"
    )
    // 季集标记截断（注意顺序：先 S..E..，再 S..，再 Season..）。
    // 前置负向后顾 (?<![a-z0-9])：S 前不能紧挨字母/数字，避免把 DTS5.1 / DD5.1 里的 S5 误判成季号。
    private val RE_SE = Regex("(?i)\\s*-?\\s*(?<![a-z0-9])S\\d{1,2}\\s*E\\d{1,3}.*$")
    private val RE_S = Regex("(?i)\\s*-?\\s*(?<![a-z0-9])S\\d{1,2}\\b.*$")
    private val RE_SEASON = Regex("(?i)\\s+Season\\s+\\d+.*$")
    // 成对括号段（含中文【】全角（））
    private val RE_BRACKETS = Regex("[【\\[（(].*?[】\\]）)]")
    private val RE_DOTS = Regex("[._]+")

    // 站名噪声：URL / 域名 / 中文站名片段
    private val RE_SITE_URL = Regex("(?i)www\\.[a-z0-9.\\-]+")
    private val RE_SITE_DOMAIN = Regex("(?i)[a-z0-9][a-z0-9\\-]*\\.(com|cc|net|tv|org)\\b")
    private val CN_SITE_NOISE = listOf(
        "高清影视之家发布", "高清剧集网发布", "不太灵影视发布", "不太灵影视",
        "更多高清影视请访问", "更多高清影视", "更多无水印",
        "高清影视之家", "高清剧集网"
    )

    /**
     * 技术词 / 发布组词库（全量）。命中任意一个即从该处截断其后全部。
     * 排列顺序无关：用 `\\b(?:...)\\b.*$` 取最左命中。
     */
    private val TECH_WORDS = listOf(
        // 分辨率
        "2160p", "1080p", "1080i", "720p", "576p", "480p", "4k", "8k", "uhd",
        // 来源 / 介质
        "bluray", "blu-ray", "bdremux", "bdrip", "brrip", "web-dl", "webdl", "webrip", "web",
        "remux", "hdtv", "dvdrip", "hdrip",
        // 编码
        "x265", "x264", "h265", "h264", "hevc", "avc",
        // 动态范围 / 音效
        "hdr10+", "hdr10", "hdr", "dolby", "dv", "vision", "atmos",
        // 音轨
        "dts-hd", "dtsx", "dts", "truehd", "ddp", "dd5.1", "dd", "ac3", "aac", "flac",
        "5.1", "7.1", "2.0",
        // 位深 / 帧率
        "10bit", "8bit", "60fps", "50fps", "30fps",
        // 版本 / 发布组标签
        "hq", "multi-audio", "multi", "internal", "repack", "proper", "real", "limited",
        "extended", "remastered", "complete", "v2", "v3",
        // 发布组 / 平台
        "gpthd", "yify", "iqiyi", "atv", "amzn", "nf", "yk"
    )
    // 长词优先，避免 "web" 抢先匹配 "web-dl"
    private val RE_TECH = Regex(
        "(?i)\\b(?:" +
            TECH_WORDS.sortedByDescending { it.length }
                .joinToString("|") { Regex.escape(it) } +
            ")\\b.*$"
    )

    // 删除 title 中「空格 + 4位年份」（不误删片名本身的年份数字）
    private val RE_SPACE_YEAR = Regex("\\s+\\b(?:19|20)\\d{2}\\b")
    // 从原始名抓第一处年份（前后不接数字）
    private val RE_YEAR = Regex("(?<!\\d)((?:19|20)\\d{2})(?!\\d)")
    private val RE_SPACES = Regex("\\s+")

    // 中文/拉丁分段辅助
    private val RE_CJK = Regex("[\\u4e00-\\u9fff]")
    private val RE_CN_RUN = Regex("[\\u4e00-\\u9fff0-9！？，。、·：；“”‘’《》]+")
    private val CN_EDGE = "！？，。、·：；“”‘’《》 "

    // 文件夹里的结构性垃圾段（原盘/蓝光目录）
    private val FOLDER_JUNK = setOf(
        "bdmv", "stream", "video_ts", "certs", "playlist", "clipinf", "backup", "bdmv2"
    )

    // ---------------------------------------------------------------- 旧 API（保持不动）

    /**
     * @param name 文件名或文件夹名（可含扩展名/季集号/清晰度/发布组等噪声）
     * @return Pair(片名, 年份或 null)
     */
    fun fromFileName(name: String): Pair<String, String?> {
        val raw = name.trim()
        if (raw.isBlank()) return "" to null

        // 年份先从原始名抓，避免被后续清洗破坏
        val year = RE_YEAR.find(raw)?.groupValues?.get(1)

        var t = raw
        t = RE_EXT.replace(t, "")        // 1) 去扩展名
        t = RE_SE.replace(t, "")         // 2) 季集截断 S01E02
        t = RE_S.replace(t, "")          //    季集截断 S01
        t = RE_SEASON.replace(t, "")     //    Season 3
        t = RE_BRACKETS.replace(t, "")   // 3) 去成对括号段
        t = RE_DOTS.replace(t, " ")      // 4) [._]+ -> 空格
        t = RE_TECH.replace(t, "")       // 5) 去技术词及其后
        t = RE_SPACE_YEAR.replace(t, "") // 6) 删「空格+年份」
        t = RE_SPACES.replace(t, " ").trim().trim(' ', '-', '_') // 7) 收尾

        return t to year
    }

    // ---------------------------------------------------------------- 新 API

    /** 与 candidates 配套的年份（从原始 name 抓第一处 19xx/20xx）。 */
    fun yearOf(name: String): String? {
        if (name.isBlank()) return null
        return RE_YEAR.find(name)?.groupValues?.get(1)
    }

    /**
     * 生成多个候选查询词（去重保序）。folder 可为 null。
     *
     * a) 强清洗后的整串（去站名噪声 + 去技术词）
     * b) 从 a 抽出的中文段
     * c) 从 a 抽出的拉丁段
     * d) folder 中最有意义的一段清洗结果（常比文件名更干净）
     * e) 若文件名 stem 是垃圾名（纯数字 / E01 / 01 之类）→ folder 清洗结果放最前
     */
    fun candidates(name: String, folder: String? = null): List<String> {
        val a = strongClean(name)

        val base = ArrayList<String>()
        val baseSeen = HashSet<String>()
        fun addBase(s: String?) {
            val t = s?.trim().orEmpty()
            if (t.isBlank()) return
            if (baseSeen.add(t.lowercase())) base.add(t)
        }
        addBase(a)
        if (a.isNotBlank()) {
            val zh = extractChinese(a)
            if (zh.isNotBlank() && zh != a) addBase(zh)
            val lat = extractLatin(a)
            if (lat.isNotBlank() && lat.length > 1 && lat != a) addBase(lat)
        }

        val folderClean = (if (!folder.isNullOrBlank()) bestFolderName(folder) else "")
            .takeIf { !isWeakCandidate(it) } ?: ""

        val result = ArrayList<String>()
        val seen = HashSet<String>()
        fun push(s: String?) {
            val t = s?.trim().orEmpty()
            if (t.isBlank()) return
            if (seen.add(t.lowercase())) result.add(t)
        }

        // 弱候选（纯数字集号/过短）直接剔除：宁可留空，不拿 "189" 去配同名电影
        base.removeAll { isWeakCandidate(it) }
        if (isGarbageStem(stemOf(name)) && folderClean.isNotBlank()) {
            // 文件名没信息 → 文件夹名放最前
            push(folderClean)
            base.forEach { push(it) }
        } else {
            base.forEach { push(it) }
            push(folderClean) // d) 文件夹名兜底追加
        }
        return result
    }

    // ---------------------------------------------------------------- 内部：强清洗

    /** 强清洗：去扩展名/季集/括号/站名噪声/技术词/年份，压空格。 */
    fun strongClean(input: String): String {
        val raw = input.trim()
        if (raw.isBlank()) return ""
        var t = raw
        t = RE_EXT.replace(t, "")        // 去扩展名
        t = RE_SE.replace(t, "")         // SxxExx 截断
        t = RE_S.replace(t, "")          // Sxx 截断
        t = RE_SEASON.replace(t, "")     // Season N 截断
        t = RE_BRACKETS.replace(t, "")   // 去成对括号段
        // 站名噪声（在把点换成空格之前处理，否则域名点被拆散就匹配不到）
        t = RE_SITE_URL.replace(t, " ")
        t = RE_SITE_DOMAIN.replace(t, " ")
        for (cn in CN_SITE_NOISE) t = t.replace(cn, " ")
        t = RE_DOTS.replace(t, " ")      // [._]+ -> 空格
        t = RE_TECH.replace(t, "")       // 去技术词及其后全部
        t = RE_SPACE_YEAR.replace(t, "") // 删「空格+年份」
        t = RE_SPACES.replace(t, " ").trim().trim(' ', '-', '_')
        return t
    }

    /** 从 a 抽最长中文段（含数字/常见中文标点），去首尾标点。 */
    fun extractChinese(a: String): String {
        if (!RE_CJK.containsMatchIn(a)) return ""
        val runs = RE_CN_RUN.findAll(a)
            .map { it.value }
            .filter { run -> RE_CJK.containsMatchIn(run) }
            .toList()
        val best = runs.maxByOrNull { it.length } ?: return ""
        return best.trim { it in CN_EDGE }
    }

    /** 从 a 抽拉丁段：去掉中文后把其它非字母数字换成空格，压空格。 */
    fun extractLatin(a: String): String {
        val noCjk = RE_CJK.replace(a, " ")
        val sb = StringBuilder()
        for (c in noCjk) sb.append(if (c.isLetterOrDigit() || c == ' ') c else ' ')
        return sb.toString().replace(RE_SPACES, " ").trim()
    }

    /** 文件夹取「最有意义的一段」：从后往前跳过 BDMV/STREAM 等结构垃圾段。 */
    fun bestFolderName(folder: String): String {
        val segs = folder.split('/', '\\').map { it.trim() }.filter { it.isNotBlank() }
        for (i in segs.indices.reversed()) {
            val c = strongClean(segs[i])
            if (c.isBlank()) continue
            if (c.lowercase() in FOLDER_JUNK) continue
            if (c.length < 2) continue
            if (!c.any { it.isLetter() }) continue // 纯数字/标点
            return c
        }
        // 兜底：最后一个含字母、能清洗出内容的段（纯数字年份不当片名）
        for (i in segs.indices.reversed()) {
            val c = strongClean(segs[i])
            if (c.isNotBlank() && c.any { it.isLetter() }) return c
        }
        return ""
    }

    private fun stemOf(name: String): String = RE_EXT.replace(name.trim(), "")

    /** 弱候选：归一化后无字母/CJK（纯数字/符号），或长度 < 3。 */
    fun isWeakCandidate(s: String): Boolean {
        val n = s.lowercase().filter { it.isLetterOrDigit() }
        if (n.length < 3) return true
        if (n.none { it.isLetter() }) return true
        return false
    }

    /** 垃圾名：纯数字（00005/01）或 E01/EP12 这类无片名信息的短名。 */
    private fun isGarbageStem(stem: String): Boolean {
        val s = stem.trim()
        if (s.isBlank()) return true
        if (Regex("^[0-9]+$").matches(s)) return true
        if (Regex("(?i)^(e|ep|episode)?\\s*\\d+$").matches(s)) return true
        // 无任何字母且无中文
        if (s.none { it.isLetter() }) return true
        return false
    }
}
