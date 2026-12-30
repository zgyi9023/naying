package com.yg.seedhub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yg.seedhub.data.model.PanSouItem
import com.yg.seedhub.data.model.ResourceItem
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.UiState
import com.yg.seedhub.ui.theme.SeedHubColors
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing

/** v6.0 豆瓣详情页：豆瓣信息 + 自动找资源（SeedHub 磁力优先 → 盘搜兜底）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoubanDetailScreen(vm: MainViewModel, ui: UiState, onCopy: (String) -> Unit) {
    val d = ui.doubanDetail
    val uri = LocalUriHandler.current
    var showReSearch by remember { mutableStateOf(false) }
    var reQuery by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(d?.title ?: "豆瓣详情", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = { vm.backFromDoubanDetail() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                actions = { TextButton(onClick = { reQuery = d?.title ?: ""; showReSearch = true }) { Text("换关键词重搜", fontSize = 12.sp) } }
            )
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = SeedHubSpacing.screen)) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = SeedHubSpacing.sm)) {
                    Box(Modifier.size(width = 120.dp, height = 180.dp).clip(SeedHubShapes.poster).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        if (!d?.cover.isNullOrBlank()) AsyncImage(model = d!!.cover, contentDescription = d.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(SeedHubSpacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(d?.title ?: "", fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Star, null, tint = SeedHubColors.rating, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(d?.score ?: "—", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            if (d?.rank != null && d.rank > 0) {
                                Spacer(Modifier.width(8.dp))
                                Surface(color = SeedHubColors.scrimPill, shape = RoundedCornerShape(6.dp)) {
                                    Text("No.${d.rank}", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        val meta = listOfNotNull(d?.types?.joinToString("/")?.ifBlank { null }, d?.regions?.joinToString("/")?.ifBlank { null }, d?.year).joinToString(" · ")
                        if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!d?.actors.isNullOrEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("主演：" + d.actors.take(6).joinToString(" / "), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (!d?.intro.isNullOrBlank()) {
                item {
                    Text("简介", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(d!!.intro, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                }
            }
            // 资源三态
            when (ui.doubanFindState) {
                "loading" -> item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp)); Text("正在查找资源…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "magnet" -> {
                    item { Text("磁力资源 · ${ui.doubanMagnets.size} 条", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) }
                    items(ui.doubanMagnets, key = { it.seedId }) { r ->
                        DoubanMagnetRow(vm, ui, r, onCopy)
                    }
                }
                "pansou" -> {
                    item { Text("网盘资源（盘搜）· ${ui.doubanPanSou.size} 条", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) }
                    items(ui.doubanPanSou) { it -> PanSouRow(it, onCopy) { url -> runCatching { uri.openUri(url) } } }
                }
                "empty" -> item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("暂未找到该片资源", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(ui.doubanFindHint ?: "可换关键词用盘搜再试", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { reQuery = d?.title ?: ""; showReSearch = true }) { Text("用盘搜再搜一次") }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showReSearch) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReSearch = false },
            title = { Text("用盘搜重搜", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(value = reQuery, onValueChange = { reQuery = it }, singleLine = true, label = { Text("片名/关键词") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { showReSearch = false; vm.reFindDouban(reQuery) }) { Text("搜索") } },
            dismissButton = { TextButton(onClick = { showReSearch = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun DoubanMagnetRow(vm: MainViewModel, ui: UiState, r: ResourceItem, onCopy: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val busy = r.seedId in ui.transferring
    val stored = ui.stored[r.seedId] == true
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = SeedHubShapes.card) {
        Column(Modifier.padding(SeedHubSpacing.cardPadding)) {
            Text(r.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.sizeText.isNotBlank()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                        Text(r.sizeText, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                r.tags.take(4).forEach { t ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp), modifier = Modifier.padding(end = 4.dp)) {
                        Text(t, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    vm.resolveAndTransfer(r.seedId, r.title, onMagnet = { m -> onCopy(m) }, onNeed115Login = { })
                },
                enabled = !busy, modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)); Text("转存中…", fontSize = 13.sp) }
                else { Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(if (stored) "已存 · 复制磁力/再转存" else "复制磁力 / 一键转存 115", fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun PanSouRow(item: PanSouItem, onCopy: (String) -> Unit, onOpen: (String) -> Unit) {
    val color = when (item.type) {
        "quark" -> Color(0xFF1E88E5); "baidu" -> Color(0xFF2932E1); "aliyun" -> Color(0xFFFF6A00)
        "uc" -> Color(0xFFFF9800); "xunlei" -> Color(0xFF00A6FF); else -> Color(0xFF607D8B)
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = SeedHubShapes.card) {
        Row(Modifier.padding(SeedHubSpacing.cardPadding), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = color, shape = RoundedCornerShape(6.dp)) {
                Text(item.typeLabel, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                if (!item.note.isNullOrBlank()) Text(item.note, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val code = item.password?.takeIf { it.isNotBlank() }
                if (code != null) {
                    Spacer(Modifier.height(4.dp))
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                        Text("提取码 $code  点击复制", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).clickableCopy(onCopy, code))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { onCopy(item.url); onOpen(item.url) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp), modifier = Modifier.height(40.dp)) {
                Icon(Icons.Filled.OpenInNew, null, Modifier.size(16.dp)); Spacer(Modifier.width(3.dp)); Text("打开", fontSize = 12.sp)
            }
        }
    }
}

private fun Modifier.clickableCopy(onCopy: (String) -> Unit, text: String): Modifier =
    this.clickable(interactionSource = MutableInteractionSource(), indication = null) { onCopy(text) }
