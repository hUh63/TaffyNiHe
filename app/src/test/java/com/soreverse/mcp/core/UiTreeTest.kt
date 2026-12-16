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
            "NODE5" to "登录||btn_login|[100,100][300,200]|1",
            "NODE6" to "文本|||[0,300][10,400]|0",
            "OTHER" to "x",
        )
        val nodes = UiTree.parse(kv)
        assertEquals(5, nodes.size)
        assertEquals("设置", nodes[0].label)
        assertEquals(105, nodes[0].cx)
        assertEquals(50, nodes[0].cy)
        assertEquals("WLAN", nodes[1].label)
        assertEquals(540, nodes[1].cx)
        assertEquals(150, nodes[1].cy)
        assertEquals("仅描述", nodes[2].label)
        assertEquals("登录", nodes[3].label)
        assertEquals(true, nodes[3].clickable)
        assertEquals(200, nodes[3].cx)
        assertEquals(150, nodes[3].cy)
        assertEquals(false, nodes[4].clickable)
        assertEquals(true, nodes[3].toJson().optBoolean("clickable"))
    }

    @Test fun screenPromptMarksClickableAndShot() {
        val nodes = listOf(
            UiTree.Node("登录", "", "com.demo:id/login", "[100,100][300,200]", 200, 150, clickable = true),
            UiTree.Node("", "返回", "", "[0,0][80,80]", 40, 40),
        )
        val text = UiTree.screenPrompt("com.demo", 3, nodes, "/tmp/cap-1.png")
        assertTrue(text.contains("应用：com.demo"))
        assertTrue(text.contains("显示器：#3"))
        assertTrue(text.contains("1. 登录  (200,150)  [可点]"))
        assertTrue(text.contains("2. 返回  (40,40)"))
        assertTrue(text.contains("最近截图：/tmp/cap-1.png"))
        assertTrue(UiTree.screenPrompt("", -1, emptyList()).contains("没有读到界面节点"))
    }

    @Test fun labelFallsBackToResourceIdTail() {
        val n = UiTree.Node("", "", "com.foo:id/btn_ok", "[0,0][10,10]", 5, 5)
        assertEquals("btn_ok", n.label)
        assertTrue(n.toJson().optString("label") == "btn_ok")
    }
}
