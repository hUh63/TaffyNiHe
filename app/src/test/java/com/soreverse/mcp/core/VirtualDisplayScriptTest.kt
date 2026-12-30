package com.soreverse.mcp.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VirtualDisplayScriptTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun repeatExpands() {
        val inner = JSONArray().put(JSONObject().put("action", "tap").put("x", 1)).put(JSONObject().put("action", "key").put("keyCode", 4))
        val src = JSONArray().put(
            JSONObject().put("action", "repeat").put("count", 3).put("steps", inner),
        )
        val out = VirtualDisplayScript.expand(src, 200)
        assertEquals(6, out.length())
        assertEquals("tap", out.getJSONObject(0).getString("action"))
        assertEquals("key", out.getJSONObject(5).getString("action"))
    }

    @Test
    fun expandStopsAtMaxSteps() {
        val inner = JSONArray().put(JSONObject().put("action", "tap"))
        val src = JSONArray().put(JSONObject().put("action", "repeat").put("count", 50).put("steps", inner))
        val out = VirtualDisplayScript.expand(src, 10)
        assertEquals(10, out.length())
    }

    @Test
    fun expandCheckedReportsOverflow() {
        val inner = JSONArray().put(JSONObject().put("action", "tap"))
        val src = JSONArray().put(JSONObject().put("action", "repeat").put("count", 50).put("steps", inner))
        val (out, overflow) = VirtualDisplayScript.expandChecked(src, 10)
        assertEquals(10, out.length())
        assertTrue(overflow)
        // 刚好等于上限不算截断
        val (exact, noOverflow) = VirtualDisplayScript.expandChecked(src, 50)
        assertEquals(50, exact.length())
        assertFalse(noOverflow)
    }

    @Test
    fun repeatZeroExpandsToNothing() {
        val inner = JSONArray().put(JSONObject().put("action", "tap"))
        val src = JSONArray().put(JSONObject().put("action", "repeat").put("count", 0).put("steps", inner))
        assertEquals(0, VirtualDisplayScript.expand(src, 200).length())
    }

    @Test
    fun undefinedPlaceholderIsKept() {
        assertEquals("a {{missing}} b", VirtualDisplayScript.interpolate("a {{missing}} b", mapOf("pkg" to "com.x")))
        assertEquals("a com.x b", VirtualDisplayScript.interpolate("a {{pkg}} b", mapOf("pkg" to "com.x")))
    }

    @Test
    fun interpolateIsSinglePass() {
        // 变量值里的 {{...}} 不再被二次展开（旧实现按 key 顺序逐个 replace，结果依赖 map 顺序）
        assertEquals("{{b}}", VirtualDisplayScript.interpolate("{{a}}", linkedMapOf("a" to "{{b}}", "b" to "BOOM")))
        assertEquals("1-2-1", VirtualDisplayScript.interpolate("{{a}}-{{b}}-{{a}}", linkedMapOf("a" to "1", "b" to "2")))
        // 未闭合的占位符原样保留
        assertEquals("x{{a", VirtualDisplayScript.interpolate("x{{a", mapOf("a" to "1")))
    }

    @Test
    fun substituteReachesNestedArgs() {
        val step = JSONObject()
            .put("action", "tool")
            .put("name", "taffy_file")
            .put("args", JSONObject().put("path", "{{dir}}/a.txt").put("hex", "{{pkg}}"))
        val out = VirtualDisplayScript.substitute(step, mapOf("dir" to "/data/x", "pkg" to "com.y"))
        assertEquals("/data/x/a.txt", out.getJSONObject("args").getString("path"))
        assertEquals("com.y", out.getJSONObject("args").getString("hex"))
        // 原对象不被改动（深拷贝语义）
        assertEquals("{{dir}}/a.txt", step.getJSONObject("args").getString("path"))
    }

    @Test
    fun assertFileSizeAndText() {
        val f = tmp.newFile("a.log")
        f.writeText("hello taffy")
        val okFile = VirtualDisplayScript.evalAssert(JSONObject().put("type", "file").put("path", f.absolutePath))
        assertTrue(okFile.first)

        val missFile = VirtualDisplayScript.evalAssert(
            JSONObject().put("type", "file").put("path", tmp.root.resolve("nope").absolutePath),
        )
        assertFalse(missFile.first)

        val size = VirtualDisplayScript.evalAssert(
            JSONObject().put("type", "size").put("path", f.absolutePath).put("minBytes", 5),
        )
        assertTrue(size.first)
        val sizeFail = VirtualDisplayScript.evalAssert(
            JSONObject().put("type", "size").put("path", f.absolutePath).put("minBytes", 5000),
        )
        assertFalse(sizeFail.first)

        val hit = VirtualDisplayScript.evalAssert(
            JSONObject().put("type", "text").put("path", f.absolutePath).put("contains", "taffy"),
        )
        assertTrue(hit.first)
        val miss = VirtualDisplayScript.evalAssert(
            JSONObject().put("type", "text").put("path", f.absolutePath).put("contains", "zzz"),
        )
        assertFalse(miss.first)
    }

    @Test
    fun expectPassCoversFoundAndFail() {
        assertTrue(VirtualDisplayScript.expectPass("ok", true, false))
        assertFalse(VirtualDisplayScript.expectPass("fail", true, false))
        assertTrue(VirtualDisplayScript.expectPass("fail", false, false))
        assertTrue(VirtualDisplayScript.expectPass("found", true, true))
        assertFalse(VirtualDisplayScript.expectPass("found", true, false))
        assertFalse(VirtualDisplayScript.expectPass("found", false, true))
        assertTrue(VirtualDisplayScript.expectPass("notfound", true, false))
        assertFalse(VirtualDisplayScript.expectPass("not_found", true, true))
        assertTrue(VirtualDisplayScript.expectPass("success", true, false))
    }

    @Test
    fun nextRoundPlans() {
        assertEquals(VirtualDisplayScript.RoundPlan.DONE, VirtualDisplayScript.nextRound(true, 3, 3, keepGoing = false))
        assertEquals(VirtualDisplayScript.RoundPlan.NEXT, VirtualDisplayScript.nextRound(true, 1, 3, keepGoing = false))
        assertEquals(
            VirtualDisplayScript.RoundPlan.NEXT,
            VirtualDisplayScript.nextRound(true, 1, Int.MAX_VALUE, keepGoing = false),
        )
        assertEquals(VirtualDisplayScript.RoundPlan.FAIL, VirtualDisplayScript.nextRound(false, 1, 3, keepGoing = false))
        assertEquals(VirtualDisplayScript.RoundPlan.FAIL, VirtualDisplayScript.nextRound(false, 3, 3, keepGoing = true))
        assertEquals(
            VirtualDisplayScript.RoundPlan.NEXT_AFTER_FAIL,
            VirtualDisplayScript.nextRound(false, 1, 3, keepGoing = true),
        )
    }

    @Test
    fun pickHitTakesLastMatchIgnoringCase() {
        val lines = listOf(
            "I/ActivityManager: Start proc com.demo",
            "E/AndroidRuntime: FATAL EXCEPTION: main",
            "I/demo: retry button clicked",
            "E/AndroidRuntime: FATAL EXCEPTION: worker",
        )
        assertEquals("E/AndroidRuntime: FATAL EXCEPTION: worker", VirtualDisplayScript.pickHit(lines, "fatal exception"))
        assertEquals("I/demo: retry button clicked", VirtualDisplayScript.pickHit(lines, "Retry"))
        assertEquals(null, VirtualDisplayScript.pickHit(lines, "nomatch"))
        assertEquals(null, VirtualDisplayScript.pickHit(lines, "   "))
        assertEquals(null, VirtualDisplayScript.pickHit(emptyList(), "fatal"))
    }

    @Test
    fun expandCheckedRejectsOutOfRangeCount() {
        // count 越界不能 coerceIn 静默改值：-3 整段循环无声消失、60 只跑 50 份都仍报 done
        val inner = JSONArray().put(JSONObject().put("action", "tap"))
        for (bad in intArrayOf(-3, 51, 10000)) {
            val src = JSONArray().put(JSONObject().put("action", "repeat").put("count", bad).put("steps", inner))
            val (out, overflow) = VirtualDisplayScript.expandChecked(src, 200)
            assertTrue("count=$bad 应报 overflow", overflow)
            assertEquals("count=$bad 不应产生步骤", 0, out.length())
        }
        // 0 是显式空循环：允许，不报 overflow
        val zero = JSONArray().put(JSONObject().put("action", "repeat").put("count", 0).put("steps", inner))
        val (zout, zof) = VirtualDisplayScript.expandChecked(zero, 200)
        assertFalse(zof)
        assertEquals(0, zout.length())
    }
}
