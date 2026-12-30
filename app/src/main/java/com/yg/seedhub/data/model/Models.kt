package com.yg.seedhub.data.model

/** 列表页的影片卡片 */
data class MovieCard(
    val id: String,
    val title: String,
    val cover: String?,
    val meta: String,        // 年份 / 类型 / 国家 / 语言 / 演员
    val genres: List<String>,
    val rating: String?,
)

/** 一条资源（磁力或网盘） */
data class ResourceItem(
    val seedId: String,      // link_start 的 seed_id
    val title: String,       // 完整文件名（title 属性）
    val sizeText: String,    // "86.86G"
    val tags: List<String>,  // 蓝光 / 4K / 无损 / 杜比 / iNT组 / 3D
    val updatedAt: String,   // "2026-11-17 00:51"
    val kind: ResourceKind = ResourceKind.MAGNET,
) {
    /** 把 "86.86G" / "1.2GB" / "700MB" / "3.5T" 解析成字节数，便于按大小排序；解析不了返回 -1。 */
    val sizeBytes: Long
        get() = parseSizeToBytes(sizeText)

    companion object {
        fun parseSizeToBytes(text: String): Long {
            if (text.isBlank()) return -1
            val m = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([KMGT]?B?|bytes?)?", RegexOption.IGNORE_CASE)
                .find(text.trim()) ?: return -1
            val num = m.groupValues[1].toDoubleOrNull() ?: return -1
            val unit = m.groupValues[2].uppercase().removeSuffix("B").ifBlank { "B" }
            val factor = when (unit) {
                "K" -> 1024.0
                "M" -> 1024.0 * 1024
                "G" -> 1024.0 * 1024 * 1024
                "T" -> 1024.0 * 1024 * 1024 * 1024
                else -> 1.0
            }
            return (num * factor).toLong()
        }
    }
}

enum class ResourceKind { MAGNET, BAIDU, QUARK, XUNLEI, UC, ALI }

/** 影片详情 */
data class MovieDetail(
    val id: String,
    val title: String,
    val cover: String?,
    val info: List<Pair<String, String>>, // 导演/主演/类型/首播...
    val intro: String,
    val magnetCount: Int,
    val cloudCounts: Map<ResourceKind, Int>,
    val resources: List<ResourceItem>,
    val cloudShares: List<CloudShare> = emptyList(), // 网盘跳转链接（未解析，点用时再解析真实地址）
)

/** 网盘分享链接（详情页网盘 tab 的资源） */
data class CloudShare(
    val provider: ResourceKind,
    val url: String,
    val code: String?,   // 提取码
    val title: String,
)

/** 115 网盘里的一个文件/目录项（浏览用） */
data class CloudFile(
    val id: String,          // file_id / category_id
    val name: String,
    val isDir: Boolean,
    val size: Long,          // 字节，目录为 0
    val pickCode: String?,   // 文件才有的 pickcode
    val parentId: String,    // 所在目录 cid
    val isVideo: Boolean,    // 是否视频文件（按扩展名判断）
    val isSubtitle: Boolean, // 是否字幕文件
    // ---- 刮削信息（v4.1，海报瀑布流用）----
    val scraped: Boolean = false,        // 是否已完成刮削
    val scrapeFailed: Boolean = false,   // 刮削过但没匹配到
    val titleZh: String? = null,         // 豆瓣中文名
    val year: String? = null,            // 年份
    val rating: String? = null,          // 豆瓣评分
    val posterUrl: String? = null,       // 海报地址（加载需带 Referer）
    val subtitleMatched: Boolean = false, // 同目录是否已有同名字幕
    // ---- 递归扫描（整盘媒体库用）----
    val path: String? = null,            // 所在文件夹路径，如 "影视/Bluey/Season 1"；根目录为 ""（或 "根目录"）
    val titleEn: String? = null,         // 英文/原名（刮削预留，未填充时为 null）
    // ---- 同剧合并 / 分类（v4.3）----
    val category: String? = null,   // 分类：电影/剧集/动漫/综艺/纪录片/其他
    val groupKey: String? = null,   // 同剧分组键（如 tmdb:tv:12345 或 q:片名）
)

/** 一条候选字幕（来自在线字幕站） */
data class SubtitleCandidate(
    val title: String,       // 展示名（含语言/规格）
    val lang: String,        // zh / en / 双语 …
    val downloadUrl: String,
    val detailUrl: String? = null,
    val ext: String = "srt",
)

/** 一次字幕下载的结果 */
data class SubtitleSaved(
    val fileName: String,    // 已改为视频同名的文件名，如 某电影.2026.1080p.zh.srt
    val localPath: String,   // 手机本地保存路径
)

/** 115 离线任务 */
data class OfflineTask(
    val infoHash: String,
    val name: String,
    val size: Long,
    val status: Int,
    val percent: Double,
)
