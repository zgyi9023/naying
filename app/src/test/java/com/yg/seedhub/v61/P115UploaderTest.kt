package com.yg.seedhub.v61

import com.yg.seedhub.data.MediaNaming
import com.yg.seedhub.data.SubtitleService
import com.yg.seedhub.data.net.AES_IV
import com.yg.seedhub.data.net.AES_KEY
import com.yg.seedhub.data.net.aesDecrypt
import com.yg.seedhub.data.net.aesEncrypt
import com.yg.seedhub.data.net.ecdhEncodeToken
import com.yg.seedhub.data.net.lz4FrameDecompress
import com.yg.seedhub.data.net.makeUploadPayload
import com.yg.seedhub.data.net.ossStringToSign
import com.yg.seedhub.data.net.sha1HexUpper
import net.jpountz.lz4.LZ4Factory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * v6.1 115 网页 Cookie 上传 —— 纯逻辑单测（不联网、不 mock，用真实协议常量）。
 */
class P115UploaderTest {

    // 1) SHA1 大写 hex：已知向量
    @Test
    fun sha1HexUpperMatchesKnownValue() {
        assertEquals(
            "A9993E364706816ABA3E25717850C26C9CD0D89D",
            sha1HexUpper("abc".toByteArray(Charsets.UTF_8))
        )
    }

    // 2) AES-128-CBC/PKCS7 加解密对称
    @Test
    fun aesEncryptDecryptRoundTrips() {
        val plain = "userid=1&filename=电影.srt&target=U_1_0&t=1700000000"
            .toByteArray(Charsets.UTF_8)
        val enc = aesEncrypt(plain, AES_KEY, AES_IV)
        assertTrue("密文长度应为 16 的倍数且非空", enc.isNotEmpty() && enc.size % 16 == 0)
        assertTrue("密文应不同于明文", !enc.contentEquals(plain))
        val dec = aesDecrypt(enc, AES_KEY, AES_IV)
        assertArrayEquals("解密应还原明文", plain, dec)
    }

    // 3) ecdhEncodeToken 结构合理：base64 可解，长度 = 15+5+4+15+5(头) +4(CRC) = 48 字节
    @Test
    fun ecdhEncodeTokenIsWellFormed() {
        val kEc = ecdhEncodeToken(1700000000L)
        val raw = Base64.getDecoder().decode(kEc)
        assertEquals("token 应为 15+5+4+15+5 + 4(CRC) = 48 字节", 48, raw.size)
        // 结构校验：header 首段为 AES_PUBKEY[0:15]，其前 4 字节应与公钥一致
        assertEquals(0x1D, raw[0].toInt() and 0xff)
        assertEquals(0x03, raw[1].toInt() and 0xff)
        assertEquals(0x0E, raw[2].toInt() and 0xff)
        assertEquals(0x80, raw[3].toInt() and 0xff)
        // 时间戳小端在 offset 20..23（15 + 5）
        val t = 1700000000L
        val tLe = (raw[20].toInt() and 0xff) or ((raw[21].toInt() and 0xff) shl 8) or
            ((raw[22].toInt() and 0xff) shl 16) or ((raw[23].toInt() and 0xff) shl 24)
        assertEquals(t.toInt(), tLe)
    }

    // 4) lz4 自定义分帧解压：用真实 lz4 压一段，再按「2字节LE长度前缀 + block」组帧，解出原文
    @Test
    fun lz4FrameDecompressRoundTrips() {
        val payload = "{\"status\":1,\"bucket\":\"fhnfile\",\"object\":\"fileupload/abc\"}"
            .toByteArray(Charsets.UTF_8)
        val compressor = LZ4Factory.fastestInstance().fastCompressor()
        val bound = compressor.maxCompressedLength(payload.size)
        val compressed = ByteArray(bound)
        val n = compressor.compress(payload, 0, payload.size, compressed, 0, bound)

        // 组帧：2 字节小端长度前缀 + block 数据
        val frame = ByteArray(2 + n)
        frame[0] = (n and 0xff).toByte()
        frame[1] = ((n ushr 8) and 0xff).toByte()
        System.arraycopy(compressed, 0, frame, 2, n)

        val out = lz4FrameDecompress(frame)
        assertArrayEquals("分帧解压应还原原始 JSON", payload, out)
    }

