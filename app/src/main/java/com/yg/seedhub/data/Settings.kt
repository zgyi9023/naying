package com.yg.seedhub.data

import android.content.Context

/**
 * 本地配置与登录态存储。
 * - baseUrl：站点根地址（SeedHub 常换域名）
 * - siteCookie：WebView 通过 Cloudflare 后的 Cookie（含 cf_clearance），供 OkHttp 复用
 * - 115 OAuth 的 access_token / refresh_token / 过期时间
 */
class Settings(context: Context) {
    private val sp = context.getSharedPreferences("seedhub", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = sp.getString("base_url", DEFAULT_BASE) ?: DEFAULT_BASE
        set(v) = sp.edit().putString("base_url", v.trim().trimEnd('/')).apply()

    var siteCookie: String?
        get() = SecureStore.decrypt(sp.getString("site_cookie", null)) ?: sp.getString("site_cookie", null)
        set(v) = sp.edit().putString("site_cookie", if (v == null) null else SecureStore.encrypt(v)).apply()

    /**
     * 站点实际生效域名（从 WebView 当前页得出）。SeedHub 常换域名/镜像，
     * 过验证后 Cookie 真实所在的域名不一定是 baseUrl，后续抓取要用这个域名。
     */
    var siteHost: String?
        get() = sp.getString("site_host", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("site_host", v).apply()

    /** 实际请求用的站点根地址：优先用 WebView 判定出的生效域名，否则用设置里的 baseUrl。 */
    val effectiveBase: String
        get() = siteHost ?: baseUrl

    val hasSiteCookie: Boolean get() = !siteCookie.isNullOrBlank()

    var accessToken: String?
        get() = SecureStore.decrypt(sp.getString("t115_access", null))
        set(v) = sp.edit().putString("t115_access", if (v == null) null else SecureStore.encrypt(v)).apply()

    var refreshToken: String?
        get() = SecureStore.decrypt(sp.getString("t115_refresh", null))
        set(v) = sp.edit().putString("t115_refresh", if (v == null) null else SecureStore.encrypt(v)).apply()

    var tokenExpireAt: Long
        get() = sp.getLong("t115_expire", 0L)
        set(v) = sp.edit().putLong("t115_expire", v).apply()

    /** 云下载保存目录 id（wp_path_id），空表示用网盘默认目录 */
    var savePathId: String?
        get() = sp.getString("t115_path", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("t115_path", v).apply()

    /**
     * 115 网页 Cookie（"UID=...; CID=...; SEID=...; KID=..." 分号分隔）。
     * 走网页版云下载接口 clouddownload.115.com/web/?ac=add_task_url，无需注册开放平台应用。
     */
    var cookie115: String?
        get() = normalizeCookie(SecureStore.decrypt(sp.getString("t115_cookie", null))).takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("t115_cookie", SecureStore.encrypt(normalizeCookie(v))).apply()

    /** 115 网页 Cookie 对应的 user_id（uid），供旧版 lixian 加密请求使用（加密存储，P0-2） */
    var cookie115Uid: String?
        get() = SecureStore.decrypt(sp.getString("t115_uid", null))?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("t115_uid", if (v.isNullOrBlank()) null else SecureStore.encrypt(v.trim())).apply()

    val has115WebCookie: Boolean get() = !cookie115.isNullOrBlank()

    /** 夸克网盘网页 Cookie（加密存储），供一键转存 */
    var cookieQuark: String?
        get() = normalizeCookie(SecureStore.decrypt(sp.getString("quark_cookie", null))).takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("quark_cookie", SecureStore.encrypt(normalizeCookie(v))).apply()
    val hasQuarkCookie: Boolean get() = !cookieQuark.isNullOrBlank()

    val is115LoggedIn: Boolean
        get() = !refreshToken.isNullOrBlank() || !accessToken.isNullOrBlank() || has115WebCookie

    /** 是否走开放平台 token（有 token 才能查离线任务 infoHash 做精确已存判断）。 */
    val has115OpenToken: Boolean
        get() = !refreshToken.isNullOrBlank() || !accessToken.isNullOrBlank()

    fun logout115() {
        sp.edit().remove("t115_access").remove("t115_refresh").remove("t115_expire")
            .remove("t115_cookie").remove("t115_uid").apply()
    }

    /** 搜索历史（最近 N 条，去重，最新在前）。 */
    var searchHistory: List<String>
        get() = (sp.getString("search_history", "") ?: "")
            .split("\n").map { it.trim() }.filter { it.isNotBlank() }
        private set(value) {
            sp.edit().putString("search_history", value.take(12).joinToString("\n")).apply()
        }

    fun addSearchHistory(kw: String) {
        val k = kw.trim()
        if (k.isBlank()) return
        val cur = searchHistory.toMutableList()
        cur.removeAll { it.equals(k, ignoreCase = true) }
        cur.add(0, k)
        searchHistory = cur
    }

    fun clearSearchHistory() { searchHistory = emptyList() }

    /**
     * 豆瓣刮削缓存（整段 JSON 字符串，key = 文件名/视频 id，value = poster/titleZh/year/rating）。
     * 只做持久化存取，不解析；由 UI 层自行 get/put（键结构见 DoubanScraper.ScrapeResult）。
     */
    fun getScrapeCache(): String? = sp.getString("scrape_cache", null)

    fun setScrapeCache(json: String?) {
        sp.edit().putString("scrape_cache", json).apply()
    }

    /**
     * TMDB API Key（刮削用）。未设置时用内置默认。
     * 属于用户私有凭据，走 SecureStore 加密存储（P0-2）；旧版明文值经 decrypt 原样透传，平滑迁移。
     */
    var tmdbKey: String?
        get() = SecureStore.decrypt(sp.getString("tmdb_key", null))?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("tmdb_key", if (v.isNullOrBlank()) null else SecureStore.encrypt(v.trim())).apply()

    /** 实际使用的 TMDB Key：用户配置优先，否则用内置默认。 */
    val effectiveTmdbKey: String
        get() = tmdbKey?.takeIf { it.isNotBlank() } ?: com.yg.seedhub.data.TmdbScraper.DEFAULT_KEY

    /**
     * ASSRT（射手网·伪 / 字幕库）官方 JSON API Token（用户自己填）。
     * 为空则整剧字幕不使用 ASSRT，直接退回 SubtitleCat 兜底。
     * 走 SecureStore 加密存储，与其它凭据字段风格一致。
     */
    var assrtToken: String?
        get() = SecureStore.decrypt(sp.getString("assrt_token", null))?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("assrt_token", if (v.isNullOrBlank()) null else SecureStore.encrypt(v.trim())).apply()

    /** 是否配置了 ASSRT Token（决定整剧字幕是否优先走国内源）。 */
    val hasAssrtToken: Boolean get() = !assrtToken.isNullOrBlank()

    // ---------------- 影视文件夹 / 清理阈值 / 第三方登录占位（v4.4） ----------------

    /** 影视文件夹位置（115 文件夹 cid）。null = 根目录。 */
    var mediaRootCid: String?
        get() = sp.getString("media_root_cid", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("media_root_cid", v?.trim()?.takeIf { it.isNotBlank() }).apply()

    /** 影视文件夹位置的人类可读路径（如 "影视"），用于界面展示。 */
    var mediaRootPath: String?
        get() = sp.getString("media_root_path", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString("media_root_path", v?.trim()?.takeIf { it.isNotBlank() }).apply()

    /** 实际用于 115 请求的根 cid：未选择时回落到 "0"（根目录）。 */
    val effectiveMediaRootCid: String
        get() = mediaRootCid ?: "0"

    /** 小文件清理阈值（单位 MB，默认 100）。 */
    var smallFileThresholdMb: Int
        get() = sp.getInt("small_file_threshold_mb", 100)
        set(v) = sp.edit().putInt("small_file_threshold_mb", if (v <= 0) 100 else v).apply()

    /** 字幕下载后是否自动上传到 115 视频所在文件夹并改名为视频同名（v6.1）。默认关。 */
    var subtitleUploadTo115: Boolean
        get() = sp.getBoolean("subtitle_upload_to_115", false)
        set(v) = sp.edit().putBoolean("subtitle_upload_to_115", v).apply()

    /** 夸克网盘登录态占位（仅存储位，暂无真实登录）。 */
    var quarkLoggedIn: Boolean
        get() = sp.getBoolean("quark_logged_in", false)
        set(v) = sp.edit().putBoolean("quark_logged_in", v).apply()

    /** 阿里云盘登录态占位（仅存储位，暂无真实登录）。 */
    var aliLoggedIn: Boolean
        get() = sp.getBoolean("ali_logged_in", false)
        set(v) = sp.edit().putBoolean("ali_logged_in", v).apply()

    companion object {
        const val DEFAULT_BASE = "https://sidhub.cc"

        /**
         * 规整用户粘贴的 Cookie：
         *  - 去掉 "Cookie:" 前缀、CR/LF/Tab 及首尾空白（否则 OkHttp 会报
         *    "Unexpected char 0x0a ... in Cookie value"）
         *  - 多行/换行分隔的键值统一成 "; " 分隔
         *  - 去掉空段和没有 "=" 的脏段
         */
        fun normalizeCookie(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var s = raw.replace("\r", "\n").replace("\u0000", "")
            s = s.replace(Regex("(?i)^\\s*cookie\\s*:\\s*"), "")
            val pairs = s.split(";", "\n", "\t")
            val out = ArrayList<String>()
            for (p in pairs) {
                val kv = p.trim()
                if (kv.isEmpty() || !kv.contains("=")) continue
                out.add(kv)
            }
            return out.joinToString("; ")
        }
    }
}

