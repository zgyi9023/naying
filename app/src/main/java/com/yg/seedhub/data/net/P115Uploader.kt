package com.yg.seedhub.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.jpountz.lz4.LZ4Factory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

// =====================================================================================
// 115「网页 Cookie 上传」协议实现（严格照 docs/115-upload-protocol.md）
//
// 纯逻辑工具函数放在文件顶层并用 internal 修饰，方便 JVM 单测直接调用（不联网、不 mock）。
// =====================================================================================

// ---------- 协议常量（来自 p115cipher） ----------
internal const val MD5_SALT = "Qclm8MGWUv59TnrR0XPg"
internal const val CRC_SALT = "^j>WD3Kr?J2gLFjD4W2y@"
internal const val APP_VERSION = "36.2.28"
internal const val APPID = 0

/** initupload / gettoken 请求要求的 App UA（文档里的 app UA）。 */
internal const val APP_UA =
    "Mozilla/5.0 115disk/36.2.28 115Browser/36.2.28 115wangpan_android/36.2.28"

/** OSS 上传目标 host（占位符由运行环境替换成真实 bucket 前缀）。 */
internal const val OSS_HOST = "fhnfile.oss-cn-shenzhen.aliyuncs.com"

/** 默认 OSS bucket 名（用于 V1 签名 CanonicalizedResource 的 "/bucket/object"）。 */
internal const val DEFAULT_BUCKET = "fhnfile"

internal val AES_KEY = hexToBytes("FB1A19D652F5AAF7BC651D0F69BF422F")
internal val AES_IV = hexToBytes("69BF422F49960550A0AD44EC3446CB4C")
internal val AES_PUBKEY = hexToBytes(
    "1D030E80A178DCEECECDA377DE128D8ED9DDCF55AE61ED46EA121A1CFC81"
)

// ---------- 字节 / 十六进制 ----------

internal fun hexToBytes(hex: String): ByteArray {
    val s = hex.replace(" ", "").replace("\n", "").trim()
    require(s.length % 2 == 0) { "非法 hex 长度：${s.length}" }
    val out = ByteArray(s.length / 2)
    for (i in out.indices) {
        val hi = Character.digit(s[i * 2], 16)
        val lo = Character.digit(s[i * 2 + 1], 16)
        require(hi >= 0 && lo >= 0) { "非法 hex 字符 @${i * 2}" }
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}

internal fun toHexLower(b: ByteArray): String =
    b.joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun toHexUpper(b: ByteArray): String =
    b.joinToString("") { "%02X".format(it.toInt() and 0xff) }

/** SHA1(bytes) → 40 位大写 hex。 */
internal fun sha1HexUpper(bytes: ByteArray): String =
    toHexUpper(MessageDigest.getInstance("SHA-1").digest(bytes))

private fun sha1HexLowerOfString(s: String): String =
    toHexLower(MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.US_ASCII)))

private fun md5HexLowerOfString(s: String): String =
    toHexLower(MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.US_ASCII)))

// ---------- AES / CRC / ECDH ----------

/** AES/CBC/PKCS7（Java 里 PKCS5Padding 等价于 PKCS7 对分块数据）加密。 */
internal fun aesEncrypt(bytes: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
    return cipher.doFinal(bytes)
}

