package com.yg.seedhub.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yg.seedhub.data.SeedHubRepository
import com.yg.seedhub.data.Settings
import com.yg.seedhub.data.StoredMatcher
import com.yg.seedhub.data.DoubanScraper
import com.yg.seedhub.data.PosterScraper
import com.yg.seedhub.data.TvmazeScraper
import com.yg.seedhub.data.model.MovieCard
import com.yg.seedhub.data.model.MovieDetail
import com.yg.seedhub.data.model.ResourceKind
import com.yg.seedhub.data.net.CloudflareBlockedException
import com.yg.seedhub.data.net.P115Client
import com.yg.seedhub.ui.util.MessageMapper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit

/** 顶层页面 */
enum class Screen { HOME, SEARCH, ME, DETAIL, SITE_LOGIN, CLOUD, DOUBAN_DETAIL, LOGIN115, LOGINQUARK }

data class UiState(
    val screen: Screen = Screen.HOME,
    val loading: Boolean = false,
    val movies: List<MovieCard> = emptyList(),
    val homeMovies: List<MovieCard> = emptyList(), // 首页站点片单（与搜索结果分开，避免串台）
    val homeLoading: Boolean = false,
    val homeLoadingMore: Boolean = false,
    val homeHasMore: Boolean = true,
    val homeCategory: Int = 0,       // 0=全部 1=电影 2=动漫 3=剧集
    val homeTypeId: Int? = null,     // 类型筛选（剧情/喜剧…，网站侧边栏）
    val homeTagId: Int? = null,      // 标签筛选（语言/年份，网站侧边栏）
    val homeOrder: String? = null,   // null=近期热门 update=最近更新 date=上映时间 score=豆瓣评分
    val homeTypes: List<com.yg.seedhub.data.SeedHubParser.FilterOption> = emptyList(),
    val homeTags: List<com.yg.seedhub.data.SeedHubParser.FilterOption> = emptyList(),
    val homeError: String? = null,
    val category: Int = 0,           // 0=首页, 1=电影, 2=动漫, 3=剧集
    val order: String? = null,
    val genreTypeId: Int? = null,    // 分类下的题材筛选（null=全部）
    val page: Int = 1,
    val searchKeyword: String = "",
    val detail: MovieDetail? = null,
    val detailId: String? = null,
    val error: String? = null,
    val needsSiteLogin: Boolean = false,
    val message: String? = null,     // 轻提示
    val transferring: Set<String> = emptySet(), // 正在转存/解析的 seedId（"__all__" 表示全部转存）
    val transferEvent: String? = null,          // 转存/解析结束的一次性事件（无论成功失败都会弹）
    val stored: Map<String, Boolean> = emptyMap(), // seedId -> 是否已存于 115 网盘
    val checkingStored: Boolean = false,
    val storedTitles: Set<String> = emptySet(), // 列表页：已存于网盘的影片 id 集合
    val checkingStoredList: Boolean = false,
    val requestSiteLogin: Boolean = false,      // 一次性事件：请求自动打开站点验证页（网络切换后验证失效时）
    val hasMore: Boolean = true,                // 是否还有下一页（自动加载用）
    val loadingMore: Boolean = false,           // 是否正在自动加载下一页

    // ---- 网盘浏览 / 自动改名 / 字幕 ----
    val cloudLoading: Boolean = false,
    val cloudCid: String = "0",
    val cloudPath: List<Pair<String, String>> = emptyList(), // (cid, name) 面包屑
    val cloudFiles: List<com.yg.seedhub.data.model.CloudFile> = emptyList(),
    val cloudChecked: Set<String> = emptySet(),  // 勾选的文件 id
    val cloudShares: List<com.yg.seedhub.data.model.CloudShare> = emptyList(), // 详情页网盘分享链接
    val bgMessage: String? = null,              // 后台任务进度提示（如 115 离线下载进度）
    val autoRenameSuggest: Map<String, String> = emptyMap(), // fileId -> 建议新名
    val autoRenaming: Boolean = false,
    val subtitleFor: com.yg.seedhub.data.model.CloudFile? = null,
    val subtitleLoading: Boolean = false,
    val subtitleCandidates: List<com.yg.seedhub.data.model.SubtitleCandidate> = emptyList(),
    val subtitleQuery: String = "",
    val manualRenameFile: com.yg.seedhub.data.model.CloudFile? = null, // 手动改名的目标文件
    val manualRenaming: Boolean = false,
    val renameBusy: Boolean = false,                 // 正在按网站名生成改名建议
    val promoPreview: List<com.yg.seedhub.data.model.CloudFile> = emptyList(), // 待清理的推广文件
    val promoCleaning: Boolean = false,
    val renameInnerVideos: Boolean = false,          // 文件夹改名时是否连内部视频一起改
    val showRenameCandidates: Boolean = false,       // 是否显示候选标题选择
    val renameCandidates: Map<String, List<String>> = emptyMap(), // fid -> 候选网站标题
    val renameChoice: Map<String, Int> = emptyMap(), // fid -> 选中的候选下标
    val promoFolder: Map<String, String> = emptyMap(), // 递归清理时：fid -> 所在文件夹路径

    // ---- v4.1 文件管理 / 刮削海报墙 ----
    val cloudProvider: String = "115",   // 115 | quark
    val quarkFiles: List<com.yg.seedhub.data.net.QuarkClient.QFile> = emptyList(),
    val quarkPath: List<Pair<String, String>> = emptyList(), // (fid,name) 面包屑
    val quarkLoading: Boolean = false,
    val cloudViewMode: String = "folder",   // folder(文件夹管理,默认) | library(媒体库海报墙,刮削不准先隐藏)
    val cloudScraping: Boolean = false,
    val cloudScrapeDone: Int = 0,
    val cloudScrapeTotal: Int = 0,
    // ---- v4.2 整盘媒体库 ----
    val libraryFiles: List<com.yg.seedhub.data.model.CloudFile> = emptyList(),
    val libraryLoading: Boolean = false,
    val libraryScanned: Int = 0,
    val libraryCategory: String = "全部",   // 分类页签
    val seriesDetail: com.yg.seedhub.data.LibraryGrouper.Group? = null, // 合集详情
    val detailFile: com.yg.seedhub.data.model.CloudFile? = null,
    val showCreateFolder: Boolean = false,
    val creatingFolder: Boolean = false,
    val showMovePicker: Boolean = false,
    val movePickerPath: List<Pair<String, String>> = emptyList(),
    val movePickerFiles: List<com.yg.seedhub.data.model.CloudFile> = emptyList(),
    val movePickerLoading: Boolean = false,
    val moveBusy: Boolean = false,
    val deleteBusy: Boolean = false,
    // 手动重新匹配海报
    val rescrapeFile: com.yg.seedhub.data.model.CloudFile? = null,
    val rescrapeQuery: String = "",
    val rescrapeCandidates: List<PosterScraper.Hit> = emptyList(),
    val rescrapeLoading: Boolean = false,

    // ---- v5.0: 影视文件夹选择器 / 去除小文件 / 整剧字幕 ----
    val showDirPicker: Boolean = false,
    val dirPickerPath: List<Pair<String, String>> = emptyList(),
    val dirPickerFiles: List<com.yg.seedhub.data.model.CloudFile> = emptyList(),
    val dirPickerLoading: Boolean = false,
    val smallScanLoading: Boolean = false,
    val smallScanPreview: List<com.yg.seedhub.data.model.CloudFile> = emptyList(),
    val smallScanBytes: Long = 0L,
    val smallCleaning: Boolean = false,
    val seriesSubtitleRunning: Boolean = false,
    val seriesSubtitleDone: Int = 0,
    val seriesSubtitleTotal: Int = 0,

    // ---- v6.0 豆瓣浏览 / 豆瓣详情 / 盘搜兜底 ----
    val doubanCategory: String = "电影",     // 电影/剧集/动画/综艺/纪录片
    val doubanTag: String = "热门榜",         // 热门榜/高分榜/最新
    val doubanCards: List<com.yg.seedhub.data.model.DoubanCard> = emptyList(),
    val doubanLoading: Boolean = false,
    val doubanDetail: com.yg.seedhub.data.model.DoubanDetail? = null,
    val doubanFindState: String = "idle",     // idle/loading/magnet/pansou/empty（资源三态）
    val doubanMagnets: List<com.yg.seedhub.data.model.ResourceItem> = emptyList(),
    val doubanSeedDetail: com.yg.seedhub.data.model.MovieDetail? = null,
    val doubanPanSou: List<com.yg.seedhub.data.model.PanSouItem> = emptyList(),
    val doubanFindHint: String? = null,       // 空态原因
    // 搜索页盘搜兜底
    val searchPanSou: List<com.yg.seedhub.data.model.PanSouItem> = emptyList(),
    val searchPanSouLoading: Boolean = false,

    // ---- v6.1.1：豆瓣首页「已存」角标 + SeedHub 最近更新横条 ----
    val doubanStored: Set<String> = emptySet(),        // 豆瓣卡片 id -> 已存于 115
    val doubanCheckingStored: Boolean = false,
    val seedRecent: List<MovieCard> = emptyList(),     // SeedHub 最近更新（有站点 Cookie 才加载）
    val seedRecentLoading: Boolean = false,
)

data class Login115State(
    val inProgress: Boolean = false,
    val qrContent: String? = null,
    val error: String? = null,
    val done: Boolean = false,
)

