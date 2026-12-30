package com.yg.seedhub.data

/**
 * 把 SeedHub 的资源名与 115 网盘里的文件名做匹配，判断某条磁力是否"已存"。
 *
 * v4.0 收紧：此前仅"标题关键词包含 + 清晰度档位"判断，同名不同版本 / 不同年份 / 合集
 * 容易误标"已存"。现在额外要求：两边都带年份时必须一致；并新增 infoHash 精确比对能力
 * （离线任务带 info_hash，磁力链接本身也含 btih，可做零误判比对）。
 */
object StoredMatcher {

    /** 从影片标题里提取用于搜索的关键词：中文名 / 英文名（可能各一个）。 */
    fun keywordsFromTitle(title: String): List<String> {
        val out = ArrayList<String>()
        // 中文名：标题开头连续的 CJK/数字片段
        Regex("([\\u4e00-\\u9fff·]{2,}[0-9]*)").find(title)?.groupValues?.get(1)?.let { out.add(it) }
        // 英文名：连续两个以上的拉丁单词
        Regex("([A-Za-z][A-Za-z0-9:'\\-]*(?:\\s+[A-Za-z][A-Za-z0-9:'\\-]*)+)").find(title)
            ?.groupValues?.get(1)?.let { out.add(it.trim()) }
        if (out.isEmpty()) out.add(title.take(12))
        return out.distinct()
    }

    private fun isCjk(c: Char) = c in '\u4e00'..'\u9fff'

    /** 归一化：小写，只留字母/数字/中文，去掉空格与标点。 */
    fun normForContain(s: String): String {
        val sb = StringBuilder()
        for (c in s.lowercase()) {
            if (c.isLetterOrDigit() || isCjk(c)) sb.append(c)
        }
        return sb.toString()
    }

    /** 清晰度级别：4k / 1080 / 720 / null(未知) */
    fun resolutionClass(name: String): String? {
        val n = name.lowercase()
        return when {
            n.contains("2160p") || n.contains("4k") || n.contains("uhd") -> "4k"
            n.contains("1080p") || n.contains("1080") -> "1080"
            n.contains("720p") || n.contains("720") -> "720"
            else -> null
        }
    }

    /** 提取年份（19xx / 20xx），找不到返回 null。 */
    fun yearOf(name: String): String? =
        Regex("(?<![0-9])(19|20)\\d{2}(?![0-9])").find(name)?.value

    /**
     * 从 magnet 链接里提取 btih（infoHash，40 位 hex 或 32 位 base32），统一转成小写 40 位 hex。
     * 解析不到返回 null。用于"已存"的零误判精确比对。
     */
    fun infohashOf(magnet: String?): String? {
        if (magnet.isNullOrBlank()) return null
        val m = Regex("[?&]xt=urn:btih:([A-Za-z0-9]+)").find(magnet)?.groupValues?.get(1) ?: return null
        if (m.length == 40) return m.lowercase()
        if (m.length == 32) return base32ToHex(m)
        return null
    }

    private fun base32ToHex(s: String): String? {
        return try {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
            val up = s.uppercase()
            val out = StringBuilder()
            var buffer = 0
            var bits = 0
            for (c in up) {
                val v = alphabet.indexOf(c)
                if (v < 0) return null
                buffer = (buffer shl 5) or v
                bits += 5
                if (bits >= 4) {
                    bits -= 4
                    out.append(((buffer shr bits) and 0xF).toString(16))
                }
            }
            out.toString()
        } catch (e: Exception) {
            null
        }
    }

    /** infoHash 精确匹配：给定资源磁力与一组已有 infoHash，命中即已存（零误判）。 */
    fun isStoredByInfohash(magnet: String?, existingHashes: Collection<String>): Boolean {
        val h = infohashOf(magnet) ?: return false
        return existingHashes.any { it.equals(h, ignoreCase = true) }
    }

    /**
     * 精细判定某条资源是否已存（详情页用）：关键字命中 + 清晰度一致 + 年份一致（都已知时）。
     */
    fun isStored(keyword: String, resTitle: String, existing: Collection<String>): Boolean {
        if (existing.isEmpty()) return false
        val key = normForContain(keyword)
        if (key.length < 2) return false
        val resRes = resolutionClass(resTitle)
        val resYear = yearOf(resTitle)
        for (name in existing) {
            val nn = normForContain(name)
            if (!nn.contains(key)) continue
            val exRes = resolutionClass(name)
            // 清晰度：两边都已知则必须一致
            if (resRes != null && exRes != null && resRes != exRes) continue
            // 年份：两边都已知则必须一致（避免把 2026 版误判成 2024 版已存）
            val exYear = yearOf(name)
            if (resYear != null && exYear != null && resYear != exYear) continue
            return true
        }
        return false
    }

    /**
     * 仅按"影片是否在网盘里"做粗判（列表页角标用）：只要 115 搜索结果里存在文件名包含影片关键字的，
     * 就认为该影片至少已存了一份。不做清晰度区分。
     */
    fun titleMatches(movieTitle: String, existing: Collection<String>): Boolean {
        if (existing.isEmpty()) return false
        val keys = keywordsFromTitle(movieTitle).map { normForContain(it) }.filter { it.length >= 2 }
        if (keys.isEmpty()) return false
        for (name in existing) {
            val nn = normForContain(name)
            if (keys.any { nn.contains(it) }) return true
        }
        return false
    }
}