    // 4b) 空输入返回空；长度前缀与实际不符时不崩
    @Test
    fun lz4FrameDecompressHandlesEdgeCases() {
        assertArrayEquals(ByteArray(0), lz4FrameDecompress(ByteArray(0)))
        // 声明长度 100 但只有 2 字节数据 → 安全停止，返回空
        val broken = byteArrayOf(100, 0, 1, 2)
        assertArrayEquals(ByteArray(0), lz4FrameDecompress(broken))
    }

    // 5) OSS V1 StringToSign 格式正确
    @Test
    fun ossStringToSignHasCorrectFormat() {
        val headers = linkedMapOf(
            "x-oss-security-token" to "STS_TOKEN",
            "x-oss-callback" to "CALLBACK_B64",
        )
        val sts = ossStringToSign(
            contentType = "application/octet-stream",
            date = "Sat, 29 Nov 2026 15:42:50 GMT",
            ossHeaders = headers,
            bucket = "fhnfile",
            objectKey = "fileupload/abc/def.srt",
        )
        assertTrue("应以 PUT\\n\\n 开头", sts.startsWith("PUT\n\n"))
        assertTrue("应包含 ContentType 行", sts.contains("application/octet-stream\n"))
        assertTrue("应包含 Date 行", sts.contains("Sat, 29 Nov 2026 15:42:50 GMT\n"))
        assertTrue("应以 /bucket/object 结尾", sts.endsWith("/fhnfile/fileupload/abc/def.srt"))
        // CanonicalizedOSSHeaders 按 key 小写排序：callback 在 security-token 之前
        val cbIdx = sts.indexOf("x-oss-callback:")
        val tokIdx = sts.indexOf("x-oss-security-token:")
        assertTrue("x-oss-callback 应排在 x-oss-security-token 之前", cbIdx in 0 until tokIdx)
    }

    // 6) makeUploadPayload：AES 解出的 body 应是排好序的 urlencoded，且含 sig/token/t
    @Test
    fun makeUploadPayloadProducesSortedUrlEncodedBody() {
        val prep = makeUploadPayload(
            userid = 102818064L,
            userkey = "USERKEY",
            filename = "电影.2020.srt",
            filesize = 123L,
            fileSha1Upper = "A9993E364706816ABA3E25717850C26C9CD0D89D",
            cid = "0",
            timestamp = 1700000000L,
        )
        assertEquals("sig 应为 40 位大写 hex", 40, prep.sig.length)
        assertTrue("sig 应全大写 hex", prep.sig.all { it in '0'..'9' || it in 'A'..'F' })
        assertEquals("token 应为 32 位小写 hex", 32, prep.token.length)

        val body = String(aesDecrypt(prep.data, AES_KEY, AES_IV), Charsets.UTF_8)
        assertTrue("body 应含 target=U_1_0", body.contains("target=U_1_0"))
        assertTrue("body 应含 sig=", body.contains("sig="))
        assertTrue("body 应含 token=", body.contains("token="))
        assertTrue("body 应含 t=1700000000", body.contains("t=1700000000"))
        // 空值字段（sign_key/sign_val/path）应被过滤掉
        assertTrue("空 sign_key 应被过滤", !body.contains("sign_key="))
        // key 按字典序排序：appid 应排在 appversion 之前
        assertTrue("appid 应在 appversion 之前", body.indexOf("appid=") < body.indexOf("appversion="))
        // filename 中文应被 urlencode（%xx），不应原样出现
        assertTrue("中文字幕名应被编码", !body.contains("电影"))
    }

    // 7) 新名生成：视频去扩展名 + 字幕扩展名
    @Test
    fun newSubtitleNameIsVideoStemPlusSubtitleExt() {
        assertEquals("电影.2020", MediaNaming.stem("电影.2020.mkv"))
        val srtBytes = "1\n00:00:01,000 --> 00:00:02,000\nHello\n".toByteArray(Charsets.UTF_8)
        assertEquals("srt", SubtitleService.subtitleExt(srtBytes))
        assertEquals("电影.2020.srt", MediaNaming.stem("电影.2020.mkv") + "." + SubtitleService.subtitleExt(srtBytes))

        val assBytes = "[Script Info]\nTitle: x\n[V4+ Styles]\n".toByteArray(Charsets.UTF_8)
        assertEquals("ass", SubtitleService.subtitleExt(assBytes))
        assertEquals("电影.2020.ass", MediaNaming.stem("电影.2020.mkv") + "." + SubtitleService.subtitleExt(assBytes))
    }
}