/** 115 Cookie 检测状态 */
data class CookieCheckState(
    val checking: Boolean = false,
    val done: Boolean = false,
    val ok: Boolean = false,
    val detail: String = "",
    val userName: String? = null,
    val vip: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)
    private val repo = SeedHubRepository(
        { settings.siteCookie }, { settings.effectiveBase }, { settings.siteCookie = it }, getApplication()
    )
    private val p115 = P115Client(settings)


    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _login115 = MutableStateFlow(Login115State())
    val login115: StateFlow<Login115State> = _login115.asStateFlow()

    private val _cookieCheck = MutableStateFlow(CookieCheckState())
    val cookieCheck: StateFlow<CookieCheckState> = _cookieCheck.asStateFlow()

    // 会话级缓存：关键词 -> 115 网盘里匹配到的文件名集合，避免同一次会话重复搜索
    private val searchCache115 = HashMap<String, Set<String>>()

    // 搜索分页当前页（首页/分类用自己的 page 字段，搜索单独维护，互不干扰）
    private var searchPage = 1

    // 正在查「已存」的影片 id，避免翻页时重复查同一批
    private val _storedChecking = HashSet<String>()

    // 站点验证页是从哪个页面进入的，返回时回到该页
    private var siteLoginReturn: Screen = Screen.ME

    val is115LoggedIn: Boolean get() = settings.is115LoggedIn

    // ---------- 浏览 ----------

    fun loadHome(refresh: Boolean = false) = loadMovies(reset = refresh)

    // ---------- 首页站点片单（默认首页，点进去直接有资源） ----------
    private var homePage = 1
    fun loadSiteHome(refresh: Boolean = false) {
        if (_ui.value.homeLoading) return
        if (refresh) homePage = 1
        val s0 = _ui.value
        val cat = s0.homeCategory
        _ui.value = _ui.value.copy(homeLoading = true, homeError = null)
        viewModelScope.launch {
            try {
                val (list, filters) = if (cat == 0) {
                    repo.fetchHome(homePage, s0.homeOrder) to null
                } else {
                    val r = repo.fetchCategoryPage(cat, homePage, s0.homeTypeId, s0.homeTagId, s0.homeOrder)
                    r.first to r.second
                }
                _ui.value = _ui.value.copy(
                    homeLoading = false, homeMovies = list,
                    homeHasMore = list.isNotEmpty(), needsSiteLogin = false,
                    homeTypes = filters?.types?.takeIf { it.isNotEmpty() } ?: _ui.value.homeTypes,
                    homeTags = filters?.tags?.takeIf { it.isNotEmpty() } ?: _ui.value.homeTags
                )
                checkStoredForList(list)
            } catch (e: CloudflareBlockedException) {
                _ui.value = _ui.value.copy(homeLoading = false, needsSiteLogin = true, homeError = MessageMapper.humanize(e))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(homeLoading = false, homeError = MessageMapper.humanize(e))
            }
        }
    }
    fun loadMoreSiteHome() {
        val s = _ui.value
        if (s.homeLoading || s.homeLoadingMore || !s.homeHasMore || s.needsSiteLogin) return
        _ui.value = s.copy(homeLoadingMore = true)
        viewModelScope.launch {
            try {
                val next = homePage + 1
                val list = if (s.homeCategory == 0) repo.fetchHome(next, s.homeOrder)
                    else repo.fetchCategoryPage(s.homeCategory, next, s.homeTypeId, s.homeTagId, s.homeOrder).first
                val merged = (_ui.value.homeMovies + list).distinctBy { it.id }
                if (list.isNotEmpty()) homePage = next
                _ui.value = _ui.value.copy(
                    homeLoadingMore = false, homeMovies = merged,
                    homeHasMore = list.isNotEmpty() && merged.size > _ui.value.homeMovies.size
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(homeLoadingMore = false, homeHasMore = false)
            }
        }
    }
    fun selectHomeCategory(cat: Int) {
        _ui.value = _ui.value.copy(
            homeCategory = cat, homeTypeId = null, homeTagId = null,
            homeTypes = emptyList(), homeTags = emptyList(),
            homeMovies = emptyList(), homeHasMore = true
        )
        loadSiteHome(refresh = true)
    }
    fun selectHomeType(typeId: Int?) {
        _ui.value = _ui.value.copy(
            homeTypeId = if (_ui.value.homeTypeId == typeId) null else typeId,
            homeTagId = null, homeMovies = emptyList(), homeHasMore = true
        )
        loadSiteHome(refresh = true)
    }
    fun selectHomeTag(tagId: Int?) {
        _ui.value = _ui.value.copy(
            homeTagId = if (_ui.value.homeTagId == tagId) null else tagId,
            homeTypeId = null, homeMovies = emptyList(), homeHasMore = true
        )
        loadSiteHome(refresh = true)
    }
    fun selectHomeOrder(order: String?) {
        _ui.value = _ui.value.copy(homeOrder = order, homeMovies = emptyList(), homeHasMore = true)
        loadSiteHome(refresh = true)
    }

    fun selectCategory(cat: Int) {
        _ui.value = _ui.value.copy(category = cat, page = 1, genreTypeId = null, hasMore = true, loadingMore = false)
        loadMovies(reset = true)
    }

    fun setOrder(order: String?) {
        _ui.value = _ui.value.copy(order = order, page = 1, hasMore = true, loadingMore = false)
        loadMovies(reset = true)
    }

    fun setGenre(typeId: Int?) {
        _ui.value = _ui.value.copy(genreTypeId = typeId, page = 1, hasMore = true, loadingMore = false)
        loadMovies(reset = true)
    }

    fun nextPage() {
        _ui.value = _ui.value.copy(page = _ui.value.page + 1)
        loadMovies(reset = false, append = true)
    }

    private fun loadMovies(reset: Boolean, append: Boolean = false) {
        val s = _ui.value
        // 自动加载下一页：滚动到底时调用；有在途请求或没有更多时直接忽略
        if (append && (_ui.value.loadingMore || _ui.value.loading || !_ui.value.hasMore || _ui.value.needsSiteLogin)) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(
                loading = !append,
                loadingMore = append,
                error = null
            )
            try {
                val list = when {
                    s.category == 0 -> repo.fetchHome(s.page, s.order)
                    else -> repo.fetchCategory(s.category, s.page, s.genreTypeId, s.order)
                }
                val merged = if (append) (_ui.value.movies + list).distinctBy { it.id } else list
                val addedCount = if (append) merged.size - _ui.value.movies.size else list.size
                // 没有新增（到底/站点忽略分页）或本页为空 -> 认为没有更多
                val more = list.isNotEmpty() && (if (append) addedCount > 0 else true)
                _ui.value = _ui.value.copy(
                    loading = false,
                    loadingMore = false,
                    movies = merged,
                    hasMore = more && list.isNotEmpty(),
                    needsSiteLogin = false,
                    message = if (append && addedCount <= 0 && list.isNotEmpty()) "没有更多了" else _ui.value.message
                )
                checkStoredForList(_ui.value.movies)
            } catch (e: CloudflareBlockedException) {
                _ui.value = _ui.value.copy(loading = false, loadingMore = false, needsSiteLogin = true, error = MessageMapper.humanize(e))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false, loadingMore = false, error = MessageMapper.humanize(e, "加载失败"))
            }
        }
    }

    /** 滚动到底自动加载下一页（首页 / 分类列表）。 */
    fun loadMore() {
        if (!_ui.value.hasMore || _ui.value.loadingMore || _ui.value.loading) return
        if (_ui.value.screen != Screen.HOME) return
        if (_ui.value.movies.isEmpty()) return
        _ui.value = _ui.value.copy(page = _ui.value.page + 1)
        loadMovies(reset = false, append = true)
    }


    fun search(keyword: String) {
        if (keyword.isBlank()) return
        settings.addSearchHistory(keyword)
        searchPage = 1
        _ui.value = _ui.value.copy(screen = Screen.SEARCH, loading = true, searchKeyword = keyword, error = null, hasMore = true, loadingMore = false)
        viewModelScope.launch {
            try {
                val list = repo.search(keyword.trim(), searchPage)
                _ui.value = _ui.value.copy(loading = false, movies = list, needsSiteLogin = false, hasMore = list.isNotEmpty(), searchPanSou = emptyList())
                checkStoredForList(list)
                // v6.0：SeedHub 结果为空/很少 → 盘搜兜底
                if (list.size < 3) loadSearchPanSou(keyword)
            } catch (e: CloudflareBlockedException) {
                _ui.value = _ui.value.copy(loading = false, needsSiteLogin = true, error = MessageMapper.humanize(e))
                loadSearchPanSou(keyword)   // 站内被 CF 拦，也给盘搜兜底
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false, error = MessageMapper.humanize(e, "搜索失败"))
                loadSearchPanSou(keyword)   // 站内失败也尽量给盘搜兜底
            }
        }
    }

    /** 搜索结果滑到底，追加下一页（v4.0 搜索分页 / 无限滚动）。 */
    fun loadMoreSearch() {
        val s = _ui.value
        if (s.screen != Screen.SEARCH) return
        if (s.loadingMore || s.loading || !s.hasMore || s.needsSiteLogin) return
        if (s.movies.isEmpty()) return
        searchPage++
        _ui.value = _ui.value.copy(loadingMore = true)
        viewModelScope.launch {
            try {
                val list = repo.search(s.searchKeyword.trim(), searchPage)
                val merged = (_ui.value.movies + list).distinctBy { it.id }
                val added = merged.size - _ui.value.movies.size
                _ui.value = _ui.value.copy(
                    loadingMore = false,
                    movies = merged,
                    hasMore = list.isNotEmpty() && added > 0,
                    message = if (list.isNotEmpty() && added <= 0) "没有更多了" else _ui.value.message
                )
                if (added > 0) checkStoredForList(_ui.value.movies)
            } catch (e: CloudflareBlockedException) {
                _ui.value = _ui.value.copy(loadingMore = false, needsSiteLogin = true)
            } catch (_: Exception) {
                _ui.value = _ui.value.copy(loadingMore = false, message = "加载更多失败，稍后再试")
            }
        }
    }

    /**
     * 列表页：判断每部影片是否已在 115 网盘里（用于封面「已存」角标）。
     * 每部片用中文/英文名去 115 搜索，带并发上限 + 会话级缓存（同一关键词不重复查）。
     */
    private suspend fun checkStoredForList(movies: List<MovieCard>) {
        if (!settings.has115WebCookie || movies.isEmpty()) return
        // 列表角标只做粗判；已有 / 正在查的影片跳过，避免每次翻页全量重查（v4.0 性能）
        val todo = movies.filter { it.id !in _ui.value.storedTitles && it.id !in _storedChecking }
        if (todo.isEmpty()) return
        _storedChecking.addAll(todo.map { it.id })
        _ui.value = _ui.value.copy(checkingStoredList = true)
        try {
            // 每部影片取一个主关键词（中文名优先），并去重
            val titleKey = LinkedHashMap<String, String>() // movieId -> keyword
            for (m in todo) {
                val kw = StoredMatcher.keywordsFromTitle(m.title).firstOrNull() ?: continue
                titleKey[m.id] = kw
            }
            // 只查缓存里没有的关键词
            val missing = titleKey.values.filter { it !in searchCache115 }.distinct()
            if (missing.isNotEmpty()) {
                val res = p115.searchMany(missing, concurrency = 3)
                for ((k, v) in res) searchCache115[k] = v
            }
            val byId = movies.associateBy { it.id }
            val storedIds = HashSet<String>(_ui.value.storedTitles)
            for ((id, kw) in titleKey) {
                val existing = searchCache115[kw] ?: emptySet()
                val title = byId[id]?.title ?: continue
                if (StoredMatcher.titleMatches(title, existing)) storedIds.add(id)
            }
            _ui.value = _ui.value.copy(storedTitles = storedIds, checkingStoredList = false)
        } catch (e: Exception) {
            _ui.value = _ui.value.copy(checkingStoredList = false)
        }
    }

    fun openDetail(id: String) {
        _ui.value = _ui.value.copy(screen = Screen.DETAIL, detailId = id, detail = null, loading = true, error = null, stored = emptyMap(), cloudShares = emptyList())
        viewModelScope.launch {
            try {
                val d = repo.fetchDetail(id)
                _ui.value = _ui.value.copy(loading = false, detail = d)
                // 加载完详情后，若有 115 Cookie，就查网盘里是否已存，打上标记
                checkStoredForDetail(d)
                // 网盘链接已随详情一起解析（d.cloudShares），点用时再逐条解析真实地址，不再批量请求
            } catch (e: CloudflareBlockedException) {
                _ui.value = _ui.value.copy(loading = false, needsSiteLogin = true, error = MessageMapper.humanize(e))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(loading = false, error = MessageMapper.humanize(e, "加载详情失败"))
            }
        }
    }

    /**
     * 查 115 网盘里已有的同名文件，给每条资源打「已存」标记。
     * v4.0：先用开放平台离线任务名做高置信「归一化全等」比对（种名最可靠），
     * 再退回「标题 + 清晰度 + 年份」近似匹配（标题包含但年份/清晰度不同不再误标）。
     */
    // ==================== v6.0 豆瓣浏览 / 豆瓣详情 / 盘搜兜底 ====================


    /** 加载首页豆瓣榜单（分类 + 标签）。 */
    fun loadDouban(refresh: Boolean = false) {
        val cat = _ui.value.doubanCategory
        val tag = _ui.value.doubanTag
        _ui.value = _ui.value.copy(doubanLoading = true, doubanCards = if (refresh) emptyList() else _ui.value.doubanCards)
        viewModelScope.launch {
            try {
                val list: List<com.yg.seedhub.data.model.DoubanCard> = when (cat) {
                    "电影" -> if (tag == "热门榜") com.yg.seedhub.data.DoubanBrowseService.chartList(genreId = 11, limit = 30)
                              else com.yg.seedhub.data.DoubanBrowseService.searchSubjects("movie", tagToTag(tag), limit = 30)
                    "剧集" -> if (tag == "热门榜") com.yg.seedhub.data.DoubanBrowseService.searchSubjects("tv", "热门", limit = 30)
                              else com.yg.seedhub.data.DoubanBrowseService.searchSubjects("tv", tagToTag(tag), limit = 30)
                    "动画" -> com.yg.seedhub.data.DoubanBrowseService.searchSubjects("movie", "动画", limit = 30)
                    "综艺" -> com.yg.seedhub.data.DoubanBrowseService.searchSubjects("tv", "综艺", limit = 30)
                    "纪录片" -> com.yg.seedhub.data.DoubanBrowseService.searchSubjects("movie", "纪录片", limit = 30)
                    else -> emptyList()
                }
                _ui.value = _ui.value.copy(doubanLoading = false, doubanCards = list)
                if (list.isNotEmpty()) loadDoubanStored()
                loadSeedRecent()
            } catch (_: Exception) {
                _ui.value = _ui.value.copy(doubanLoading = false, doubanCards = emptyList())
            }
        }
    }
    private fun tagToTag(tag: String): String = when (tag) { "高分榜" -> "豆瓣高分"; "最新" -> "最新"; else -> "热门" }

    fun setDoubanCategory(cat: String) { _ui.value = _ui.value.copy(doubanCategory = cat); loadDouban(refresh = true) }
    fun setDoubanTag(tag: String) { _ui.value = _ui.value.copy(doubanTag = tag); loadDouban(refresh = true) }

    /** 豆瓣卡片加载完成后，给有 115 Cookie 的用户补「已存」角标。 */
    fun loadDoubanStored() {
        val cards = _ui.value.doubanCards
        if (!settings.has115WebCookie || cards.isEmpty()) return
        val already = _ui.value.doubanStored
        val todo = cards.filter { it.id !in already }
        if (todo.isEmpty()) return
        _ui.value = _ui.value.copy(doubanCheckingStored = true)
        viewModelScope.launch {
            try {
                val titleKey = LinkedHashMap<String, String>()
                for (c in todo) {
                    val kw = StoredMatcher.keywordsFromTitle(c.title).firstOrNull() ?: continue
                    titleKey[c.id] = kw
                }
                val missing = titleKey.values.filter { it !in searchCache115 }.distinct()
                if (missing.isNotEmpty()) {
                    val res = p115.searchMany(missing, concurrency = 3)
                    for ((k, v) in res) searchCache115[k] = v
                }
                val cardById = cards.associateBy { it.id }
                val marked = HashSet<String>(already)
                for ((id, kw) in titleKey) {
                    val existing = searchCache115[kw] ?: emptySet()
                    val title = cardById[id]?.title ?: continue
                    if (StoredMatcher.titleMatches(title, existing)) marked.add(id)
                }
                _ui.value = _ui.value.copy(doubanStored = marked, doubanCheckingStored = false)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(doubanCheckingStored = false)
            }
        }
    }

    /** 刷新豆瓣「已存」角标：清缓存重查当前榜单。 */
    fun refreshDoubanStored() {
        searchCache115.clear()
        _ui.value = _ui.value.copy(doubanStored = emptySet())
        loadDoubanStored()
    }

    /** 首页「SeedHub 最近更新」横条：有站点 Cookie 才拉，失败静默。 */
    fun loadSeedRecent() {
        if (!settings.hasSiteCookie || _ui.value.seedRecentLoading) return
        if (_ui.value.seedRecent.isNotEmpty()) return
        _ui.value = _ui.value.copy(seedRecentLoading = true)
        viewModelScope.launch {
            try {
                val list = repo.fetchHome(1, "update")
                _ui.value = _ui.value.copy(seedRecentLoading = false, seedRecent = list.take(10))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(seedRecentLoading = false, seedRecent = emptyList())
            }
        }
    }

    /** 打开豆瓣详情并自动找资源（SeedHub 磁力优先→盘搜兜底）。 */
    fun openDoubanDetail(card: com.yg.seedhub.data.model.DoubanCard) {
        _ui.value = _ui.value.copy(
            screen = Screen.DOUBAN_DETAIL,
            doubanDetail = com.yg.seedhub.data.model.DoubanDetail(
                id = card.id, title = card.title, cover = card.cover, score = card.score, rank = card.rank,
                types = card.types, regions = card.regions, actors = card.actors, year = card.year,
                doubanUrl = card.doubanUrl, intro = null
            ),
            doubanFindState = "loading", doubanMagnets = emptyList(), doubanSeedDetail = null,
            doubanPanSou = emptyList(), doubanFindHint = null
        )
        runDoubanFind(card.title)
    }

    /** 用户改关键词重搜。 */
    fun reFindDouban(keyword: String) {
        val q = keyword.trim(); if (q.isBlank()) return
        _ui.value = _ui.value.copy(doubanFindState = "loading", doubanMagnets = emptyList(), doubanSeedDetail = null, doubanPanSou = emptyList(), doubanFindHint = null)
        runDoubanFind(q)
    }

    private fun runDoubanFind(title: String) {
        viewModelScope.launch {
            val year = _ui.value.doubanDetail?.year
            when (val r = try {
                com.yg.seedhub.data.ResourceFinder.find(repo, title, year, allowSeedHub = settings.hasSiteCookie)
            } catch (_: Exception) {
                com.yg.seedhub.data.ResourceFinder.FindResult.Empty("查找失败")
            }) {
                is com.yg.seedhub.data.ResourceFinder.FindResult.SeedHub -> _ui.value = _ui.value.copy(
                    doubanFindState = if (r.magnets.isNotEmpty()) "magnet" else "pansou",
                    doubanMagnets = r.magnets, doubanSeedDetail = r.detail,
                    doubanPanSou = if (r.magnets.isNotEmpty()) emptyList() else runPanSouSafe(title)
                ).also { if (r.magnets.isNotEmpty()) checkStoredForDetail(r.detail) }
                is com.yg.seedhub.data.ResourceFinder.FindResult.PanSou -> _ui.value = _ui.value.copy(
                    doubanFindState = if (r.items.isNotEmpty()) "pansou" else "empty",
                    doubanPanSou = r.items, doubanFindHint = if (r.items.isEmpty()) "该片暂未找到磁力，盘搜也没结果" else null
                )
                is com.yg.seedhub.data.ResourceFinder.FindResult.Empty -> _ui.value = _ui.value.copy(
                    doubanFindState = "empty", doubanPanSou = runPanSouSafe(title),
                    doubanFindHint = r.reason.ifBlank { "暂未找到该片资源" }
                )
                else -> {}
            }
            // Empty 但盘搜有结果 → 转 pansou 态
            if (_ui.value.doubanFindState == "empty" && _ui.value.doubanPanSou.isNotEmpty())
                _ui.value = _ui.value.copy(doubanFindState = "pansou")
        }
    }
    private suspend fun runPanSouSafe(q: String): List<com.yg.seedhub.data.model.PanSouItem> =
        try { com.yg.seedhub.data.PanSouService.search(q) } catch (_: Exception) { emptyList() }

    /** 搜索页：SeedHub 结果为空/很少时，追加盘搜兜底。 */
    fun loadSearchPanSou(keyword: String) {
        val q = keyword.trim(); if (q.isBlank()) return
        _ui.value = _ui.value.copy(searchPanSouLoading = true, searchPanSou = emptyList())
        viewModelScope.launch {
            val items = runPanSouSafe(q)
            _ui.value = _ui.value.copy(searchPanSouLoading = false, searchPanSou = items)
        }
    }

    fun backFromDoubanDetail() {
        _ui.value = _ui.value.copy(screen = Screen.HOME, doubanDetail = null, doubanMagnets = emptyList(), doubanSeedDetail = null, doubanPanSou = emptyList(), doubanFindState = "idle")
    }

    private suspend fun checkStoredForDetail(d: MovieDetail) {
        if (!settings.has115WebCookie || d.resources.isEmpty()) return
        _ui.value = _ui.value.copy(checkingStored = true)
        try {
            val keywords = StoredMatcher.keywordsFromTitle(d.title)
            // 近似集合：115 网盘文件搜索（文件名包含关键字）
            val existing = HashSet<String>()
            for (kw in keywords) existing.addAll(p115.searchExistingNames(kw))
            // 高置信集合：离线任务名（有 token 才有），归一化后做全等比对
            val offlineNames: Set<String> =
                if (settings.has115OpenToken)
                    runCatching { p115.listOfflineTasks(1).map { it.name } }.getOrDefault(emptyList())
                        .map { StoredMatcher.normForContain(it) }
                        .filter { it.length >= 2 }.toSet()
                else emptySet()
            if (existing.isEmpty() && offlineNames.isEmpty()) {
                _ui.value = _ui.value.copy(checkingStored = false); return
            }
            val marks = HashMap<String, Boolean>()
            for (r in d.resources) {
                val resNorm = StoredMatcher.normForContain(r.title)
                val exactHit = resNorm.length >= 2 && offlineNames.any { it == resNorm }
                val approxHit = keywords.any { StoredMatcher.isStored(it, r.title, existing) } ||
                    StoredMatcher.isStored(d.title, r.title, existing)
                if (exactHit || approxHit) marks[r.seedId] = true
            }
            _ui.value = _ui.value.copy(stored = marks, checkingStored = false)
        } catch (e: Exception) {
            _ui.value = _ui.value.copy(checkingStored = false)
        }
    }

    fun consumeBgMessage() { _ui.value = _ui.value.copy(bgMessage = null) }

    fun clearSearchHistory() { settings.clearSearchHistory() }

    /**
     * 轮询最近一条 115 离线任务进度，给用户可见的闭环反馈（评审 P0-4）。
     * 只读接口，失败静默。完成后清空提示。
     */
    private fun pollOfflineOnce() {
        viewModelScope.launch {
            try {
                val tasks = p115.listOfflineTasks(1)
                val t = tasks.firstOrNull()
                if (t != null) {
                    val pct = t.percent.coerceIn(0.0, 100.0)
                    val stateText = when {
                        pct >= 100.0 -> "已完成"
                        pct > 0.0 -> "下载中 ${pct.toInt()}%"
                        else -> "已提交"
                    }
                    _ui.value = _ui.value.copy(bgMessage = "115 离线：${t.name.take(28)} · $stateText")
                    // 停留数秒后自动清，避免过期进度常驻
                    kotlinx.coroutines.delay(if (pct >= 100.0) 6000 else 20000)
                    if (_ui.value.bgMessage?.contains(t.name.take(28)) == true) {
                        _ui.value = _ui.value.copy(bgMessage = null)
                    }
                }
            } catch (_: Exception) { }
        }
    }

    // ---------- 导航 ----------

    fun go(tab: Screen) {
        _ui.value = _ui.value.copy(screen = tab)
        if (tab == Screen.HOME && _ui.value.doubanCards.isEmpty() && !_ui.value.doubanLoading) {
            // 首页=豆瓣影视浏览：首次进入加载榜单
            loadDouban(refresh = true)
        }
        if (tab == Screen.CLOUD && _ui.value.cloudFiles.isEmpty() && !_ui.value.cloudLoading) {
            // 进网盘默认文件夹视图（媒体库刮削不准，先隐藏）
            openCloudRoot()
        }
    }

    /** 从卡片进入详情后返回列表 */
    fun back() {
        val cur = _ui.value.screen
        if (cur == Screen.CLOUD) { cloudUp(); return }
        _ui.value = _ui.value.copy(
            screen = when (cur) {
                Screen.DETAIL -> if (_ui.value.searchKeyword.isNotBlank() && _ui.value.category == 0) Screen.SEARCH else Screen.HOME
                Screen.SITE_LOGIN -> Screen.ME
                Screen.LOGIN115 -> Screen.ME
                else -> Screen.HOME
            },
            detail = null, detailId = null
        )
    }

    fun openSiteLogin() {
        // 记住是从哪个页面进来的，返回时回到原处
        if (_ui.value.screen != Screen.SITE_LOGIN) siteLoginReturn = _ui.value.screen
        _ui.value = _ui.value.copy(screen = Screen.SITE_LOGIN)
    }
    fun closeSiteLogin() { _ui.value = _ui.value.copy(screen = siteLoginReturn) }
    fun open115WebLogin() { _ui.value = _ui.value.copy(screen = Screen.LOGIN115) }
    fun close115WebLogin() { _ui.value = _ui.value.copy(screen = Screen.ME) }
    /** 115 网页登录成功 -> 保存自动抓取的 Cookie 并立即检测有效性 */
    fun setCloudProvider(provider: String) {
        _ui.value = _ui.value.copy(cloudProvider = provider)
        if (provider == "quark" && _ui.value.quarkFiles.isEmpty()) loadQuarkDir("0", clearPath = true)
        if (provider == "115" && _ui.value.cloudFiles.isEmpty()) openCloudRoot()
    }
    fun loadQuarkDir(fid: String, name: String? = null, clearPath: Boolean = false) {
        val cookie = settings.cookieQuark
        if (cookie.isNullOrBlank()) {
            _ui.value = _ui.value.copy(message = "还没登录夸克，先登录", screen = Screen.ME)
            return
        }
        val path = when {
            clearPath -> emptyList()
            name != null -> _ui.value.quarkPath + (fid to name)
            else -> _ui.value.quarkPath
        }
        _ui.value = _ui.value.copy(quarkLoading = true, quarkPath = path)
        viewModelScope.launch {
            try {
                val files = com.yg.seedhub.data.net.QuarkClient.listFiles(cookie, fid)
                _ui.value = _ui.value.copy(quarkLoading = false, quarkFiles = files)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(quarkLoading = false, message = "夸克目录读取失败：${e.message ?: "未知错误"}")
            }
        }
    }
    fun quarkUp() {
        val path = _ui.value.quarkPath
        if (path.isEmpty()) return
        val newPath = path.dropLast(1)
        _ui.value = _ui.value.copy(quarkPath = newPath)
        loadQuarkDir(newPath.lastOrNull()?.first ?: "0")
    }
    fun quarkRename(file: com.yg.seedhub.data.net.QuarkClient.QFile, newName: String) {
        val cookie = settings.cookieQuark ?: return
        viewModelScope.launch {
            try {
                com.yg.seedhub.data.net.QuarkClient.rename(cookie, file.fid, newName.trim())
                _ui.value = _ui.value.copy(
                    quarkFiles = _ui.value.quarkFiles.map { if (it.fid == file.fid) it.copy(name = newName.trim()) else it },
                    message = "已改名为「${newName.trim()}」"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "夸克改名失败：${e.message ?: "未知错误"}")
            }
        }
    }
    fun quarkDelete(file: com.yg.seedhub.data.net.QuarkClient.QFile) {
        val cookie = settings.cookieQuark ?: return
        viewModelScope.launch {
            try {
                com.yg.seedhub.data.net.QuarkClient.delete(cookie, listOf(file.fid))
                _ui.value = _ui.value.copy(
                    quarkFiles = _ui.value.quarkFiles.filter { it.fid != file.fid },
                    message = "已删除「${file.name}」（在夸克回收站）"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "夸克删除失败：${e.message ?: "未知错误"}")
            }
        }
    }
    fun openQuarkLogin() { _ui.value = _ui.value.copy(screen = Screen.LOGINQUARK) }
    fun closeQuarkLogin() { _ui.value = _ui.value.copy(screen = Screen.ME) }
    fun saveQuarkCookie(cookie: String) {
        settings.cookieQuark = cookie.trim()
        _ui.value = _ui.value.copy(screen = Screen.ME, message = "夸克登录成功，Cookie 已自动保存")
        viewModelScope.launch {
            val ok = com.yg.seedhub.data.net.QuarkClient.verifyCookie(cookie.trim())
            _ui.value = _ui.value.copy(message = if (ok) "夸克 Cookie 有效，可一键转存" else "夸克 Cookie 检测未通过，可能需重新登录")
        }
    }
    /** 复制网盘分享链接（跳转链接先解析成真实地址再复制） */
    fun copyCloudShare(share: com.yg.seedhub.data.model.CloudShare, onCopy: (String) -> Unit) {
        if (!share.url.contains("link_start")) { onCopy(share.url); return }
        _ui.value = _ui.value.copy(message = "正在解析分享链接…")
        viewModelScope.launch {
            try {
                val resolved = repo.resolvePanLink(share)
                onCopy(resolved.url)
                _ui.value = _ui.value.copy(message = "分享链接已复制")
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "解析失败：${e.message ?: "未知错误"}")
            }
        }
    }

    /** 一键转存夸克分享到自己网盘 */
    fun transferQuark(share: com.yg.seedhub.data.model.CloudShare, renameTo: String? = null) {
        val cookie = settings.cookieQuark
        if (cookie.isNullOrBlank()) {
            _ui.value = _ui.value.copy(message = "还没登录夸克，先去「我的」页登录夸克网盘")
            return
        }
        if (share.url in _ui.value.transferring) return
        _ui.value = _ui.value.copy(transferring = _ui.value.transferring + share.url)
        viewModelScope.launch {
            try {
                val resolved = repo.resolvePanLink(share)
                val (n, newFids) = com.yg.seedhub.data.net.QuarkClient.saveShare(cookie, resolved.url, resolved.code ?: share.code)
                var renamed = false
                if (!renameTo.isNullOrBlank() && newFids.isNotEmpty()) {
                    renamed = runCatching {
                        // 单项直接改名；多项时改第一个（通常是主文件夹）
                        com.yg.seedhub.data.net.QuarkClient.rename(cookie, newFids.first(), renameTo.trim())
                    }.isSuccess
                }
                _ui.value = _ui.value.copy(
                    transferring = _ui.value.transferring - share.url,
                    transferEvent = "已转存到夸克网盘（$n 项）" +
                        if (renamed) "，已改名为「${renameTo!!.trim()}」" else "，在夸克根目录"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(
                    transferring = _ui.value.transferring - share.url,
                    transferEvent = "夸克转存失败：${e.message ?: "未知错误"}"
                )
            }
        }
    }
    fun save115WebCookie(cookie: String) {
        settings.cookie115 = cookie.trim()
        _ui.value = _ui.value.copy(screen = Screen.ME, message = "115 网页登录成功，Cookie 已自动保存")
        check115Cookie()
    }
    fun consumeRequestSiteLogin() { _ui.value = _ui.value.copy(requestSiteLogin = false) }

    /**
     * 系统返回键统一处理：逐级返回。返回 true 表示已消费（不退出 App）；
     * 返回 false 表示已在顶层（首页），交给系统默认行为（退出）。
     */
    fun handleSystemBack(): Boolean {
        return when (_ui.value.screen) {
            Screen.SITE_LOGIN -> { closeSiteLogin(); true }
            Screen.LOGIN115 -> { close115WebLogin(); true }
            Screen.LOGINQUARK -> { closeQuarkLogin(); true }
            Screen.DOUBAN_DETAIL -> { backFromDoubanDetail(); true }
            Screen.DETAIL -> { back(); true }
            Screen.CLOUD -> {
                if (_ui.value.cloudProvider == "quark") {
                    if (_ui.value.quarkPath.isEmpty()) go(Screen.ME) else quarkUp()
                } else if (_ui.value.cloudPath.isEmpty()) go(Screen.ME) else cloudUp()
                true
            }
            // 搜索/我的 属于顶层 Tab：返回回到首页
            Screen.SEARCH, Screen.ME -> { go(Screen.HOME); true }
            Screen.HOME -> false
        }
    }

    // ---------- 115 网盘浏览 / 自动改名 / 字幕（网页 Cookie 可达，只读或改名） ----------

    fun openCloudRoot() { loadCloud("0", clearPath = true) }

    /** 进入子目录 */
    fun openCloudDir(cid: String, name: String) {
        val path = _ui.value.cloudPath + (cid to name)
        loadCloud(cid, newPath = path)
    }

    /** 返回上一级目录 */
    fun cloudUp() {
        val path = _ui.value.cloudPath
        // 媒体库模式下：若已在文件夹根，返回「我的」；否则切回媒体库
        if (_ui.value.cloudViewMode == "library") { go(Screen.ME); return }
        if (path.isEmpty()) { go(Screen.ME); return }
        val newPath = path.dropLast(1)
        val parentCid = newPath.lastOrNull()?.first ?: "0"
        loadCloud(parentCid, newPath = newPath)
    }

    /** 打开某个视频所在文件夹（媒体库详情里用）：切到文件夹模式并定位到其 path。 */
    fun openFolderOf(f: com.yg.seedhub.data.model.CloudFile) {
        _ui.value = _ui.value.copy(cloudViewMode = "folder")
        // 从根目录按 path 逐级下钻
        val segs = (f.path ?: "").split("/").filter { it.isNotBlank() }
        viewModelScope.launch {
            var cid = "0"
            val curPath = ArrayList<Pair<String, String>>()
            for (name in segs) {
                val children = try { p115.listCloudFiles(cid) } catch (_: Exception) { emptyList() }
                val dir = children.firstOrNull { it.isDir && it.name == name } ?: break
                cid = dir.id
                curPath.add(dir.id to dir.name)
            }
            loadCloud(cid, newPath = curPath)
        }
    }

    private fun loadCloud(cid: String, clearPath: Boolean = false, newPath: List<Pair<String, String>>? = null) {
        if (!settings.has115WebCookie) {
            _ui.value = _ui.value.copy(message = "请先在「我的」配置 115 网页 Cookie")
            return
        }
        _ui.value = _ui.value.copy(
            cloudLoading = true,
            cloudCid = cid,
            cloudPath = when { clearPath -> emptyList(); newPath != null -> newPath; else -> _ui.value.cloudPath },
            cloudChecked = emptySet(),
            autoRenameSuggest = emptyMap(),
        )
        viewModelScope.launch {
            try {
                val files = p115.listCloudFiles(cid)
                _ui.value = _ui.value.copy(
                    cloudLoading = false, cloudFiles = files,
                    message = if (files.isEmpty()) "该目录没有文件" else _ui.value.message
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(cloudLoading = false, cloudFiles = emptyList(), message = "读取网盘失败：${e.message}")
            }
        }
    }

    fun toggleCloudCheck(id: String) {
        val set = _ui.value.cloudChecked.toMutableSet()
        if (!set.add(id)) set.remove(id)
        _ui.value = _ui.value.copy(cloudChecked = set)
    }

    fun selectAll() {
        val all = _ui.value.cloudFiles.map { it.id }.toSet()
        _ui.value = _ui.value.copy(cloudChecked = if (_ui.value.cloudChecked.containsAll(all) && all.isNotEmpty()) emptySet() else all)
    }

    fun selectAllVideos() {
        val all = _ui.value.cloudFiles.filter { !it.isDir && it.isVideo }.map { it.id }.toSet()
        _ui.value = _ui.value.copy(cloudChecked = if (_ui.value.cloudChecked.containsAll(all)) emptySet() else all)
    }

    /** 为勾选（或指定）文件生成智能改名建议，先给用户预览。 */
    /** 是否“文件夹改名时连同内部视频一起改（视频改成 父文件夹名.扩展名）”。 */
    fun setRenameInner(inner: Boolean) { _ui.value = _ui.value.copy(renameInnerVideos = inner) }

    /**
     * 按「网站中文名」生成改名建议。勾选的视频/文件夹都会拿到对应网站标题，
     * 视频 -> 中文名(年份 分辨率).扩展名；文件夹 -> 中文名；改名后内部视频可再跟随文件夹名。
     */
    /** 一键改名：只改用户勾选的文件/文件夹，生成中文名建议预览弹窗，确认后执行。 */
    fun oneClickRenameCurrentDir() {
        if (_ui.value.cloudChecked.isEmpty()) {
            _ui.value = _ui.value.copy(message = "先勾选要改名的文件/文件夹，再点一键改名")
            return
        }
        generateRenameSuggest()
    }

    fun generateRenameSuggest() {
        val checked = _ui.value.cloudFiles.filter { it.id in _ui.value.cloudChecked }
        if (checked.isEmpty()) { _ui.value = _ui.value.copy(message = "请先勾选要改名的文件/文件夹"); return }
        _ui.value = _ui.value.copy(renameBusy = true, message = "正在匹配中文名…")
        viewModelScope.launch {
            try {
                val candidates = java.util.Collections.synchronizedMap(LinkedHashMap<String, List<String>>())
                val confident = java.util.Collections.synchronizedMap(HashMap<String, Boolean>())
                val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
                val sem = kotlinx.coroutines.sync.Semaphore(4)
                kotlinx.coroutines.coroutineScope {
                    checked.map { f ->
                        async {
                            sem.withPermit {
                                val (titles, conf) = matchRenameCandidates(f)
                                candidates[f.id] = titles
                                confident[f.id] = conf
                            }
                            val n = doneCount.incrementAndGet()
                            if (n % 5 == 0 || n == checked.size) {
                                _ui.value = _ui.value.copy(message = "正在匹配中文名…$n/${checked.size}")
                            }
                        }
                    }.forEach { it.await() }
                }
                // 有把握才默认选第一条；没把握默认不改（choice=-1），用户点候选才改
                val choice = candidates.mapValues { (fid, titles) ->
                    if (titles.isNotEmpty() && confident[fid] == true) 0 else -1
                }
                val suggest = buildSuggest(checked, candidates, choice)
                val unsure = choice.values.count { it == -1 }
                _ui.value = _ui.value.copy(
                    renameBusy = false,
                    renameCandidates = candidates,
                    renameChoice = choice,
                    showRenameCandidates = true,
                    autoRenameSuggest = suggest,
                    message = when {
                        suggest.isEmpty() && candidates.values.all { it.isEmpty() } -> "没匹配到同名，可用「手动改名」"
                        unsure > 0 -> "请核对预览：$unsure 项没把握，默认不改，点候选可改"
                        else -> "请核对候选标题，点选可换，确认后执行"
                    }
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(renameBusy = false, message = "生成改名建议失败：${e.message}")
            }
        }
    }

    /**
     * 改名候选匹配：中文段/英文段分开搜网站 + TMDB 刮削标题交叉，按吻合度打分排序。
     * 返回 (候选标题, 是否有把握)。打分：标题含查询词/被查询词含 +3，前缀 +2；
     * 年份与文件名年份一致 +2、不一致 -3；季号不一致 -3。最高分>=3 且领先第二名才算有把握。
     */
    private suspend fun matchRenameCandidates(
        f: com.yg.seedhub.data.model.CloudFile
    ): Pair<List<String>, Boolean> {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val queries = com.yg.seedhub.data.ScrapeQuery.candidates(f.name)
            .filter { !com.yg.seedhub.data.ScrapeQuery.isWeakCandidate(it) }
            .take(3)
        val year = com.yg.seedhub.data.ScrapeQuery.yearOf(f.name)
        val season = Regex("(?i)(?:S|Season\\s*)(\\d{1,2})").find(f.name)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("第(\\d+)季").find(f.name)?.groupValues?.get(1)?.toIntOrNull()

        // 网站搜索（多查询词合并去重）
        val cards = LinkedHashMap<String, com.yg.seedhub.data.model.MovieCard>()
        for (q in queries) {
            try { repo.search(q).forEach { cards.putIfAbsent(it.id, it) } } catch (_: Exception) { }
        }
        fun score(title: String, meta: String): Int {
            val nt = norm(title)
            var sc = 0
            for (q in queries) {
                val nq = norm(q)
                if (nq.length < 2) continue
                when {
                    nt == nq -> sc = maxOf(sc, 5)
                    nt.startsWith(nq) || nq.startsWith(nt) -> sc = maxOf(sc, 4)
                    nt.contains(nq) || nq.contains(nt) -> sc = maxOf(sc, 3)
                }
            }
            if (year != null) {
                val metaYear = Regex("(?:19|20)\\d{2}").find(meta)?.value
                    ?: Regex("(?:19|20)\\d{2}").find(title)?.value
                if (metaYear != null) sc += if (metaYear == year) 2 else -3
            }
            if (season != null) {
                val ts = Regex("第(\\d+)季").find(title)?.groupValues?.get(1)?.toIntOrNull()
                if (ts != null && ts != season) sc -= 3
            }
            return sc
        }
        val scored = cards.values
            .map { it.title to score(it.title, it.meta) }
            .sortedByDescending { it.second }

        // TMDB 刮削标题交叉验证：刮到中文名且与网站候选一致 → 提前并增信
        val tmdbTitle = try {
            com.yg.seedhub.data.PosterScraper.scrape(f.name, null, settings.effectiveTmdbKey)?.titleZh
        } catch (_: Exception) { null }

        val titles = ArrayList<String>()
        var conf = false
        if (!tmdbTitle.isNullOrBlank()) {
            titles.add(tmdbTitle)
            // TMDB 与网站第一候选同名（归一化包含）→ 双源一致，有把握
            val top = scored.firstOrNull()
            if (top != null && (norm(top.first).contains(norm(tmdbTitle)) || norm(tmdbTitle).contains(norm(top.first)))) {
                conf = true
            } else if (scored.isEmpty()) {
                conf = true // 只有 TMDB 一源且刮削本身已过包含匹配
            }
        }
        for ((t, _) in scored) if (t !in titles) titles.add(t)
        if (!conf && scored.isNotEmpty()) {
            val top = scored[0].second
            val second = scored.getOrNull(1)?.second ?: Int.MIN_VALUE
            conf = top >= 4 && top > second
        }
        return titles.take(6) to conf
    }

    /** 依据候选与选择构建改名建议。 */
    private fun buildSuggest(
        files: List<com.yg.seedhub.data.model.CloudFile>,
        candidates: Map<String, List<String>>,
        choice: Map<String, Int>,
    ): LinkedHashMap<String, String> {
        val suggest = LinkedHashMap<String, String>()
        files.forEach { f ->
            val idx = choice[f.id] ?: -1
            if (idx < 0) return@forEach // 没把握/未选：不改名
            val wt = candidates[f.id]?.getOrNull(idx) ?: return@forEach
            val newName = if (f.isDir) {
                com.yg.seedhub.data.MediaNaming.folderName(wt, f.name)
            } else {
                com.yg.seedhub.data.MediaNaming.nameFromWebsite(wt, f.name)
            }
            if (newName.isNotBlank() && newName != f.name) suggest[f.id] = newName
        }
        return suggest
    }

    /** 用户为某文件选第几个候选标题，重算建议。 */
    fun chooseRenameCandidate(fid: String, index: Int) {
        val files = _ui.value.cloudFiles.filter { it.id in _ui.value.cloudChecked }
        val newChoice = _ui.value.renameChoice.toMutableMap().apply { put(fid, index) }
        val suggest = buildSuggest(files, _ui.value.renameCandidates, newChoice)
        _ui.value = _ui.value.copy(renameChoice = newChoice, autoRenameSuggest = suggest)
    }

    fun closeRenameCandidates() { _ui.value = _ui.value.copy(showRenameCandidates = false) }

    /** 手动输入片名：覆盖该条改名建议（文件夹直接用输入名，视频补年份/分辨率/扩展名）。 */
    fun setManualRenameName(fid: String, input: String) {
        val name = input.trim()
        if (name.isBlank()) return
        val f = _ui.value.cloudFiles.firstOrNull { it.id == fid } ?: return
        val newName = if (f.isDir) name
            else com.yg.seedhub.data.MediaNaming.nameFromWebsite(name, f.name)
        _ui.value = _ui.value.copy(
            autoRenameSuggest = _ui.value.autoRenameSuggest + (fid to newName),
            renameChoice = _ui.value.renameChoice + (fid to -2) // -2 = 手动输入
        )
    }

    /** 执行改名（批量）：先改文件夹/文件本身，再按选项把文件夹内视频改成“文件夹名.扩展名”。 */
    fun applyRename() {
        val suggest = _ui.value.autoRenameSuggest
        if (suggest.isEmpty()) return
        val inner = _ui.value.renameInnerVideos
        _ui.value = _ui.value.copy(autoRenaming = true)
        viewModelScope.launch {
            try {
                var count = 0
                // 第一批：改勾选项本身（文件夹名 or 文件名）
                if (suggest.isNotEmpty()) { p115.renameFiles(suggest); count += suggest.size }
                // 第二批：对文件夹，若选择了「连内部视频一起改」，进入每个文件夹把视频改成 新文件夹名.扩展名
                if (inner) {
                    for (f in _ui.value.cloudFiles.filter { it.isDir && it.id in suggest.keys }) {
                        val newFolderName = suggest[f.id] ?: continue
                        try {
                            val children = p115.listCloudFiles(f.id)
                            val childRenames = LinkedHashMap<String, String>()
                            val cjkWhenSingle = children.count { com.yg.seedhub.data.MediaNaming.isVideo(it.name) }
                            children.filter { com.yg.seedhub.data.MediaNaming.isVideo(it.name) }.forEachIndexed { idx, c ->
                                val e = com.yg.seedhub.data.MediaNaming.ext(c.name)
                                val base = if (cjkWhenSingle > 1) "$newFolderName.${idx + 1}" else newFolderName
                                childRenames[c.id] = "$base.$e"
                            }
                            if (childRenames.isNotEmpty()) { p115.renameFiles(childRenames); count += childRenames.size }
                        } catch (_: Exception) { }
                    }
                }
                // 本地刷新当前目录
                val updated = _ui.value.cloudFiles.map { f ->
                    val nn = suggest[f.id] ?: return@map f
                    f.copy(name = nn)
                }
                _ui.value = _ui.value.copy(
                    cloudFiles = updated, autoRenaming = false,
                    cloudChecked = emptySet(), autoRenameSuggest = emptyMap(),
                    message = "已按网站中文名改名，共 $count 项"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(autoRenaming = false, message = "改名失败：${e.message}")
            }
        }
    }

    // ---- 推广文件一键清理 ----
    /** 扫描当前目录，列出疑似推广/广告文件（预览，不删）。 */
    /** 递归扫描：从当前目录（含所有子目录）找出疑似推广文件。 */
    fun scanPromoFiles() {
        if (_ui.value.promoCleaning) return
        val startCid = _ui.value.cloudCid
        val startName = _ui.value.cloudPath.lastOrNull()?.second ?: "根目录"
        _ui.value = _ui.value.copy(promoCleaning = true, message = "正在递归扫描推广文件…")
        viewModelScope.launch {
            val found = java.util.Collections.synchronizedList(ArrayList<com.yg.seedhub.data.model.CloudFile>())
            val folderMap = java.util.Collections.synchronizedMap(LinkedHashMap<String, String>())
            val visited = java.util.Collections.synchronizedSet(HashSet<String>())
            val scannedDirs = java.util.concurrent.atomic.AtomicInteger(0)
            // 4 路并行 BFS（请求仍过全局节流闸防 WAF），目录多时不再串行等
            val sem = kotlinx.coroutines.sync.Semaphore(4)
            suspend fun walk(cid: String, path: String, depth: Int): Unit = kotlinx.coroutines.coroutineScope {
                if (depth > 5 || !visited.add(cid)) return@coroutineScope
                val files = sem.withPermit {
                    try { p115.listCloudFiles(cid) } catch (_: Exception) { emptyList() }
                }
                val n = scannedDirs.incrementAndGet()
                if (n % 10 == 0) {
                    _ui.value = _ui.value.copy(message = "正在扫描推广文件…已扫 $n 个目录，发现 ${found.size} 个")
                }
                val jobs = ArrayList<kotlinx.coroutines.Deferred<Unit>>()
                for (f in files) {
                    if (f.isDir) {
                        jobs.add(async { walk(f.id, "$path / ${f.name}", depth + 1) })
                    } else if (com.yg.seedhub.data.MediaNaming.isPromo(f)) {
                        found.add(f); folderMap[f.id] = path
                    }
                }
                jobs.forEach { it.await() }
            }
            walk(startCid, startName, 0)
            _ui.value = _ui.value.copy(
                promoCleaning = false, promoPreview = found, promoFolder = folderMap,
                message = if (found.isEmpty()) "没有发现明显的推广文件" else "共发现 ${found.size} 个疑似推广文件（跨子目录），确认后删除"
            )
        }
    }
    fun cancelPromoClean() { _ui.value = _ui.value.copy(promoPreview = emptyList(), promoFolder = emptyMap()) }
    fun applyPromoClean() {
        val ids = _ui.value.promoPreview.map { it.id }
        if (ids.isEmpty()) return
        _ui.value = _ui.value.copy(promoCleaning = true)
        viewModelScope.launch {
            try {
                p115.deleteFiles(ids)
                val idSet = ids.toSet()
                val left = _ui.value.cloudFiles.filter { it.id !in idSet }
                _ui.value = _ui.value.copy(
                    cloudFiles = left,
                    libraryFiles = _ui.value.libraryFiles.filter { it.id !in idSet },
                    promoPreview = emptyList(), promoFolder = emptyMap(), promoCleaning = false,
                    message = "已删除 ${ids.size} 个推广文件（已进回收站）"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(promoCleaning = false, message = "删除失败：${e.message}")
            }
        }
    }

    fun cancelRenameSuggest() { _ui.value = _ui.value.copy(autoRenameSuggest = emptyMap(), showRenameCandidates = false) }

    // ---- 手动改名 ----
    fun openManualRename(f: com.yg.seedhub.data.model.CloudFile) {
        _ui.value = _ui.value.copy(manualRenameFile = f)
    }
    fun closeManualRename() { _ui.value = _ui.value.copy(manualRenameFile = null) }

    /**
     * 自定义影视名改名。newBase 为用户输入的名字（可含扩展名也可不含）：
     * 若不含扩展名则自动补原扩展名（115 改名必须带扩展名，否则会被截断）。
     */
    fun applyManualRename(f: com.yg.seedhub.data.model.CloudFile, newBase: String) {
        val input = newBase.trim()
        if (input.isBlank()) { _ui.value = _ui.value.copy(message = "名字不能为空"); return }
        val origExt = com.yg.seedhub.data.MediaNaming.ext(f.name)
        // 文件夹没有扩展名：直接用输入名，别瞎补扩展名（否则会把长中文名当成有扩展名而截断）
        val finalName = if (!f.isDir && origExt.isNotEmpty() && !input.endsWith(".$origExt", ignoreCase = true)) {
            "$input.$origExt"
        } else input
        _ui.value = _ui.value.copy(manualRenaming = true)
        viewModelScope.launch {
            try {
                p115.renameFiles(mapOf(f.id to finalName))
                val updated = _ui.value.cloudFiles.map { if (it.id == f.id) it.copy(name = finalName) else it }
                val updatedLib = _ui.value.libraryFiles.map { if (it.id == f.id) it.copy(name = finalName) else it }
                _ui.value = _ui.value.copy(
                    cloudFiles = updated, libraryFiles = updatedLib,
                    detailFile = _ui.value.detailFile?.let { if (it.id == f.id) it.copy(name = finalName) else it },
                    manualRenaming = false, manualRenameFile = null,
                    message = "已改名为：$finalName"
                )
                refreshSeriesIfOpen()
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(manualRenaming = false, message = "改名失败：${e.message}")
            }
        }
    }

    // ---- 字幕 ----
    fun openSubtitle(f: com.yg.seedhub.data.model.CloudFile) {
        val q = com.yg.seedhub.data.MediaNaming.stem(f.name)
            .replace(Regex("[._]+"), " ").trim()
        _ui.value = _ui.value.copy(subtitleFor = f, subtitleCandidates = emptyList(), subtitleQuery = q, subtitleLoading = true)
        // 先试国内 ASSRT（有 token 时）自动下最佳一条；命中直接落盘完成；未命中再列 SubtitleCat 候选供选
        val token = settings.assrtToken
        if (token.isNullOrBlank()) { searchSubtitles(q); return }
        viewModelScope.launch {
            val ctx = getApplication<android.app.Application>()
            val ep = com.yg.seedhub.data.SeriesSubtitleService.parseEpisode(f.name)
            val hit = try { com.yg.seedhub.data.AssrtService.fetchBestSubtitle(q, token, ep.first, ep.second) } catch (_: Exception) { null }
            if (hit != null && hit.bytes.isNotEmpty()) {
                try {
                    val ext = com.yg.seedhub.data.SubtitleService.subtitleExt(hit.bytes)
                    val stem = com.yg.seedhub.data.MediaNaming.stem(f.name)
                    val langName = if (hit.lang.isNotBlank()) hit.lang else "zh"
                    val saved = com.yg.seedhub.data.SubtitleService.saveBytes(ctx, hit.bytes, "$stem.$langName.$ext")
                    // v6.1：若开启「字幕存到115」，顺带传到该视频目录并改同名
                    val up = upCtx115()
                    var upNote = ""
                    if (up != null) {
                        try {
                            val done = com.yg.seedhub.data.SubtitleUploadService.uploadToVideoDir(up.first, up.second, f.parentId, f.name, hit.bytes)
                            upNote = if (done) " · 已传115同名" else " · 传115失败"
                        } catch (e: Exception) { upNote = " · 传115失败：${e.message}" }
                    }
                    _ui.value = _ui.value.copy(subtitleLoading = false, subtitleFor = null,
                        subtitleCandidates = emptyList(), message = "已用 ASSRT 下载中文字幕：${saved.fileName}$upNote")
                    return@launch
                } catch (_: Exception) { /* 落盘失败则退回候选列表 */ }
            }
            // ASSRT 未命中 → 列 SubtitleCat 候选
            searchSubtitles(q)
        }
    }

    fun searchSubtitles(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        _ui.value = _ui.value.copy(subtitleLoading = true, subtitleQuery = q, subtitleCandidates = emptyList())
        viewModelScope.launch {
            try {
                val list = com.yg.seedhub.data.SubtitleService.search(q)
                _ui.value = _ui.value.copy(
                    subtitleLoading = false, subtitleCandidates = list,
                    message = if (list.isEmpty()) "没找到字幕，可换个搜索词" else "找到 ${list.size} 条字幕"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(subtitleLoading = false, message = "搜字幕失败：${e.message}")
            }
        }
    }

    fun closeSubtitle() { _ui.value = _ui.value.copy(subtitleFor = null, subtitleCandidates = emptyList()) }

    /** 下载字幕（双源：ASSRT 优先→SubtitleCat），文件名与视频同名、扩展名按内容(.ass/.srt)。 */
    fun downloadSubtitle(c: com.yg.seedhub.data.model.SubtitleCandidate) {
        val video = _ui.value.subtitleFor ?: return
        val ctx = getApplication<android.app.Application>()
        val stem = com.yg.seedhub.data.MediaNaming.stem(video.name)
        // 优先用用户点选那条的语言；若无（双源自动选），用候选 lang
        val langTag = c.lang.lowercase().let {
            when (it) {
                "zh", "zh-cn", "zh-tw", "chi", "chs", "cht", "cn", "zh-hans", "zh-hant" -> "zh"
                "en", "eng" -> "en"
                else -> it.ifBlank { "zh" }
            }
        }
        // 搜索词（去掉集号的片名 + 集号，用于精确匹配）
        val q = com.yg.seedhub.data.MediaNaming.stem(video.name).replace(Regex("[._]+"), " ").trim()
        val ep = com.yg.seedhub.data.SeriesSubtitleService.parseEpisode(video.name)
        _ui.value = _ui.value.copy(subtitleLoading = true)
        viewModelScope.launch {
            try {
                val f = com.yg.seedhub.data.SubtitleSource.fetch(
                    ctx, q, settings.assrtToken, ep.first, ep.second
                )
                if (f == null || f.bytes.isEmpty()) throw RuntimeException("无可用字幕")
                val ext = com.yg.seedhub.data.SubtitleService.subtitleExt(f.bytes)
                val langForName = if (f.lang.isNotBlank()) f.lang else langTag
                val saveName = "$stem.$langForName.$ext"
                val saved = com.yg.seedhub.data.SubtitleService.saveBytes(ctx, f.bytes, saveName)
                // v6.1：若开启「字幕存到115」，顺带传到该视频所在目录并改同名
                val up = upCtx115()
                var upNote = ""
                if (up != null) {
                    try {
                        val done = com.yg.seedhub.data.SubtitleUploadService.uploadToVideoDir(up.first, up.second, video.parentId, video.name, f.bytes)
                        upNote = if (done) " · 已传115同名" else " · 传115失败"
                    } catch (e: Exception) { upNote = " · 传115失败：${e.message}" }
                }
                _ui.value = _ui.value.copy(
                    subtitleLoading = false,
                    message = "已保存字幕（${f.source}）：${saved.fileName}$upNote"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(subtitleLoading = false, message = "下载字幕失败：${e.message}")
            }
        }
    }

    /**
     * 网络切换回调（WiFi <-> 流量）。cf_clearance 与公网 IP 绑定，换网络后旧验证多半失效：
     * 重新探测一次站点，若确实被 Cloudflare 挡（403），就直接请求自动打开验证页。
     */
    fun onNetworkChanged() {
        // 站点验证页正在显示时不用打断
        if (_ui.value.screen == Screen.SITE_LOGIN) return
        viewModelScope.launch {
            kotlinx.coroutines.delay(1200) // 等新网络就绪
            try {
                val list = repo.fetchHome(1, _ui.value.order)
                if (list.isNotEmpty()) {
                    _ui.value = _ui.value.copy(needsSiteLogin = false, error = null)
                    // 只在首页（未筛选）时顺手刷新列表，避免打断分类/搜索视图
                    if (_ui.value.screen == Screen.HOME && _ui.value.category == 0) {
                        _ui.value = _ui.value.copy(movies = list, page = 1)
                        checkStoredForList(list)
                    }
                }
            } catch (e: CloudflareBlockedException) {
                // 换网络导致验证失效 -> 自动引导重新过验证
                _ui.value = _ui.value.copy(
                    needsSiteLogin = true,
                    requestSiteLogin = true,
                    message = "网络已切换，Cloudflare 验证已过期，请重新过验证"
                )
            } catch (_: Exception) {
                // 其它网络错误忽略，不打扰用户
            }
        }
    }

    fun clearSiteVerification() {
        settings.siteCookie = null
        settings.siteHost = null
        _ui.value = _ui.value.copy(message = "已清除站点验证状态")
    }

    /** WebView 站点验证成功 -> 保存 Cookie（以及实际生效域名） */
    fun saveSiteCookie(cookie: String, host: String?) {
        if (cookie.isBlank()) {
            _ui.value = _ui.value.copy(message = "未取到站点 Cookie，请等页面正常显示影片后再试")
            return
        }
        settings.siteCookie = cookie
        if (!host.isNullOrBlank()) settings.siteHost = "https://$host"
        _ui.value = _ui.value.copy(
            message = "已保存站点 Cookie（${cookie.split(";").size} 项）" +
                (host?.let { "，域名 $it" } ?: "")
        )
        // 立即用新 Cookie + 生效域名重新拉首页
        val cur = _ui.value
        if (cur.screen == Screen.HOME || cur.category == 0) {
            _ui.value = _ui.value.copy(page = 1)
            loadHome(refresh = true)
        }
    }

    // ---------- 一键转存 ----------

    private fun markTransferring(key: String, on: Boolean) {
        val cur = _ui.value.transferring
        _ui.value = _ui.value.copy(transferring = if (on) cur + key else cur - key)
    }

    /**
     * 解析磁力并一键转存到 115。
     * @param onMagnet 无论是否登录 115，都把磁力回调出去（复制/分享/打开）。
     */
    fun resolveAndTransfer(
        seedId: String,
        title: String,
        onMagnet: (String) -> Unit,
        onNeed115Login: () -> Unit,
        renameTo: String? = null,
    ) {
        if (seedId in _ui.value.transferring) return
        viewModelScope.launch {
            markTransferring(seedId, true)
            try {
                _ui.value = _ui.value.copy(message = "正在解析磁力…")
                val magnet = try {
                    repo.resolveMagnet(seedId)
                } catch (e: CloudflareBlockedException) {
                    _ui.value = _ui.value.copy(needsSiteLogin = true, message = null, error = e.message)
                    return@launch
                } catch (e: Exception) {
                    _ui.value = _ui.value.copy(transferEvent = "解析失败：${e.message ?: "未知错误"}")
                    return@launch
                }
                onMagnet(magnet)

                if (!settings.is115LoggedIn) {
                    _ui.value = _ui.value.copy(transferEvent = "磁力已复制 → 可粘贴到 115 / 迅雷 / qBittorrent 打开；登录 115 可一键离线")
                    onNeed115Login()
                    return@launch
                }
                // 改名准备：记下候选落盘目录（保存目录/根目录/云下载等默认目录）现有条目
                val wantRename = !renameTo.isNullOrBlank()
                val beforeByDir = if (wantRename && settings.has115WebCookie) {
                    snapshotRenameDirs()
                } else emptyMap()
                _ui.value = _ui.value.copy(message = "已提交 115 离线下载…")
                try {
                    doTransfer(listOf(magnet))
                    val renameNote = when {
                        !wantRename -> ""
                        !settings.has115WebCookie -> "（未登录网页 Cookie，无法自动改名）"
                        else -> {
                            watchAndRename115(beforeByDir, renameTo!!.trim(), title)
                            "，落盘后自动改名为「${renameTo.trim()}」"
                        }
                    }
                    _ui.value = _ui.value.copy(
                        transferEvent = "✅ 已加入 115 离线下载：${title.take(30)}$renameNote",
                        stored = _ui.value.stored + (seedId to true)
                    )
                    pollOfflineOnce()
                } catch (e: Exception) {
                    _ui.value = _ui.value.copy(transferEvent = "115 转存失败：${e.message ?: "未知错误"}")
                }
            } finally {
                markTransferring(seedId, false)
            }
        }
    }

    /** 候选落盘目录快照：保存目录 + 根目录 + 根下「云下载/离线下载/我的下载」默认目录。 */
    private suspend fun snapshotRenameDirs(): Map<String, Set<String>> {
        val dirs = LinkedHashSet<String>()
        settings.savePathId?.takeIf { it.isNotBlank() }?.let { dirs.add(it) }
        dirs.add("0")
        val root = runCatching { p115.listCloudFiles("0") }.getOrDefault(emptyList())
        root.filter { it.isDir && it.name in setOf("云下载", "离线下载", "我的下载", "Cloud Download") }
            .forEach { dirs.add(it.id) }
        val out = HashMap<String, Set<String>>()
        for (d in dirs) {
            out[d] = if (d == "0") root.map { it.id }.toSet()
                else runCatching { p115.listCloudFiles(d).map { it.id }.toSet() }.getOrDefault(emptySet())
        }
        return out
    }

    /** 转存后盯候选目录新出现的文件/文件夹，出现即改名（最多盯 20 分钟）。 */
    private fun watchAndRename115(beforeByDir: Map<String, Set<String>>, newName: String, resourceTitle: String) {
        viewModelScope.launch {
            // 先等 8 秒再首查（秒传/缓存命中时文件很快落盘），之后每 15 秒
            var waitMs = 8_000L
            repeat(80) {
                kotlinx.coroutines.delay(waitMs); waitMs = 15_000L
                // 每轮重算候选目录（云下载文件夹可能转存后才被 115 创建）
                val dirs = LinkedHashSet(beforeByDir.keys)
                val root = runCatching { p115.listCloudFiles("0") }.getOrNull()
                root?.filter { it.isDir && it.name in setOf("云下载", "离线下载", "我的下载", "Cloud Download") }
                    ?.forEach { dirs.add(it.id) }
                for (dir in dirs) {
                    val now = if (dir == "0" && root != null) root
                        else runCatching { p115.listCloudFiles(dir) }.getOrNull() ?: continue
                    val before = beforeByDir[dir] ?: emptySet()
                    // 无快照的目录（新建的云下载）只认名字与资源标题相近的，避免误改旧文件
                    val fresh = now.filter { f ->
                        f.id !in before && (dir in beforeByDir ||
                            resourceTitle.contains(f.name.take(12)) || f.name.contains(resourceTitle.take(12)))
                    }
                    if (fresh.isEmpty()) continue
                    val target = fresh.maxByOrNull { f ->
                        var score = f.size
                        if (resourceTitle.contains(f.name.take(12)) || f.name.contains(resourceTitle.take(12))) {
                            score += Long.MAX_VALUE / 2
                        }
                        score
                    } ?: continue
                    val finalName = if (target.isDir) newName
                        else newName + target.name.substringAfterLast('.', "").let { if (it.isBlank()) "" else ".$it" }
                    val res = runCatching { p115.renameFiles(mapOf(target.id to finalName)) }
                    _ui.value = _ui.value.copy(
                        transferEvent = if (res.isSuccess) "已改名为「$finalName」"
                            else "文件已落盘（${target.name.take(30)}），但改名失败：${res.exceptionOrNull()?.message ?: "未知错误"}"
                    )
                    return@launch
                }
            }
            _ui.value = _ui.value.copy(transferEvent = "20 分钟内没等到文件落盘，自动改名放弃，可在网盘页手动改")
        }
    }

    /** 统一转存：优先网页 Cookie 通道，其次开放平台通道。 */
    private suspend fun doTransfer(magnets: List<String>): Int {
        return if (settings.has115WebCookie) {
            p115.addOfflineUrlsViaWebCookie(magnets)
        } else {
            p115.addOfflineUrls(magnets)
            magnets.size
        }
    }

    fun transferMany(seedIds: List<String>, onMagnetBatch: (List<String>) -> Unit) {
        if (seedIds.isEmpty()) return
        if (TRANSFER_ALL_KEY in _ui.value.transferring) return
        viewModelScope.launch {
            markTransferring(TRANSFER_ALL_KEY, true)
            try {
                _ui.value = _ui.value.copy(message = "正在解析 ${seedIds.size} 个磁力…")
                val magnets = ArrayList<String>()
                var fail = 0
                for (id in seedIds) {
                    try { magnets.add(repo.resolveMagnet(id)) } catch (e: Exception) { fail++ }
                }
                if (magnets.isEmpty()) {
                    _ui.value = _ui.value.copy(transferEvent = "全部解析失败（可能站点验证过期，请重新过验证）")
                    return@launch
                }
                onMagnetBatch(magnets)
                if (!settings.is115LoggedIn) {
                    _ui.value = _ui.value.copy(transferEvent = "已复制 ${magnets.size} 个磁力 → 可粘贴到 115/迅雷/qBittorrent；登录 115 可一键离线")
                    return@launch
                }
                _ui.value = _ui.value.copy(message = "已提交 ${magnets.size} 个到 115 离线下载…")
                try {
                    val ok = doTransfer(magnets)
                    _ui.value = _ui.value.copy(
                        transferEvent = "✅ 已加入 $ok 个离线任务" + if (fail > 0) "（解析失败 $fail）" else "",
                        stored = _ui.value.stored + seedIds.associateWith { true }
                    )
                    pollOfflineOnce()
                } catch (e: Exception) {
                    _ui.value = _ui.value.copy(transferEvent = "115 转存失败：${e.message ?: "未知错误"}")
                }
            } finally {
                markTransferring(TRANSFER_ALL_KEY, false)
            }
        }
    }

    fun onExternalMagnet(magnet: String) {
        viewModelScope.launch {
            if (!settings.is115LoggedIn) { _ui.value = _ui.value.copy(message = "已收到磁力，请先登录 115"); return@launch }
            try { doTransfer(listOf(magnet)); _ui.value = _ui.value.copy(message = "✅ 已加入 115 离线下载") }
            catch (e: Exception) { _ui.value = _ui.value.copy(message = "转存失败：${e.message}") }
        }
    }

    fun consumeTransferEvent() { _ui.value = _ui.value.copy(transferEvent = null) }

    // ---------- 115 登录 ----------

    fun start115Login() {
        _login115.value = Login115State(inProgress = true)
        viewModelScope.launch {
            try {
                val dev = p115.startDeviceLogin()
                _login115.value = Login115State(inProgress = true, qrContent = dev.qrUrl)
                // 轮询
                var tries = 0
                while (tries < 120) {
                    kotlinx.coroutines.delay(2000)
                    tries++
                    val ok = try { p115.pollDeviceLogin(dev) } catch (e: P115Client.P115Exception) {
                        _login115.value = _login115.value.copy(error = e.message, inProgress = false); return@launch
                    }
                    if (ok) { _login115.value = Login115State(done = true); return@launch }
                }
                _login115.value = _login115.value.copy(error = "二维码超时，请重试", inProgress = false)
            } catch (e: Exception) {
                _login115.value = Login115State(error = e.message ?: "登录失败")
            }
        }
    }

    fun cancel115Login() { _login115.value = Login115State() }

    /** 检测 115 网页 Cookie 是否有效（只读，不改动网盘） */
    fun check115Cookie() {
        if (!settings.has115WebCookie) {
            _cookieCheck.value = CookieCheckState(done = true, ok = false, detail = "未配置 115 网页 Cookie，请先粘贴保存")
            return
        }
        _cookieCheck.value = CookieCheckState(checking = true)
        viewModelScope.launch {
            val r = try {
                p115.verifyWebCookie()
            } catch (e: Exception) {
                P115Client.CookieCheckResult(false, "检测出错：${e.message}")
            }
            _cookieCheck.value = CookieCheckState(
                checking = false, done = true, ok = r.ok, detail = r.message,
                userName = r.userName, vip = r.vip
            )
        }
    }

    fun dismissCookieCheck() { _cookieCheck.value = CookieCheckState() }

    fun logoutQuark() {
        settings.cookieQuark = null
        _ui.value = _ui.value.copy(quarkFiles = emptyList(), quarkPath = emptyList(), message = "已退出夸克登录")
    }
    fun logout115() {
        settings.logout115()
        searchCache115.clear()
        _ui.value = _ui.value.copy(message = "已退出 115", storedTitles = emptySet())
    }

    fun consumeMessage() { _ui.value = _ui.value.copy(message = null) }

    fun setBaseUrl(url: String) {
        val oldHost = runCatching { java.net.URI(settings.baseUrl).host }.getOrNull()
        val newHost = runCatching { java.net.URI(url.trim()).host }.getOrNull()
        settings.baseUrl = url
        // 站点域名变了：旧 cf_clearance 对新域名无效，清掉并让用户对新域名重新过验证
        if (newHost != null && newHost != oldHost) {
            settings.siteCookie = null
            settings.siteHost = null
            _ui.value = _ui.value.copy(
                needsSiteLogin = true,
                message = "站点地址已更换，请对新域名重新过验证"
            )
        } else {
            _ui.value = _ui.value.copy(message = "站点地址已更新")
            loadMovies(reset = true)
        }
    }
    fun setSavePath(id: String) { settings.savePathId = id; _ui.value = _ui.value.copy(message = "115 保存目录已更新") }

    /** 设置 TMDB API Key（空则恢复用内置默认）。 */
    fun setTmdbKey(key: String) {
        settings.tmdbKey = key.trim().ifBlank { null }
        // 密钥变了，清空刮削结果为空的那些重新刮：简单起见清缓存，让下次进媒体库重刮
        settings.setScrapeCache(null)
        _ui.value = _ui.value.copy(message = if (settings.tmdbKey != null) "TMDB 密钥已保存" else "已恢复使用内置默认密钥")
    }
    fun currentTmdbKey(): String = settings.tmdbKey ?: ""
    val hasCustomTmdbKey: Boolean get() = settings.tmdbKey != null

    /** 设置国内字幕源 ASSRT（射手网·伪/字幕库）API Token。空则只用 SubtitleCat。 */
    fun setAssrtToken(token: String) {
        settings.assrtToken = token.trim().ifBlank { null }
        _ui.value = _ui.value.copy(message = if (settings.assrtToken != null) "ASSRT 字幕源已启用" else "已关闭 ASSRT（仅用 SubtitleCat）")
    }
    fun currentAssrtToken(): String = settings.assrtToken ?: ""
    val hasAssrtToken: Boolean get() = settings.assrtToken != null

    /** v6.1：字幕是否直接存到 115 视频同目录。 */
    fun setSubtitleUploadTo115(on: Boolean) {
        settings.subtitleUploadTo115 = on
        _ui.value = _ui.value.copy(message = if (on) "已开启：字幕将存到 115 视频同目录并改同名" else "已关闭：字幕只存到手机")
    }

    fun setCookie115(cookie: String) {
        settings.cookie115 = cookie.trim()
        settings.cookie115Uid = null   // 换 Cookie 时清掉旧的 uid 缓存
        searchCache115.clear()         // 账号可能变了，清掉已存查询缓存
        _ui.value = _ui.value.copy(
            message = if (settings.has115WebCookie) "115 网页 Cookie 已保存" else "已清除 115 Cookie",
            storedTitles = emptySet(),
            doubanStored = emptySet()
        )
        if (settings.has115WebCookie) loadDoubanStored()
    }

    /** 重新核对当前列表的「已存」状态（清缓存后重查） */
    fun refreshStoredForList() {
        searchCache115.clear()
        _storedChecking.clear()
        _ui.value = _ui.value.copy(storedTitles = emptySet())
        viewModelScope.launch { checkStoredForList(_ui.value.movies) }
    }

    fun currentCookie115(): String = settings.cookie115 ?: ""

    // ==================== v4.1 网盘文件管理 ====================

    /** 切换网盘页 视图：library(媒体库海报墙,默认) / folder(文件夹管理) */
    fun setCloudViewMode(mode: String) {
        _ui.value = _ui.value.copy(cloudViewMode = mode)
        if (mode == "library" && _ui.value.libraryFiles.isEmpty() && !_ui.value.libraryLoading) {
            loadLibrary()
        }
        if (mode == "folder" && _ui.value.cloudFiles.isEmpty() && !_ui.value.cloudLoading) {
            loadCloud("0", clearPath = true)
        }
    }

    /** 整盘媒体库：递归扫描网盘所有视频 → 套刮削缓存 → 未刮的自动刮。 */
    fun loadLibrary(force: Boolean = false) {
        if (!settings.has115WebCookie) {
            _ui.value = _ui.value.copy(message = "请先在「我的」配置 115 网页 Cookie")
            return
        }
        if (_ui.value.libraryLoading) return
        _ui.value = _ui.value.copy(libraryLoading = true, libraryScanned = 0)
        viewModelScope.launch {
            try {
                val vids = p115.listVideosRecursive(rootCid = settings.effectiveMediaRootCid, maxDepth = 8, maxFiles = 2000) { scanned, _ ->
                    _ui.value = _ui.value.copy(libraryScanned = scanned)
                }.filterNot { com.yg.seedhub.data.MediaNaming.isPromo(it) }
                val cache = parseScrapeCache()
                val withCache = vids.map { f ->
                    val q = scrapeKey(f.name)
                    val c = cache[q]
                    // 旧版缓存没有 category/groupKey -> 视为未刮，重新刮一次以补齐分类与分组
                    if (c != null && !c.category.isNullOrBlank()) f.copy(
                        scraped = true, titleZh = c.titleZh, year = c.year, posterUrl = c.poster,
                        rating = c.rating, titleEn = c.titleEn ?: f.titleEn,
                        category = c.category, groupKey = c.groupKey
                    ) else f
                }
                _ui.value = _ui.value.copy(libraryFiles = withCache, libraryLoading = false)
                if (withCache.any { !it.scraped }) scrapeLibrary()
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(libraryLoading = false, message = "读取网盘失败：${MessageMapper.humanize(e, "读取失败")}")
            }
        }
    }

    /** 刮削缓存键：清洗后的查询词（中文名优先，兜底英文名）。 */
    private fun scrapeKey(name: String): String = com.yg.seedhub.data.ScrapeQuery.fromFileName(name).first

    /** 对媒体库里尚未刮削的视频批量刮削（豆瓣中文优先 → TVmaze 英文兜底，逐条更新）。 */
    fun scrapeLibrary(force: Boolean = false) {
        if (_ui.value.cloudScraping) return
        val todo = _ui.value.libraryFiles.filter { it.isVideo && (force || !it.scraped) }
        if (todo.isEmpty()) { _ui.value = _ui.value.copy(message = "全部已刮削"); return }
        _ui.value = _ui.value.copy(cloudScraping = true, cloudScrapeDone = 0, cloudScrapeTotal = todo.size)
        viewModelScope.launch {
          try {
            val cache = parseScrapeCache()
            val newCache = HashMap<String, DoubanScraper.ScrapeResult>(cache)
            var done = 0
            // 同一查询词只查一次（整盘同剧多集），避免重复请求
            val queried = HashMap<String, PosterScraper.Hit?>()
            for (f in todo) {
                val query = scrapeKey(f.name)
                val res = queried.getOrPut(query) {
                    val c = cache[query]
                    // 旧缓存无 category -> 重新刮以补分类/分组
                    if (c != null && !c.category.isNullOrBlank()) fromCacheModel(c)
                    else try { PosterScraper.scrape(f.name, f.path, settings.effectiveTmdbKey) } catch (_: Exception) { null }
                }
                if (res != null) newCache[query] = toCacheModel(res)
                _ui.value = _ui.value.copy(
                    libraryFiles = _ui.value.libraryFiles.map { cf ->
                        if (cf.id == f.id) cf.copy(
                            scraped = res != null, scrapeFailed = res == null,
                            titleZh = res?.titleZh ?: cf.titleZh, year = res?.year ?: cf.year,
                            posterUrl = res?.poster ?: cf.posterUrl, rating = res?.rating ?: cf.rating,
                            titleEn = res?.titleEn ?: cf.titleEn,
                            category = res?.category ?: cf.category, groupKey = res?.groupKey ?: cf.groupKey
                        ) else cf
                    },
                    cloudScrapeDone = ++done
                )
            }
            saveScrapeCache(newCache)
          } catch (e: Exception) {
            _ui.value = _ui.value.copy(message = "刮削中断：${e.message ?: "未知错误"}")
          } finally {
            _ui.value = _ui.value.copy(cloudScraping = false)
          }
        }
    }

    private fun toCacheModel(h: PosterScraper.Hit) = DoubanScraper.ScrapeResult(
        titleZh = h.titleZh ?: h.titleEn ?: "", titleEn = h.titleEn, year = h.year,
        poster = h.poster, doubanId = null, type = null, rating = h.rating,
        groupKey = h.groupKey, category = h.category
    )
    private fun fromCacheModel(c: DoubanScraper.ScrapeResult) = PosterScraper.Hit(
        titleZh = c.titleZh.takeIf { it.isNotBlank() }, titleEn = c.titleEn, year = c.year,
        poster = c.poster, rating = c.rating, groupKey = c.groupKey, category = c.category
    )

    // ---- 媒体库详情弹层 ----
    /** 当前媒体库按「同剧合并」后的分组（供 UI 直接渲染）。已按 有海报优先 + 分类序 排好。 */
    fun libraryGroups(): List<com.yg.seedhub.data.LibraryGrouper.Group> {
        val catRank = mapOf("电影" to 0, "剧集" to 1, "动漫" to 2, "综艺" to 3, "纪录片" to 4, "其他" to 5)
        return com.yg.seedhub.data.LibraryGrouper.group(_ui.value.libraryFiles)
            .sortedWith(
                compareBy(
                    { catRank[it.category] ?: 5 },               // 分类优先：电影→剧集→动漫→…→其他
                    { -it.episodes.size },                        // 集数多的优先（正剧在前）
                    { -(it.year?.toIntOrNull() ?: 0) },          // 年份新的优先
                    { if (it.poster != null) 0 else 1 },          // 有海报的优先
                    { it.title }
                )
            )
    }

    /** 分类页签切换。 */
    fun setLibraryCategory(cat: String) { _ui.value = _ui.value.copy(libraryCategory = cat) }

    /** 打开合集详情（一部剧/一部电影的分集）。 */
    fun openSeriesDetail(g: com.yg.seedhub.data.LibraryGrouper.Group) {
        _ui.value = _ui.value.copy(seriesDetail = g)
    }
    fun closeSeriesDetail() { _ui.value = _ui.value.copy(seriesDetail = null) }

    /** 重进媒体库（详情关闭后刷新分组，避免显示已删的集）。 */
    private fun refreshSeriesIfOpen() {
        val cur = _ui.value.seriesDetail ?: return
        val fresh = libraryGroups().firstOrNull { it.key == cur.key }
        _ui.value = _ui.value.copy(seriesDetail = fresh)
    }

    /** 删除整部剧（所有集）。 */
    fun deleteSeries(g: com.yg.seedhub.data.LibraryGrouper.Group) {
        val ids = g.episodes.map { it.id }
        viewModelScope.launch {
            try {
                p115.deleteFiles(ids)
                val set = ids.toSet()
                _ui.value = _ui.value.copy(
                    libraryFiles = _ui.value.libraryFiles.filter { it.id !in set },
                    cloudFiles = _ui.value.cloudFiles.filter { it.id !in set },
                    seriesDetail = null,
                    message = "已删除整部《${g.title}》${ids.size} 集（进回收站可恢复）"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "删除失败：${MessageMapper.humanize(e, "删除失败")}")
            }
        }
    }

    fun openFileDetail(f: com.yg.seedhub.data.model.CloudFile) { _ui.value = _ui.value.copy(detailFile = f) }
    fun closeFileDetail() { _ui.value = _ui.value.copy(detailFile = null) }
    /** 详情里删除某个文件（网格即时移除）。 */
    fun deleteFileDirect(f: com.yg.seedhub.data.model.CloudFile) {
        viewModelScope.launch {
            try {
                p115.deleteFiles(listOf(f.id))
                _ui.value = _ui.value.copy(
                    libraryFiles = _ui.value.libraryFiles.filter { it.id != f.id },
                    cloudFiles = _ui.value.cloudFiles.filter { it.id != f.id },
                    detailFile = null,
                    message = "已删除（进回收站可恢复）"
                )
                refreshSeriesIfOpen()
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(message = "删除失败：${MessageMapper.humanize(e, "删除失败")}")
            }
        }
    }

    private fun parseScrapeCache(): MutableMap<String, DoubanScraper.ScrapeResult> {
        val raw = settings.getScrapeCache() ?: return HashMap()
        val map = HashMap<String, DoubanScraper.ScrapeResult>()
        try {
            val obj = org.json.JSONObject(raw)
            // v5.2 刮削算法升级：旧缓存（无版本号或版本过低）整体作废，触发一次全量重刮
            if (obj.optInt("__ver__", 0) < SCRAPE_CACHE_VERSION) return HashMap()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = obj.optJSONObject(k) ?: continue
                map[k] = DoubanScraper.ScrapeResult(
                    titleZh = o.optString("t", ""),
                    titleEn = o.optString("e", "").ifBlank { null },
                    year = o.optString("y", "").ifBlank { null },
                    poster = o.optString("p", "").ifBlank { null },
                    doubanId = o.optString("i", "").ifBlank { null },
                    type = null,
                    rating = o.optString("r", "").ifBlank { null },
                    groupKey = o.optString("g", "").ifBlank { null },
                    category = o.optString("c", "").ifBlank { null },
                )
            }
        } catch (_: Exception) { }
        return map
    }

    private fun saveScrapeCache(map: Map<String, DoubanScraper.ScrapeResult>) {
        val obj = org.json.JSONObject()
        obj.put("__ver__", SCRAPE_CACHE_VERSION)
        map.forEach { (k, v) ->
            obj.put(k, org.json.JSONObject().apply {
                put("t", v.titleZh)
                put("e", v.titleEn ?: "")
                put("y", v.year ?: "")
                put("p", v.poster ?: "")
                put("i", v.doubanId ?: "")
                put("r", v.rating ?: "")
                put("g", v.groupKey ?: "")
                put("c", v.category ?: "")
            })
        }
        settings.setScrapeCache(obj.toString())
    }

    /** 对当前目录里的视频做刮削（文件夹模式用）。 */
    fun scrapeCloud(force: Boolean = false) {
        if (_ui.value.cloudScraping) return
        val videos = _ui.value.cloudFiles.filter { it.isVideo }
        if (videos.isEmpty()) { _ui.value = _ui.value.copy(message = "当前目录没有视频文件"); return }
        val cache = parseScrapeCache()
        val subtitleStems = _ui.value.cloudFiles.filter { it.isSubtitle }
            .map { com.yg.seedhub.data.MediaNaming.stem(it.name).lowercase() }.toSet()
        _ui.value = _ui.value.copy(cloudScraping = true, cloudScrapeDone = 0, cloudScrapeTotal = videos.size)
        viewModelScope.launch {
            val newCache = HashMap<String, DoubanScraper.ScrapeResult>(cache)
            var done = 0
            for (f in videos) {
                val query = scrapeKey(f.name)
                val cached = if (!force) cache[query] else null
                val hit: PosterScraper.Hit? = if (cached != null) fromCacheModel(cached)
                    else try { PosterScraper.scrape(f.name, null, settings.effectiveTmdbKey) } catch (_: Exception) { null }
                if (cached == null && hit != null) newCache[query] = toCacheModel(hit)
                val subMatched = subtitleStems.contains(com.yg.seedhub.data.MediaNaming.stem(f.name).lowercase())
                _ui.value = _ui.value.copy(
                    cloudFiles = _ui.value.cloudFiles.map { cf ->
                        if (cf.id == f.id) cf.copy(
                            scraped = hit != null, scrapeFailed = hit == null,
                            titleZh = hit?.titleZh ?: cf.titleZh, year = hit?.year ?: cf.year,
                            rating = hit?.rating ?: cf.rating, posterUrl = hit?.poster ?: cf.posterUrl,
                            titleEn = hit?.titleEn ?: cf.titleEn,
                            subtitleMatched = subMatched
                        ) else cf
                    },
                    cloudScrapeDone = ++done
                )
            }
            saveScrapeCache(newCache)
            _ui.value = _ui.value.copy(cloudScraping = false)
        }
    }

    // ---- 新建文件夹 ----
    fun showCreateFolderDialog() { _ui.value = _ui.value.copy(showCreateFolder = true) }
    fun dismissCreateFolderDialog() { _ui.value = _ui.value.copy(showCreateFolder = false) }
    fun createFolder(name: String) {
        val n = name.trim()
        if (n.isBlank()) { _ui.value = _ui.value.copy(message = "文件夹名不能为空"); return }
        _ui.value = _ui.value.copy(creatingFolder = true)
        viewModelScope.launch {
            try {
                p115.createFolder(_ui.value.cloudCid, n)
                _ui.value = _ui.value.copy(creatingFolder = false, showCreateFolder = false, message = "已新建文件夹：$n")
                loadCloud(_ui.value.cloudCid)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(creatingFolder = false, message = "新建失败：${MessageMapper.humanize(e, "新建文件夹失败")}")
            }
        }
    }

    // ---- 移动 ----
    fun openMovePicker() {
        if (_ui.value.cloudChecked.isEmpty()) { _ui.value = _ui.value.copy(message = "请先勾选要移动的项目"); return }
        _ui.value = _ui.value.copy(showMovePicker = true, movePickerPath = emptyList())
        loadMovePicker("0")
    }
    fun dismissMovePicker() { _ui.value = _ui.value.copy(showMovePicker = false) }
    fun movePickerInto(cid: String, name: String) {
        val path = _ui.value.movePickerPath + (cid to name)
        _ui.value = _ui.value.copy(movePickerPath = path)
        loadMovePicker(cid)
    }
    fun movePickerUp() {
        val path = _ui.value.movePickerPath
        if (path.isEmpty()) return
        val newPath = path.dropLast(1)
        val parent = newPath.lastOrNull()?.first ?: "0"
        _ui.value = _ui.value.copy(movePickerPath = newPath)
        loadMovePicker(parent)
    }
    private fun loadMovePicker(cid: String) {
        _ui.value = _ui.value.copy(movePickerLoading = true)
        viewModelScope.launch {
            try {
                val dirs = p115.listCloudFiles(cid).filter { it.isDir }
                _ui.value = _ui.value.copy(movePickerFiles = dirs, movePickerLoading = false)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(movePickerFiles = emptyList(), movePickerLoading = false)
            }
        }
    }
    fun confirmMoveToCurrent() {
        val ids = _ui.value.cloudChecked.toList()
        val target = _ui.value.movePickerPath.lastOrNull()?.first ?: "0"
        if (ids.isEmpty()) return
        _ui.value = _ui.value.copy(moveBusy = true)
        viewModelScope.launch {
            try {
                p115.moveFiles(ids, target)
                _ui.value = _ui.value.copy(
                    moveBusy = false, showMovePicker = false, cloudChecked = emptySet(),
                    message = "已移动 ${ids.size} 项"
                )
                loadCloud(_ui.value.cloudCid)
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(moveBusy = false, message = "移动失败：${MessageMapper.humanize(e, "移动失败")}")
            }
        }
    }

    // ---- 删除（选中项，进回收站）----
    fun deleteChecked() {
        val ids = _ui.value.cloudChecked.toList()
        if (ids.isEmpty()) return
        _ui.value = _ui.value.copy(deleteBusy = true)
        viewModelScope.launch {
            try {
                p115.deleteFiles(ids)
                val set = ids.toSet()
                _ui.value = _ui.value.copy(
                    deleteBusy = false,
                    cloudFiles = _ui.value.cloudFiles.filter { it.id !in set },
                    cloudChecked = emptySet(),
                    message = "已删除 ${ids.size} 项（进回收站可恢复）"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(deleteBusy = false, message = "删除失败：${MessageMapper.humanize(e, "删除失败")}")
            }
        }
    }

    // ---- 手动重新匹配海报（无匹配 / 换中文名时手动搜索）----
    fun openRescrape(f: com.yg.seedhub.data.model.CloudFile) {
        val q = DoubanScraper.queryFromFileName(f.name)
        _ui.value = _ui.value.copy(rescrapeFile = f, rescrapeQuery = q, rescrapeCandidates = emptyList())
        runRescrapeSearch(q)
    }
    fun setRescrapeQuery(q: String) { _ui.value = _ui.value.copy(rescrapeQuery = q) }
    fun runRescrapeSearch(q: String = _ui.value.rescrapeQuery) {
        val query = q.trim()
        if (query.isBlank()) return
        _ui.value = _ui.value.copy(rescrapeLoading = true)
        viewModelScope.launch {
            // 豆瓣多结果 + TVmaze 兜底，合并成候选（去重）
            val list = LinkedHashMap<String, PosterScraper.Hit>()
            try {
                DoubanScraper.suggest(query).forEach { d ->
                    val key = (d.doubanId ?: "") + d.titleZh
                    if (d.poster != null) list[key] = PosterScraper.Hit(d.titleZh, d.titleEn, d.year, d.poster, d.rating)
                }
            } catch (_: Exception) { }
            // TMDB 候选（最准，优先展示）
            try {
                com.yg.seedhub.data.TmdbScraper.searchCandidates(query, settings.effectiveTmdbKey).take(12).forEach { r ->
                    val gk = if (!r.mediaType.isNullOrBlank() && !r.tmdbId.isNullOrBlank()) "tmdb:${r.mediaType}:${r.tmdbId}" else null
                    list["tmdb:" + (r.tmdbId ?: r.title)] = PosterScraper.Hit(
                        r.title, r.originalTitle, r.year, r.poster, r.rating,
                        r.tmdbId, r.mediaType, com.yg.seedhub.data.TmdbScraper.categoryOf(r.mediaType, r.genres), gk
                    )
                }
            } catch (_: Exception) { }
            if (list.isEmpty()) {
                try { TvmazeScraper.search(query)?.let { list["tv" + it.title] = PosterScraper.Hit(null, it.title, it.year, it.poster, it.rating) } } catch (_: Exception) { }
            }
            _ui.value = _ui.value.copy(rescrapeLoading = false, rescrapeCandidates = list.values.toList())
        }
    }
    fun closeRescrape() { _ui.value = _ui.value.copy(rescrapeFile = null, rescrapeCandidates = emptyList()) }

    /** 选中某个候选，套用到该文件并写入缓存。 */
    fun applyRescrape(hit: PosterScraper.Hit) {
        val f = _ui.value.rescrapeFile ?: return
        val query = scrapeKey(f.name)
        val cache = parseScrapeCache().toMutableMap()
        cache[query] = toCacheModel(hit)
        saveScrapeCache(cache)
        val patch: (com.yg.seedhub.data.model.CloudFile) -> com.yg.seedhub.data.model.CloudFile = {
            if (it.id == f.id) it.copy(
                scraped = true, scrapeFailed = false,
                titleZh = hit.titleZh ?: it.titleZh, year = hit.year ?: it.year,
                posterUrl = hit.poster ?: it.posterUrl, rating = hit.rating ?: it.rating,
                titleEn = hit.titleEn ?: it.titleEn,
                category = hit.category ?: it.category, groupKey = hit.groupKey ?: it.groupKey
            ) else it
        }
        _ui.value = _ui.value.copy(
            cloudFiles = _ui.value.cloudFiles.map(patch),
            libraryFiles = _ui.value.libraryFiles.map(patch),
            detailFile = _ui.value.detailFile?.let(patch),
            rescrapeFile = null, rescrapeCandidates = emptyList()
        )
        refreshSeriesIfOpen()
    }

    // ==================== v5.0 影视文件夹选择器 ====================
    fun openDirPicker() {
        _ui.value = _ui.value.copy(showDirPicker = true, dirPickerPath = emptyList())
        loadDirPicker("0")
    }
    fun dismissDirPicker() { _ui.value = _ui.value.copy(showDirPicker = false) }
    fun dirPickerInto(cid: String, name: String) {
        val path = _ui.value.dirPickerPath + (cid to name)
        _ui.value = _ui.value.copy(dirPickerPath = path)
        loadDirPicker(cid)
    }
    fun dirPickerUp() {
        val path = _ui.value.dirPickerPath
        if (path.isEmpty()) return
        val np = path.dropLast(1)
        _ui.value = _ui.value.copy(dirPickerPath = np)
        loadDirPicker(np.lastOrNull()?.first ?: "0")
    }
    private fun loadDirPicker(cid: String) {
        _ui.value = _ui.value.copy(dirPickerLoading = true)
        viewModelScope.launch {
            try {
                val dirs = p115.listCloudFiles(cid).filter { it.isDir }
                _ui.value = _ui.value.copy(dirPickerFiles = dirs, dirPickerLoading = false)
            } catch (_: Exception) {
                _ui.value = _ui.value.copy(dirPickerFiles = emptyList(), dirPickerLoading = false)
            }
        }
    }
    /** 把当前选择器所在目录设为「影视文件夹位置」。 */
    fun confirmMediaRoot() {
        val path = _ui.value.dirPickerPath
        val cid = path.lastOrNull()?.first ?: "0"
        val human = path.joinToString("/") { it.second }.ifBlank { "根目录" }
        settings.mediaRootCid = if (cid == "0") null else cid
        settings.mediaRootPath = human
        _ui.value = _ui.value.copy(showDirPicker = false, libraryFiles = emptyList())
        // 换了影视根，重扫媒体库
        loadLibrary()
    }

    // ==================== v5.0 去除小文件 ====================
    /** 扫描：递归影视文件夹(含子目录) → 筛出「小于阈值且非字幕」的文件供确认。 */
    fun scanSmallFiles() {
        if (!settings.has115WebCookie) { _ui.value = _ui.value.copy(message = "请先配置 115 网页 Cookie"); return }
        if (_ui.value.smallScanLoading) return
        _ui.value = _ui.value.copy(smallScanLoading = true)
        viewModelScope.launch {
            try {
                val all = p115.listAllFilesRecursive(settings.effectiveMediaRootCid, maxDepth = 8, maxFiles = 5000)
                val res = com.yg.seedhub.data.SmallFileScanner.scan(all, settings.smallFileThresholdMb)
                _ui.value = _ui.value.copy(
                    smallScanLoading = false,
                    smallScanPreview = res.files,
                    smallScanBytes = res.totalBytes,
                    message = if (res.files.isEmpty()) "没有发现可清理的小文件（<${settings.smallFileThresholdMb}MB，已排除字幕）"
                              else "发现 ${res.files.size} 个小文件，共 ${fmtMb(res.totalBytes)}，确认后删除"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(smallScanLoading = false, message = "扫描失败：${MessageMapper.humanize(e, "扫描失败")}")
            }
        }
    }
    fun cancelSmallScan() { _ui.value = _ui.value.copy(smallScanPreview = emptyList(), smallScanBytes = 0L) }
    fun applySmallClean() {
        val ids = _ui.value.smallScanPreview.map { it.id }
        if (ids.isEmpty()) return
        _ui.value = _ui.value.copy(smallCleaning = true)
        viewModelScope.launch {
            try {
                p115.deleteFiles(ids)
                _ui.value = _ui.value.copy(
                    smallCleaning = false, smallScanPreview = emptyList(), smallScanBytes = 0L,
                    message = "已删除 ${ids.size} 个小文件（进回收站可恢复）"
                )
                // 媒体库同步刷新
                loadLibrary()
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(smallCleaning = false, message = "删除失败：${MessageMapper.humanize(e, "删除失败")}")
            }
        }
    }
    fun setSmallFileThreshold(mb: Int) { settings.smallFileThresholdMb = mb }
    fun currentSmallFileThreshold(): Int = settings.smallFileThresholdMb

    private fun fmtMb(bytes: Long): String {
        if (bytes <= 0) return "0MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format("%.1fGB", mb / 1024) else String.format("%.0fMB", mb)
    }

    // ==================== v5.0 整剧一键字幕 ====================
    /** 一键给整部剧所有分集下字幕（与视频同名，落本机 Download/纳影字幕）。 */
    /** v6.1：若开启「字幕存到115」且有网页 Cookie，返回 (P115Client, P115Uploader)，否则 null。 */
    private fun upCtx115(): Pair<com.yg.seedhub.data.net.P115Client, com.yg.seedhub.data.net.P115Uploader>? {
        if (!settings.subtitleUploadTo115) return null
        val ck = settings.cookie115
        if (ck.isNullOrBlank()) return null
        return p115 to com.yg.seedhub.data.net.P115Uploader(ck)
    }

    fun fetchSeriesSubtitles(g: com.yg.seedhub.data.LibraryGrouper.Group) {
        if (_ui.value.seriesSubtitleRunning) return
        val ctx = getApplication<android.app.Application>()
        // 搜索词务必是「干净的剧名」：g.titleEn 有时会回落成某集的文件名（如 "The Agency (2024) - S01E01 - The Bends"），
        // 直接拿去搜会带集号噪声导致全失败。这里用 strongClean 去掉集号/年份/技术词，并优先取英文名。
        val cleaned = listOfNotNull(g.titleEn, g.title)
            .map { com.yg.seedhub.data.ScrapeQuery.strongClean(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val query = cleaned.firstOrNull { it.any { c -> c.code in 32..126 } } ?: cleaned.firstOrNull() ?: g.title
        _ui.value = _ui.value.copy(seriesSubtitleRunning = true, seriesSubtitleDone = 0, seriesSubtitleTotal = g.episodes.size)
        viewModelScope.launch {
            try {
                // v6.1：若开启「字幕存到 115」，构造上传钩子：把字幕传到该集视频所在目录并改同名
                val upCtx = upCtx115()
                val uploadHook: (suspend (com.yg.seedhub.data.model.CloudFile, ByteArray) -> String?)? =
                    if (upCtx != null) { ep, bytes ->
                        val done = com.yg.seedhub.data.SubtitleUploadService.uploadToVideoDir(
                            upCtx.first, upCtx.second, ep.parentId, ep.name, bytes
                        )
                        if (done) "已传115同名" else "传115失败"
                    } else null
                val res = com.yg.seedhub.data.SeriesSubtitleService.fetchForSeries(ctx, g.episodes, query, onProgress = { done, total ->
                    _ui.value = _ui.value.copy(seriesSubtitleDone = done, seriesSubtitleTotal = total)
                }, uploadHook = uploadHook)
                val ok = res.count { it.ok }
                val dest = if (upCtx != null) "115 视频同目录（同名）" else "Download/纳影字幕/"
                _ui.value = _ui.value.copy(
                    seriesSubtitleRunning = false,
                    message = "已下载 $ok/${g.episodes.size} 集字幕到 $dest（其余集暂无字幕或仅英文）"
                )
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(seriesSubtitleRunning = false, message = "字幕下载失败：${MessageMapper.humanize(e, "字幕失败")}")
            }
        }
    }

    companion object {
        const val TRANSFER_ALL_KEY = "__all__"
        // 刮削缓存版本：v5.2 起 =2（算法升级，旧缓存作废重刮）
        const val SCRAPE_CACHE_VERSION = 5 // v1.5.1 弱候选过滤，旧错配缓存作废
    }
}
