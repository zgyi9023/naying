package com.yg.seedhub.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 夸克网盘转存（非官方网页接口，与 alist / quark-auto-save 等开源工具同一套）：
 * 登录 Cookie -> sharepage/token 拿 stoken -> detail 列分享根目录 -> save 转存到自己网盘根目录 -> 轮询 task。
 */
object QuarkClient {
    private const val API = "https://drive-pc.quark.cn/1/clouddrive"
    private const val PR = "pr=ucpro&fr=pc&uc_param_str="

    private fun req(cookie: String) = Request.Builder()
        .header("Cookie", cookie)
        .header("User-Agent", Http.DESKTOP_UA)
        .header("Referer", "https://pan.quark.cn/")
        .header("Accept", "application/json, text/plain, */*")

    private suspend fun call(cookie: String, path: String, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val b = req(cookie).url("$API/$path")
            if (body != null) {
                b.post(body.toString().toRequestBody("application/json".toMediaType()))
            }
            Http.client.newCall(b.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw RuntimeException("夸克接口 HTTP ${resp.code}")
                val json = runCatching { JSONObject(text) }.getOrElse {
                    throw RuntimeException("夸克接口返回异常")
                }
                val code = json.optInt("code", -1)
                if (code != 0) {
                    val msg = json.optString("message").ifBlank { json.optString("msg") }
                    throw RuntimeException(msg.ifBlank { "夸克接口错误 code=$code" })
                }
                json
            }
        }

    /** 从分享链接解析 pwd_id 与提取码（链接里 ?pwd= 优先，其次外部传入） */
    fun parseShare(url: String, code: String?): Pair<String, String>? {
        val id = Regex("""pan\.quark\.cn/s/([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1) ?: return null
        val pwd = Regex("""[?&]pwd=([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1)
            ?: code?.trim().orEmpty()
        return id to pwd
    }

    /** 检测 Cookie 是否有效（列自己网盘根目录） */
    suspend fun verifyCookie(cookie: String): Boolean = try {
        call(cookie, "file/sort?$PR&pdir_fid=0&_page=1&_size=1&_fetch_total=0&_fetch_sub_dirs=0&_sort=file_type:asc,updated_at:desc")
        true
    } catch (_: Exception) {
        false
    }

    data class QFile(val fid: String, val name: String, val isDir: Boolean, val size: Long)

    /** 列目录（fid=0 为根目录） */
    suspend fun listFiles(cookie: String, pdirFid: String = "0"): List<QFile> {
        val resp = call(
            cookie,
            "file/sort?$PR&pdir_fid=$pdirFid&_page=1&_size=200&_fetch_total=1&_fetch_sub_dirs=0" +
                "&_sort=file_type:asc,updated_at:desc"
        )
        val list = resp.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()
        val out = ArrayList<QFile>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            out.add(
                QFile(
                    fid = o.optString("fid"),
                    name = o.optString("file_name"),
                    isDir = o.optBoolean("dir", false),
                    size = o.optLong("size", 0)
                )
            )
        }
        return out.filter { it.fid.isNotBlank() && it.name.isNotBlank() }
    }

    /** 删除（进夸克回收站） */
    suspend fun delete(cookie: String, fids: List<String>) {
        val arr = JSONArray()
        fids.forEach { arr.put(it) }
        call(cookie, "file/delete?$PR", JSONObject()
            .put("action_type", 2).put("filelist", arr).put("exclude_fids", JSONArray()))
    }

    /** 改名（转存后把文件/文件夹改成中文名） */
    suspend fun rename(cookie: String, fid: String, newName: String) {
        call(cookie, "file/rename?$PR", JSONObject().put("fid", fid).put("file_name", newName))
    }

    /** 一键转存：把分享根目录全部文件/文件夹转存到自己夸克网盘根目录。返回 (条数, 新文件fid列表)。 */
    suspend fun saveShare(cookie: String, url: String, code: String?): Pair<Int, List<String>> {
        val (pwdId, passcode) = parseShare(url, code)
            ?: throw RuntimeException("不是夸克分享链接")
        // 1) stoken
        val tokenResp = call(
            cookie, "share/sharepage/token?$PR",
            JSONObject().put("pwd_id", pwdId).put("passcode", passcode)
        )
        val stoken = tokenResp.optJSONObject("data")?.optString("stoken").orEmpty()
        if (stoken.isBlank()) throw RuntimeException("拿不到分享令牌，链接可能已失效或提取码不对")
        // 2) 分享根目录列表
        val detail = call(
            cookie,
            "share/sharepage/detail?$PR&pwd_id=$pwdId&stoken=${URLEncoder.encode(stoken, "UTF-8")}" +
                "&pdir_fid=0&force=0&_page=1&_size=100&_fetch_banner=0&_fetch_share=0&_fetch_total=1" +
                "&_sort=file_type:asc,updated_at:desc"
        )
        val list = detail.optJSONObject("data")?.optJSONArray("list") ?: JSONArray()
        if (list.length() == 0) throw RuntimeException("分享里没有文件，可能已失效")
        val fidList = JSONArray()
        val fidTokenList = JSONArray()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val fid = item.optString("fid")
            val token = item.optString("share_fid_token")
            if (fid.isNotBlank() && token.isNotBlank()) {
                fidList.put(fid)
                fidTokenList.put(token)
            }
        }
        if (fidList.length() == 0) throw RuntimeException("分享文件信息不完整，无法转存")
        // 3) 转存到自己网盘根目录
        val saveResp = call(
            cookie, "share/sharepage/save?$PR",
            JSONObject()
                .put("fid_list", fidList)
                .put("fid_token_list", fidTokenList)
                .put("to_pdir_fid", "0")
                .put("pwd_id", pwdId)
                .put("stoken", stoken)
                .put("pdir_fid", "0")
                .put("scene", "link")
        )
        val taskId = saveResp.optJSONObject("data")?.optString("task_id").orEmpty()
        if (taskId.isBlank()) return fidList.length() to emptyList()
        // 4) 轮询任务完成（status==2）
        repeat(20) { i ->
            delay(800)
            val task = runCatching {
                call(cookie, "task?$PR&task_id=$taskId&retry_index=$i")
            }.getOrNull() ?: return@repeat
            val status = task.optJSONObject("data")?.optInt("status", 0) ?: 0
            if (status == 2) {
                val tops = task.optJSONObject("data")?.optJSONObject("save_as")
                    ?.optJSONArray("save_as_top_fids")
                val fids = ArrayList<String>()
                if (tops != null) for (j in 0 until tops.length()) tops.optString(j).takeIf { it.isNotBlank() }?.let { fids.add(it) }
                return fidList.length() to fids
            }
            if (status == 3) throw RuntimeException("转存任务失败，可能是网盘空间不足")
        }
        return fidList.length() to emptyList()
    }
}
