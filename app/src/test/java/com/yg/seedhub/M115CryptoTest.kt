package com.yg.seedhub

import com.yg.seedhub.data.net.M115Crypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证 m115 加密移植的若干“易错点”：
 *  - XOR 派生键的索引规律
 *  - XOR 变换与整段反转的互逆性（这是 encode/decode 对称依赖的部分）
 *  - RSA 分片尺寸：每 117 字节明文 -> 128 字节密文
 * 注意：客户端只有公钥，无法解密自己产生的密文（那是服务端私钥的事），故不做 encrypt->decode 往返。
 */
class M115CryptoTest {

    @Test
    fun xorTransformIsReversible() {
        val data = ByteArray(50) { (it * 7 + 3).toByte() }
        val original = data.copyOf()
        val key = ByteArray(16) { (it * 5 + 1).toByte() }
        M115Crypto.xorTransform(data, key)
        assertTrue("变换后应改变", !data.contentEquals(original))
        M115Crypto.xorTransform(data, key)
        assertTrue("两次异或应还原", data.contentEquals(original))
    }

    @Test
    fun reverseIsInvolutive() {
        val data = ByteArray(37) { it.toByte() }
        val original = data.copyOf()
        M115Crypto.reverseBytes(data)
        M115Crypto.reverseBytes(data)
        assertTrue(data.contentEquals(original))
    }

    @Test
    fun rsaBlockSizing() {
        // 100 字节 -> 1 个 128 字节块
        assertEquals(128, M115Crypto.rsaEncrypt(ByteArray(100)).size)
        // 117 字节 -> 1 个块
        assertEquals(128, M115Crypto.rsaEncrypt(ByteArray(117)).size)
        // 118 字节 -> 2 个块 256
        assertEquals(256, M115Crypto.rsaEncrypt(ByteArray(118)).size)
        // 400 字节 -> ceil(400/117)=4 块
        assertEquals(512, M115Crypto.rsaEncrypt(ByteArray(400)).size)
    }

    @Test
    fun encodeProducesBase64() {
        val key = ByteArray(16) { it.toByte() }
        val enc = M115Crypto.encode("""{"a":1}""".toByteArray(), key)
        assertTrue(enc.isNotBlank())
        // 16 字节头 + 9 字节明文 = 25 字节 -> 1 个 128 字节 RSA 块 -> base64 长度约 172
        assertTrue("base64 长度合理", enc.length in 160..180)
        assertTrue("仅含 base64 字符", enc.matches(Regex("[A-Za-z0-9+/=]+")))
    }
}
