package com.yg.seedhub

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 全局 Coil 图片加载器。
 * 关键：豆瓣海报（img*.doubanio.com）有防盗链，直接请求返回 HTTP 418（白图），
 * 必须在请求头带 Referer: https://movie.douban.com/ 。这里统一给所有图片请求加该头
 * （对 115/其它图片无害，只会多一个 Referer 头）。
 */
class SeedHubApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                val builder = original.newBuilder()
                // 仅对豆瓣图床（img*.doubanio.com）注入防盗链 Referer，其它图源不额外加头。
                if (original.url.host.endsWith("doubanio.com")) {
                    builder.header("Referer", "https://movie.douban.com/")
                }
                builder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                chain.proceed(builder.build())
            }
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(120L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
