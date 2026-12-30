package com.yg.seedhub.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.yg.seedhub.data.net.Http
import com.yg.seedhub.ui.theme.SeedHubShapes
import com.yg.seedhub.ui.theme.SeedHubSpacing

/**
 * 内嵌 WebView 打开 SeedHub，用户手动过 Cloudflare 验证。
 * 点「完成」时，从 WebView 实际停留的页面域名导出站点 Cookie，供 OkHttp 复用。
 *
 * 关键点：SeedHub 常换域名/镜像，Cookie 真实所在的域名不一定等于设置里的 baseUrl，
 * 所以这里以「WebView 当前页的 host」为准收集 Cookie，并把它作为后续请求的站点根地址。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SiteLoginScreen(
    startUrl: String,
    onResult: (cookie: String, host: String?) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var currentHost by remember { mutableStateOf(runCatching { Uri.parse(startUrl).host }.getOrNull() ?: "") }
    var cookieCount by remember { mutableStateOf(0) }

    // 收集某个 URL 对应 host 下的全部 Cookie（getCookie 会包含 cf_clearance 等 HttpOnly Cookie）
    fun collectFor(urls: List<String>): Pair<String, Int> {
        val cm = CookieManager.getInstance()
        val pairs = LinkedHashMap<String, String>() // name -> value（后者覆盖前者）
        for (u in urls) {
            val c = try { cm.getCookie(u) } catch (e: Exception) { null } ?: continue
            for (part in c.split(";")) {
                val kv = part.trim()
                if (kv.isEmpty() || !kv.contains("=")) continue
                val name = kv.substringBefore("=").trim()
                val value = kv.substringAfter("=")
                if (name.isEmpty()) continue
                pairs[name] = value
            }
        }
        val jar = pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return jar to pairs.size
    }

    fun candidateUrls(): List<String> {
        val host = currentHost.ifBlank { runCatching { Uri.parse(startUrl).host }.getOrNull() ?: "" }
        val set = LinkedHashSet<String>()
        // 1) 当前页面自身（能取到该 host + 当前路径范围的 cookie）
        if (currentUrl.isNotBlank()) set.add(currentUrl)
        // 2) 当前 host 的根
        if (host.isNotBlank()) {
            set.add("https://$host/")
            set.add("https://$host")
        }
        // 3) 已知站点域名兜底
        set.add("https://sidhub.cc/")
        set.add("https://www.sidhub.cc/")
        set.add(startUrl)
        return set.toList()
    }

    fun exportNow() {
        CookieManager.getInstance().flush()
        val (jar, n) = collectFor(candidateUrls())
        if (jar.isBlank() || n == 0) {
            Toast.makeText(ctx, "还没拿到站点 Cookie。请等页面正常显示影片后再点，或重进一次。", Toast.LENGTH_LONG).show()
            return
        }
        onResult(jar, currentHost.ifBlank { null })
    }

    DisposableEffect(Unit) { onDispose { webViewRef?.destroy() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("打开站点并通过验证", fontSize = 16.sp) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // v6.2.1：提示信息收进一张浅底卡片，与 WebView 视觉分离
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = SeedHubShapes.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs)
            ) {
                Column(Modifier.padding(horizontal = SeedHubSpacing.sm, vertical = SeedHubSpacing.xs)) {
                    Text(
                        "等网页出现影片列表（不再显示“请稍候…”）后，点下方“完成并返回”。",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "当前域名：${currentHost.ifBlank { "—" }}" + if (cookieCount > 0) " · 已捕获 Cookie（$cookieCount 项）" else " · 等待 Cookie…",
                        fontSize = 11.sp,
                        color = if (cookieCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.userAgentString = Http.SITE_UA
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                url?.let {
                                    currentUrl = it
                                    runCatching { Uri.parse(it).host }.getOrNull()?.let { h -> currentHost = h }
                                }
                                CookieManager.getInstance().flush()
                                val (_, n) = collectFor(candidateUrls())
                                cookieCount = n
                            }
                        }
                        loadUrl(startUrl)
                        webViewRef = this
                    }
                },
                update = { wv ->
                    webViewRef = wv
                    runCatching {
                        currentUrl = wv.url ?: currentUrl
                        Uri.parse(wv.url ?: "").host?.let { if (it.isNotBlank()) currentHost = it }
                        val (_, n) = collectFor(candidateUrls())
                        cookieCount = n
                    }
                }
            )
            Row(
                Modifier.fillMaxWidth().padding(SeedHubSpacing.screen),
                horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.sm)
            ) {
                OutlinedButton(onClick = {
                    val (_, n) = collectFor(candidateUrls())
                    cookieCount = n
                    Toast.makeText(ctx, if (n > 0) "已捕获 $n 项 Cookie，点右侧完成" else "暂未捕获到 Cookie，先等页面加载完", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f).height(48.dp)) { Text("检查 Cookie") }
                Button(onClick = { exportNow() }, modifier = Modifier.weight(1f).height(48.dp)) { Text("完成并返回") }
            }
        }
    }
}