/** AES/CBC/PKCS7 解密（单测对称自检用）。 */
internal fun aesDecrypt(bytes: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    // 115 响应密文不保证 16 字节对齐（尾部可能有多余字节），截断到 len & -16 再解（同 p115cipher）。
    val n = bytes.size and (-16)
    // 用 NoPadding 避免末块严格校验抛异常；解出后再按 p115cipher 的“宽松去填充”处理（pad 无效则原样保留）。
    val cipher = Cipher.getInstance("AES/CBC/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
    val dec = cipher.doFinal(bytes, 0, n)
    if (dec.isEmpty()) return dec
    val pad = dec[dec.size - 1].toInt() and 0xff
    if (pad in 1..16 && dec.size >= pad) {
        var ok = true
        for (i in dec.size - pad until dec.size) if ((dec[i].toInt() and 0xff) != pad) { ok = false; break }
        if (ok) return dec.copyOf(dec.size - pad)
    }
    return dec
}

/**
 * ecdh_encode_token(t)：
 * token = AES_PUBKEY[0:15] + 00 73 00 00 00 + t(4 LE) + AES_PUBKEY[15:30] + 00 01 00 00 00
 * token += CRC32(CRC_SALT + token) 的 4 字节小端
 * k_ec  = base64(token)
 *
 * 用 okio 做 base64（纯 JVM，单测可用；也比 java.util.Base64 兼容 minSdk 24/25）。
 */
internal fun ecdhEncodeToken(timestamp: Long): String {
    val head = AES_PUBKEY.copyOfRange(0, 15)
    val second = AES_PUBKEY.copyOfRange(15, 30)
    val tBytes = byteArrayOf(
        (timestamp and 0xff).toByte(),
        ((timestamp ushr 8) and 0xff).toByte(),
        ((timestamp ushr 16) and 0xff).toByte(),
        ((timestamp ushr 24) and 0xff).toByte(),
    )
    val out = ByteArrayOutputStream()
    out.write(head)
    out.write(byteArrayOf(0x00, 0x73, 0x00, 0x00, 0x00))
    out.write(tBytes)
    out.write(second)
    out.write(byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00))
    val token = out.toByteArray()

    val crc = CRC32()
    crc.update(CRC_SALT.toByteArray(Charsets.US_ASCII))
    crc.update(token)
    val v = crc.value
    val crcBytes = byteArrayOf(
        (v and 0xff).toByte(),
        ((v ushr 8) and 0xff).toByte(),
        ((v ushr 16) and 0xff).toByte(),
        ((v ushr 24) and 0xff).toByte(),
    )
    val finalBytes = token + crcBytes
    return finalBytes.toByteString().base64()
}

// ---------- lz4 自定义分帧解压 ----------

/**
 * 115 initupload 响应的自定义 lz4 分帧解压：
 * while src 非空且 len(src)>2 且 n = src[0] + (src[1]<<8) > 0：
 *    out += lz4_block_decompress(src[2 : 2+n], maxOutputSize=0x2000)
 *    src = src[2+n:]
 *
 * 用 net.jpountz LZ4 SafeDecompressor（无需预知原始长度，maxDestLen=0x2000）。
 * 空输入返回空；头部长 n 与实际剩余字节不匹配时安全停止（不抛/不越界）。
 */
internal fun lz4FrameDecompress(bytes: ByteArray): ByteArray {
    if (bytes.isEmpty()) return ByteArray(0)
    val factory = LZ4Factory.fastestInstance()
    val decompressor = factory.safeDecompressor()
    val out = ByteArrayOutputStream()
    var off = 0
    val maxOut = 0x2000
    while (off + 2 <= bytes.size) {
        val n = (bytes[off].toInt() and 0xff) or ((bytes[off + 1].toInt() and 0xff) shl 8)
        if (n <= 0) break
        if (off + 2 + n > bytes.size) break // 长度不符：安全停止
        val dest = ByteArray(maxOut)
        val written = try {
            decompressor.decompress(bytes, off + 2, n, dest, 0, maxOut)
        } catch (_: Exception) {
            break // 坏块：停止，返回已解出的部分
        }
        out.write(dest, 0, written)
        off += 2 + n
    }
    return out.toByteArray()
}

// ---------- OSS V1 签名 ----------

/**
 * 阿里云 OSS V1 StringToSign：
 *   "PUT\n\n" + ContentType + "\n" + Date + "\n" + CanonicalizedOSSHeaders + "/" + bucket + "/" + object
 *
 * CanonicalizedOSSHeaders = 所有 x-oss-* 头按 key 小写排序，逐行 "key:value\n"。
 */
internal fun ossStringToSign(
    contentType: String,
    date: String,
    ossHeaders: Map<String, String>,
    bucket: String,
    objectKey: String,
): String {
    val canonical = ossHeaders.entries
        .filter { it.key.trim().lowercase().startsWith("x-oss-") }
        .sortedBy { it.key.trim().lowercase() }
        .joinToString("") { "${it.key.trim().lowercase()}:${it.value.trim()}\n" }
    return "PUT\n\n$contentType\n$date\n$canonical/$bucket/$objectKey"
}

// ---------- 请求体 urlencode / payload ----------

/** RFC3986 百分号编码（UTF-8 字节，空格用 '+'），保持与服务端解析一致。 */
internal fun urlEncode(s: String): String {
    val sb = StringBuilder()
    for (b in s.toByteArray(Charsets.UTF_8)) {
        val c = b.toInt() and 0xff
        val ch = c.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
            ch == '-' || ch == '_' || ch == '.' || ch == '~'
        ) {
            sb.append(ch)
        } else if (c == 0x20) {
            sb.append('+')
        } else {
            sb.append('%').append("%02X".format(c))
        }
    }
    return sb.toString()
}

