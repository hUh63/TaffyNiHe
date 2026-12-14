package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiTreeTest {

    @Test fun centerAcceptsDumpBounds() {
        assertEquals(55 to 50, UiTree.centerOf("[10,20][100,80]"))
        assertEquals(55 to 50, UiTree.centerOf("10,20,100,80"))
    }

    @Test fun centerRejectsGarbage() {
        assertNull(UiTree.centerOf(""))
        assertNull(UiTree.centerOf("[1,2][3]"))
        assertNull(UiTree.centerOf("[a,b][c,d]"))
    }

    @Test fun parseSkipsBadRowsAndKeepsOrder() {
        val kv = linkedMapOf(
            "NODE1" to "设置||com.android.settings:id/title|[10,20][200,80]",
            "NODE2" to "broken",
            "NODE3" to "WLAN|无线网络||[0,100][1080,200]",
            "NODE4" to "|仅描述||[0,0][10,10]",
            "OTHER" to "x",
        )
        val nodes = UiTree.parse(kv)
        assertEquals(3, nodes.size)
        assertEquals("设置", nodes[0].label)
        assertEquals(105, nodes[0].cx)
        assertEquals(50, nodes[0].cy)
        assertEquals("WLAN", nodes[1].label)
        assertEquals(540, nodes[1].cx)
        assertEquals(150, nodes[1].cy)
        assertEquals("仅描述", nodes[2].label)
    }

    @Test fun labelFallsBackToResourceIdTail() {
        val n = UiTree.Node("", "", "com.foo:id/btn_ok", "[0,0][10,10]", 5, 5)
        assertEquals("btn_ok", n.label)
        assertTrue(n.toJson().optString("label") == "btn_ok")
    }
}
