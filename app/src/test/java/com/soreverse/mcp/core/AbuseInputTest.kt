package com.soreverse.mcp.core

import com.soreverse.mcp.EditorTextOps
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「不正常用户」回归：把用户可能乱填、乱粘、乱点出来的输入集中打一遍。
 *
 * 这一批不是穷举测试，而是「暴力输入 / 反常用法」的定点回归：
 *  - 超长（几十万字符）、空、全空白、非法字符、Unicode 边角（全角数字）、负值；
 *  - 递归结构超深（`[`×10 万）—— 必须返回 null 而不是 StackOverflowError（闪退）；
 *  - 脚本里写错的 `repeat`（count 负值 / 缺 steps / 超深嵌套）—— 不能崩、也不能悄悄少跑；
 *  - 文本操作在光标越界（负 offset / 超过文本长度）时不能抛越界异常。
 */
class AbuseInputTest {

    // ── HexCodec ──

    @Test
    fun hexCodecSurvivesHostileInputs() {
        assertNull(HexCodec.bytes(""))
        assertNull(HexCodec.bytes(" ".repeat(100_000)))
        assertNull(HexCodec.bytes("zz".repeat(5_000)))
        assertEquals("", HexCodec.hex(ByteArray(0)))

        // 1.2M 字符的合法 hex：不崩且结果正确（走 Rust/查表都应是 O(n)）
        val big = HexCodec.bytes("ab".repeat(600_000))
        assertNotNull(big)
        assertEquals(600_000, big!!.size)
        assertTrue(big[599_999] == 0xAB.toByte())

        // 混合分隔符：换行 / 制表 / 逗号
        assertArrayEquals(byteArrayOf(0x01, 0xAF.toByte(), 0x20), HexCodec.bytes("01\naf,\t20"))

        // 全角数字：Character.digit 会把它认成 0——只要求不抛异常（行为由 fallback 保持）
        HexCodec.bytes("\uFF10\uFF10")

        // long：溢出 / 负号 / 空串 / 首尾空白
        assertNull(HexCodec.long("0x7FFFFFFFFFFFFFFF0"))
        assertNull(HexCodec.long("-0x10"))
        assertNull(HexCodec.long(""))
        assertNull(HexCodec.long("   "))
        assertEquals(0L, HexCodec.long("0x0"))
        assertEquals(Long.MAX_VALUE, HexCodec.long("  0x7FFFFFFFFFFFFFFF "))
    }

    // ── ScreenLuma ──

    @Test
    fun screenLumaRejectsHostileColorStrings() {
        assertEquals(0xFFABCDEF.toInt(), ScreenLuma.parseHexColor("  #aBcDeF  "))
        assertEquals(0xFF0A1B2C.toInt(), ScreenLuma.parseHexColor("0A1B2C"))
        assertNull(ScreenLuma.parseHexColor("##ffffff"))
        assertNull(ScreenLuma.parseHexColor("#12345"))
        assertNull(ScreenLuma.parseHexColor("-12345"))
        assertNull(ScreenLuma.parseHexColor("1234567"))
        assertNull(ScreenLuma.parseHexColor("0xffffff"))
        assertNull(ScreenLuma.parseHexColor("#".repeat(100_000) + "ffffff"))
        // 全角数字：Long.parseLong 会认——这里只要求不抛异常
        ScreenLuma.parseHexColor("\uFF11\uFF12\uFF13\uFF14\uFF15\uFF16")

        // 容差越界（负值 / 超大）会被钳到 0..255，不会崩
        val base = 0xFF336699.toInt()
        assertTrue(ScreenLuma.colorMatches(base, base, -999))
        assertTrue(ScreenLuma.colorMatches(base, base, 999999))
    }

    // ── ArgSummary ──

    @Test
    fun argSummarySurvivesHostileArgs() {
        assertEquals("", ArgSummary.of(null))
        assertEquals("", ArgSummary.of(JSONObject()))
        val o = JSONObject()
            .put("path", "x".repeat(10_000))
            .put("apiKey", "sk-should-not-leak")
            .put("weird", "a\u0000b\u2028c\uD83D\uDE00")
        val s = ArgSummary.of(o)
        assertTrue(s.length <= 240)
        assertFalse(s.contains("sk-should-not-leak"))
        // 总长上限传 0 → 空串（take(0) 合法），不抛异常
        assertEquals("", ArgSummary.of(o, 0))
    }

