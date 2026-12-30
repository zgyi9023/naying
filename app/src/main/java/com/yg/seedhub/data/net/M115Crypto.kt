package com.yg.seedhub.data.net

import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.SecureRandom

/**
 * 115 旧版云下载（lixian.115.com /lixianssp/）的请求/响应加解密（m115 方案）。
 *
 * 协议：把 JSON 明文做【XOR 变换 + 整段字节反转 + 再 XOR】，前面拼 16 字节随机 key，
 * 整体 RSA(公钥) 加密后 base64，作为表单 data 提交；响应 data 用同样的 key 逆向解出。
 *
 * 该实现按 SheltonZhu/115driver 的 pkg/crypto/m115 逐行对齐移植（XOR 表、RSA 公钥、
 * PKCS#1 v1.5 分片填充、字节反转顺序一致）。
 */
object M115Crypto {

    // 144 字节预计算 XOR 种子（与 Go 版 xorKeySeed 完全一致）
    internal val XOR_KEY_SEED = intArrayOf(
        0xf0, 0xe5, 0x69, 0xae, 0xbf, 0xdc, 0xbf, 0x8a,
        0x1a, 0x45, 0xe8, 0xbe, 0x7d, 0xa6, 0x73, 0xb8,
        0xde, 0x8f, 0xe7, 0xc4, 0x45, 0xda, 0x86, 0xc4,
        0x9b, 0x64, 0x8b, 0x14, 0x6a, 0xb4, 0xf1, 0xaa,
        0x38, 0x01, 0x35, 0x9e, 0x26, 0x69, 0x2c, 0x86,
        0x00, 0x6b, 0x4f, 0xa5, 0x36, 0x34, 0x62, 0xa6,
        0x2a, 0x96, 0x68, 0x18, 0xf2, 0x4a, 0xfd, 0xbd,
        0x6b, 0x97, 0x8f, 0x4d, 0x8f, 0x89, 0x13, 0xb7,
        0x6c, 0x8e, 0x93, 0xed, 0x0e, 0x0d, 0x48, 0x3e,
        0xd7, 0x2f, 0x88, 0xd8, 0xfe, 0xfe, 0x7e, 0x86,
        0x50, 0x95, 0x4f, 0xd1, 0xeb, 0x83, 0x26, 0x34,
        0xdb, 0x66, 0x7b, 0x9c, 0x7e, 0x9d, 0x7a, 0x81,
        0x32, 0xea, 0xb6, 0x33, 0xde, 0x3a, 0xa9, 0x59,
        0x34, 0x66, 0x3b, 0xaa, 0xba, 0x81, 0x60, 0x48,
        0xb9, 0xd5, 0x81, 0x9c, 0xf8, 0x6c, 0x84, 0x77,
        0xff, 0x54, 0x78, 0x26, 0x5f, 0xbe, 0xe8, 0x1e,
        0x36, 0x9f, 0x34, 0x80, 0x5c, 0x45, 0x2c, 0x9b,
        0x76, 0xd5, 0x1b, 0x8f, 0xcc, 0xc3, 0xb8, 0xf5
    )

    internal val XOR_CLIENT_KEY = intArrayOf(
        0x78, 0x06, 0xad, 0x4c, 0x33, 0x86, 0x5d, 0x18, 0x4c, 0x01, 0x3f, 0x46
    )

    private val N = BigInteger(
        "8686980c0f5a24c4b9d43020cd2c22703ff3f450756529058b1cf88f09b86021" +
            "36477198a6e2683149659bd122c33592fdb5ad47944ad1ea4d36c6b172aad633" +
            "8c3bb6ac6227502d010993ac967d1aef00f0c8e038de2e4d3bc2ec368af2e9f1" +
            "0a6f1eda4f7262f136420c07c331b871bf139f74f3010e3c4fe57df3afb71683", 16
    )
    private val E = BigInteger("10001", 16)
    private val KEY_LEN = N.bitLength() / 8 // 128

    internal fun xorDeriveKey(seed: ByteArray, size: Int): ByteArray {
        val key = ByteArray(size)
        for (i in 0 until size) {
            var v = (seed[i].toInt() and 0xff) + XOR_KEY_SEED[size * i]
            key[i] = (v and 0xff).toByte()
            key[i] = ((key[i].toInt() and 0xff) xor XOR_KEY_SEED[size * (size - i - 1)]).toByte()
        }
        return key
    }