internal class PreparedUpload(
    val data: ByteArray,     // AES 密文字节（initupload 的 body）
    val kEc: String,         // ecdh token（base64），拼进 URL 的 k_ec
    val t: Long,
    val sig: String,
    val token: String,
)

/**
 * make_upload_payload：组 payload 字典 → 算 sig / token / t → urlencode(只拼非空, 按 key 排序) → AES 加密。
 * 严格对照 docs/115-upload-protocol.md §1。
 */
internal fun makeUploadPayload(
    userid: Long,
    userkey: String,
    filename: String,
    filesize: Long,
    fileSha1Upper: String,
    cid: String,
    appVersion: String = APP_VERSION,
    timestamp: Long = System.currentTimeMillis() / 1000,
): PreparedUpload {
    val target = "U_1_$cid"

    // ---- sig ----
    val sigDigest = MessageDigest.getInstance("SHA-1")
    sigDigest.update(userkey.toByteArray(Charsets.US_ASCII))
    sigDigest.update(
        sha1HexLowerOfString("$userid$fileSha1Upper${target}0").toByteArray(Charsets.US_ASCII)
    )
    sigDigest.update("000000".toByteArray(Charsets.US_ASCII))
    val sig = toHexUpper(sigDigest.digest())

    // ---- token ----
    val signKey = ""
    val signVal = ""
    val tokenDigest = MessageDigest.getInstance("MD5")
    tokenDigest.update(MD5_SALT.toByteArray(Charsets.US_ASCII))
    tokenDigest.update(
        "$fileSha1Upper$filesize$signKey$signVal$userid$timestamp".toByteArray(Charsets.US_ASCII)
    )
    tokenDigest.update(md5HexLowerOfString(userid.toString()).toByteArray(Charsets.US_ASCII))
    tokenDigest.update(appVersion.toByteArray(Charsets.US_ASCII))
    val token = toHexLower(tokenDigest.digest())

    val kEc = ecdhEncodeToken(timestamp)

    // ---- payload 组装（保留非空，按 key 排序） ----
    val payload = linkedMapOf(
        "userid" to userid.toString(),
        "userkey" to userkey,
        "filename" to filename,
        "filesize" to filesize.toString(),
        "fileid" to fileSha1Upper,
        "target" to target,
        "appid" to APPID.toString(),
        "appversion" to appVersion,
        "sign_key" to signKey,
        "sign_val" to signVal,
        "topupload" to "true",
        "path" to "",
        "sig" to sig,
        "token" to token,
        "t" to timestamp.toString(),
    )
    val body = payload.entries
        .filter { it.value.isNotEmpty() }
        .sortedBy { it.key }
        .joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value)}" }

    val data = aesEncrypt(body.toByteArray(Charsets.UTF_8), AES_KEY, AES_IV)
    return PreparedUpload(data = data, kEc = kEc, t = timestamp, sig = sig, token = token)
}

// =====================================================================================
// 上传器
// =====================================================================================

/**
 * 115「网页 Cookie 上传」上传器。
 *
 * 只需网页登录后的 Cookie（UID/CID/SEID/KID 那串）；上传链路：
 *   uploadinfo → initupload(AES body, lz4 分帧响应) → (status==1) gettoken → OSS V1 签名 PUT。
 * status==2 表示秒传（reuse），直接成功。
 *
 * @param cookie 115 网页 Cookie
 * @param userAgent 可选，覆盖 App UA（默认 [APP_UA]）
 */
