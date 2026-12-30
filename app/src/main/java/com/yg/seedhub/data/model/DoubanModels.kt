package com.yg.seedhub.data.model

/**
 * 豆瓣浏览 / 详情 / 盘搜的数据模型（v6.0）。
 *
 * 说明：
 *  - 海报地址来自 img*.doubanio.com，UI 层用 Coil 加载时需带 Referer: https://movie.douban.com/（已有 ImageLoader）。
 *  - 本文件只承载「数据形状」，不含任何网络/解析逻辑。
 */

/** 豆瓣榜单/搜索结果卡片（列表页用） */
data class DoubanCard(
    val id: String,               // 豆瓣 id
    val title: String,            // 中文名
    val cover: String?,           // 海报 URL（doubanio，加载需 Referer）
    val score: String?,           // 评分字符串，如 "9.7"（未评分时为 null 或 "0"）
    val rank: Int?,               // 排名（chart 榜有，search_subjects 无 -> null）
    val types: List<String>,      // 类型（中文），search_subjects 无 -> 空
    val regions: List<String>,    // 地区，search_subjects 无 -> 空
    val actors: List<String>,     // 演员（中文），search_subjects 无 -> 空
    val year: String?,            // 年份，从 release_date 抽
    val doubanUrl: String?,       // 豆瓣详情页
    val episodesInfo: String? = null, // 剧集用（如 "24集全" / "更新至12集"）
)

/** 豆瓣详情（详情页用；当前榜单接口可不填 intro/voteCount，预留字段） */
data class DoubanDetail(
    val id: String,
    val title: String,
    val cover: String?,
    val score: String?,
    val rank: Int?,
    val types: List<String>,
    val regions: List<String>,
    val actors: List<String>,
    val year: String?,
    val doubanUrl: String?,
    val intro: String? = null,
    val voteCount: Long? = null,
)

/** 一条盘搜资源（PanSou 返回的网盘/磁力/电驴分享） */
data class PanSouItem(
    val type: String,        // baidu/quark/aliyun/115/xunlei/uc/...（原始 key）
    val typeLabel: String,   // 百度网盘/夸克网盘/阿里云盘/115网盘/迅雷/UC网盘/…
    val url: String,         // 分享链接（必填，空则被过滤）
    val password: String?,   // 提取码，可空
    val note: String?,       // 标题/描述
    val datetime: String?,   // 更新时间
    val images: List<String> = emptyList(), // 预览图
)
