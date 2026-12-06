package com.soreverse.mcp.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArgSummaryTest {

    @Test
    fun sensitiveKeysAreMasked() {
        val o = JSONObject()
            .put("path", "/sdcard/a.so")
            .put("apiKey", "sk-1234567890")
            .put("accessToken", "abcdef")
            .put("password", "p@ss")
        val s = ArgSummary.of(o)
        assertTrue(s.contains("path=/sdcard/a.so"))
        assertTrue(s.contains("apiKey=***"))
        assertTrue(s.contains("accessToken=***"))
        assertTrue(s.contains("password=***"))
        assertFalse(s.contains("sk-1234567890"))
        assertFalse(s.contains("abcdef"))
    }

    @Test
    fun isSensitiveKeyIsCaseInsensitive() {
        assertTrue(ArgSummary.isSensitiveKey("APIKEY"))
        assertTrue(ArgSummary.isSensitiveKey("X-Auth"))
        assertTrue(ArgSummary.isSensitiveKey("cookie"))
        assertFalse(ArgSummary.isSensitiveKey("path"))
        assertFalse(ArgSummary.isSensitiveKey("tool"))
    }

    @Test
    fun longValuesAreTruncated() {
        val o = JSONObject().put("hex", "AB".repeat(200))
        val s = ArgSummary.of(o)
        assertTrue(s.length <= 240)
        assertTrue(s.endsWith("…") || s.length <= 240)
        assertFalse(s.contains("ABABABABABABABABABABABABABABABABABABABABABABABABABABABABABABABABAB"))
    }

    @Test
    fun newlinesAreFlattened() {
        val o = JSONObject().put("pseudo", "line1\nline2\r\nline3")
        val s = ArgSummary.of(o)
        assertFalse(s.contains("\n"))
        assertFalse(s.contains("\r"))
    }

    @Test
    fun emptyArgsGiveEmptyString() {
        assertEquals("", ArgSummary.of(null))
        assertEquals("", ArgSummary.of(JSONObject()))
    }

    @Test
    fun totalLengthIsBounded() {
        val o = JSONObject()
        for (i in 0 until 40) o.put("k$i", "value-$i")
        val s = ArgSummary.of(o, maxTotal = 120)
        assertTrue(s.length <= 120)
    }
}
