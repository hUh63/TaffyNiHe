package com.soreverse.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AnalysisDescribe 的纯逻辑回归测试。
 *
 * 这批描述器是从 AnalysisWorkspace 迁出来的（原来在 13000 行文件里没法单测）：
 * 它们决定「概览卡片」显示给人看的中文/英文，改错一个字段名不会崩、只是文案变成
 * 「-」，非常容易被忽略，所以在这里把关键字段钉住。
 */
class AnalysisDescribeTest {

    @Test
    fun describeOverviewZhContainsCoreFields() {
        val ov = JSONObject()
            .put("fileName", "libfoo.so")
            .put("architecture", "arm64")
            .put("bits", 64)
            .put("size", 2048L)
            .put("elfType", "DYN")
            .put("entryPoint", "0x1000")
            .put("endian", "little")
        val sb = StringBuilder()
        describeOverview(ov, null, sb, zh = true)
        val s = sb.toString()
        assertTrue(s.contains("文件: libfoo.so"))
        assertTrue(s.contains("架构: arm64/64bit"))
        assertTrue(s.contains("大小: 2.0 KB"))
        assertTrue(s.contains("类型: DYN"))
        assertTrue(s.contains("入口点: 0x1000"))
        assertTrue(s.contains("字节序: little"))
    }

    @Test
    fun describeOverviewEnUsesEnglishLabels() {
        val ov = JSONObject().put("fileName", "x.so").put("architecture", "x86")
        val sb = StringBuilder()
        describeOverview(ov, null, sb, zh = false)
        val s = sb.toString()
        assertTrue(s.contains("File: x.so"))
        assertTrue(s.contains("Arch: x86"))
        assertFalse(s.contains("文件:"))
    }

    @Test
    fun optionalFieldsAreOmittedWhenBlank() {
        val ov = JSONObject().put("fileName", "x.so")
        val sb = StringBuilder()
        describeOverview(ov, null, sb, zh = true)
        val s = sb.toString()
        assertFalse(s.contains("SHA256"))
        assertFalse(s.contains("编译器"))
        assertFalse(s.contains("加壳工具"))
    }

    @Test
    fun describeJsonRoutesOverview() {
        val json = JSONObject().put("overview", JSONObject().put("fileName", "a.so"))
        val sb = StringBuilder()
        describeJson(json, sb, zh = true, indent = 0)
        assertTrue(sb.toString().contains("文件: a.so"))
    }

    @Test
    fun describeJsonHandlesEmptyObject() {
        val sb = StringBuilder()
        describeJson(JSONObject(), sb, zh = true, indent = 0)
        // 不崩即可：具体文案随实现变化，不强断言
        assertTrue(sb.length >= 0)
    }

    @Test
    fun fieldLabelChMapsKnownAndPassesUnknown() {
        assertEquals("时间戳", fieldLabelCh("timestamp"))
        assertEquals("编译器版本", fieldLabelCh("compilerVersion"))
        assertEquals("依赖库", fieldLabelCh("libraries"))
        // 未知键原样返回（前端会回退成英文/原键名）
        assertEquals("someUnknownKey", fieldLabelCh("someUnknownKey"))
    }

    @Test
    fun ghIsBlankAware() {
        assertFalse(gh(null))
        assertFalse(gh(""))
        assertFalse(gh("   "))
        assertTrue(gh("x"))
    }

    @Test
    fun overviewExtrasTextNeverThrowsOnEmpty() {
        // 空对象不该崩；内容随实现演进不钉死
        assertTrue(overviewExtrasText(JSONObject(), zh = true).length >= 0)
    }
}
