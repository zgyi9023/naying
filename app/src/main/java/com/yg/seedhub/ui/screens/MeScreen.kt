package com.yg.seedhub.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.yg.seedhub.ui.Login115State
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.UiState

@Composable
fun MeScreen(vm: MainViewModel, ui: UiState, modifier: Modifier = Modifier, onCopy: (String) -> Unit) {
    val login by vm.login115.collectAsState()
    var show115 by remember { mutableStateOf(false) }
    var showCookie by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(vm.settings.baseUrl) }
    var savePath by remember { mutableStateOf(vm.settings.savePathId ?: "") }
    var tmdbKey by remember { mutableStateOf(vm.currentTmdbKey()) }
    var assrtToken by remember { mutableStateOf(vm.currentAssrtToken()) }
    var subtitleUploadTo115 by remember { mutableStateOf(vm.settings.subtitleUploadTo115) }
    var smallThreshold by remember { mutableStateOf(vm.currentSmallFileThreshold()) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("设置", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(SeedHubSpacing.md))

        // 115 账号卡
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("115 网盘", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (vm.is115LoggedIn) {
                        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("已登录", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    } else {
                        Text("未登录", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "登录后，磁力可一键加入 115 离线下载。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(SeedHubSpacing.itemGap))
                Button(onClick = { vm.open115WebLogin() }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (vm.settings.has115WebCookie) "重新网页登录 115（短信/扫码/密码）" else "网页登录 115（短信/扫码/密码）")
                }
                Spacer(Modifier.height(8.dp))
                if (vm.is115LoggedIn) {
                    OutlinedButton(onClick = { vm.logout115() }) { Text("退出 115 登录") }
                } else {
                    OutlinedButton(onClick = { show115 = true; vm.start115Login() }) { Text("扫码登录 115（开放平台）") }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showCookie = true }) {
                    Text(
                        if (vm.settings.has115WebCookie) "已配置网页 Cookie ✓（点此修改）"
                        else "用 115 网页 Cookie（免应用注册，推荐）"
                    )
                }
                if (vm.settings.has115WebCookie) {
                    OutlinedButton(
                        onClick = { vm.check115Cookie() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.VerifiedUser, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("检测 Cookie 是否有效")
                    }
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 夸克网盘卡
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("夸克网盘", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (vm.settings.hasQuarkCookie) {
                        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("已登录", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    } else {
                        Text("未登录", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "登录后，详情页的夸克资源可一键转存到你的夸克网盘。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(SeedHubSpacing.itemGap))
                Button(onClick = { vm.openQuarkLogin() }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (vm.settings.hasQuarkCookie) "重新登录夸克（扫码/短信）" else "登录夸克（扫码/短信）")
                }
                if (vm.settings.hasQuarkCookie) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { vm.logoutQuark() }, modifier = Modifier.fillMaxWidth()) {
                        Text("退出夸克登录")
                    }
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 保存目录
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("115 离线保存目录 (可选)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("填 115 网盘文件夹的 cid（URL 里 cid= 后面的数字）；留空则用默认目录。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = savePath, onValueChange = { savePath = it },
                        modifier = Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("例如 249163533602609229") }
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { vm.setSavePath(savePath) }) { Text("保存") }
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 刮削设置（TMDB API Key）
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("海报刮削（TMDB）", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "网盘海报墙用 TMDB 刮削（中英文都支持）。已内置一把默认密钥，一般无需修改；" +
                        "如失效或想用自己的，粘贴新的 API Key 保存即可。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tmdbKey, onValueChange = { tmdbKey = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("TMDB API Key") },
                    placeholder = { Text("留空 = 使用内置默认密钥") }
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.setTmdbKey(tmdbKey) }) { Text("保存密钥") }
                    Spacer(Modifier.width(8.dp))
                    val usingDefault = !vm.hasCustomTmdbKey
                    Text(
                        if (usingDefault) "当前：内置默认密钥" else "当前：自定义密钥",
                        fontSize = 12.sp, color = if (usingDefault) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 国内字幕源（ASSRT）
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("字幕源（ASSRT · 国内）", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "填 ASSRT（射手网/字幕库）的 API Token，即可优先从国内下中文字幕，SubtitleCat 兜底。" +
                        "Token 在 assrt.net 注册后「用户面板」里获取（免费，限 20 次/分钟）。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = assrtToken, onValueChange = { assrtToken = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("ASSRT API Token") },
                    placeholder = { Text("32 位 Token；留空 = 只用 SubtitleCat") }
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.setAssrtToken(assrtToken) }) { Text("保存 Token") }
                    Spacer(Modifier.width(8.dp))
                    val has = vm.hasAssrtToken
                    Text(
                        if (has) "当前：已启用 ASSRT 优先" else "当前：未启用（仅 SubtitleCat）",
                        fontSize = 12.sp, color = if (has) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 字幕存到 115（v6.1）
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("字幕直接存到 115", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "开启后，下载的字幕会直接上传到 115 网盘中该视频所在文件夹，并改成与视频同名，" +
                                "播放器可自动挂载同名字幕（需已登录 115 网页 Cookie）。",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = subtitleUploadTo115,
                        onCheckedChange = { subtitleUploadTo115 = it; vm.setSubtitleUploadTo115(it) },
                        enabled = vm.settings.has115WebCookie
                    )
                }
                if (!vm.settings.has115WebCookie) {
                    Spacer(Modifier.height(6.dp))
                    Text("未登录 115 网页 Cookie，无法上传（请先在设置里扫码登录 115）", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 站点设置
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("站点设置", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = baseUrl, onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("站点地址") }
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    Button(onClick = { vm.setBaseUrl(baseUrl) }) { Text("保存地址") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { vm.openSiteLogin() }) { Text("打开站点过验证") }
                }
                Spacer(Modifier.height(8.dp))
                val hasCookie = vm.settings.hasSiteCookie
                val n = vm.settings.siteCookie?.split(";")?.count { it.isNotBlank() } ?: 0
                Text(
                    if (hasCookie) "站点 Cookie：已保存 ✓（$n 项）" else "站点 Cookie：无（可能被 Cloudflare 拦截）",
                    fontSize = 12.sp,
                    color = if (hasCookie) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                if (hasCookie) {
                    vm.settings.siteHost?.let {
                        Text("生效域名：$it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.clearSiteVerification() }) { Text("清除站点验证", color = MaterialTheme.colorScheme.error) }
                } else {
                    Text("提示：点下方“打开站点过验证”，等页面真的显示出影片列表后再点“完成并返回”。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 影视文件夹位置
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("影视文件夹位置", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("媒体库只扫描这个文件夹（含子目录）；去除小文件也只作用于它。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "📁 " + (vm.settings.mediaRootPath ?: "根目录（未指定）"),
                            fontSize = 13.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { vm.openDirPicker() }) { Text("选择") }
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 去除小文件
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("去除小文件", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text("删除影视文件夹里「小于设定大小」的小文件（自动排除字幕），删前可预览。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("小于", fontSize = 13.sp)
                    Spacer(Modifier.width(6.dp))
                    Text("${smallThreshold} MB", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text("的文件", fontSize = 13.sp)
                }
                androidx.compose.material3.Slider(
                    value = smallThreshold.toFloat(), onValueChange = { smallThreshold = it.toInt() },
                    onValueChangeFinished = { vm.setSmallFileThreshold(smallThreshold) },
                    valueRange = 0f..1024f, steps = 102,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("0", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.weight(1f))
                    Text("1024MB", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
                Spacer(Modifier.height(6.dp))
                Button(onClick = { vm.setSmallFileThreshold(smallThreshold); vm.scanSmallFiles() }, enabled = !ui.smallScanLoading) {
                    if (ui.smallScanLoading) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
                    Text("开始扫描")
                }
            }
        }

        Spacer(Modifier.height(SeedHubSpacing.itemGap))

        // 关于
        Card(Modifier.fillMaxWidth(), shape = SeedHubShapes.card) {
            Column(Modifier.padding(16.dp)) {
                Text("关于", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text("纳影 · 私人云影库 v${com.yg.seedhub.BuildConfig.VERSION_NAME} (${com.yg.seedhub.BuildConfig.VERSION_CODE})",
                    fontSize = 13.sp)
                Text("仅供个人自用，影片/字幕资源来自第三方站点，请自行判断使用。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("纳影 · 私人云影库 · 仅供自用", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (show115) {
        Login115Dialog(
            state = login,
            onDismiss = { show115 = false; vm.cancel115Login() }
        )
    }
    if (showCookie) {
        Cookie115Dialog(
            initial = vm.currentCookie115(),
            onSave = { vm.setCookie115(it); showCookie = false },
            onDismiss = { showCookie = false }
        )
    }
    CookieCheckDialog(vm)
    if (ui.showDirPicker) MediaRootDirPicker(vm, ui)
    if (ui.smallScanPreview.isNotEmpty()) SmallFilePreviewDialog(vm, ui)
}

@Composable
private fun MediaRootDirPicker(vm: MainViewModel, ui: UiState) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.dismissDirPicker() },
        title = { Text("选择影视文件夹", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("当前：" + (ui.dirPickerPath.joinToString(" / ") { it.second }.ifBlank { "根目录" }),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.outline, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                if (ui.dirPickerPath.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { vm.dirPickerUp() }
                        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("↑ 上一级", fontSize = 13.sp)
                    }
                }
                if (ui.dirPickerLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("加载中…", fontSize = 12.sp)
                    }
                }
                androidx.compose.foundation.lazy.LazyColumn(Modifier.height(300.dp)) {
                    items(ui.dirPickerFiles, key = { it.id }) { d ->
                        Row(Modifier.fillMaxWidth().clickable { vm.dirPickerInto(d.id, d.name) }
                            .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("📁 ${d.name}", fontSize = 13.sp, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("进入 ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    if (ui.dirPickerFiles.isEmpty() && !ui.dirPickerLoading) {
                        item { Text("（此目录下暂无子文件夹，可直接设为影视根）", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.confirmMediaRoot() }) { Text("设为影视根") } },
        dismissButton = { TextButton(onClick = { vm.dismissDirPicker() }) { Text("取消") } }
    )
}

@Composable
private fun SmallFilePreviewDialog(vm: MainViewModel, ui: UiState) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.cancelSmallScan() },
        title = { Text("确认删除这些小文件？", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("共 ${ui.smallScanPreview.size} 个，约 ${ui.smallScanBytes / (1024 * 1024)}MB；仅限影视文件夹内，已排除字幕，删除进回收站可恢复。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.height(320.dp)) {
                    items(ui.smallScanPreview, key = { it.id }) { f ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(f.name, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text("${f.size / 1024}KB  ·  ${f.path ?: "根目录"}", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { vm.applySmallClean() }, enabled = !ui.smallCleaning,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                if (ui.smallCleaning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("删除 ${ui.smallScanPreview.size} 个")
            }
        },
        dismissButton = { TextButton(onClick = { vm.cancelSmallScan() }) { Text("取消") } }
    )
}

@Composable
private fun CookieCheckDialog(vm: MainViewModel) {
    val state by vm.cookieCheck.collectAsState()
    if (!state.checking && !state.done) return
    AlertDialog(
        onDismissRequest = { vm.dismissCookieCheck() },
        confirmButton = { TextButton(onClick = { vm.dismissCookieCheck() }) { Text("知道了") } },
        title = { Text(if (state.checking) "正在检测…" else if (state.ok) "Cookie 有效 ✅" else "Cookie 无效 ❌") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (state.checking) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("正在向 115 校验登录状态…")
                    }
                } else if (state.ok) {
                    Text("已确认可正常使用，可以一键转存 / 识别已存。")
                    Spacer(Modifier.height(8.dp))
                    state.userName?.let { Text("账号：$it", fontWeight = FontWeight.Medium) }
                    Text(
                        if (state.vip) "会员：是" else "会员：否（离线下载可能受限）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
                    )
                } else {
                    Text(state.detail, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Text("请到「115 网页 Cookie」重新粘贴一份新的 Cookie。",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    )
}

@Composable
private fun Cookie115Dialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        title = { Text("115 网页 Cookie") },
        text = {
            Column {
                Text("从电脑浏览器登录 115 后，复制开发者工具里 115.com 的 Cookie（形如 UID=; CID=; SEID=; KID=）。保存后即可一键离线，无需开放平台应用。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4, maxLines = 8,
                    placeholder = { Text("UID=...; CID=...; SEID=...; KID=...") }
                )
            }
        }
    )
}

@Composable
private fun Login115Dialog(state: Login115State, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        title = { Text(if (state.done) "登录成功" else "扫码登录 115") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    state.done -> {
                        Text("115 已登录，可以一键离线下载了。")
                    }
                    state.error != null -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    state.qrContent == null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("正在获取二维码…")
                        }
                    }
                    else -> {
                        val bmp = remember(state.qrContent) { qrBitmap(state.qrContent) }
                        if (bmp != null) {
                            Image(bmp.asImageBitmap(), contentDescription = "115 登录二维码",
                                modifier = Modifier.size(220.dp))
                            Spacer(Modifier.height(10.dp))
                        }
                        Text("用手机 115 App 扫码并确认登录", fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("等待扫码…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    )
}

private fun qrBitmap(content: String, size: Int = 640): Bitmap? = try {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) for (y in 0 until size) {
        bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    bmp
} catch (e: Exception) {
    null
}
