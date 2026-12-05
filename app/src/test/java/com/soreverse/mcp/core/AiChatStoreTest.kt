package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话标题推导：聊天列表里全叫「新对话」是最没用的，标题要能一眼认出是哪次对话。
 */
class AiChatStoreTest {

    @Test
    fun derivesTitleFromFirstNonBlankLine() {
        assertEquals("帮我看看这个 so", AiChatStore.deriveTitle("\n  帮我看看这个 so \n第二行"))
    }

    @Test
    fun truncatesLongTitle() {
        val title = AiChatStore.deriveTitle("a".repeat(80))
        assertEquals(25, title.length)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun blankFallsBackToDefault() {
        assertEquals("新对话", AiChatStore.deriveTitle("   \n\t\n  "))
    }
}