    internal fun xorTransform(data: ByteArray, key: ByteArray) {
        val dataSize = data.size
        val keySize = key.size
        val mod = dataSize % 4
        if (mod > 0) for (i in 0 until mod) {
            data[i] = ((data[i].toInt() and 0xff) xor (key[i % keySize].toInt() and 0xff)).toByte()
        }
        for (i in mod until dataSize) {
            data[i] = ((data[i].toInt() and 0xff) xor (key[(i - mod) % keySize].toInt() and 0xff)).toByte()
        }
    }

    internal fun reverseBytes(data: ByteArray) {
        var i = 0
        var j = data.size - 1
        while (i < j) {
            val t = data[i]; data[i] = data[j]; data[j] = t
            i++; j--
        }
    }

    internal fun rsaEncrypt(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var off = 0
        val rnd = SecureRandom()
        while (off < input.size) {
            val sliceSize = minOf(KEY_LEN - 11, input.size - off)
            val slice = input.copyOfRange(off, off + sliceSize)
            val padSize = KEY_LEN - slice.size - 3
            val buf = ByteArray(KEY_LEN)
            buf[0] = 0; buf[1] = 2
            val pad = ByteArray(padSize); rnd.nextBytes(pad)
            for (i in 0 until padSize) buf[2 + i] = ((((pad[i].toInt() and 0xff) % 0xff) + 0x01) and 0xff).toByte()
            buf[padSize + 2] = 0
            System.arraycopy(slice, 0, buf, padSize + 3, slice.size)
            val msg = BigInteger(1, buf)
            val ret = msg.modPow(E, N).toByteArray()
            val stripped = if (ret.size > 1 && ret[0].toInt() == 0) ret.copyOfRange(1, ret.size) else ret
            val fill = KEY_LEN - stripped.size
            if (fill > 0) out.write(ByteArray(fill))
            out.write(stripped)
            off += sliceSize
        }
        return out.toByteArray()
    }

    private fun rsaDecrypt(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var off = 0
        while (off < input.size) {
            val sliceSize = minOf(KEY_LEN, input.size - off)
            val slice = input.copyOfRange(off, off + sliceSize)
            val msg = BigInteger(1, slice)
            val ret = msg.modPow(E, N).toByteArray()
            val rr = if (ret.size > 1 && ret[0].toInt() == 0) ret.copyOfRange(1, ret.size) else ret
            for (i in rr.indices) {
                if (rr[i].toInt() == 0 && i != 0) {
                    out.write(rr, i + 1, rr.size - i - 1)
                    break
                }
            }
            off += sliceSize
        }
        return out.toByteArray()
    }

    /** 仅构造 Encode 的“RSA 之前”缓冲（16字节key+变换后密文），供单测对齐 Go 实现。 */
    internal fun buildBufForTest(data: ByteArray, key: ByteArray): ByteArray {
        val buf = ByteArray(16 + data.size)
        System.arraycopy(key, 0, buf, 0, 16)
        System.arraycopy(data, 0, buf, 16, data.size)
        val part = buf.copyOfRange(16, buf.size)
        xorTransform(part, xorDeriveKey(key, 4))
        reverseBytes(part)
        xorTransform(part, XOR_CLIENT_KEY.map { it.toByte() }.toByteArray())
        System.arraycopy(part, 0, buf, 16, part.size)
        return buf
    }

    /** 生成请求 data（base64）。data 为 JSON 明文字节，key 为 16 字节随机串。 */
    fun encode(data: ByteArray, key: ByteArray): String {
        val buf = ByteArray(16 + data.size)
        System.arraycopy(key, 0, buf, 0, 16)
        System.arraycopy(data, 0, buf, 16, data.size)
        val part = buf.copyOfRange(16, buf.size)
        xorTransform(part, xorDeriveKey(key, 4))
        reverseBytes(part)
        xorTransform(part, XOR_CLIENT_KEY.map { it.toByte() }.toByteArray())
        System.arraycopy(part, 0, buf, 16, part.size)
        return rsaEncrypt(buf).toByteString().base64()
    }

    /** 解析响应 data（base64 密文），返回 JSON 明文字节。 */
    fun decode(input: String, key: ByteArray): ByteArray {
        var data = input.decodeBase64()?.toByteArray() ?: ByteArray(0)
        data = rsaDecrypt(data)
        if (data.size < 16) return ByteArray(0)
        val serverKey = data.copyOfRange(0, 16)
        val output = data.copyOfRange(16, data.size)
        xorTransform(output, xorDeriveKey(serverKey, 12))
        reverseBytes(output)
        xorTransform(output, xorDeriveKey(key, 4))
        return output
    }
}
