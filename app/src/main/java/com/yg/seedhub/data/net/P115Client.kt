package com.yg.seedhub.data.net

import android.net.Uri
import com.yg.seedhub.data.Settings
import com.yg.seedhub.data.model.OfflineTask
import com.yg.seedhub.data.model.CloudFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject

/**
 * 115 网盘「开放平台」(Open API) 客户端。
 *
 * 特性：
 *  - 官方 OAuth 设备码扫码登录（PKCE），用 app_id=100195125。
 *  - 磁力链接离线下载：POST /open/offline/add_task_urls（支持 magnet/http/ed2k）。
 *  - access_token 过期自动用 refresh_token 刷新。
 *
 * 说明：开放平台接口需在 https://open.115.com 用同一 app_id 的应用里，把本机出口 IP 加入白名单，
 * 否则会返回 401401xx/权限类错误。参见 README 的「115 配置」一节。
 */
class P115Client(private val settings: Settings) {

    companion object {
        private const val CLIENT_ID = "100195125"           // 社区常用的公开 AppID
        private const val QR_BASE = "https://qrcodeapi.115.com"
        private const val PRO_API = "https://proapi.115.com"
        private const val UA_PC =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126 Safari/537.36"
        // 旧版云下载接口使用的 app_ver（与 115driver 保持一致）
        private const val APP_VER = "27.0.5.7"
        // lixian 接口要求的 UA
        private const val UA_LIXIAN =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126 Safari/537.36"
    }

    class P115Exception(msg: String) : Exception(msg)

    /** 115 Cookie 检测结果 */
    data class CookieCheckResult(
        val ok: Boolean,
        val message: String,       // 结论/错误原因
        val userName: String? = null,
        val vip: Boolean = false,
        val userId: String? = null,
    )

