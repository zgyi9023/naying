package com.yg.seedhub

import com.yg.seedhub.data.net.QuarkClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuarkClientTest {
    @Test
    fun parseShareWithPwdInUrl() {
        val r = QuarkClient.parseShare("https://pan.quark.cn/s/abc123XYZ?pwd=9f8e", null)
        assertEquals("abc123XYZ" to "9f8e", r)
    }

    @Test
    fun parseShareWithExternalCode() {
        val r = QuarkClient.parseShare("https://pan.quark.cn/s/abc123", "wxyz")
        assertEquals("abc123" to "wxyz", r)
    }

    @Test
    fun parseShareRejectsOtherPan() {
        assertNull(QuarkClient.parseShare("https://pan.baidu.com/s/1abc", null))
    }
}