class P115Uploader(
    private val cookie: String,
    private val userAgent: String = APP_UA,
) {

    class P115UploadException(msg: String, cause: Throwable? = null) : Exception(msg, cause)

    data class UploadResult(
        val fileId: String?,
        val pickCode: String?,
        val reused: Boolean,
        val fileName: String,
    )

    // 缓存 uploadinfo 结果，避免每次上传都重取
    @Volatile private var cachedUserId: Long = 0
    @Volatile private var cachedUserKey: String? = null

    /**
     * 上传字节到指定 115 文件夹 [cid]（"0"=根），文件名 [fileName]。会自己算 sha1/size。
     */
    suspend fun uploadTo(cid: String, fileName: String, bytes: ByteArray): UploadResult =
        withContext(Dispatchers.IO) {
            if (cookie.isBlank()) throw P115UploadException("未配置 115 网页 Cookie")
            val (userid, userkey) = ensureCredentials()
            val fileSha1 = sha1HexUpper(bytes)
            val filesize = bytes.size.toLong()
            val prep = makeUploadPayload(userid, userkey, fileName, filesize, fileSha1, cid)

            val initJson = callInitUpload(prep)
            val status = initJson.optString("status", "").toIntOrNull()
                ?: initJson.optInt("status", -1)

            when (status) {
                2 -> {
                    // 秒传：已入库
                    val (fid, pc) = extractFileIdPickCode(initJson)
                    return@withContext UploadResult(fid, pc, reused = true, fileName = fileName)
                }
                1 -> {
                    val bucket = initJson.optString("bucket").ifBlank { DEFAULT_BUCKET }
                    val obj = initJson.optString("object")
                    if (obj.isBlank()) {
                        throw P115UploadException("initupload status=1 但缺少 object 字段")
                    }
                    // callback 通常是 {callback:"<json>", callback_var:"<json>"}；
                    // 兼容个别版本把 callback 直接给成 JSON 字符串的情况。
                    val cbObj = initJson.optJSONObject("callback")
                        ?: initJson.optString("callback").takeIf { it.startsWith("{") }
                            ?.let { try { JSONObject(it) } catch (_: Exception) { null } }
                    val cb = cbObj?.optString("callback").orEmpty()
                    val cbVar = cbObj?.optString("callback_var").orEmpty()

                    val sts = fetchSts()
                    val putResp = ossPut(
                        bucket = bucket,
                        objectKey = obj,
                        bytes = bytes,
                        callback = cb,
                        callbackVar = cbVar,
                        accessKeyId = sts.first,
                        accessKeySecret = sts.second,
                        securityToken = sts.third,
                    )
                    val (fid, pc) = extractFileIdPickCode(putResp)
                    return@withContext UploadResult(fid, pc, reused = false, fileName = fileName)
                }
                else -> {
                    val code = initJson.optString("statuscode", initJson.optString("code", ""))
                    val msg = initJson.optString(
                        "statusmsg",
                        initJson.optString("message", initJson.optString("error", "上传初始化失败"))
                    )
                    throw P115UploadException(
                        "initupload 失败（status=$status, code=$code）：$msg"
                    )
                }
            }
        }

    // ---------- 1) uploadinfo ----------

    private fun ensureCredentials(): Pair<Long, String> {
        cachedUserKey?.let { return cachedUserId to it }
        val req = Request.Builder()
            .url("https://webapi.115.com/files/uploadinfo")
            .header("Cookie", cookie)
            .header("User-Agent", Http.DESKTOP_UA)
            .header("Referer", "https://115.com/")
            .get().build()
        val body = executeForBytes(req, "uploadinfo")
        val json = parseJson(body, "uploadinfo")
        if (!json.optBoolean("state", false)) {
            throw P115UploadException(
                "uploadinfo 失败：" + json.optString(
                    "error", json.optString("message", "Cookie 可能已失效")
                )
            )
        }
        val uid = json.optLong("user_id", 0)
        val ukey = json.optString("userkey", "")
        if (uid <= 0 || ukey.isBlank()) {
            throw P115UploadException("uploadinfo 缺少 user_id/userkey（Cookie 可能已失效）")
        }
        cachedUserId = uid
        cachedUserKey = ukey
        return uid to ukey
    }

    // ---------- 2) initupload ----------

    private fun callInitUpload(prep: PreparedUpload): JSONObject {
        val kEcEncoded = URLEncoder.encode(prep.kEc, "UTF-8")
        val url = "https://uplb.115.com/4.0/initupload.php?k_ec=$kEcEncoded"
        val req = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", userAgent)
            .header("Referer", "https://115.com/")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .post(prep.data.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        val raw = executeForBytes(req, "initupload")
        // 先尝试明文 JSON，失败再按 lz4 分帧解压
        val json = try {
            JSONObject(String(raw, Charsets.UTF_8).trim())
        } catch (_: Exception) {
            // 115 initupload 响应 = AES-128-CBC(密文) 内层再 lz4 压缩：先 AES 解密，再 lz4 解压
            val decrypted = aesDecrypt(raw, AES_KEY, AES_IV)
            val plain = lz4FrameDecompress(decrypted)
            parseJson(plain, "initupload(lz4)")
        }
        return json
    }

    // ---------- 3) gettoken（OSS STS） ----------

    private fun fetchSts(): Triple<String, String, String> {
        val req = Request.Builder()
            .url("https://uplb.115.com/3.0/gettoken.php")
            .header("Cookie", cookie)
            .header("User-Agent", userAgent)
            .header("Referer", "https://115.com/")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .post(ByteArray(0).toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        val body = executeForBytes(req, "gettoken")
        val json = parseJson(body, "gettoken")
        val ak = json.optString("AccessKeyId", json.optJSONObject("data")?.optString("AccessKeyId", "") ?: "")
        val sk = json.optString("AccessKeySecret", json.optJSONObject("data")?.optString("AccessKeySecret", "") ?: "")
        val st = json.optString("SecurityToken", json.optJSONObject("data")?.optString("SecurityToken", "") ?: "")
        if (ak.isBlank() || sk.isBlank() || st.isBlank()) {
            throw P115UploadException("gettoken 未返回有效的 AccessKey/Secret/SecurityToken")
        }
        return Triple(ak, sk, st)
    }

    // ---------- 4) OSS V1 签名 PUT ----------

    private fun ossPut(
        bucket: String,
        objectKey: String,
        bytes: ByteArray,
        callback: String,
        callbackVar: String,
        accessKeyId: String,
        accessKeySecret: String,
        securityToken: String,
    ): JSONObject {
        val contentType = "application/octet-stream"
        val date = rfc1123Gmt(Date())

        val ossHeaders = linkedMapOf<String, String>()
        if (callback.isNotEmpty()) {
            ossHeaders["x-oss-callback"] = callback.toByteArray(Charsets.UTF_8).toByteString().base64()
        }
        if (callbackVar.isNotEmpty()) {
            ossHeaders["x-oss-callback-var"] = callbackVar.toByteArray(Charsets.UTF_8).toByteString().base64()
        }
        ossHeaders["x-oss-security-token"] = securityToken

        val stringToSign = ossStringToSign(contentType, date, ossHeaders, bucket, objectKey)
        val signature = hmacSha1Base64(accessKeySecret, stringToSign)
        val authorization = "OSS $accessKeyId:$signature"

        val builder = Request.Builder()
            .url("https://$OSS_HOST/$objectKey")
            .header("Date", date)
            .header("Content-Type", contentType)
            .header("Authorization", authorization)
        ossHeaders.forEach { (k, v) -> builder.header(k, v) }
        val req = builder
            .put(bytes.toRequestBody(contentType.toMediaType()))
            .build()

        val body = executeForBytes(req, "oss-put")
        if (body.isEmpty()) return JSONObject().put("state", true)
        return try {
            JSONObject(String(body, Charsets.UTF_8).trim())
        } catch (_: Exception) {
            throw P115UploadException(
                "OSS PUT 返回非 JSON：" + String(body, Charsets.UTF_8).take(160)
            )
        }
    }

    // ---------- helpers ----------

    private fun executeForBytes(req: Request, stage: String): ByteArray {
        try {
            Http.client.newCall(req).execute().use { r ->
                val bytes = r.body?.bytes() ?: ByteArray(0)
                if (!r.isSuccessful) {
                    val snippet = String(bytes, Charsets.UTF_8).trim().take(200)
                    throw P115UploadException("$stage 失败 HTTP ${r.code}：$snippet")
                }
                return bytes
            }
        } catch (e: P115UploadException) {
            throw e
        } catch (e: Exception) {
            throw P115UploadException("$stage 网络错误：${e.message}", e)
        }
    }

    private fun parseJson(bytes: ByteArray, stage: String): JSONObject {
        if (bytes.isEmpty()) throw P115UploadException("$stage 返回空响应")
        return try {
            JSONObject(String(bytes, Charsets.UTF_8).trim())
        } catch (_: Exception) {
            val snippet = String(bytes, Charsets.UTF_8).trim().take(200)
            throw P115UploadException("$stage 返回非预期内容：$snippet")
        }
    }

    private fun extractFileIdPickCode(json: JSONObject): Pair<String?, String?> {
        fun pick(vararg keys: String): String? {
            for (k in keys) {
                val v = json.optString(k)
                if (v.isNotBlank()) return v
            }
            return null
        }
        val data = json.optJSONObject("data")
        val fileId = pick("file_id", "fileid", "fid")
            ?: data?.optString("file_id")?.takeIf { it.isNotBlank() }
            ?: data?.optString("fileid")?.takeIf { it.isNotBlank() }
        val pickCode = pick("pick_code", "pickcode", "pc")
            ?: data?.optString("pick_code")?.takeIf { it.isNotBlank() }
            ?: data?.optString("pickcode")?.takeIf { it.isNotBlank() }
        return fileId to pickCode
    }

    private fun rfc1123Gmt(date: Date): String {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("GMT")
        return fmt.format(date)
    }

    private fun hmacSha1Base64(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).toByteString().base64()
    }
}
