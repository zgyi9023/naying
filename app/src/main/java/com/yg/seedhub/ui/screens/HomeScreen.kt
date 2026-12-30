package com.yg.seedhub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yg.seedhub.data.model.MovieCard
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.UiState
import com.yg.seedhub.ui.components.ErrorState
import com.yg.seedhub.ui.components.SectionHeader
import com.yg.seedhub.ui.theme.SeedHubColors
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing

/**
 * 影片海报卡（v4.0 重做）：2:3 海报、12dp 圆角、右上评分金 pill、左上「已存」绿 pill、
 * 标题 13sp 两行省略、副信息 11sp。全站首页 / 搜索 / 分类共用，统一视觉。
 * v6.2.1：圆角/间距改用 SeedHubShapes/SeedHubSpacing，卡片底部留白统一 4dp。
 */
@Composable
fun MovieGridCard(movie: MovieCard, stored: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(SeedHubShapes.poster)
            .clickable { onClick() }
            .padding(bottom = SeedHubSpacing.xxs)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(SeedHubShapes.poster)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = movie.cover,
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (movie.rating != null) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SeedHubColors.scrimPill)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Star, null, tint = SeedHubColors.rating, modifier = Modifier.size(12.dp))
                    Text(movie.rating, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (stored) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SeedHubColors.stored)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("已存", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            movie.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium
        )
        val sub = movie.meta.split("/").firstOrNull()?.trim()
        if (!sub.isNullOrBlank()) {
            Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, ui: UiState, modifier: Modifier = Modifier, gridState: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState()) {
    // 默认 SeedHub 站点首页（点进去直接有资源）；豆瓣榜单保留为切换页签
    var source by remember { mutableStateOf("site") }
    LaunchedEffect(source) {
        if (source == "site" && ui.homeMovies.isEmpty() && !ui.homeLoading) vm.loadSiteHome(refresh = true)
        if (source == "douban" && ui.doubanCards.isEmpty() && !ui.doubanLoading) vm.loadDouban(refresh = true)
    }

    Column(modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs), horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)) {
            items(listOf("site" to "SeedHub 首页", "douban" to "豆瓣发现")) { (key, label) ->
                FilterChip(
                    selected = source == key,
                    onClick = { source = key },
                    label = { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
        if (source == "site") {
            SiteHome(vm, ui, gridState)
        } else {
        // 标题（v6.2.1：共用 SectionHeader）
        SectionHeader(title = "豆瓣影视", subtitle = "按豆瓣榜单发现好片")
        // 分类
        LazyRow(contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen), horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)) {
            val cats = listOf("电影", "剧集", "动画", "综艺", "纪录片")
            items(cats) { c ->
                FilterChip(
                    selected = ui.doubanCategory == c,
                    onClick = { vm.setDoubanCategory(c) },
                    label = { Text(c, fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
            }
        }
        // 榜单标签
        LazyRow(contentPadding = PaddingValues(start = SeedHubSpacing.screen, end = SeedHubSpacing.screen, top = SeedHubSpacing.xs, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)) {
            val tags = listOf("热门榜", "高分榜", "最新")
            items(tags) { t ->
                FilterChip(
                    selected = ui.doubanTag == t,
                    onClick = { vm.setDoubanTag(t) },
                    label = { Text(t, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        // v6.1.1：SeedHub 最近更新横条（有站点 Cookie 才显示）
        if (ui.seedRecent.isNotEmpty()) {
            Column(Modifier.padding(top = SeedHubSpacing.xs)) {
                SectionHeader(title = "SeedHub 最近更新", subtitle = "站内磁力 · 直接转存")
                LazyRow(contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen), horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)) {
                    items(ui.seedRecent, key = { it.id }) { m ->
                        Column(
                            Modifier.width(104.dp).clip(SeedHubShapes.poster).clickable { vm.openDetail(m.id) }
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(SeedHubShapes.poster).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                AsyncImage(model = m.cover, contentDescription = m.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                if (m.rating != null) {
                                    Row(
                                        Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(SeedHubColors.scrimPill).padding(horizontal = 4.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.Star, null, tint = SeedHubColors.rating, modifier = Modifier.size(10.dp))
                                        Text(m.rating, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Text(m.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = ui.doubanLoading && ui.doubanCards.isNotEmpty(),
            onRefresh = { vm.loadDouban(refresh = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    state = gridState,
                    contentPadding = PaddingValues(SeedHubSpacing.screen),
                    horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                    verticalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(ui.doubanCards, key = { it.id }) { c ->
                        DoubanGridCard(c, stored = c.id in ui.doubanStored) { vm.openDoubanDetail(c) }
                    }
                }
                if (ui.doubanLoading && ui.doubanCards.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (!ui.doubanLoading && ui.doubanCards.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(SeedHubSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("榜单暂时加载不出来", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("豆瓣接口可能被限流，下拉刷新或稍后再试", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(SeedHubSpacing.md))
                        androidx.compose.material3.FilledTonalButton(onClick = { vm.loadDouban(refresh = true) }) { Text("刷新") }
                    }
                }
            }
        }
        }
    }
}

/** SeedHub 站点首页片单：分类筛选 + 无限滚动，点进去直接是站内详情（有资源）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiteHome(vm: MainViewModel, ui: UiState, gridState: androidx.compose.foundation.lazy.grid.LazyGridState) {
    val cats = listOf(0 to "全部", 1 to "电影", 3 to "剧集", 2 to "动漫")
    LazyRow(contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen), horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)) {
        items(cats) { (id, label) ->
            FilterChip(
                selected = ui.homeCategory == id,
                onClick = { vm.selectHomeCategory(id) },
                label = { Text(label, fontSize = 13.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            )
        }
    }
    // 类型筛选（网站侧边栏「热门分类」，选分类后动态出现）
    if (ui.homeCategory != 0 && ui.homeTypes.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs),
            modifier = Modifier.padding(top = 6.dp)
        ) {
            item {
                FilterChip(
                    selected = ui.homeTypeId == null && ui.homeTagId == null,
                    onClick = { vm.selectHomeType(null) },
                    label = { Text("全部类型", fontSize = 12.sp) }
                )
            }
            items(ui.homeTypes) { t ->
                FilterChip(
                    selected = ui.homeTypeId == t.id,
                    onClick = { vm.selectHomeType(t.id) },
                    label = { Text(t.label, fontSize = 12.sp) }
                )
            }
        }
    }
    // 标签筛选（语言/年份）
    if (ui.homeCategory != 0 && ui.homeTags.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs),
            modifier = Modifier.padding(top = 6.dp)
        ) {
            items(ui.homeTags) { t ->
                FilterChip(
                    selected = ui.homeTagId == t.id,
                    onClick = { vm.selectHomeTag(t.id) },
                    label = { Text(t.label, fontSize = 12.sp) }
                )
            }
        }
    }
    // 排序（与网站一致）
    LazyRow(
        contentPadding = PaddingValues(horizontal = SeedHubSpacing.screen),
        horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs),
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    ) {
        items(listOf(null to "近期热门", "update" to "最近更新", "date" to "上映时间", "score" to "豆瓣评分")) { (order, label) ->
            FilterChip(
                selected = ui.homeOrder == order,
                onClick = { vm.selectHomeOrder(order) },
                label = { Text(label, fontSize = 12.sp) }
            )
        }
    }
    PullToRefreshBox(
        isRefreshing = ui.homeLoading && ui.homeMovies.isNotEmpty(),
        onRefresh = { vm.loadSiteHome(refresh = true) },
        modifier = Modifier.fillMaxSize()
    ) {
        Box(Modifier.fillMaxSize()) {
            val reachedEnd by derivedStateOf {
                val layout = gridState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layout.totalItemsCount - 4
            }
            LaunchedEffect(reachedEnd, ui.homeLoadingMore, ui.homeHasMore) {
                if (reachedEnd && !ui.homeLoadingMore && ui.homeHasMore && ui.homeMovies.isNotEmpty()) vm.loadMoreSiteHome()
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                state = gridState,
                contentPadding = PaddingValues(SeedHubSpacing.screen),
                horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                verticalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                modifier = Modifier.fillMaxSize()
            ) {
                items(ui.homeMovies, key = { it.id }) { m ->
                    MovieGridCard(m, stored = m.id in ui.storedTitles) { vm.openDetail(m.id) }
                }
                if (ui.homeLoadingMore) {
                    item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp) } }
                } else if (!ui.homeHasMore && ui.homeMovies.isNotEmpty()) {
                    item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { Text("没有更多了", color = MaterialTheme.colorScheme.outline, fontSize = 13.sp) } }
                }
            }
            if (ui.homeLoading && ui.homeMovies.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.Center))
            if (!ui.homeLoading && ui.homeMovies.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(SeedHubSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(if (ui.needsSiteLogin) "站点需要验证" else "首页暂时加载不出来", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(ui.homeError ?: "下拉刷新或稍后再试", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(SeedHubSpacing.md))
                    if (ui.needsSiteLogin) {
                        androidx.compose.material3.FilledTonalButton(onClick = { vm.openSiteLogin() }) { Text("去站点验证") }
                    } else {
                        androidx.compose.material3.FilledTonalButton(onClick = { vm.loadSiteHome(refresh = true) }) { Text("刷新") }
                    }
                }
            }
        }
    }
}

/** 豆瓣榜单海报卡：海报 + 左上排名徽章 + 右上评分 + 左上角「已存」。v6.2.1：圆角/间距用设计 tokens。 */
@Composable
fun DoubanGridCard(c: com.yg.seedhub.data.model.DoubanCard, stored: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clip(SeedHubShapes.poster).clickable { onClick() }.padding(bottom = SeedHubSpacing.xxs)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(SeedHubShapes.poster).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(model = c.cover, contentDescription = c.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (c.rank != null && c.rank > 0) {
                Box(Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(SeedHubColors.scrimPill).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("No.${c.rank}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (stored) {
                Box(Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(SeedHubColors.stored).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("已存", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!c.score.isNullOrBlank()) {
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(SeedHubColors.scrimPill).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, null, tint = SeedHubColors.rating, modifier = Modifier.size(12.dp))
                    Text(c.score, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(c.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
        val sub = listOfNotNull(c.types.take(2).joinToString("/").ifBlank { null }, c.regions.take(1).joinToString("").ifBlank { null }, c.year).joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
fun CloudflareHint(onLogin: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(SeedHubSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("站点需要先通过 Cloudflare 安全验证", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(SeedHubSpacing.xs))
        Text(
            "点下方按钮打开站点，等页面正常显示影片后返回即可。",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(SeedHubSpacing.md))
        androidx.compose.material3.FilledTonalButton(onClick = onLogin) { Text("打开站点并验证") }
    }
}
