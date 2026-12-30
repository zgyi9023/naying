package com.yg.seedhub.ui.util

import com.yg.seedhub.data.net.CloudflareBlockedException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 把底层异常翻译成用户能看懂的中文（v4.0 统一错误态）。
 * 不再把 exception.message（可能英文 / 空 / 堆栈片段）直接甩给用户。
 */
object MessageMapper {

    fun humanize(e: Throwable, fallback: String = "操作失败"): String {
        // 先按异常类型给出最稳的结论
        when (e) {
            is CloudflareBlockedException -> return "站点需要先通过 Cloudflare 验证"
            is UnknownHostException -> return "无法解析站点域名，请检查网络或稍后重试"
            is SocketTimeoutException -> return "连接超时，请检查网络后重试"
        }
        val raw = e.message?.trim().orEmpty()
        val low = raw.lowercase()
        // 再按常见文本特征兜底
        val mapped = when {
            raw.isBlank() -> fallback
            low.contains("timeout") || low.contains("timed out") -> "连接超时，请检查网络后重试"
            low.contains("unable to resolve") || low.contains("unknownhost") || low.contains("no address") ->
                "无法解析站点域名，请检查网络或稍后重试"
            low.contains("failed to connect") || low.contains("connection") || low.contains("network") ->
                "网络连接失败，请检查网络后重试"
            low.contains("403") || low.contains("cloudflare") || low.contains("just a moment") ->
                "站点被 Cloudflare 拦截，请重新过验证"
            low.contains("http 5") -> "站点服务器异常（$raw），请稍后重试"
            low.contains("unexpected end") || low.contains("eof") -> "连接被中断，请重试"
            // 纯英文长串不适合直接展示
            raw.any { it in '\u4e00'..'\u9fff' } -> raw
            else -> fallback
        }
        return mapped
    }
}
