package com.yg.seedhub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yg.seedhub.data.model.CloudFile
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.UiState
import com.yg.seedhub.ui.theme.SeedHubColors
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.heightIn

private fun fmtSize(b: Long): String {
    if (b <= 0) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var v = b.toDouble(); var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return String.format("%.1f%s", v, units[i])
}

private fun resLabel(name: String): String? {
    val n = name.lowercase()
    return when {
        n.contains("2160p") || n.contains("4k") || n.contains("uhd") -> "4K"
        n.contains("1080p") || n.contains("1080") -> "1080P"
        n.contains("720p") || n.contains("720") -> "720P"
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudScreen(vm: MainViewModel, ui: UiState) {
    val snackbarHost = remember { androidx.compose.material3.SnackbarHostState() }
    androidx.compose.runtime.LaunchedEffect(ui.message) {
        ui.message?.let { snackbarHost.showSnackbar(it); vm.consumeMessage() }
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val libMode = ui.cloudViewMode == "library" && ui.cloudProvider == "115"
    val quarkMode = ui.cloudProvider == "quark"

    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = { Text(if (quarkMode) "夸克网盘" else if (libMode) "我的影视库" else "115 网盘", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            quarkMode -> if (ui.quarkPath.isEmpty()) vm.go(com.yg.seedhub.ui.Screen.ME) else vm.quarkUp()
                            libMode -> vm.go(com.yg.seedhub.ui.Screen.ME)
                            else -> vm.cloudUp()
                        }
                    }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                actions = {
                    FilterChip(
                        selected = !quarkMode,
                        onClick = { vm.setCloudProvider("115") },
                        label = { Text("115", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                    Spacer(Modifier.width(6.dp))
                    FilterChip(
                        selected = quarkMode,
                        onClick = { vm.setCloudProvider("quark") },
                        label = { Text("夸克", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                    Spacer(Modifier.width(8.dp))
                }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (quarkMode) {
                QuarkScreenBody(vm, ui)
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !libMode,
                        onClick = { vm.setCloudViewMode("folder") },
                        label = { Text("文件夹", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = libMode,
                        onClick = { vm.setCloudViewMode("library") },
                        label = { Text("媒体库", fontSize = 12.sp) }
                    )
                }
                if (libMode) {
                    LibraryScreenBody(vm, ui)
                } else {
                    FolderScreenBody(vm, ui, onDeleteRequest = { showDeleteConfirm = true })
                }
            }
        }
    }

    if (ui.subtitleFor != null) SubtitleDialog(vm, ui)
    if (ui.manualRenameFile != null) ManualRenameDialog(vm, ui)
    if (ui.showCreateFolder) CreateFolderDialog(vm, ui)
    if (ui.showMovePicker) MovePickerDialog(vm, ui)
    if (ui.rescrapeFile != null) RescrapeDialog(vm, ui)
    ui.detailFile?.let { f ->
        FileDetailSheet(vm, f)
    }
    ui.seriesDetail?.let { g ->
        SeriesDetailSheet(vm, ui, g)
    }
    if (showDeleteConfirm) {
        val n = ui.cloudChecked.size
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除 $n 项？", fontWeight = FontWeight.Bold) },
            text = { Text("删除后进入 115 回收站，可恢复。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; vm.deleteChecked() }, enabled = !ui.deleteBusy) {
                    if (ui.deleteBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") } }
        )
    }
}

// ================= 媒体库（爆米花式：分类页签 + 同剧合并封面） =================
@Composable
private fun LibraryScreenBody(vm: MainViewModel, ui: UiState) {
    val groups = vm.libraryGroups()
    // 分类页签（按实际内容动态出现）
    val order = listOf("全部", "电影", "剧集", "动漫", "综艺", "纪录片", "其他")
    val present = order.filter { cat -> cat == "全部" || groups.any { it.category == cat } }
    val curCat = ui.libraryCategory.takeIf { it in present } ?: "全部"
    val shown = if (curCat == "全部") groups else groups.filter { it.category == curCat }

    // 统计 + 分类页签
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = SeedHubSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.xs)
        ) {
            items(present) { cat ->
                FilterChip(
                    selected = curCat == cat,
                    onClick = { vm.setLibraryCategory(cat) },
                    label = { Text(cat, fontSize = 13.sp) }
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs)) {
            if (ui.libraryLoading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("正在读取网盘…已扫描 ${ui.libraryScanned} 个文件夹", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val scraped = ui.libraryFiles.count { it.scraped }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("共 ${groups.size} 部 · ${ui.libraryFiles.size} 个视频 · 已刮削 $scraped/${ui.libraryFiles.size}",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    if (ui.libraryFiles.any { !it.scraped } && !ui.cloudScraping) {
                        TextButton(onClick = { vm.scrapeLibrary() }) {
                            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp)); Text("刮削", fontSize = 13.sp)
                        }
                    }
                    TextButton(onClick = { vm.loadLibrary() }) { Text("刷新", fontSize = 13.sp) }
                }
                if (ui.cloudScraping) {
                    val p = if (ui.cloudScrapeTotal > 0) ui.cloudScrapeDone.toFloat() / ui.cloudScrapeTotal else 0f
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(3.dp))
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (shown.isEmpty() && !ui.libraryLoading) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.FolderOpen, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
                Text(if (groups.isEmpty()) "网盘里还没找到影视文件" else "该分类下暂无内容", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("确认已配置有效的 115 网页 Cookie，或切到「文件夹」模式浏览。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(minSize = 112.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(SeedHubSpacing.screen),
                horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.grid),
                verticalItemSpacing = SeedHubSpacing.grid,
                modifier = Modifier.fillMaxSize()
            ) {
                items(shown, key = { it.key }) { g ->
                    GroupCard(
                        g = g,
                        scraping = ui.cloudScraping && g.poster == null,
                        onOpen = { vm.openSeriesDetail(g) }
                    )
                }
            }
        }
        if (ui.libraryLoading && groups.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}

@Composable
private fun GroupCard(g: com.yg.seedhub.data.LibraryGrouper.Group, scraping: Boolean, onOpen: () -> Unit) {
    val isSeries = g.episodes.size > 1
    Column(Modifier.clickable { onOpen() }) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(SeedHubShapes.poster)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            when {
                scraping -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(20.dp), strokeWidth = 2.dp)
                g.poster != null -> AsyncImage(
                    model = g.poster, contentDescription = g.title,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
                else -> Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.BrokenImage, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(6.dp))
                    Text("未匹配到海报", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
            }
            if (g.rating != null) {
                Row(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(8.dp))
                        .background(SeedHubColors.scrimPill).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Star, null, tint = SeedHubColors.rating, modifier = Modifier.size(12.dp))
                    Text(g.rating, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (isSeries) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(8.dp))
                        .background(SeedHubColors.scrimPill).padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("共${g.episodes.size}集", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(g.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
        val firstEp = g.episodes.firstOrNull()
        val sub = listOfNotNull(g.year, resLabel(firstEp?.name ?: "")).joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

// ================= 详情底部弹层 =================
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileDetailSheet(vm: MainViewModel, f: CloudFile) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(
        onDismissRequest = { vm.closeFileDetail() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.size(width = 120.dp, height = 180.dp).clip(SeedHubShapes.poster)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (f.posterUrl != null) AsyncImage(
                        model = f.posterUrl, contentDescription = f.titleZh ?: f.name,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.titleZh ?: com.yg.seedhub.data.MediaNaming.stem(f.name),
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val en = f.titleEn ?: com.yg.seedhub.data.MediaNaming.stem(f.name)
                    if (en.isNotBlank() && en != f.titleZh) {
                        Spacer(Modifier.height(3.dp))
                        Text(en, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(8.dp))
                    val meta = listOfNotNull(f.year, f.rating?.let { "$it★" }, resLabel(f.name), if (f.size > 0) fmtSize(f.size) else null)
                        .joinToString(" · ")
                    if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    val path = (f.path ?: "").ifBlank { "根目录" }
                    Text(
                        "📁 $path",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.combinedClickable(
                            onClick = { },
                            onLongClick = { clipboard.setText(AnnotatedString(path)); }
                        )
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            // 2x2 操作
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { vm.openManualRename(f) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("改名", fontSize = 13.sp)
                }
                FilledTonalButton(onClick = { vm.openSubtitle(f) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.ClosedCaption, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("字幕", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { vm.openRescrape(f) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("匹配海报", fontSize = 13.sp)
                }
                FilledTonalButton(onClick = { vm.openFolderOf(f); vm.closeFileDetail() }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("所在文件夹", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = { vm.deleteFileDirect(f) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("删除（进回收站可恢复）", fontSize = 13.sp)
            }
        }
    }
}

// ================= 合集详情（一部剧/一部电影：分集列表） =================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeriesDetailSheet(vm: MainViewModel, ui: UiState, g: com.yg.seedhub.data.LibraryGrouper.Group) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.closeSeriesDetail() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            // 头部
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
                Box(
                    Modifier.size(width = 120.dp, height = 180.dp).clip(SeedHubShapes.poster)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (g.poster != null) AsyncImage(model = g.poster, contentDescription = g.title,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (!g.titleEn.isNullOrBlank() && g.titleEn != g.title) {
                        Spacer(Modifier.height(3.dp))
                        Text(g.titleEn, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(8.dp))
                    val meta = listOfNotNull(g.year, g.rating?.let { "$it★" }, g.category, if (g.episodes.size > 1) "共${g.episodes.size}集" else null)
                        .joinToString(" · ")
                    if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    val path = (g.episodes.firstOrNull()?.path ?: "").ifBlank { "根目录" }
                    Text("📁 $path", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            // 分集列表
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp)) {
                items(g.episodes, key = { it.id }) { ep ->
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.openFileDetail(ep) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ep.titleZh?.let { com.yg.seedhub.data.MediaNaming.stem(ep.name) } ?: ep.name,
                                fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val m = buildString {
                                if (ep.size > 0) append(fmtSize(ep.size))
                                if (ep.subtitleMatched) { if (isNotEmpty()) append("  ·  "); append("已有字幕") }
                            }
                            if (m.isNotBlank()) Text(m, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box {
                            IconButton(onClick = { menu = true }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.MoreVert, "操作", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("改名") }, onClick = { menu = false; vm.openManualRename(ep) })
                                DropdownMenuItem(text = { Text("匹配字幕") }, onClick = { menu = false; vm.openSubtitle(ep) })
                                DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; vm.deleteFileDirect(ep) })
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            // 整剧操作
            Spacer(Modifier.height(12.dp))
            // 一键字幕（全部集）
            if (ui.seriesSubtitleRunning) {
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("正在下载字幕 ${ui.seriesSubtitleDone}/${ui.seriesSubtitleTotal}…", fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.height(6.dp))
                        val p = if (ui.seriesSubtitleTotal > 0) ui.seriesSubtitleDone.toFloat() / ui.seriesSubtitleTotal else 0f
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                FilledTonalButton(
                    onClick = { vm.fetchSeriesSubtitles(g) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(48.dp)
                ) {
                    Icon(Icons.Filled.ClosedCaption, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(if (g.episodes.size > 1) "一键字幕（全部 ${g.episodes.size} 集）" else "下载字幕", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { vm.openRescrape(g.episodes.first()) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("匹配海报", fontSize = 13.sp)
                }
                FilledTonalButton(onClick = { vm.openFolderOf(g.episodes.first()); vm.closeSeriesDetail() }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("所在文件夹", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { vm.deleteSeries(g) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(if (g.episodes.size > 1) "删除整部（${g.episodes.size}集，进回收站）" else "删除（进回收站可恢复）", fontSize = 13.sp)
            }
        }
    }
}

// ================= 文件夹浏览模式（v4.1 列表） =================
@Composable
private fun FolderScreenBody(vm: MainViewModel, ui: UiState, onDeleteRequest: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "/ " + (ui.cloudPath.joinToString(" / ") { it.second }.ifBlank { "根目录" }),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs)
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.selectAll() }) { Text("全选", fontSize = 13.sp) }
            TextButton(onClick = { vm.selectAllVideos() }) { Text("全选视频", fontSize = 13.sp) }
            TextButton(onClick = { vm.oneClickRenameCurrentDir() }, enabled = !ui.renameBusy) {
                if (ui.renameBusy) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                else Text("一键改名", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { vm.scanPromoFiles() }) { Text("清理推广", fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            val hasSel = ui.cloudChecked.isNotEmpty()
            IconButton(onClick = { vm.showCreateFolderDialog() }) {
                Icon(Icons.Filled.CreateNewFolder, "新建文件夹", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { vm.openMovePicker() }, enabled = hasSel) {
                Icon(Icons.Filled.DriveFileMove, "移动到",
                    tint = if (hasSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
            }
            IconButton(onClick = onDeleteRequest, enabled = hasSel) {
                Icon(Icons.Filled.Delete, "删除",
                    tint = if (hasSel) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
            }
        }
        if (ui.cloudChecked.isNotEmpty()) {
            Text("已选 ${ui.cloudChecked.size}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 14.dp, bottom = 2.dp))
        }
        Box(Modifier.fillMaxSize()) {
            if (ui.cloudLoading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            LazyColumn(Modifier.fillMaxSize()) {
                items(ui.cloudFiles, key = { it.id }) { f ->
                    CloudFileRow(
                        f = f, checked = f.id in ui.cloudChecked, suggestedName = ui.autoRenameSuggest[f.id],
                        onCheck = { vm.toggleCloudCheck(f.id) },
                        onClick = { if (f.isDir) vm.openCloudDir(f.id, f.name) },
                        onSubtitle = { vm.openSubtitle(f) }, onRename = { vm.openManualRename(f) }
                    )
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
                if (ui.cloudFiles.isEmpty() && !ui.cloudLoading) {
                    item {
                        Text("该目录没有文件。\n如提示未登录，请先在「我的」配置有效的 115 网页 Cookie。",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.fillMaxWidth().padding(24.dp))
                    }
                }
            }
        }
    }
    // 改名建议预览弹窗
    if (ui.showRenameCandidates) {
        val checkedFiles = ui.cloudFiles.filter { it.id in ui.cloudChecked }
        AlertDialog(
            onDismissRequest = { vm.closeRenameCandidates() },
            title = { Text("改名预览（${ui.autoRenameSuggest.size} 项将改名）", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.fillMaxWidth().height(420.dp)) {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(checkedFiles, key = { it.id }) { f ->
                            Column {
                                Text(f.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("→ " + (ui.autoRenameSuggest[f.id]
                                    ?: if ((ui.renameChoice[f.id] ?: -1) < 0 && ui.renameCandidates[f.id].orEmpty().isNotEmpty())
                                        "（没把握，默认不改，点下面候选才改）" else "（不改名）"),
                                    fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    color = if (ui.autoRenameSuggest[f.id] != null) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant)
                                var manual by remember(f.id) { mutableStateOf("") }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = manual, onValueChange = { manual = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        placeholder = { Text("手动输入电影名", fontSize = 12.sp) },
                                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    FilledTonalButton(
                                        onClick = { vm.setManualRenameName(f.id, manual) },
                                        enabled = manual.isNotBlank()
                                    ) { Text("用此名", fontSize = 12.sp) }
                                }
                                val cands = ui.renameCandidates[f.id].orEmpty()
                                if (cands.isNotEmpty()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        cands.take(4).forEachIndexed { idx, t ->
                                            FilterChip(
                                                selected = (ui.renameChoice[f.id] ?: 0) == idx,
                                                onClick = { vm.chooseRenameCandidate(f.id, idx) },
                                                label = { Text(t.take(10), fontSize = 11.sp, maxLines = 1) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ui.renameInnerVideos, onCheckedChange = { vm.setRenameInner(it) })
                        Text("文件夹内的视频也一起改成文件夹名", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = { vm.closeRenameCandidates(); vm.applyRename() },
                    enabled = ui.autoRenameSuggest.isNotEmpty() && !ui.autoRenaming
                ) { Text(if (ui.autoRenaming) "改名中…" else "确认改名") }
            },
            dismissButton = { TextButton(onClick = { vm.closeRenameCandidates() }) { Text("取消") } }
        )
    }

    // 推广文件清理预览弹窗
    if (ui.promoPreview.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { vm.cancelPromoClean() },
            title = { Text("发现 ${ui.promoPreview.size} 个疑似推广文件", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ui.promoPreview, key = { it.id }) { f ->
                        Column {
                            Text(f.name, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            ui.promoFolder[f.id]?.let { dir ->
                                Text(dir, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.applyPromoClean() }, enabled = !ui.promoCleaning) {
                    Text("全部删除（进回收站）", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { vm.cancelPromoClean() }) { Text("取消") } }
        )
    }

}

@Composable
private fun CloudFileRow(
    f: CloudFile, checked: Boolean, suggestedName: String?,
    onCheck: () -> Unit, onClick: () -> Unit, onSubtitle: () -> Unit, onRename: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            f.isDir || f.isVideo -> Checkbox(checked = checked, onCheckedChange = { onCheck() })
            f.isSubtitle -> Icon(Icons.Filled.ClosedCaption, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            else -> Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text((if (f.isDir) "📁 " else "") + f.name, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = buildString {
                if (f.isDir) append("文件夹") else if (f.size > 0) append(fmtSize(f.size))
                if (f.titleZh != null) append("  ·  ").append(f.titleZh)
            }
            if (meta.isNotBlank()) Text(meta, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            if (suggestedName != null) Text("→ $suggestedName", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onRename, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Edit, "改名", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        if (f.isVideo) {
            IconButton(onClick = onSubtitle, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.ClosedCaption, "字幕", modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// ---------------- 弹窗们 ----------------
@Composable
private fun CreateFolderDialog(vm: MainViewModel, ui: UiState) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.dismissCreateFolderDialog() },
        title = { Text("新建文件夹", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("在当前目录（${ui.cloudPath.lastOrNull()?.second ?: "根目录"}）下新建", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("文件夹名") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.createFolder(name) }, enabled = !ui.creatingFolder && name.isNotBlank()) {
                if (ui.creatingFolder) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("创建")
            }
        },
        dismissButton = { TextButton(onClick = { vm.dismissCreateFolderDialog() }) { Text("取消") } }
    )
}

@Composable
private fun MovePickerDialog(vm: MainViewModel, ui: UiState) {
    AlertDialog(
        onDismissRequest = { vm.dismissMovePicker() },
        title = { Text("移动到…", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("当前：/ " + (ui.movePickerPath.joinToString(" / ") { it.second }.ifBlank { "根目录" }),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                if (ui.movePickerPath.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { vm.movePickerUp() }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(20.dp)); Text("上一级", fontSize = 13.sp)
                    }
                }
                if (ui.movePickerLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("加载中…", fontSize = 12.sp)
                    }
                }
                LazyColumn(Modifier.height(300.dp)) {
                    items(ui.movePickerFiles, key = { it.id }) { d ->
                        Row(Modifier.fillMaxWidth().clickable { vm.movePickerInto(d.id, d.name) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Folder, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(d.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("进入 ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    if (ui.movePickerFiles.isEmpty() && !ui.movePickerLoading) {
                        item { Text("（此目录下暂无子文件夹，可直接移到此目录）", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.confirmMoveToCurrent() }, enabled = !ui.moveBusy) {
                if (ui.moveBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("移到此目录")
            }
        },
        dismissButton = { TextButton(onClick = { vm.dismissMovePicker() }) { Text("取消") } }
    )
}

@Composable
private fun RescrapeDialog(vm: MainViewModel, ui: UiState) {
    val f = ui.rescrapeFile ?: return
    AlertDialog(
        onDismissRequest = { vm.closeRescrape() },
        title = { Text("重新匹配海报", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("文件：${f.name}", fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = ui.rescrapeQuery, onValueChange = { vm.setRescrapeQuery(it) },
                        singleLine = true, label = { Text("搜索词（建议中文名）") }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = { vm.runRescrapeSearch() }) { Text("搜索") }
                }
                Spacer(Modifier.height(8.dp))
                if (ui.rescrapeLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("搜索中…", fontSize = 12.sp)
                    }
                }
                LazyColumn(Modifier.height(280.dp)) {
                    items(ui.rescrapeCandidates, key = { (it.poster ?: "") + (it.titleZh ?: it.titleEn ?: "") }) { r ->
                        Row(Modifier.fillMaxWidth().clickable { vm.applyRescrape(r) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(width = 44.dp, height = 66.dp).clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                                if (r.poster != null) AsyncImage(model = r.poster, contentDescription = r.titleZh ?: r.titleEn,
                                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.titleZh ?: r.titleEn ?: "?", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(r.year, r.titleEn.takeIf { r.titleZh != null }).joinToString(" · "),
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    if (!ui.rescrapeLoading && ui.rescrapeCandidates.isEmpty()) {
                        item { Text("没搜到，换个关键词（豆瓣中文名最准，如「终极名单」）。", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.closeRescrape() }) { Text("关闭") } }
    )
}

@Composable
private fun SubtitleDialog(vm: MainViewModel, ui: UiState) {
    val video = ui.subtitleFor ?: return
    AlertDialog(
        onDismissRequest = { vm.closeSubtitle() },
        title = { Text("下载字幕", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("视频：${video.name}", fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = ui.subtitleQuery, onValueChange = { vm.searchSubtitles(it) }, singleLine = true,
                    label = { Text("搜索词（可改成英文片名更准）") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                if (ui.subtitleLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("搜索 / 下载中…", fontSize = 12.sp)
                    }
                }
                LazyColumn(Modifier.height(300.dp)) {
                    items(ui.subtitleCandidates, key = { it.downloadUrl }) { c ->
                        Column(Modifier.fillMaxWidth().clickable { vm.downloadSubtitle(c) }.padding(vertical = 8.dp, horizontal = 2.dp)) {
                            Text(c.title, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val expectName = com.yg.seedhub.data.MediaNaming.stem(video.name) + "." + c.lang.lowercase() + "." + c.ext
                            Text("点击下载 → $expectName", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                    if (!ui.subtitleLoading && ui.subtitleCandidates.isEmpty()) {
                        item { Text("没有结果，试试修改搜索词（如英文片名）。", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.closeSubtitle() }) { Text("关闭") } }
    )
}

@Composable
private fun ManualRenameDialog(vm: MainViewModel, ui: UiState) {
    val f = ui.manualRenameFile ?: return
    val origExt = com.yg.seedhub.data.MediaNaming.ext(f.name)
    val origStem = com.yg.seedhub.data.MediaNaming.stem(f.name)
    val state = remember(f.id) { mutableStateOf(origStem) }
    AlertDialog(
        onDismissRequest = { vm.closeManualRename() },
        title = { Text("手动改名", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("原名：${f.name}", fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = state.value, onValueChange = { state.value = it }, singleLine = true,
                    label = { Text("新的影视名（可自定义）") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    if (!f.isDir && origExt.isNotEmpty()) "扩展名将自动保留：.$origExt" else if (f.isDir) "文件夹名（无需扩展名）" else "无需扩展名",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.applyManualRename(f, state.value) }, enabled = !ui.manualRenaming && state.value.isNotBlank()) {
                if (ui.manualRenaming) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("确定改名")
            }
        },
        dismissButton = { TextButton(onClick = { vm.closeManualRename() }) { Text("取消") } }
    )
}


/** 夸克网盘浏览：目录导航 + 改名 + 删除（回收站）。 */
@Composable
private fun QuarkScreenBody(vm: MainViewModel, ui: UiState) {
    var renameTarget by remember { mutableStateOf<com.yg.seedhub.data.net.QuarkClient.QFile?>(null) }
    var deleteTarget by remember { mutableStateOf<com.yg.seedhub.data.net.QuarkClient.QFile?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (ui.quarkPath.isEmpty()) "根目录" else ui.quarkPath.joinToString(" / ") { it.second },
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                vm.loadQuarkDir(ui.quarkPath.lastOrNull()?.first ?: "0")
            }) { Text("刷新", fontSize = 13.sp) }
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ui.quarkFiles, key = { it.fid }) { f ->
                    Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = f.isDir) { vm.loadQuarkDir(f.fid, f.name) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (f.isDir) Icons.Filled.Folder else Icons.Filled.Movie,
                                null, Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if (!f.isDir && f.size > 0) {
                                    Text(formatSize(f.size), fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { renameTarget = f }) {
                                Icon(Icons.Filled.Edit, "改名", Modifier.size(18.dp))
                            }
                            IconButton(onClick = { deleteTarget = f }) {
                                Icon(Icons.Filled.Delete, "删除", Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            if (ui.quarkLoading) CircularProgressIndicator(Modifier.align(Alignment.Center))
            if (!ui.quarkLoading && ui.quarkFiles.isEmpty()) {
                Text("这里是空的，或还没登录夸克（「我的」页登录）",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp))
            }
        }
    }
    renameTarget?.let { f ->
        var name by remember(f.fid) { mutableStateOf(f.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("改名", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
            },
            confirmButton = {
                FilledTonalButton(onClick = { vm.quarkRename(f, name); renameTarget = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } }
        )
    }
    deleteTarget?.let { f ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除？", fontWeight = FontWeight.Bold) },
            text = { Text("「${f.name}」将进入夸克回收站，可恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.quarkDelete(f); deleteTarget = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.2f GB".format(bytes / 1073741824.0)
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1048576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
