package com.soreverse.mcp.mcp

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ToolSafety：破坏性工具判定（含 action 网关的参数级判定）。 */
class ToolSafetyTest {

    @Test
    fun actionGatewaysAreJudgedByActionArgument() {
        // taffy_file / taffy_archive 的工具名不含任何提示词，只有看 action 才能拦住写/删
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "delete")))
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "write")))
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "replace")))
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "rename")))
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "copy")))
        assertTrue(ToolSafety.isDestructive("taffy_archive", JSONObject().put("action", "extract")))
        assertTrue(ToolSafety.isDestructive("taffy_archive", JSONObject().put("action", "add")))
        // 只读 action 仍放行
        assertFalse(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "read")))
        assertFalse(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "list")))
        assertFalse(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", "search")))
        // 无 action 参数时退回按工具名判定（不误伤）
        assertFalse(ToolSafety.isDestructive("taffy_read_disasm", JSONObject()))
        assertTrue(ToolSafety.isDestructive("taffy_edit_asm", JSONObject()))
    }

    @Test
    fun writeHintsCoverBuildAndArchiveTools() {
        for (n in listOf(
            "taffy_archive_create", "taffy_archive_extract",
            "taffy_build_so", "taffy_pe_build", "taffy_apk_rebuild", "taffy_dex_unpack",
        )) {
            assertTrue(n, ToolSafety.isDestructive(n))
        }
        // 只读工具不得被新增提示词误伤
        for (n in listOf("taffy_read_disasm", "taffy_so_addr_map", "taffy_analyze_elf", "taffy_pe_read_section")) {
            assertFalse(n, ToolSafety.isDestructive(n))
        }
    }

    @Test
    fun actionMatchIsCaseInsensitiveAndTrimmed() {
        assertTrue(ToolSafety.isDestructive("taffy_file", JSONObject().put("action", " DELETE ")))
    }
}
