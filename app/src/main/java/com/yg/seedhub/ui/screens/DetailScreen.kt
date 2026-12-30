package com.yg.seedhub.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import com.yg.seedhub.data.model.ResourceItem
import com.yg.seedhub.data.model.ResourceKind
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.Screen
import com.yg.seedhub.ui.UiState
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing

/** 资源列表排序方式 */
enum class ResourceSort(val label: String) {
    DEFAULT("默认"),
    SIZE_DESC("大小 ↓"),
    SIZE_ASC("大小 ↑"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    vm: MainViewModel,
    ui: UiState,
    onBack: () -> Unit,
    onCopy: (String) -> Unit,
    snackbar: SnackbarHostState,
) {
    // 按文件大小排序的状态（保留在详情页内）
    var sort by remember(ui.detailId) { mutableStateOf(ResourceSort.DEFAULT) }
    var tab by remember(ui.detailId) { mutableStateOf(ResourceKind.MAGNET) }
    var panVisible by remember(ui.detailId) { mutableIntStateOf(60) }
    // 转存前改名确认：待转存的磁力资源 / 夸克分享
    var pendingMagnet by remember(ui.detailId) { mutableStateOf<ResourceItem?>(null) }
    var pendingQuark by remember(ui.detailId) { mutableStateOf<com.yg.seedhub.data.model.CloudShare?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(ui.detail?.title ?: "详情", maxLines = 1, fontSize = 16.sp) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") }
                }
            )
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = ui.detail
            if (ui.loading || d == null) {
                if (ui.needsSiteLogin) {
                    CloudflareHint(onLogin = { vm.openSiteLogin() })
                } else if (ui.loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else {
                    com.yg.seedhub.ui.components.ErrorState(
                        title = "详情加载失败",
                        detail = ui.error,
                        onAction = { ui.detailId?.let { vm.openDetail(it) } },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            } else {
                val sorted = remember(d.resources, sort) {
                    when (sort) {
                        ResourceSort.DEFAULT -> d.resources
                        ResourceSort.SIZE_DESC -> d.resources.sortedByDescending { it.sizeBytes }
                        ResourceSort.SIZE_ASC -> d.resources.sortedBy { it.sizeBytes }
                    }
                }
                val allBusy = MainViewModel.TRANSFER_ALL_KEY in ui.transferring
                LazyColumn(
                    contentPadding = PaddingValues(SeedHubSpacing.screen),
                    verticalArrangement = Arrangement.spacedBy(SeedHubSpacing.itemGap)
                ) {
                    ui.bgMessage?.let { m -> item { com.yg.seedhub.ui.OfflineBanner(m) } }
                    item { DetailHeader(d) }
                    // 资源分类标签：磁力 / 夸克 / 百度 / 迅雷 / UC / 阿里
                    item {
                        val panByKind = d.cloudShares.groupBy { it.provider }
                        val tabs = buildList {
                            add(ResourceKind.MAGNET to d.magnetCount)
                            listOf(ResourceKind.QUARK, ResourceKind.BAIDU, ResourceKind.XUNLEI, ResourceKind.UC, ResourceKind.ALI)
                                .forEach { k ->
                                    val n = panByKind[k]?.size ?: d.cloudCounts[k] ?: 0
                                    if (n > 0) add(k to n)
                                }
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tabs.forEach { (k, n) ->
                                FilterChip(
                                    selected = tab == k,
                                    onClick = { tab = k; panVisible = 60 },
                                    label = { Text("${kindLabel(k)} $n", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                )
                            }
                        }
                    }
                    if (tab == ResourceKind.MAGNET) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("磁力资源 ${d.magnetCount} 条", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    modifier = Modifier.weight(1f))
                                val ids = d.resources.map { it.seedId }
                                androidx.compose.material3.FilledTonalButton(
                                    enabled = !allBusy,
                                    onClick = { vm.transferMany(ids) { list -> onCopy(list.joinToString("\n")) } }
                                ) {
                                    if (allBusy) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (allBusy) "转存中…" else "全部转存")
                                }
                            }
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.SwapVert, null, Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                ResourceSort.entries.forEach { s2 ->
                                    FilterChip(
                                        selected = sort == s2,
                                        onClick = { sort = s2 },
                                        label = { Text(s2.label, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }
                        items(sorted, key = { it.seedId }) { r ->
                            ResourceRow(
                                r = r,
                                onCopy = onCopy,
                                savePathLabel = vm.settings.savePathId,
                                busy = r.seedId in ui.transferring,
                                stored = ui.stored[r.seedId] == true,
                                onTransfer = { pendingMagnet = r }
                            )
                        }
                    } else {
                        val shares = d.cloudShares.filter { it.provider == tab }
                        if (shares.isEmpty()) {
                            item {
                                Text("这一类暂时没有解析到链接，下拉或重新进入详情再试",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        items(shares.take(panVisible), key = { it.url }) { cs ->
                            Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
                                Column(Modifier.padding(SeedHubSpacing.cardPadding)) {
                                    Text(cs.title.ifBlank { "${kindLabel(cs.provider)}分享" },
                                        fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (!cs.code.isNullOrBlank()) {
                                        Text("提取码 ${cs.code}", fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp))
                                    }
                                    Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically) {
                                        if (cs.provider == ResourceKind.QUARK) {
                                            val busy = cs.url in ui.transferring
                                            androidx.compose.material3.FilledTonalButton(
                                                onClick = { pendingQuark = cs }, enabled = !busy
                                            ) {
                                                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                                else Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (busy) "转存中…" else "转存到夸克")
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        TextButton(onClick = { vm.copyCloudShare(cs, onCopy) }) {
                                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text("复制链接", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                        if (shares.size > panVisible) {
                            item {
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = { panVisible += 60 },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("加载更多（还有 ${shares.size - panVisible} 条）") }
                            }
                        }
                    }
                }
            }
        }
    }

    // 转存前改名确认弹窗
    val pendingTitle = pendingMagnet?.title ?: pendingQuark?.title
    if (pendingMagnet != null || pendingQuark != null) {
        val d = ui.detail
        val year = d?.info?.firstOrNull { it.first.contains("年份") || it.first.contains("上映") || it.first.contains("首播") }
            ?.second?.let { Regex("(?:19|20)\\d{2}").find(it)?.value }
        val suggested = remember(ui.detailId) {
            val t = (d?.title ?: "").trim()
            if (year != null && !t.contains(year)) "$t ($year)" else t
        }
        var name by remember(ui.detailId, pendingTitle) { mutableStateOf(suggested) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingMagnet = null; pendingQuark = null },
            title = { Text("转存并改名？", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("原资源名：", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(pendingTitle ?: "", fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Text("存入网盘后改名为：", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (pendingQuark != null) "转存完成后自动改名（多文件时改主文件夹）。"
                        else "离线文件落到 115 后自动改名，后台盯着，不用等。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(onClick = {
                    val renameTo = name.trim().takeIf { it.isNotBlank() }
                    pendingMagnet?.let { r ->
                        vm.resolveAndTransfer(r.seedId, r.title, onCopy, { vm.go(Screen.ME) }, renameTo = renameTo)
                    }
                    pendingQuark?.let { cs -> vm.transferQuark(cs, renameTo = renameTo) }
                    pendingMagnet = null; pendingQuark = null
                }) { Text("改名转存") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        pendingMagnet?.let { r ->
                            vm.resolveAndTransfer(r.seedId, r.title, onCopy, { vm.go(Screen.ME) })
                        }
                        pendingQuark?.let { cs -> vm.transferQuark(cs) }
                        pendingMagnet = null; pendingQuark = null
                    }) { Text("不改名，直接转存") }
                    TextButton(onClick = { pendingMagnet = null; pendingQuark = null }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun DetailHeader(d: com.yg.seedhub.data.model.MovieDetail) {
    Row(Modifier.fillMaxWidth()) {
        Box(
            Modifier.size(width = 120.dp, height = 180.dp)
                .clip(SeedHubShapes.poster)
        ) {
            AsyncImage(
                model = d.cover, contentDescription = d.title, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(SeedHubSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(d.title, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            d.info.take(5).forEach { (k, v) ->
                if (v.isNotBlank()) {
                    Text("$k: $v", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 1.dp))
                }
            }
        }
    }
    if (d.intro.isNotBlank()) {
        Spacer(Modifier.height(SeedHubSpacing.sm))
        Text("简介", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(SeedHubSpacing.xxs))
        Text(d.intro, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ResourceRow(
    r: ResourceItem,
    onCopy: (String) -> Unit,
    savePathLabel: String?,
    busy: Boolean,
    stored: Boolean,
    onTransfer: () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
        Column(Modifier.padding(SeedHubSpacing.cardPadding)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(r.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (stored) {
                    Spacer(Modifier.width(6.dp))
                    Surface(color = Color(0xFF2E7D32), shape = RoundedCornerShape(6.dp)) {
                        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, Modifier.size(12.dp), tint = Color.White)
                            Spacer(Modifier.width(3.dp))
                            Text("已存", fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.sizeText.isNotBlank()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                        Text(r.sizeText, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                r.tags.take(4).forEach { t ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(end = 4.dp)) {
                        Text(t, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(
                    onClick = onTransfer,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("转存中…", fontSize = 13.sp)
                    } else {
                        Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (stored) "已存 · 再次转存" else "一键转存 115", fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            if (!savePathLabel.isNullOrBlank()) {
                Text("保存到目录 cid=$savePathLabel", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun kindLabel(k: ResourceKind): String = when (k) {
    ResourceKind.BAIDU -> "百度"
    ResourceKind.QUARK -> "夸克"
    ResourceKind.ALI -> "阿里"
    ResourceKind.UC -> "UC"
    ResourceKind.XUNLEI -> "迅雷"
    ResourceKind.MAGNET -> "磁力"
}