    // ── 编辑器纯文本操作 ──

    @Test
    fun editorTextOpsBoundaries() {
        val t = "first\nsecond\n"
        assertEquals(1, EditorTextOps.lineOf(t, -5))
        assertEquals(1, EditorTextOps.lineOf(t, 0))
        assertEquals(2, EditorTextOps.lineOf(t, 7))
        assertEquals(3, EditorTextOps.lineOf(t, 9999))

        assertEquals(0, EditorTextOps.lineStartOffset(t, -1))
        assertEquals(0, EditorTextOps.lineStartOffset(t, 1))
        assertEquals(6, EditorTextOps.lineStartOffset(t, 2))
        assertEquals(t.length, EditorTextOps.lineStartOffset(t, 999))

        assertEquals(1, EditorTextOps.columnOf(t, -1))
        // 文本以换行结束：光标在末尾时列号回到 1（新的一空行的第 1 列）
        assertEquals(1, EditorTextOps.columnOf(t, t.length))

        // 查找：空 query、越界、不重叠、空文本
        assertTrue(EditorTextOps.findAll("", "").isEmpty())
        assertTrue(EditorTextOps.findAll("abc", "").isEmpty())
        assertTrue(EditorTextOps.findAll("abc", "abcd").isEmpty())
        assertEquals(listOf(0), EditorTextOps.findAll("aaa", "aa"))
        assertTrue(EditorTextOps.findAllIgnoreCase("", "").isEmpty())
        assertTrue(EditorTextOps.findAllIgnoreCase("abc", "").isEmpty())
        assertEquals(listOf(0, 2), EditorTextOps.findAllIgnoreCase("aXa", "a"))

        // 光标移动：负偏移 / 超大偏移 / 超大 dy 都必须落在 [0, length]
        for (off in listOf(-999, -1, 0, t.length, t.length + 999)) {
            val v = EditorTextOps.moveCaretVertical(t, off, 50)
            assertTrue(v in 0..t.length)
            val v2 = EditorTextOps.moveCaretVertical(t, off, -50)
            assertTrue(v2 in 0..t.length)
            val e = EditorTextOps.moveCaretEdge(t, off, true)
            assertTrue(e in 0..t.length)
            val e2 = EditorTextOps.moveCaretEdge(t, off, false)
            assertTrue(e2 in 0..t.length)
        }

        // trimTrailing：空串不崩；行尾空白被去掉
        assertEquals("", EditorTextOps.trimTrailing(""))
        assertEquals("a\nb", EditorTextOps.trimTrailing("a  \nb\t"))
        // 纯空白输入只要求不抛异常（结果形状由实现决定）
        EditorTextOps.trimTrailing("   \n\t\n")
    }

    @Test
    fun jsonFormatRejectsDeepNestingWithoutCrashing() {
        // 10 万层嵌套：旧实现递归下降无深度上限 → StackOverflowError（用户点「格式化」直接闪退）
        val deepArr = "[".repeat(100_000) + "1" + "]".repeat(100_000)
        assertNull(EditorTextOps.formatJson(deepArr))
        val deepObj = "{\"a\":".repeat(100_000) + "1" + "}".repeat(100_000)
        assertNull(EditorTextOps.formatJson(deepObj))

        // 限深 128 不能误伤正常 JSON（50 层照常格式化）
        val ok = "[".repeat(50) + "1" + "]".repeat(50)
        assertNotNull(EditorTextOps.formatJson(ok))

        // 畸形输入：不抛异常即可（返回 null 表示「不是合法 JSON」）
        val junk = listOf("{", "[", "\"", "tru", "nul", "1.", "-", "1e", "{\"a\":}", "[1,]", "{,}", "NaN", "  ", "\u0000")
        for (j in junk) EditorTextOps.formatJson(j)
        assertNull(EditorTextOps.formatJson("{"))
    }

    // ── GuardSignatures.scanBytes（多关键字计数） ──

