package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

/**
 * RustCore 的 fallback 契约测试（JVM 单测里没有 libtaffy_core.so）。
 *
 * 这里锁死两件事：
 *  1. 库不可用时，所有增强入口必须返回 null / 走 Kotlin 实现 —— 绝不抛异常、绝不改行为；
 *  2. `crc32` 的 fallback 与 `java.util.zip.CRC32` 完全一致（与 Rust 侧的 slicing-by-8
 *     由 `cargo test standard_vectors` 对齐到同一组标准向量）。
 *
 * Rust 侧逻辑（bytesearch / toolname / vscript）在 `rust/taffy_core` 的 `cargo test` 里覆盖。
 */
class RustCoreTest {

    @Test
    fun crc32MatchesJdkImplementation() {
        val samples = listOf("", "a", "123456789", "The quick brown fox jumps over the lazy dog")
        for (s in samples) {
            val bytes = s.toByteArray()
            val expect = CRC32().apply { update(bytes) }.value
            assertEquals("crc32(${s.take(12)})", expect, RustCore.crc32(bytes))
        }
    }

    @Test
    fun crc32RespectsOffsetAndLength() {
        val all = "hello world".toByteArray()
        val world = "world".toByteArray()
        val expect = CRC32().apply { update(world) }.value
        assertEquals(expect, RustCore.crc32(all, 6, 5))
        assertEquals(0L, RustCore.crc32(all, 0, 0))
        assertEquals(0L, RustCore.crc32(ByteArray(0)))
    }

    @Test
    fun crc32ToleratesOutOfRangeLength() {
        val bytes = "abc".toByteArray()
        // 非法区间：等价空输入（与 JDK CRC32 空输入 = 0 一致），不崩
        assertEquals(0L, RustCore.crc32(bytes, 0, 99))
        assertEquals(0L, RustCore.crc32(bytes, -1, 2))
    }

    @Test
    fun enhancedEntryPointsReturnNullWhenLibraryUnavailable() {
        // JVM 单测没有 .so；即使未来把 .so 放到 resources 也得保证「返回值类型 + 语义」对得上。
        if (RustCore.available) return
        assertNull(RustCore.byteSearch(byteArrayOf(1, 2, 3), byteArrayOf(1), byteArrayOf(-1), 0, 3, 10))
        assertNull(RustCore.scanUtf8Strings(byteArrayOf(1, 2, 3), 0, 3, 2))
        assertNull(RustCore.scanUtf8Strings(byteArrayOf(1, 2, 3), 0, 99, 2))
        assertNull(RustCore.entropy(byteArrayOf(1, 2, 3), 0, 3))
        assertNull(RustCore.entropyBuckets(byteArrayOf(1, 2, 3), 2))
        assertNull(RustCore.xorDexCandidates(ByteArray(200), true, true, true, 8))
        assertNull(RustCore.findBytes(byteArrayOf(1, 2, 3), byteArrayOf(2), 0))
        assertNull(RustCore.firstDiff(byteArrayOf(1), 0L, byteArrayOf(2), 0L, 1L))
        assertNull(RustCore.xorApply(byteArrayOf(1, 2), 0, 2, byteArrayOf(1)))
        assertNull(RustCore.scanUtf16LeRuns(byteArrayOf(1, 2, 3), 0, 3, 2))
        assertNull(RustCore.suggestNames("so_open", listOf("taffy_so_open"), 3))
        assertNull(RustCore.interpolate("{{a}}", mapOf("a" to "b")))
        assertNull(RustCore.pickHitIndex(listOf("E/x: boom"), "boom"))
        assertNull(RustCore.nextRound(true, 1, 3, false))
        assertNull(RustCore.hexEncode(byteArrayOf(1, 2)))
        assertNull(RustCore.hexDecode("0102"))
        assertNull(RustCore.hexBytesSpaced(byteArrayOf(1, 2)))
        assertNull(RustCore.strDecryptRank("hello world!".toByteArray()))
        assertNull(RustCore.diffRanges(byteArrayOf(1, 2), byteArrayOf(1, 3)))
        assertNull(RustCore.countNeedles("frida TracerPid".toByteArray(), listOf("frida", "TracerPid")))
        assertNull(RustCore.formatJson("{\"a\":1}"))
        assertNull(RustCore.hexdump(byteArrayOf(1, 2)))
        assertNull(assertNull(RustCore.lineDiff("a\nb", "a\nc", 6000))
        assertNull(assertNull(RustCore.lineDiff("a\nb", "a\nc", 0))
    }

    @Test
    fun formatJsonRejectsSurrogateAndNulWhenLibraryPresent() {
        // 库在时：合法 JSON 走 Rust；代理对 / NUL 由 Kotlin 侧拦截返回 null（交给原实现）
        if (!RustCore.available) return
        assertEquals("{\n  \"a\": 1\n}", RustCore.formatJson("{\"a\":1}"))
        assertNull(RustCore.formatJson("{\"e\":\"\uD83D\uDE00\"}"))
        assertNull(RustCore.formatJson("{\"a\":\"\u0000\"}"))
        assertNull(RustCore.formatJson("{oops}"))
    }

    @Test
    fun countNeedlesRejectsUnencodableNeedleWhenLibraryPresent() {
        // 含 >0xFF 字符 / NUL 的 needle 无法用 ISO-8859-1 单字节编码：一律返回 null 走 Kotlin
        if (!RustCore.available) return
        val data = "abc".toByteArray()
        assertNull(RustCore.countNeedles(data, listOf("abc\u0000")))
        assertNull(RustCore.countNeedles(data, listOf("ＡＢＣ")))
    }

    @Test
    fun versionIsZeroWithoutLibrary() {
        if (RustCore.available) return
        assertEquals(0, RustCore.version())
    }

    @Test
    fun nextRoundEnumOrderIsStable() {
        // Rust 侧返回 0..3 下标；如果枚举顺序被改，nextRound 就会错位 —— 这里锁住顺序。
        val names = VirtualDisplayScript.RoundPlan.values().map { it.name }
        assertEquals(listOf("DONE", "FAIL", "NEXT", "NEXT_AFTER_FAIL"), names)
        assertTrue(VirtualDisplayScript.RoundPlan.DONE.ordinal == 0)
    }
}
