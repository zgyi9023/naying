package com.yg.seedhub.data

import com.yg.seedhub.data.model.CloudFile

/**
 * 网盘媒体库「同剧合并」纯函数（v4.3）。
 *
 * 背景：此前每集被当成独立卡片，一部剧 8 集就是 8 张重复海报。
 * 这里把同一部剧的多个文件按分组键聚成一个 Group，只保留一张代表海报，
 * 并给出分类（电影/剧集/动漫/综艺/纪录片/其他），供上层瀑布流按分类分区展示。
 *
 * 纯函数、无副作用、不依赖网络/Android，可单测。
 */
object LibraryGrouper {

    data class Group(
        val key: String,
        val title: String,
        val titleEn: String?,
        val year: String?,
        val poster: String?,
        val rating: String?,
        val category: String,
        val episodes: List<CloudFile>,
    )

    /** 文件的分组键：优先用刮削写入的 groupKey，否则用清洗后的片名兜底。 */
    private fun keyOf(file: CloudFile): String =
        file.groupKey ?: ("q:" + ScrapeQuery.fromFileName(file.name).first.lowercase())

    fun group(files: List<CloudFile>): List<Group> {
        if (files.isEmpty()) return emptyList()

        // 保持插入顺序，便于「第一个非空」语义稳定
        val buckets = LinkedHashMap<String, MutableList<CloudFile>>()
        for (f in files) {
            buckets.getOrPut(keyOf(f)) { ArrayList() }.add(f)
        }

        val groups = ArrayList<Group>(buckets.size)
        for ((key, eps) in buckets) {
            // 集内按文件名自然排序（同剧分集有序）
            val sortedEps = eps.sortedWith(compareBy({ it.name }, { it.id }))

            val poster = sortedEps.firstOrNull { !it.posterUrl.isNullOrBlank() }?.posterUrl
            val titleZh = sortedEps.firstOrNull { !it.titleZh.isNullOrBlank() }?.titleZh
            val fallbackTitle = ScrapeQuery.fromFileName(sortedEps.first().name).first
            val title = if (!titleZh.isNullOrBlank()) titleZh!! else fallbackTitle
            val titleEn = sortedEps.firstOrNull { !it.titleEn.isNullOrBlank() }?.titleEn
            val year = sortedEps.firstOrNull { !it.year.isNullOrBlank() }?.year
            val rating = sortedEps.firstOrNull { !it.rating.isNullOrBlank() }?.rating
            val category = sortedEps.firstOrNull { !it.category.isNullOrBlank() }?.category ?: "其他"

            groups.add(
                Group(
                    key = key,
                    title = title,
                    titleEn = titleEn,
                    year = year,
                    poster = poster,
                    rating = rating,
                    category = category,
                    episodes = sortedEps,
                )
            )
        }

        // 组之间按 (category, title) 排序
        return groups.sortedWith(compareBy({ it.category }, { it.title }))
    }
}
