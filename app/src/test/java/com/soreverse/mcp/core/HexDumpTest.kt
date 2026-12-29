package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `HexDump.text` 的回落契约测试（JVM 单测里没有 libtaffy_core.so，走 Kotlin 原实现）。
 * 期望值与 Rust `hexdump::tests` 完全一致 —— 两条路径输出必须逐字相同。
 */
class HexDumpTest {

    @Test
    fun matchesLegacyFormat() {
        assertEquals(
            "00001000  48 65 6c 6c 6f 2c 20 77  6f 72 6c 64 21           Hello, world!",
            HexDump.text("Hello, world!".toByteArray(), 0x1000L),
        )
        assertEquals("", HexDump.text(ByteArray(0)))
    }

    @Test
    fun fullLineAndSecondLine() {
        val data = ByteArray(18) { it.toByte() }
        val want = "00000000  00 01 02 03 04 05 06 07  08 09 0a 0b 0c 0d 0e 0f  ................\n" +
            "00000010  10 11                                             .."
        assertEquals(want, HexDump.text(data))
    }

    @Test
    fun nonPrintableAndBaseGrowth() {
        assertEquals(
            "00000000  00 1f 7f 80 ff                                    .....",
            HexDump.text(byteArrayOf(0, 0x1f, 0x7f, 0x80.toByte(), 0xff.toByte())),
        )
        assertEquals(
            "00000004  20 7e                                              ~",
            HexDump.text(byteArrayOf(0x20, 0x7e), 4L),
        )
        assertEquals(
            "ffffffff  aa                                                .",
            HexDump.text(byteArrayOf(0xaa.toByte()), 0xffffffffL),
        )
        assertEquals(
            "100000000  aa                                                .",
            HexDump.text(byteArrayOf(0xaa.toByte()), 0x1_0000_0000L),
        )
    }

    @Test
    fun largeInputHasNoTrailingNewline() {
        val s = HexDump.text(ByteArray(4096) { 0x41 })
        assertEquals(256, s.lines().size)
        assertTrue(s.startsWith("00000000  41 41 41 41 41 41 41 41  41 41 41 41 41 41 41 41  AAAAAAAAAAAAAAAA"))
        assertTrue(!s.endsWith("\n"))
    }
}
