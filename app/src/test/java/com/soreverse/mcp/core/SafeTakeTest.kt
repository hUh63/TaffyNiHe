package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** safeTake：截断不得切出孤立代理对（emoji / 增补平面汉字）。 */
class SafeTakeTest {

    @Test
    fun surrogatePairIsNeverSplit() {
        // "😀" 是两个 char；n=1 落在高位代理上 → 少留一个字符
        assertEquals("", safeTake("😀", 1))
        assertEquals("a", safeTake("a😀", 2))
        assertEquals("a😀", safeTake("a😀", 3))
        assertEquals("a😀", "a😀".safeTake(3))
    }

    @Test
    fun edgeCases() {
        assertEquals("", safeTake("abc", 0))
        assertEquals("", safeTake("abc", -5))
        assertEquals("abc", safeTake("abc", 10))
        assertEquals("ab", safeTake("abcdef", 2))
        // 普通 BMP 字符照常切
        assertEquals("中文", safeTake("中文测试", 2))
    }
}
