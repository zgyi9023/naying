package com.yg.seedhub

import com.yg.seedhub.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieNormalizeTest {

    @Test
    fun multilineCookieNoNewlines() {
        // 复现用户报错：Cookie 值里带换行（Unexpected char 0x0a at 27）
        val raw = "Cookie: UID=123_A1_1794921528\nCID=a3e1b00b92c07acb8277c78c582d2e8f\nSEID=abc;KID=def"
        val out = Settings.normalizeCookie(raw)
        assertFalse("不能包含换行", out.contains("\n"))
        assertFalse("不能包含回车", out.contains("\r"))
        assertFalse("不能包含 'Cookie:' 前缀", out.lowercase().contains("cookie:"))
        assertEquals("UID=123_A1_1794921528; CID=a3e1b00b92c07acb8277c78c582d2e8f; SEID=abc; KID=def", out)
    }

    @Test
    fun normalCookieUnchanged() {
        val raw = "UID=u; CID=c; SEID=s; KID=k"
        assertEquals("UID=u; CID=c; SEID=s; KID=k", Settings.normalizeCookie(raw))
    }

    @Test
    fun stripsJunkAndEmpty() {
        val raw = "  UID=u; ; notavalue; CID=c  \n"
        val out = Settings.normalizeCookie(raw)
        assertEquals("UID=u; CID=c", out)
    }

    @Test
    fun blankBecomesEmpty() {
        assertEquals("", Settings.normalizeCookie(""))
        assertEquals("", Settings.normalizeCookie("   \n  "))
        assertEquals("", Settings.normalizeCookie(null))
    }
}
