package com.yg.seedhub.data

/** 各分类下的题材（type）筛选。id 来自站点 /categories/{cat}/types/{id}/movies/ */
object GenreCatalog {
    data class Genre(val id: Int, val name: String)

    val MOVIE = listOf(
        7 to "剧情", 8 to "喜剧", 4 to "惊悚", 1 to "动作", 10 to "爱情", 12 to "犯罪", 3 to "恐怖",
        13 to "悬疑", 6 to "冒险", 2 to "科幻", 5 to "奇幻", 43 to "纪录片", 9 to "家庭", 16 to "战争",
        14 to "传记", 15 to "历史", 19 to "音乐", 11 to "同性", 23 to "运动", 22 to "古装", 28 to "歌舞",
        24 to "西部", 35 to "短片", 21 to "武侠", 17 to "灾难", 45 to "脱口秀"
    )
    val ANIME = listOf(
        25 to "动画", 29 to "喜剧", 26 to "奇幻", 27 to "冒险", 30 to "剧情", 50 to "动作", 53 to "科幻",
        48 to "爱情", 31 to "家庭", 51 to "短片", 54 to "悬疑", 32 to "儿童", 59 to "惊悚", 62 to "运动",
        47 to "音乐", 94 to "古装", 67 to "恐怖", 49 to "歌舞", 69 to "犯罪", 70 to "战争", 71 to "武侠",
        68 to "历史", 90 to "同性", 105 to "灾难", 86 to "西部"
    )
    val SERIES = listOf(
        33 to "剧情", 39 to "喜剧", 58 to "爱情", 34 to "犯罪", 38 to "悬疑", 37 to "惊悚", 36 to "动作",
        41 to "奇幻", 55 to "科幻", 88 to "古装", 63 to "纪录片", 42 to "冒险", 60 to "历史", 56 to "恐怖",
        75 to "同性", 57 to "家庭", 66 to "真人秀", 61 to "战争", 40 to "传记", 87 to "运动", 99 to "武侠",
        65 to "音乐", 64 to "短片", 76 to "西部", 79 to "歌舞"
    )

    fun forCategory(catId: Int): List<Genre> = when (catId) {
        1 -> MOVIE
        2 -> ANIME
        3 -> SERIES
        else -> emptyList()
    }.map { Genre(it.first, it.second) }
}
