package com.soreverse.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 标签模型的纯逻辑单测：多标签的 dirty 归属、草稿身份、关闭后的选中下标、文件名消毒。
 *
 * 这几个点是「切标签后未保存标记消失」「所有草稿共用一份快照」两个老 bug 的根因，
 * 以后改动必须过这组断言。
 */
class EditorTabModelTest {

    private fun tab(
        name: String = "a.py",
        path: String? = "a.py",
        code: String = "x",
        saved: String = "x",
        untitled: Boolean = false,
    ) = EditorTab(name, path, code, CodeHighlighter.Lang.TEXT, untitled, saved)

    @Test
    fun dirtyFollowsOwnBaseline() {
        assertFalse(tab(code = "abc", saved = "abc").dirty)
        assertTrue(tab(code = "abc", saved = "ab").dirty)
        // 切走再切回：基线不随 code 变
        val t = tab(code = "new", saved = "old")
        assertEquals("old", t.copy(code = "new2").savedCode)
        assertTrue(t.copy(code = "new2").dirty)
    }

    @Test
    fun keyIsUniquePerUntitledTab() {
        val a = tab(name = "草稿", path = null, untitled = true)
        val b = tab(name = "草稿", path = null, untitled = true)
        assertNotEquals(a.key, b.key)
        assertTrue(a.key.startsWith("untitled/"))
        // 有路径时用路径，且与文件名无关
        assertEquals("/tmp/x.py", tab(path = "/tmp/x.py").key)
    }

    @Test
    fun openSwitchesToExistingPath() {
        val tabs = listOf(tab(name = "a.py", path = "/a.py"), tab(name = "b.py", path = "/b.py"))
        val (nt, idx) = EditorTabs.open(tabs, "a.py", "/a.py", "x")
        assertEquals(2, nt.size)
        assertEquals(0, idx)
    }

    @Test
    fun openAppendsNewPath() {
        val tabs = listOf(tab(name = "a.py", path = "/a.py"))
        val (nt, idx) = EditorTabs.open(tabs, "c.py", "/c.py", "hello")
        assertEquals(2, nt.size)
        assertEquals(1, idx)
        assertEquals("/c.py", nt[1].path)
        assertFalse(nt[1].dirty)
    }

    @Test
    fun updateKeepsUntouchedFields() {
        val t = tab(code = "typed", saved = "saved")
        val nt = EditorTabs.update(listOf(t), 0, code = "typed2")
        assertEquals("typed2", nt[0].code)
        assertEquals("saved", nt[0].savedCode)   // 不传就不动基线
        assertEquals(CodeHighlighter.Lang.TEXT, nt[0].mode)
    }

    @Test
    fun closeBeforeActiveKeepsSameTab() {
        val tabs = listOf(tab(name = "a"), tab(name = "b"), tab(name = "c"))
        val (nt, na) = EditorTabs.close(tabs, 2, 0, zh = false)
        assertEquals(2, nt.size)
        assertEquals(1, na)
        assertEquals("c", nt[1].name)
    }

    @Test
    fun closeActivePicksNext() {
        val tabs = listOf(tab(name = "a"), tab(name = "b"), tab(name = "c"))
        val (nt, na) = EditorTabs.close(tabs, 1, 1, zh = false)
        assertEquals(2, nt.size)
        assertEquals(1, na)
        assertEquals("c", nt[1].name)
    }

    @Test
    fun closeLastLeavesBlankDraft() {
        val (nt, na) = EditorTabs.close(listOf(tab()), 0, 0, zh = true)
        assertEquals(1, nt.size)
        assertEquals(0, na)
        assertTrue(nt[0].untitled)
        assertEquals("", nt[0].code)
        assertFalse(nt[0].dirty)
    }

    @Test
    fun safeFileBaseSanitizesAndTruncates() {
        assertEquals("草稿", EditorTabs.safeFileBase("草稿"))
        assertEquals("a_b", EditorTabs.safeFileBase("a/b"))
        assertEquals("a_b", EditorTabs.safeFileBase("a\\b"))
        assertFalse(EditorTabs.safeFileBase("../x").contains("/"))
        assertEquals(48, EditorTabs.safeFileBase("a".repeat(200)).length)
        assertEquals("draft", EditorTabs.safeFileBase(""))
    }
}