    @Test
    fun guardScanBytesCountsRepeatsAndSurvivesHostileInput() {
        val raw = "frida TracerPid frida frida magisk".toByteArray()
        val hits = GuardSignatures.scanBytes(raw)
        val frida = hits.firstOrNull { it.evidence == "frida" }
        assertNotNull("应命中 frida 特征", frida)
        assertEquals(3, frida!!.count)
        val magisk = hits.firstOrNull { it.evidence == "magisk" }
        assertNotNull("应命中 magisk 特征", magisk)

        // 空输入安全；hitLimit 生效（超限后不再继续收集）
        assertTrue(GuardSignatures.scanBytes(ByteArray(0)).isEmpty())
        // 上万次重复命中：计数封顶 999，且 hitLimit 生效
        val many = "TracerPid ".repeat(1200).toByteArray()
        val one = GuardSignatures.scanBytes(many, hitLimit = 1)
        assertEquals(1, one.size)
        assertEquals(999, one[0].count)
        // 二进制垃圾（含高位字节 / 0x00）不崩
        val junk = ByteArray(4096) { (it * 37).toByte() }
        GuardSignatures.scanBytes(junk)
    }

    // ── 虚拟屏脚本 ──

    @Test
    fun scriptInterpolateSurvivesMalformedTemplates() {
        assertEquals("{{", VirtualDisplayScript.interpolate("{{", mapOf("a" to "b")))
        assertEquals("{{}}", VirtualDisplayScript.interpolate("{{}}", mapOf("a" to "b")))
        assertEquals("x x", VirtualDisplayScript.interpolate("{{a}} {{a}}", mapOf("a" to "x")))
        assertEquals("{{a}}", VirtualDisplayScript.interpolate("{{a}}", emptyMap()))
        assertEquals("{{missing}}", VirtualDisplayScript.interpolate("{{missing}}", mapOf("a" to "b")))
        // 值本身包含另一个占位符：单遍扫描，替换结果不再参与匹配（与 Rust 侧同一语义；旧实现按顺序
        // 逐个 replace 会二次展开成 "c"，结果还取决于 map 迭代顺序）
        assertEquals("{{b}}", VirtualDisplayScript.interpolate("{{a}}", linkedMapOf("a" to "{{b}}", "b" to "c")))
        // 超长不崩
        val huge = "{{a}}".repeat(20_000)
        assertEquals(huge.replace("{{a}}", "X"), VirtualDisplayScript.interpolate(huge, mapOf("a" to "X")))
    }

    @Test
    fun scriptExpandSurvivesHostileSteps() {
        // count 负值 = 展开为空
        val leaf = JSONObject().put("action", "tap")
        val neg = JSONArray().put(
            JSONObject().put("action", "repeat").put("count", -99).put("steps", JSONArray().put(leaf)),
        )
        assertEquals(0, VirtualDisplayScript.expand(neg, 200).length())

        // 缺 steps 的 repeat：必须报溢出（不能整段无声消失）
        val missing = JSONArray().put(JSONObject().put("action", "repeat").put("count", 5))
        val (mOut, mOverflow) = VirtualDisplayScript.expandChecked(missing, 200)
        assertTrue(mOverflow)
        assertEquals(0, mOut.length())

        // 非对象元素被跳过；空数组安全
        val mixed = JSONArray().put("str").put(JSONObject.NULL).put(JSONObject().put("action", "tap"))
        assertEquals(1, VirtualDisplayScript.expand(mixed, 200).length())
        assertEquals(0, VirtualDisplayScript.expand(JSONArray(), 200).length())

        // maxSteps = 0 → 什么都展开不出来
        val many = JSONArray().put(JSONObject().put("action", "tap"))
        assertEquals(0, VirtualDisplayScript.expand(many, 0).length())

        // 3 层嵌套 repeat：必须报溢出，且结果里不能留下 action=repeat 的步骤（运行期必然 UNKNOWN_ACTION）
        val lvl2 = JSONArray().put(JSONObject().put("action", "repeat").put("count", 1).put("steps", JSONArray().put(leaf)))
        val lvl1 = JSONArray().put(JSONObject().put("action", "repeat").put("count", 1).put("steps", lvl2))
        val lvl0 = JSONArray().put(JSONObject().put("action", "repeat").put("count", 1).put("steps", lvl1))
        val (dOut, dOverflow) = VirtualDisplayScript.expandChecked(lvl0, 200)
        assertTrue(dOverflow)
        for (i in 0 until dOut.length()) {
            assertFalse("repeat" == dOut.getJSONObject(i).optString("action"))
        }
    }
}
