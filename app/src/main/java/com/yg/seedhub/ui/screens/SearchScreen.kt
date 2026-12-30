package com.yg.seedhub.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.UiState
import com.yg.seedhub.ui.components.EmptySearchState
import com.yg.seedhub.ui.components.ErrorState
import com.yg.seedhub.ui.components.SectionHeader
import com.yg.seedhub.ui.components.SuggestChips
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: MainViewModel, ui: UiState, modifier: Modifier = Modifier, gridState: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()) {
    var query by remember { mutableStateOf(ui.searchKeyword) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val copyToClipboard: (String) -> Unit = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(it)) }

    Column(modifier.fillMaxSize()) {
        // v6.2.1：搜索框改为 28dp 全圆角胶囊 + 前置搜索图标，左右边距与页面统一 16dp
        Row(Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = SeedHubShapes.searchBar,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("搜索电影 / 剧集 / 动漫") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search(query) })
            )
            IconButton(onClick = { vm.search(query) }) {
                Icon(Icons.Filled.Search, contentDescription = "搜索")
            }
        }

        // 关键词联想（基于搜索历史，输入时即时提示）
        val suggests = if (query.isNotBlank() && !ui.loading)
            vm.settings.searchHistory.filter { it.contains(query, ignoreCase = true) && !it.equals(query, ignoreCase = true) }
        else emptyList()
        if (suggests.isNotEmpty()) {
            SuggestChips(items = suggests, onPick = { s -> query = s; vm.search(s) })
        }

        // 无结果时的历史 / 热门（降低冷启动空洞感）
        if (ui.movies.isEmpty() && !ui.loading && !ui.needsSiteLogin) {
            val history = vm.settings.searchHistory
            Column(Modifier.fillMaxWidth().padding(vertical = SeedHubSpacing.xs)) {
                if (history.isNotEmpty()) {
                    SectionHeader(
                        title = "搜索历史",
                        actionLabel = "清空",
                        onAction = { vm.clearSearchHistory() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        history.forEach { h ->
                            androidx.compose.material3.AssistChip(
                                onClick = { query = h; vm.search(h) },
                                label = { Text(h, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(SeedHubSpacing.sm))
                SectionHeader(title = "热门推荐", modifier = Modifier.fillMaxWidth())
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("奥德赛", "星际穿越", "沙丘", "流浪地球", "进击的巨人", "鬼灭之刃", "权游", "绝命毒师").forEach { h ->
                        androidx.compose.material3.AssistChip(
                            onClick = { query = h; vm.search(h) },
                            label = { Text(h, fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (ui.movies.isNotEmpty() || ui.searchPanSou.isNotEmpty() || ui.searchPanSouLoading) {
                // 滑到底自动加载下一页（v4.0：搜索也支持分页/无限滚动）
                val reachedEnd by derivedStateOf {
                    val layout = gridState.layoutInfo
                    val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                    lastVisible >= layout.totalItemsCount - 4
                }
                androidx.compose.runtime.LaunchedEffect(reachedEnd, ui.loadingMore, ui.hasMore) {
                    if (reachedEnd && !ui.loadingMore && ui.hasMore && ui.movies.isNotEmpty()) {
                        vm.loadMoreSearch()
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 108.dp),
                    state = gridState,
                    contentPadding = PaddingValues(SeedHubSpacing.screen),
                    horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                    verticalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid)
                ) {
                    items(ui.movies, key = { it.id }) { m ->
                        MovieGridCard(m, stored = m.id in ui.storedTitles) { vm.openDetail(m.id) }
                    }
                    // v6.0：盘搜兜底分区（SeedHub 结果为空/很少时展开）
                    if (ui.searchPanSouLoading) {
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                                Text("站内资源少，正在用盘搜兜底…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (ui.searchPanSou.isNotEmpty()) {
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            PanSouSection(ui.searchPanSou, onCopy = { copyToClipboard(it) }, onOpen = { u -> runCatching { uriHandler.openUri(u) } })
                        }
                    }
                    if (ui.loadingMore) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                            }
                        }
                    } else if (!ui.hasMore && ui.movies.isNotEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                Text("没有更多了", color = MaterialTheme.colorScheme.outline, fontSize = 13.sp)
                            }
                        }
                    }
                }
            } else if (ui.error != null && !ui.needsSiteLogin && !ui.loading) {
                ErrorState(
                    title = "搜索失败",
                    detail = ui.error,
                    onAction = { vm.search(ui.searchKeyword) },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            } else if (ui.searchKeyword.isNotBlank() && !ui.loading && !ui.needsSiteLogin) {
                EmptySearchState(ui.searchKeyword, Modifier.align(Alignment.TopCenter))
            } else if (!ui.needsSiteLogin && !ui.loading) {
                Text(
                    "输入关键词，搜索 SeedHub 全站资源",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (ui.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            // 站内被 CF 拦时：若有盘搜结果就只提示不遮挡（底部小条）；没有盘搜结果才全屏提示去验证
            if (ui.needsSiteLogin && ui.searchPanSou.isEmpty() && !ui.searchPanSouLoading) {
                CloudflareHint(onLogin = { vm.openSiteLogin() })
            } else if (ui.needsSiteLogin && ui.searchPanSou.isNotEmpty()) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp)) {
                    Text("站内被安全验证拦截，以下为盘搜结果", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** v6.0 盘搜兜底分区（搜索页/复用）。展示网盘资源：类型徽章+备注+提取码+打开链接。 */
@Composable
fun PanSouSection(items: List<com.yg.seedhub.data.model.PanSouItem>, onCopy: (String) -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("网盘资源（盘搜）", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 14.sp)
            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.tertiaryContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) {
                Text("盘搜", fontSize = 10.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
        Text("以下为第三方网盘分享，仅提供复制/打开；纳影内一键转存仅支持 115。",
            fontSize = 11.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(horizontal = 4.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.height(2.dp))
        items.forEach { it ->
            val color = when (it.type) {
                "quark" -> androidx.compose.ui.graphics.Color(0xFF1E88E5); "baidu" -> androidx.compose.ui.graphics.Color(0xFF2932E1)
                "aliyun" -> androidx.compose.ui.graphics.Color(0xFFFF6A00); "uc" -> androidx.compose.ui.graphics.Color(0xFFFF9800)
                "xunlei" -> androidx.compose.ui.graphics.Color(0xFF00A6FF); else -> androidx.compose.ui.graphics.Color(0xFF607D8B)
            }
            androidx.compose.material3.Card(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = SeedHubShapes.card
            ) {
                androidx.compose.foundation.layout.Row(Modifier.padding(SeedHubSpacing.cardPadding), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Surface(color = color, shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)) {
                        Text(it.typeLabel, fontSize = 11.sp, color = androidx.compose.ui.graphics.Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        if (!it.note.isNullOrBlank()) Text(it.note, fontSize = 12.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val code = it.password?.takeIf { c -> c.isNotBlank() }
                        if (code != null) {
                            androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
                            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant, shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                                modifier = Modifier.clickable { onCopy(code) }) {
                                Text("提取码 $code 点击复制", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.FilledTonalButton(onClick = { onCopy(it.url); onOpen(it.url) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp), modifier = Modifier.height(40.dp)) {
                        Text("打开", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
