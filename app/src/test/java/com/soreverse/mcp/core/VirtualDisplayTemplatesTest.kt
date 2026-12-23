package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模板是「后台自动化」的开箱即用入口，占位符替换错了会直接导致脚本跑错应用，
 * 所以这里对三个关键点做断言：都存在、占位符被替换干净、未知模板返回 null。
 */
class VirtualDisplayTemplatesTest {

    @Test
    fun listHasExpectedTemplates() {
        val arr = VirtualDisplayTemplates.list()
        assertEquals(3, arr.length())
        val ids = (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }
        assertEquals(listOf("probe", "triage", "cold-start"), ids)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            assertTrue(o.getString("name").isNotBlank())
            assertTrue(o.getString("en").isNotBlank())
            assertTrue(o.getBoolean("pkgRequired"))
            assertTrue(o.getJSONArray("steps").length() > 0)
        }
    }

    @Test
    fun materializeReplacesPlaceholder() {
        val steps = VirtualDisplayTemplates.materialize("probe", "com.example.app")
        assertNotNull(steps)
        val text = steps!!.toString()
        assertTrue("占位符应被替换干净: $text", !text.contains("{{pkg}}"))
        var launchPkg: String? = null
        for (i in 0 until steps.length()) {
            val s = steps.getJSONObject(i)
            if (s.optString("action") == "launch") launchPkg = s.optString("pkg")
        }
        assertEquals("com.example.app", launchPkg)
    }

    @Test
    fun materializeHandlesQuoteInPkg() {
        // 旧实现是在 JSON 文本上 replace("{{pkg}}", pkg)：包名带引号会把 JSON 弄坏 → 返回 null
        val steps = VirtualDisplayTemplates.materialize("probe", "com.ex\"ample")
        assertNotNull("包名带引号不应把 JSON 弄坏", steps)
        var launchPkg: String? = null
        for (i in 0 until steps!!.length()) {
            val s = steps.getJSONObject(i)
            if (s.optString("action") == "launch") launchPkg = s.optString("pkg")
        }
        assertEquals("com.ex\"ample", launchPkg)
    }

    @Test
    fun materializeUnknownReturnsNull() {
        assertNull(VirtualDisplayTemplates.materialize("nope", "com.x"))
    }

    @Test
    fun triageUsesToolStepsAndCapture() {
        val steps = VirtualDisplayTemplates.materialize("triage", "com.x")!!
        var toolSteps = 0
        var capture = 0
        for (i in 0 until steps.length()) {
            val s = steps.getJSONObject(i)
            if (s.optString("action") != "tool") continue
            toolSteps++
            if (s.optString("name") == "taffy_capture") capture++
        }
        assertTrue("triage 应该包含工具步骤", toolSteps >= 2)
        assertTrue("triage 应该开/收抓包", capture >= 2)
    }
}
