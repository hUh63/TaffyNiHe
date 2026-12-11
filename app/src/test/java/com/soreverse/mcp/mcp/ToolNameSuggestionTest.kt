package com.soreverse.mcp.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 工具名纠错 + lean 语义的回归测试。
 *
 * 两件事都在真机上极难发现：
 *  - 打错名字只会看到一句 `TOOL_NOT_FOUND: name`，到底该叫什么全靠猜；
 *  - lean 的语义曾被写反（藏了逆向要用的 XOR，留着剪贴板/通知），界面上只会「少几个工具」。
 */
class ToolNameSuggestionTest {

    private val known = listOf(
        "taffy_so_open", "taffy_so_close", "taffy_read_disasm",
        "taffy_file", "taffy_analyze_cfg", "taffy_decrypt_xor",
    )

    @Test
    fun fixesTransposition() {
        assertTrue(ToolNameSuggestion.suggest("taffy_so_opne", known).contains("taffy_so_open"))
    }

    @Test
    fun acceptsMissingPrefix() {
        assertTrue(ToolNameSuggestion.suggest("so_open", known).contains("taffy_so_open"))
    }

    @Test
    fun acceptsSeparatorVariants() {
        assertTrue(ToolNameSuggestion.suggest("taffy-so-open", known).contains("taffy_so_open"))
        assertTrue(ToolNameSuggestion.suggest("TAFFY_SO_OPEN", known).contains("taffy_so_open"))
    }

    @Test
    fun matchesBySubstring() {
        assertTrue(ToolNameSuggestion.suggest("cfg", known).contains("taffy_analyze_cfg"))
    }

    @Test
    fun noGuessForGarbage() {
        assertTrue(ToolNameSuggestion.suggest("zzzzzzzzzz", known).isEmpty())
        assertTrue(ToolNameSuggestion.suggest("   ", known).isEmpty())
    }

    @Test
    fun capsAtThree() {
        assertTrue(ToolNameSuggestion.suggest("taffy_so", known).size <= 3)
    }

    @Test
    fun notFoundPayloadIsSelfHealing() {
        val body: JSONObject = ToolNameSuggestion.notFound("taffy_so_opne")
        assertFalse(body.optBoolean("ok", true))
        val err = body.optJSONObject("error")
        assertNotNull(err)
        assertEquals("TOOL_NOT_FOUND", err!!.optString("code"))
        assertTrue(err.optJSONArray("didYouMean").length() >= 1)
        assertTrue(body.optJSONArray("nextActions").length() >= 1)
    }

    @Test
    fun leanHidesDeviceUtilitiesNotReTools() {
        // XOR 是逆向里常用的字符串解密工具：不能被 lean 藏起来，且要落在 re 档位包含的分类里
        val xor = ToolCatalog.byName["taffy_decrypt_xor"]
        assertNotNull("taffy_decrypt_xor 必须存在", xor)
        assertFalse("XOR 不应被 lean 折叠", xor!!.meta.generic)
        assertEquals("analyze", xor.meta.category)

        // 纯设备工具：默认（lean=true）折叠，仍可按名调用、也能被 taffy_tool_find 检索
        listOf(
            "taffy_clipboard", "taffy_send_notification",
            "taffy_check_permission", "taffy_permission_state",
        ).forEach { name ->
            val h = ToolCatalog.byName[name]
            assertNotNull("$name 必须存在", h)
            assertTrue("$name 应被 lean 折叠", h!!.meta.generic)
        }
    }
}
