package com.yg.seedhub.data

import com.yg.seedhub.data.model.CloudFile

/**
 * 小文件清理扫描器（纯逻辑，无 Android 依赖，便于单测）。
 *
 * 用途：在指定文件夹（含所有子目录）里找出「体积小于阈值、且不是字幕」的文件，
 * 供用户确认后批量删除（广告/样片/txt/jpg 等垃圾文件）。
 *
 * 安全策略：
 *  - 目录（isDir）永远不删；
 *  - size <= 0（未知大小）不删，避免误伤；
 *  - 字幕扩展名（srt/ass/ssa/sub/idx/vtt/sup）无论多小一律排除；
 *  - 视频正片默认也参与清理（includeVideos=true，视频若小于阈值同样算可删），
 *    调用方可传 includeVideos=false 只看非视频垃圾。
 */
object SmallFileScanner {

    /** 字幕扩展名集合（独立实现，覆盖 115 常见字幕格式，含 sup）。 */
    private val EXT_SUBTITLE = setOf("srt", "ass", "ssa", "sub", "idx", "vtt", "sup")

    private fun ext(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    /** 是否字幕文件名（按扩展名判断）。 */
    fun isSubtitleName(name: String): Boolean = ext(name) in EXT_SUBTITLE

    /**
     * 判定某文件是否属于「可清理小文件」。
     *
     * @param thresholdMb   阈值（MB），size 落在 1..thresholdMb*1024*1024 才算小文件
     * @param includeVideos true=视频也参与清理（视频小于阈值也算可删）；false=跳过视频只看其它垃圾
     */
    fun isSmallDeletable(f: CloudFile, thresholdMb: Int, includeVideos: Boolean = true): Boolean {
        if (f.isDir) return false                       // 目录排除
        if (f.size <= 0L) return false                  // 未知大小不删（安全）
        val limit = thresholdMb.coerceAtLeast(1).toLong() * 1024L * 1024L
        if (f.size > limit) return false                // 超阈值不算小文件
        if (isSubtitleName(f.name)) return false        // 字幕一律排除
        if (!includeVideos && f.isVideo) return false   // 调用方要求跳过视频
        return true
    }

    /** 扫描结果：可删列表 + 合计占用字节。 */
    data class Result(val files: List<CloudFile>, val totalBytes: Long)

    /**
     * 从递归拿到的全部文件里筛出可删列表（排除字幕/目录/未知大小），并统计总占用字节。
     */
    fun scan(all: List<CloudFile>, thresholdMb: Int, includeVideos: Boolean = true): Result {
        val files = ArrayList<CloudFile>()
        var total = 0L
        for (f in all) {
            if (isSmallDeletable(f, thresholdMb, includeVideos)) {
                files.add(f)
                total += f.size
            }
        }
        return Result(files, total)
    }
}
