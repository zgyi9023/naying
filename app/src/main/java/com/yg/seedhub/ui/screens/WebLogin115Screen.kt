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
 * 内嵌 WebView 打开 115 官方登录页：短信验证码 / 扫码 / 账号密码任选，
 * 登录成功后自动抓取 115 网页 Cookie（UID/CID/SEID/KID）保存，免手动粘贴。
 * 密码与验证码只在 115 官方页面内输入，纳影不接触、不存储。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLogin115Screen(
    onResult: (cookie: String) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf("") }
    var captured by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    fun collectCookie(): String {
        val cm = CookieManager.getInstance()
        val pairs = LinkedHashMap<String, String>()
        val urls = listOf(
            currentUrl,
            "https://115.com/",
            "https://my.115.com/",
            "https://passport.115.com/",
        ).filter { it.isNotBlank() }
        for (u in urls) {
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
        cookie.contains("UID=") && (cookie.contains("CID=") || cookie.contains("SEID="))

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

    DisposableEffect(Unit) { onDispose { webViewRef?.destroy() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("115 网页登录", fontSize = 16.sp) },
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
                        "在 115 官方页面里扫码或用账号密码登录（点二维码下方「使用账号登录」可切短信/密码），登录成功后自动保存并返回。",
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
                        // 必须用桌面 UA：移动 UA 会被 115 跳到 App 下载页，没有登录表单
                        settings.userAgentString = Http.DESKTOP_UA
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                url?.let { currentUrl = it }
                                CookieManager.getInstance().flush()
                                // 登录成功通常会跳离 passport 页，此时自动抓 Cookie
                                val host = runCatching { Uri.parse(url ?: "").host }.getOrNull() ?: ""
                                if (host.isNotBlank() && !host.contains("passport")) {
                                    tryExport(auto = true)
                                } else {
                                    captured = looksLoggedIn(collectCookie())
                                }
                            }
                        }
                        loadUrl("https://yun.115.com/")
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
