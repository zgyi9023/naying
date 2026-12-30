package com.yg.seedhub.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.yg.seedhub.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 用 WebView（浏览器内核）真正加载页面并取回渲染后的 HTML。
 *
 * 为什么需要它：Cloudflare 的 cf_clearance 往往绑定浏览器 TLS 指纹，OkHttp/JVM 直连即使带 Cookie 也会 403；
 * 而 WebView 就是用能通过验证的那套浏览器网络栈，指纹/Cookie/IP 全一致，最稳。
 *
 * 做法：无头 WebView.loadUrl 真实加载 → 轮询 evaluateJavascript 读取 outerHTML →
 * 一旦内容不再是 CF 验证页（或超时）就返回。页面脚本正常执行，所以能过 JS 挑战。
 */
object WebViewFetcher {
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun looksLikeChallenge(html: String): Boolean {
        if (html.isBlank()) return true
        return html.contains("Just a moment") ||
            html.contains("Performing security verification") ||
            html.contains("cf-mitigated") ||
            html.contains("正在进行安全验证") ||
            html.contains("请稍候")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWebView(ctx: Context): WebView {
        CookieManager.getInstance().setAcceptCookie(true)
        return WebView(ctx.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.userAgentString = Http.SITE_UA
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }
    }

    /** 真实加载 url 并返回渲染后的 HTML；超时返回最后一次拿到的内容（可能是挑战页，交上层判断）。 */
    suspend fun fetch(ctx: Context, url: String, timeoutMs: Long = 25000): String =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val webView = newWebView(ctx)
                var done = false
                var lastHtml = ""
                val startAt = System.currentTimeMillis()

                fun cleanup() {
                    try { webView.stopLoading() } catch (_: Exception) {}
                    try { webView.destroy() } catch (_: Exception) {}
                }

                fun deliver(html: String) {
                    if (done) return
                    done = true
                    cleanup()
                    cont.resume(html)
                }

                fun poll() {
                    if (done) return
                    if (System.currentTimeMillis() - startAt > timeoutMs) {
                        deliver(lastHtml.ifBlank { "" }); return
                    }
                    webView.evaluateJavascript("(function(){try{return document.documentElement.outerHTML;}catch(e){return '';}})()") { raw ->
                        val html = decodeJsString(raw)
                        if (html != null && html.isNotBlank()) {
                            lastHtml = html
                            if (!looksLikeChallenge(html)) { deliver(html); return@evaluateJavascript }
                        }
                        // 还没过验证/还没内容，稍后再试
                        mainHandler.postDelayed({ poll() }, 800)
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, u: String?) {
                        // 页面（含 CF 挑战）加载完后开始轮询真实内容
                        mainHandler.postDelayed({ poll() }, 600)
                    }
                }
                webView.loadUrl(url)

                cont.invokeOnCancellation { done = true; cleanup() }
            }
        }

    /** evaluateJavascript 回调给的是 JSON 编码字符串（带引号/转义），这里还原成原文。 */
    private fun decodeJsString(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return try {
            when (val v = JSONTokener(raw).nextValue()) {
                is String -> v
                else -> raw
            }
        } catch (e: Exception) {
            raw.trim('"')
        }
    }
}