    /**
     * 只读检测 115 网页 Cookie 是否有效：请求 my.115.com 导航接口，返回账号信息。
     * 不创建任何任务、不改动网盘。
     */
    suspend fun verifyWebCookie(): CookieCheckResult = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115)
            ?: return@withContext CookieCheckResult(false, "未配置 115 网页 Cookie")
        val req = Request.Builder()
            .url("https://my.115.com/?ct=ajax&ac=nav&_=${System.currentTimeMillis() / 1000}")
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .get().build()
        val json = try { exec(req) } catch (e: Exception) {
            return@withContext CookieCheckResult(false, "网络错误：${e.message}")
        }
        val state = json.optBoolean("state", false)
        if (!state) {
            val msg = json.optString("error", json.optString("error_msg", json.optString("msg", "Cookie 无效")))
            val errno = json.optInt("errno", 0)
            val reason = when {
                errno == 99 || msg.contains("登录") -> "Cookie 已过期或未登录，请重新获取"
                else -> msg.ifBlank { "Cookie 无效" }
            }
            return@withContext CookieCheckResult(false, reason)
        }
        val data = json.optJSONObject("data")
        val name = data?.optString("user_name", "")?.takeIf { it.isNotBlank() }
        val uid = data?.optString("user_id", "")?.takeIf { it.isNotBlank() && it != "0" }
        val vip = (data?.optInt("vip", 0) ?: 0) > 0 || (data?.optInt("forever", 0) ?: 0) > 0
        if (!uid.isNullOrBlank()) settings.cookie115Uid = uid
        CookieCheckResult(
            ok = true,
            message = "Cookie 有效",
            userName = name,
            vip = vip,
            userId = uid
        )
    }


    // ---------- 登录：设备码 + PKCE ----------

    data class DeviceLogin(val uid: String, val qrUrl: String, val time: Long, val sign: String)

    /** 第 1 步：申请设备码，拿到二维码内容 */
    suspend fun startDeviceLogin(): DeviceLogin = withContext(Dispatchers.IO) {
        val codeVerifier = randomVerifier()
        // App 里保存本次 verifier（内存即可，登录回调会用到）
        pendingVerifier = codeVerifier
        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("code_challenge", codeChallenge(codeVerifier))
            .add("code_challenge_method", "sha256")
            .build()
        val req = Request.Builder().url("$QR_BASE/open/authDeviceCode")
            .header("User-Agent", UA_PC).post(body).build()
        val json = exec(req)
        val data = json.getJSONObject("data")
        DeviceLogin(
            uid = data.getString("uid"),
            qrUrl = data.optString("qrcode"),
            time = data.optLong("time"),
            sign = data.optString("sign")
        )
    }

    /** 第 2 步：轮询状态。返回 null=等待，true=完成 */
    suspend fun pollDeviceLogin(d: DeviceLogin): Boolean = withContext(Dispatchers.IO) {
        val url = Uri.parse("$QR_BASE/get/status/").buildUpon()
            .appendQueryParameter("uid", d.uid)
            .appendQueryParameter("time", d.time.toString())
            .appendQueryParameter("sign", d.sign)
            .build().toString()
        val req = Request.Builder().url(url).header("User-Agent", UA_PC).get().build()
        val json = exec(req)
        val status = json.optJSONObject("data")?.optInt("status", 0) ?: 0
        when (status) {
            2 -> { finishDeviceLogin(d); true }
            -1 -> throw P115Exception("二维码已过期，请重新获取")
            -2 -> throw P115Exception("已在手机上取消授权")
            else -> false
        }
    }

    /** 第 3 步：用 uid + code_verifier 换 token */
    private suspend fun finishDeviceLogin(d: DeviceLogin) = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("uid", d.uid)
            .add("code_verifier", pendingVerifier ?: "")
            .build()
        val req = Request.Builder().url("$QR_BASE/open/deviceCodeToToken")
            .header("User-Agent", UA_PC).post(body).build()
        val json = exec(req)
        val data = json.getJSONObject("data")
        settings.accessToken = data.optString("access_token")
        settings.refreshToken = data.optString("refresh_token")
        val expiresIn = data.optLong("expires_in", 7200)
        settings.tokenExpireAt = System.currentTimeMillis() / 1000 + expiresIn
    }

    /** 使用 refresh_token 刷新 access_token */
    private suspend fun refreshAccess(): Boolean = withContext(Dispatchers.IO) {
        val rt = settings.refreshToken ?: return@withContext false
        val body = FormBody.Builder().add("refresh_token", rt).build()
        val req = Request.Builder().url("$QR_BASE/open/refreshToken")
            .header("User-Agent", UA_PC).post(body).build()
        try {
            val json = exec(req)
            val data = json.getJSONObject("data")
            settings.accessToken = data.optString("access_token")
            data.optString("refresh_token").takeIf { it.isNotBlank() }?.let { settings.refreshToken = it }
            settings.tokenExpireAt = System.currentTimeMillis() / 1000 + data.optLong("expires_in", 7200)
            true
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun validToken(): String {
        val at = settings.accessToken
        val now = System.currentTimeMillis() / 1000
        if (at.isNullOrBlank() || now >= settings.tokenExpireAt - 60) {
            if (!refreshAccess()) throw P115Exception("登录已过期，请重新在设置里扫码登录 115")
        }
        return settings.accessToken!!
    }

    // ---------- 离线下载 ----------

    /** 把磁力/链接加入 115 离线下载。返回成功加入的数量。 */
    suspend fun addOfflineUrls(urls: List<String>): JSONObject = withContext(Dispatchers.IO) {
        val token = validToken()
        val form = FormBody.Builder().add("urls", urls.joinToString("\n"))
        settings.savePathId?.let { form.add("wp_path_id", it) }
        val req = Request.Builder().url("$PRO_API/open/offline/add_task_urls")
            .header("Authorization", "Bearer $token")
            .header("User-Agent", UA_PC)
            .post(form.build()).build()
        val json = exec(req)
        if (json.optInt("state", 1) != 1 && !json.optBoolean("state", false)) {
            throw P115Exception(json.optString("message", json.optString("error", "加入离线失败")))
        }
        json
    }

    /** 查询离线任务列表 */
    suspend fun listOfflineTasks(page: Int = 1): List<OfflineTask> = withContext(Dispatchers.IO) {
        val token = validToken()
        val url = "$PRO_API/open/offline/get_task_list?page=$page"
        val req = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", UA_PC).get().build()
        val json = exec(req)
        val data = json.optJSONObject("data")
        val arr = data?.optJSONArray("tasks") ?: data?.optJSONArray("list")
        val out = ArrayList<OfflineTask>()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                OfflineTask(
                    infoHash = o.optString("info_hash", o.optString("infoHash")),
                    name = o.optString("name", o.optString("file_name", "")),
                    size = o.optLong("size", 0),
                    status = o.optInt("status", 0),
                    percent = o.optDouble("percent_done", o.optDouble("percent", 0.0))
                )
            )
        }
        out
    }

    /**
     * 拉取最近若干页离线任务的 infoHash 集合（小写 40 位 hex），用于「已存」零误判比对。
     * 依赖开放平台 token（网页 Cookie 通道无此接口）。失败或未登录返回空集，不阻断主流程。
     */
    suspend fun offlineInfoHashes(maxPages: Int = 2): Set<String> = withContext(Dispatchers.IO) {
        val out = HashSet<String>()
        try {
            for (p in 1..maxPages) {
                val tasks = listOfflineTasks(p)
                if (tasks.isEmpty()) break
                tasks.forEach { t ->
                    val h = t.infoHash?.trim()?.lowercase()
                    if (!h.isNullOrBlank() && h.length >= 32) out.add(h)
                }
            }
        } catch (_: Exception) { }
        out
    }

    // ---------- 离线下载（网页 Cookie 通道，无需开放平台应用） ----------

    /**
     * 用 115 旧版云下载接口（lixian.115.com/lixianssp/?ac=add_task_urls）把磁力加入离线下载。
     * 只需网页登录后的 Cookie（UID/CID/SEID/KID）。
     *
     * 实现：调用网页版「云下载」明文表单接口 `clouddownload.115.com/web/?ac=add_task_url`
     * （form: url / wp_path_id），与网页端「离线下载」一致，无需加密。
     *
     * 注意：早年那条 `/lixianssp/?ac=add_task_urls` 走的是 m115 RSA 加密，一旦密钥过期就会返回
     * 纯文本 `decode fail!`（不是 JSON）——所以不要用那条。
     *
     * @return 已成功加入的数量；全部失败则抛 P115Exception（带 115 返回的真实原因）。
     */
    suspend fun addOfflineUrlsViaWebCookie(urls: List<String>): Int = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
        var ok = 0
        var lastErr = ""
        for (u in urls) {
            val form = FormBody.Builder().add("url", u)
            settings.savePathId?.let { form.add("wp_path_id", it) }
            val req = Request.Builder()
                .url("https://clouddownload.115.com/web/?ac=add_task_url")
                .header("Cookie", cookie)
                .header("User-Agent", UA_LIXIAN)
                .header("Referer", "https://115.com/")
                .post(form.build())
                .build()

            val json = try { exec(req) } catch (e: P115Exception) { throw e }
            val state = json.optBoolean("state", false)
            if (state) {
                ok++
            } else {
                val msg = json.optString("error_msg", json.optString("error", json.optString("msg", "加入失败")))
                val errno = json.optInt("errno", 0)
                lastErr = msg
                when {
                    // 登录失效
                    errno == 99 || msg.contains("登录") ->
                        throw P115Exception(msg + "（115 Cookie 已过期，请重新粘贴）")
                    // 911 = 请验证账号（需要先在网页/客户端通过安全验证）
                    errno == 911 || msg.contains("验证") ->
                        throw P115Exception("115 要求验证账号：请先在 115 App 或网页版登录并完成一次安全验证后重试")
                }
            }
        }
        if (ok == 0 && urls.isNotEmpty()) throw P115Exception(lastErr.ifBlank { "加入离线失败" })
        ok
    }

    // ---------- 网盘文件检索（用于“已存”标记） ----------

    /**
     * 浏览 115 网盘某个目录下的文件/文件夹（网页接口 webapi，只需网页 Cookie）。
     *
     * ⚠️ 115 的 WAF 会按「Host+出口IP」对请求密度限流：短时间猛打会返回 HTTP 405(HTML)。
     * 因此这里：① 请求前走全局节流闸（≤约 3~4 次/秒，避免扫描整盘时被封）；
     * ② 命中 405/非 JSON 时做指数退避重试（常见封禁需等十几秒到几分钟解除）。
     * 注意：405 是「限流/风控」，不是 cookie 失效，也不是接口迁移。
     * @param cid 目录 id，0 为根；type=0 全部、4 仅视频。
     */
    suspend fun listCloudFiles(cid: String = "0", type: Int = 0): List<CloudFile> =
        withContext(Dispatchers.IO) {
            val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
            val q = listOf(
                "aid=1", "cid=$cid", "o=file_name", "asc=1", "offset=0", "limit=1000", "show_dir=1",
                "type=$type", "record_open_time=0", "fc_mix=0"
            ).joinToString("&")
            val url = "https://webapi.115.com/files?$q"

            fun isRateLimited(msg: String?) = msg != null &&
                (msg.contains("HTTP 405") || msg.contains("HTTP 429") || msg.contains("非预期内容"))

            var json: JSONObject? = null
            var lastErr: Exception? = null
            val delays = longArrayOf(600, 1500, 3000, 6000, 12000, 20000)
            for (attempt in 0..delays.size) {
                try {
                    p115Throttle()               // 全局节流，避免猛打触发 WAF
                    val req = Request.Builder().url(url)
                        .header("Cookie", cookie)
                        .header("User-Agent", UA_PC)
                        .header("Referer", "https://115.com/")
                        .get().build()
                    val j = exec(req)
                    if (j.optBoolean("state", false)) { json = j; break }
                    // 业务态失败（cookie 失效等）——不重试
                    throw P115Exception(j.optString("error", j.optString("error_msg", "读取目录失败")))
                } catch (e: P115Exception) {
                    if (isRateLimited(e.message) && attempt < delays.size) {
                        lastErr = e; kotlinx.coroutines.delay(delays[attempt]); continue
                    }
                    throw e
                } catch (e: Exception) {
                    if (isRateLimited(e.message) && attempt < delays.size) {
                        lastErr = e; kotlinx.coroutines.delay(delays[attempt]); continue
                    }
                    lastErr = e; break
                }
            }
            val j = json ?: throw P115Exception(
                if (isRateLimited(lastErr?.message))
                    "115 读取太频繁被限流了，请等 30–60 秒再点「刷新」（已自动重试仍未放行）。"
                else "读取网盘失败：${lastErr?.message ?: "无法连接 115"}"
            )
            val arr = j.optJSONArray("data") ?: return@withContext emptyList()
            val out = ArrayList<CloudFile>(arr.length())
            val videoExts = setOf("mkv","mp4","avi","ts","m2ts","mov","wmv","flv","rmvb","webm","mpg","mpeg","iso")
            val subExts = setOf("srt","ass","ssa","sub","idx","vtt","sup")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val isDir = o.optInt("is_dir", 0) == 1 || o.optInt("cid", 0) > 0 && o.optInt("fid", 0) == 0 && o.has("cid") && !o.has("fid")
                val name = o.optString("n", o.optString("name", ""))
                if (name.isBlank()) continue
                val ext = name.substringAfterLast('.', "").lowercase()
                val isVideo = !isDir && ext in videoExts
                val isSub = ext in subExts
                val id = o.optString("fid", "").ifBlank { o.optString("cid", "") }
                if (id.isBlank()) continue
                out.add(
                    CloudFile(
                        id = id, name = name, isDir = isDir,
                        size = o.optLong("s", o.optLong("size", 0)),
                        pickCode = o.optString("pc", o.optString("pick_code", "")).ifBlank { null },
                        parentId = o.optString("pid", cid),
                        isVideo = isVideo, isSubtitle = isSub,
                    )
                )
            }
            out
        }

    // 全局请求节流：串行化 + 最小间隔，保证整盘递归扫描时不至于把 115 打到封禁。
    @Volatile private var lastCallAt = 0L
    private val callLock = Any()
    private fun p115Throttle() {
        synchronized(callLock) {
            val now = System.currentTimeMillis()
            val gap = now - lastCallAt
            val minGap = 180L   // ~5.5 次/秒（推广扫描并行化后仍靠此闸防 WAF）
            if (gap in 0 until minGap) {
                try { Thread.sleep(minGap - gap) } catch (_: InterruptedException) {}
            }
            lastCallAt = System.currentTimeMillis()
        }
    }

    /**
     * 递归扫描整盘（或指定根目录）下的所有视频文件，并回填每个视频所在的文件夹路径。
     *
     * 实现：BFS 逐目录调用 [listCloudFiles]；文件夹入队并记录深度（超过 [maxDepth] 不再下钻）；
     * 视频文件（isVideo=true）收集，命中 [maxFiles] 即提前停止（防止超大网盘卡死）。
     * 去重：同一 id 只收一次（防目录循环/软链重复）；失败或无权限的目录跳过，不中断整体扫描。
     *
     * @param rootCid  起始目录 cid，"0" 为根目录
     * @param maxDepth 最大递归深度（rootCid 自身为第 0 层）
     * @param maxFiles 最多收集的视频数量，达到即提前停止
     * @param onProgress 每扫完一个目录回调 (已扫描目录数, 已找到视频数)
     * @return 视频列表；每个元素的 [CloudFile.path] 是其所在文件夹路径（根目录下为 ""）
     */
    suspend fun listVideosRecursive(
        rootCid: String = "0",
        maxDepth: Int = 6,
        maxFiles: Int = 500,
        onProgress: (scanned: Int, found: Int) -> Unit = { _, _ -> },
    ): List<CloudFile> = withContext(Dispatchers.IO) {
        if (sanitizeCookie(settings.cookie115) == null) {
            throw P115Exception("未配置 115 网页 Cookie")
        }

        data class DirNode(val cid: String, val path: String, val depth: Int)

        val videos = ArrayList<CloudFile>()
        val seenDirs = HashSet<String>()     // 已入队/已扫的目录 cid，防循环
        val seenFiles = HashSet<String>()    // 已收视频 id，防重复
        val queue = ArrayDeque<DirNode>()

        seenDirs.add(rootCid)
        queue.addLast(DirNode(rootCid, "", 0))

        var scannedDirs = 0

        while (queue.isNotEmpty() && videos.size < maxFiles) {
            val node = queue.removeFirst()
            scannedDirs++

            // 单目录失败（无权限/网络/被限流）跳过，不崩整体
            val children = try {
                listCloudFiles(node.cid)
            } catch (_: Exception) {
                onProgress(scannedDirs, videos.size)
                continue
            }

            for (f in children) {
                if (f.isDir) {
                    // 目录：未超深度、未访问过才入队
                    if (node.depth + 1 <= maxDepth && seenDirs.add(f.id)) {
                        val childPath =
                            if (node.path.isEmpty()) f.name else "${node.path}/${f.name}"
                        queue.addLast(DirNode(f.id, childPath, node.depth + 1))
                    }
                } else if (f.isVideo) {
                    if (!seenFiles.add(f.id)) continue
                    // 复制一份并回填所在文件夹路径（当前 node.path 即该视频所在目录）
                    videos.add(f.copy(path = node.path, titleEn = f.name.substringBeforeLast('.')))
                    if (videos.size >= maxFiles) break
                }
            }

            onProgress(scannedDirs, videos.size)
        }

        videos
    }

    /**
     * 递归收集指定目录（含所有子目录）下的**全部文件**（不含目录），带所在文件夹路径。
     * 用于「去除小文件」扫描：需要看到视频以外的文件（txt/jpg/nfo/样片等）。
     * 单目录失败跳过，不崩；命中 maxFiles 提前停。
     */
    suspend fun listAllFilesRecursive(
        rootCid: String = "0",
        maxDepth: Int = 8,
        maxFiles: Int = 5000,
        onProgress: (scanned: Int, found: Int) -> Unit = { _, _ -> },
    ): List<CloudFile> = withContext(Dispatchers.IO) {
        if (sanitizeCookie(settings.cookie115) == null) throw P115Exception("未配置 115 网页 Cookie")
        data class DirNode(val cid: String, val path: String, val depth: Int)
        val files = ArrayList<CloudFile>()
        val seenDirs = HashSet<String>()
        val seenFiles = HashSet<String>()
        val queue = ArrayDeque<DirNode>()
        seenDirs.add(rootCid); queue.addLast(DirNode(rootCid, "", 0))
        var scannedDirs = 0
        while (queue.isNotEmpty() && files.size < maxFiles) {
            val node = queue.removeFirst(); scannedDirs++
            val children = try { listCloudFiles(node.cid) } catch (_: Exception) { onProgress(scannedDirs, files.size); continue }
            for (f in children) {
                if (f.isDir) {
                    if (node.depth + 1 <= maxDepth && seenDirs.add(f.id)) {
                        val cp = if (node.path.isEmpty()) f.name else "${node.path}/${f.name}"
                        queue.addLast(DirNode(f.id, cp, node.depth + 1))
                    }
                } else {
                    if (!seenFiles.add(f.id)) continue
                    files.add(f.copy(path = node.path))
                    if (files.size >= maxFiles) break
                }
            }
            onProgress(scannedDirs, files.size)
        }
        files
    }

    /**
     * 批量重命名文件。参数：fileId -> 新文件名（含扩展名，否则会被截断）。
     * 网页接口 POST /files/batch_rename，只需网页 Cookie。
     * @return 服务端原始响应 JSON
     */
    suspend fun renameFiles(renames: Map<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
        if (renames.isEmpty()) return@withContext JSONObject().put("state", true)
        val form = FormBody.Builder()
        renames.forEach { (fid, name) -> form.add("files_new_name[$fid]", name) }
        val req = Request.Builder()
            .url("https://webapi.115.com/files/batch_rename")
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .post(form.build())
            .build()
        val json = exec(req)
        if (!json.optBoolean("state", false)) {
            val err = json.optString("error", json.optString("error_msg", "重命名失败"))
            throw P115Exception(err)
        }
        json
    }

    /**
     * 批量删除文件/目录（网页接口 POST /rb/delete，进回收站，可恢复）。
     * @return 服务端原始响应
     */
    suspend fun deleteFiles(ids: List<String>): JSONObject = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
        if (ids.isEmpty()) return@withContext JSONObject().put("state", true)
        val form = FormBody.Builder()
        ids.forEachIndexed { i, id -> form.add("fid[$i]", id) }
        val req = Request.Builder()
            .url("https://webapi.115.com/rb/delete")
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .post(form.build())
            .build()
        val json = exec(req)
        if (!json.optBoolean("state", false)) {
            throw P115Exception(json.optString("error", json.optString("error_msg", "删除失败")))
        }
        json
    }

    /**
     * 批量移动文件/目录到目标目录（网页接口 POST /files/move，只需网页 Cookie）。
     * 实测：form 用 `fid[0]=id`、目标 `pid=toCid`，返回 `{"state":true,"error":"","errno":""}`，
     * 无需 user_id/timestamp/data 等额外签名参数。
     *
     * @param ids   要移动的文件/目录 id 列表（fid 或 cid 均可）
     * @param toCid 目标目录 id，根目录为 "0"
     * @return 服务端原始响应 JSON
     */
    suspend fun moveFiles(ids: List<String>, toCid: String): JSONObject = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
        if (ids.isEmpty()) return@withContext JSONObject().put("state", true)
        val form = FormBody.Builder()
        ids.forEachIndexed { i, id -> form.add("fid[$i]", id) }
        form.add("pid", toCid)
        val req = Request.Builder()
            .url("https://webapi.115.com/files/move")
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .post(form.build())
            .build()
        val json = exec(req)
        if (!json.optBoolean("state", false)) {
            val err = json.optString("error", json.optString("error_msg", "移动失败"))
            throw P115Exception(err.ifBlank { "移动失败" })
        }
        json
    }

    /**
     * 在指定目录下新建文件夹（网页接口 POST /files/add，只需网页 Cookie）。
     * 实测：form `pid=parentCid&cname=name` 即可，返回 `{"state":true,...,"cid":"..."}`，
     * 新目录 cid 在顶层 `cid`（也兼容 data.cid / file_id）。
     *
     * @return 服务端原始响应 JSON（含新建目录的 cid）
     */
    suspend fun createFolder(parentCid: String, name: String): JSONObject = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: throw P115Exception("未配置 115 网页 Cookie")
        if (name.isBlank()) throw P115Exception("文件夹名不可为空")
        val form = FormBody.Builder()
            .add("pid", parentCid)
            .add("cname", name)
        val req = Request.Builder()
            .url("https://webapi.115.com/files/add")
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .post(form.build())
            .build()
        val json = exec(req)
        if (!json.optBoolean("state", false)) {
            val err = json.optString("error", json.optString("error_msg", "新建文件夹失败"))
            throw P115Exception(err.ifBlank { "新建文件夹失败" })
        }
        // 方便调用方直接取 cid，统一补一个顶层 cid（若服务端只给了 data.cid / file_id）
        val cid = json.optString("cid", "").ifBlank {
            json.optJSONObject("data")?.optString("cid", "") ?: ""
        }.ifBlank { json.optString("file_id", "") }
        if (cid.isNotBlank() && json.optString("cid", "").isBlank()) {
            json.put("cid", cid)
        }
        json
    }

    // ---------- 网盘文件检索（用于“已存”标记） ----------
    // 注：以下为 115 网盘文件搜索（“已存”标记用）

    /**
     * 用 115 网页搜索接口按关键词查找网盘里已存在的文件，返回匹配到的文件名集合（小写）。
     * 只读操作。失败返回空集（不阻断 UI）。
     */
    suspend fun searchExistingNames(keyword: String): Set<String> = withContext(Dispatchers.IO) {
        val cookie = sanitizeCookie(settings.cookie115) ?: return@withContext emptySet()
        val kw = keyword.trim()
        if (kw.isBlank()) return@withContext emptySet()
        val url = "https://webapi.115.com/files/search?" + listOf(
            "aid=7", "cid=0", "format=json", "offset=0", "limit=50",
            "search_value=" + java.net.URLEncoder.encode(kw, "UTF-8"),
            "type=0", "count_folders=1", "o=file_name", "asc=1"
        ).joinToString("&")
        val req = Request.Builder().url(url)
            .header("Cookie", cookie)
            .header("User-Agent", UA_LIXIAN)
            .header("Referer", "https://115.com/")
            .get().build()
        val json = try { exec(req) } catch (e: Exception) { return@withContext emptySet() }
        val arr = json.optJSONArray("data") ?: return@withContext emptySet()
        val out = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val n = o.optString("n", o.optString("name", ""))
            if (n.isNotBlank()) out.add(n.lowercase())
        }
        out
    }

    /** 从 115 的 my.115.com 导航接口取 user_id（加密请求里需要 uid）。Cookie 里若有 UID 也可兜底。 */
    private fun resolveUid(cookie: String): String {
        settings.cookie115Uid?.let { return it }
        try {
            val req = Request.Builder()
                .url("https://my.115.com/?ct=ajax&ac=nav&_=${System.currentTimeMillis() / 1000}")
                .header("Cookie", cookie)
                .header("User-Agent", UA_LIXIAN)
                .header("Referer", "https://115.com/")
                .get().build()
            val json = exec(req)
            val data = json.optJSONObject("data")
            val uid = data?.optString("user_id", "")?.takeIf { it.isNotBlank() && it != "0" }
                ?: data?.optString("uid", "")
            if (!uid.isNullOrBlank()) { settings.cookie115Uid = uid; return uid }
        } catch (_: Exception) { /* 落到下面的兜底 */ }
        // 兜底：Cookie 里的 UID
        val fromCookie = Regex("(?:^|;\\s*)UID=([^;]+)").find(cookie)?.groupValues?.get(1)?.trim()
        return fromCookie ?: throw P115Exception("无法获取 115 账号 uid，请在设置里重新粘贴网页 Cookie")
    }

    /**
     * 批量查询：对一组影片关键词并发搜索 115 网盘，返回 关键词 -> 文件名集合。
     * 只读操作，带并发上限，失败的关键词返回空集。
     */
    suspend fun searchMany(keywords: List<String>, concurrency: Int = 3): Map<String, Set<String>> =
        withContext(Dispatchers.IO) {
            val result = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
            val sem = Semaphore(concurrency)
            kotlinx.coroutines.coroutineScope {
                keywords.forEach { kw ->
                    launch {
                        sem.withPermit {
                            result[kw] = try { searchExistingNames(kw) } catch (e: Exception) { emptySet() }
                        }
                    }
                }
            }
            result
        }

    /** 规整 Cookie 供 HTTP 头使用：去掉换行/制表/Cookie: 前缀，转成 "; " 分隔。 */
    private fun sanitizeCookie(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = Settings.normalizeCookie(raw)
        return cleaned.takeIf { it.isNotBlank() }
    }

    // ---------- helpers ----------

    private fun exec(req: Request): JSONObject = try {
        Http.client.newCall(req).execute().use { r ->
            val body = r.body?.string() ?: "{}"
            try {
                JSONObject(body)
            } catch (e: Exception) {
                // 服务端可能返回非 JSON（如纯文本 decode fail! / HTML 挑战页），给出可读错误而不是崩在 JSONObject
                val snippet = body.trim().take(120).ifBlank { "（空响应）" }
                throw P115Exception("115 返回了非预期内容（HTTP ${r.code}）：$snippet")
            }
        }
    } catch (e: P115Exception) {
        throw e
    } catch (e: Exception) {
        throw P115Exception("网络错误：${e.message}")
    }

    private fun randomVerifier(): String {
        val bytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun codeChallenge(verifier: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP)
    }

    /** 记录本次 PKCE verifier（与 code_challenge 配对），仅进程内有效 */
    @Volatile
    private var pendingVerifier: String? = null
}
