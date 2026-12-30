package com.yg.seedhub.data

import com.yg.seedhub.data.model.PanSouItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * PanSou 盘搜（v6.0，公共实例无需 key）。
 *
 * 请求：POST https://so.252035.xyz/api/search
 *   Header: Content-Type: application/json
 *   Body:   {"kw":"片名","res":"merge","cloud_types":[...]}
 * 返回：
 *   {"code":0,"data":{"total":N,"merged_by_type":{"baidu":[{url,password,note,datetime,source,images}], "quark":[...]}}}
 *
 * 注意：公共实例可能限频/偶发超时。这里单独用 20s 超时的 client，失败/null/超时一律返回 emptyList()，绝不抛。
 */
object PanSouService {

    private const val ENDPOINT = "https://so.252035.xyz/api/search"

    /** 全部网盘类型（默认请求）。 */
    private val ALL_CLOUD_TYPES = listOf(
        "quark", "baidu", "aliyun", "115", "xunlei", "uc", "tianyi",
        "mobile", "pikpak", "123", "magnet", "ed2k", "others",
    )

    /** 类型中文标签映射。 */
    private val TYPE_LABEL = mapOf(
        "baidu" to "百度网盘",
        "quark" to "夸克网盘",
        "aliyun" to "阿里云盘",
        "115" to "115网盘",
        "xunlei" to "迅雷",
        "uc" to "UC网盘",
        "tianyi" to "天翼云盘",
        "mobile" to "移动云盘",
        "pikpak" to "PikPak",
        "123" to "123网盘",
        "magnet" to "磁力",
        "ed2k" to "电驴",
        "others" to "其他",
    )

    /** 结果排序优先级：quark, baidu, aliyun, 115, xunlei, uc, 其它。 */
    private val TYPE_ORDER = listOf(
        "quark", "baidu", "aliyun", "115", "xunlei", "uc",
    )

    /** PanSou 专用 client：连接 20s / 读写 20s。 */
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    fun typeLabel(type: String): String = TYPE_LABEL[type] ?: type

    /**
     * 按片名搜网盘资源。
     * @param keyword 片名
     * @param limitTypes 限定网盘类型（null = 全部）
     * @return 过滤空 url、按类型顺序排序（同类型保持原序）后的列表；失败返回 emptyList()
     */
    suspend fun search(keyword: String, limitTypes: List<String>? = null): List<PanSouItem> =
        withContext(Dispatchers.IO) {
            val kw = keyword.trim()
            if (kw.isBlank()) return@withContext emptyList()
            val types = limitTypes?.takeIf { it.isNotEmpty() } ?: ALL_CLOUD_TYPES
            val payload = JSONObject().apply {
                put("kw", kw)
                put("res", "merge")
                put("cloud_types", org.json.JSONArray(types))
            }.toString()
            val body = try {
                val req = Request.Builder()
                    .url(ENDPOINT)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@withContext emptyList()
                    r.body?.string() ?: ""
                }
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            val root: JSONObject = try {
                JSONObject(body)
            } catch (e: Exception) {
                return@withContext emptyList()
            }
            parseResponse(root)
        }

    /** 纯解析（供单测）：把完整响应 JSON 转成排序后的 PanSouItem 列表。 */
    fun parseResponse(root: JSONObject): List<PanSouItem> {
        val data = root.optJSONObject("data") ?: return emptyList()
        val merged = data.optJSONObject("merged_by_type") ?: return emptyList()
        val out = ArrayList<PanSouItem>()
        val keys = merged.keys()
        while (keys.hasNext()) {
            val type = keys.next()
            val list = merged.optJSONArray(type) ?: continue
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isBlank()) continue
                out.add(
                    PanSouItem(
                        type = type,
                        typeLabel = typeLabel(type),
                        url = url,
                        password = o.optString("password", "").trim().takeIf { it.isNotBlank() },
                        note = o.optString("note", "").trim().takeIf { it.isNotBlank() },
                        datetime = o.optString("datetime", "").trim().takeIf { it.isNotBlank() },
                        images = stringList(o.optJSONArray("images")),
                    )
                )
            }
        }
        return sortByType(out)
    }

    /**
     * 排序：按 [TYPE_ORDER] 顺序（quark→baidu→aliyun→115→xunlei→uc→其它），同类型内保持原序（稳定排序）。
     */
    fun sortByType(items: List<PanSouItem>): List<PanSouItem> {
        fun order(t: String): Int {
            val idx = TYPE_ORDER.indexOf(t)
            return if (idx >= 0) idx else TYPE_ORDER.size
        }
        // sortedWith 在 JVM 上是稳定排序，同 order 保持输入顺序
        return items.sortedWith(compareBy { order(it.type) })
    }

    private fun stringList(arr: org.json.JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
