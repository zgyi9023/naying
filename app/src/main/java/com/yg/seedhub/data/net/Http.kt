package com.yg.seedhub.data.net

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    const val DESKTOP_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    /**
     * 站点统一 UA：WebView（拿 cf_clearance）与 OkHttp（复用 Cookie）必须使用完全相同的 UA，
     * 否则 Cloudflare 会因 UA 不匹配判定 cf_clearance 无效而再次 403。
     */
    const val SITE_UA = MOBILE_UA
}

class CloudflareBlockedException(url: String) :
    Exception("被 Cloudflare 拦截（403）。请在“登录站点”里通过验证后再来。($url)")

class NetworkException(msg: String, cause: Throwable? = null) : Exception(msg, cause)
