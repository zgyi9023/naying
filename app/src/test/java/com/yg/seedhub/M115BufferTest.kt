package com.yg.seedhub

import com.yg.seedhub.data.net.M115Crypto
import org.junit.Assert.assertEquals
import org.junit.Test

/** 与 Go(p115driver) Encode 的 RSA 前缓冲逐字节对齐（Python 参照实现生成）。 */
class M115BufferTest {
    @Test
    fun bufferMatchesGoReference() {
        val key = ByteArray(16) { it.toByte() } // 00..0f
        val data = """{"ac":"add_task_urls","uid":"123"}""".toByteArray()
        val expected = "000102030405060708090a0b0c0d0e0f758791b9eccdd32949d2e3ae63c7d1e7af9ab6605edae2d32b81c3a9e7cd8a6aa5ee"
        val actual = M115Crypto.buildBufForTest(data, key).joinToString("") { "%02x".format(it) }
        assertEquals(expected, actual)
    }
}
