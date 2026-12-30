package com.yg.seedhub.ui.screens

import android.annotation.SuppressLint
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
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay

/**
 * 内嵌 WebView 打开夸克网盘官方网页版：扫码 / 短信登录后自动抓 Cookie 保存，
 * 供详情页一键转存到自己夸克网盘。账号密码只在夸克官方页面输入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginQuarkScreen(
    onResult: (cookie: String) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var captured by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    fun collectCookie(): String {
        val cm = CookieManager.getInstance()
        val pairs = LinkedHashMap<String, String>()
        // 会话 Cookie 在 .quark.cn 父域，要从 API 域名读
        for (u in listOf("https://drive-pc.quark.cn/", "https://pan.quark.cn/", "https://drive.quark.cn/")) {
            val c = try { cm.getCookie(u) } catch (_: Exception) { null } ?: continue
            for (part in c.split(";")) {
                val kv = part.trim()
                if (!kv.contains("=")) continue
                val name = kv.substringBefore("=").trim()
                if (name.isNotEmpty()) pairs[name] = kv.substringAfter("=")
            }
        }
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun looksLoggedIn(cookie: String): Boolean =
        cookie.contains("__pus=") || cookie.contains("__puus=")

    fun tryExport(auto: Boolean) {
        if (done) return
        CookieManager.getInstance().flush()
        val cookie = collectCookie()
        captured = looksLoggedIn(cookie)
        if (captured) {
            done = true
            onResult(cookie)
        } else if (!auto) {
            Toast.makeText(ctx, "还没检测到登录状态，请先在页面里完成登录", Toast.LENGTH_LONG).show()
        }
    }

    // 扫码登录后页面可能不跳转，定时检查 Cookie
    LaunchedEffect(Unit) {
        repeat(150) {
            delay(2000)
            if (done) return@LaunchedEffect
            tryExport(auto = true)
        }
    }

    DisposableEffect(Unit) { onDispose { webViewRef?.destroy() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("夸克网盘登录", fontSize = 16.sp) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = SeedHubShapes.card,
                modifier = Modifier.fillMaxWidth().padding(horizontal = SeedHubSpacing.screen, vertical = SeedHubSpacing.xs)
            ) {
                Column(Modifier.padding(horizontal = SeedHubSpacing.sm, vertical = SeedHubSpacing.xs)) {
                    Text(
                        "在夸克官方页面里用夸克 App 扫码或短信登录，登录成功后自动保存并返回，之后详情页可一键转存到你的夸克网盘。",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        if (captured) "已检测到登录状态，正在保存…" else "等待登录…",
                        fontSize = 11.sp,
                        color = if (captured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
                        settings.userAgentString = Http.DESKTOP_UA
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                CookieManager.getInstance().flush()
                                tryExport(auto = true)
                            }
                        }
                        loadUrl("https://pan.quark.cn/")
                        webViewRef = this
                    }
                },
                update = { wv -> webViewRef = wv }
            )
            Row(
                Modifier.fillMaxWidth().padding(SeedHubSpacing.screen),
                horizontalArrangement = Arrangement.spacedBy(SeedHubSpacing.sm)
            ) {
                OutlinedButton(onClick = { webViewRef?.reload() }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("刷新页面")
                }
                Button(onClick = { tryExport(auto = false) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("已登录，完成")
                }
            }
        }
    }
}
