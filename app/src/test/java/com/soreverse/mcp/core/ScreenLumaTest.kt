package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 颜色判定是「脚本断言」与「黑屏提示」共用的判据，错一位就会误判整段自动化流程，
 * 所以纯逻辑部分（解析/比较）单测覆盖。
 */
class ScreenLumaTest {

    @Test
    fun parseHexColorAcceptsCommonForms() {
        assertEquals(0xFF1E9E5A.toInt(), ScreenLuma.parseHexColor("1E9E5A"))
        assertEquals(0xFF1E9E5A.toInt(), ScreenLuma.parseHexColor("#1E9E5A"))
        assertEquals(0x801E9E5A.toInt(), ScreenLuma.parseHexColor("801E9E5A"))
        assertNull(ScreenLuma.parseHexColor("1E9E5"))
        assertNull(ScreenLuma.parseHexColor("GGGGGG"))
        assertNull(ScreenLuma.parseHexColor(""))
    }

    @Test
    fun colorMatchesRespectsTolerance() {
        val base = 0xFF336699.toInt()
        assertTrue(ScreenLuma.colorMatches(base, base, 0))
        assertTrue(ScreenLuma.colorMatches(0xFF386B9C.toInt(), base, 8))
        assertFalse(ScreenLuma.colorMatches(0xFF3399CC.toInt(), base, 8))
        // 容差 0 时精确比较
        assertFalse(ScreenLuma.colorMatches(0xFF33669A.toInt(), base, 0))
    }

    @Test
    fun alphaIsIgnoredInComparison() {
        val a = 0x00336699
        val b = 0xFF336699.toInt()
        assertTrue(ScreenLuma.colorMatches(a, b, 0))
    }
}
