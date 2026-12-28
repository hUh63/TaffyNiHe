package com.soreverse.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** EditorTextOps 纯逻辑单测（不碰 Android API，也不依赖 org.json）。 */
class EditorTextOpsTest {

    private val text = "alpha\nbeta\ngamma\ndelta"

    @Test
    fun lineOf_and_columnOf() {
        assertEquals(1, EditorTextOps.lineOf(text, 0))
        assertEquals(2, EditorTextOps.lineOf(text, 6))     // 'b' of beta
        assertEquals(4, EditorTextOps.lineOf(text, text.length))
        assertEquals(1, EditorTextOps.columnOf(text, 0))
        assertEquals(2, EditorTextOps.columnOf(text, 1))
        assertEquals(1, EditorTextOps.columnOf(text, 6))   // beta 行首
    }

    @Test
    fun lineStartOffset_bounds() {
        assertEquals(0, EditorTextOps.lineStartOffset(text, 1))
        assertEquals(6, EditorTextOps.lineStartOffset(text, 2))
        assertEquals(11, EditorTextOps.lineStartOffset(text, 3))
        assertEquals(text.length, EditorTextOps.lineStartOffset(text, 99))
    }

    @Test
    fun selectionLineRange_coversBothEnds() {
        assertEquals(2 to 2, EditorTextOps.selectionLineRange(text, 6, 10))
        assertEquals(1 to 3, EditorTextOps.selectionLineRange(text, 0, 12))
        assertEquals(4 to 4, EditorTextOps.selectionLineRange(text, text.length, text.length))
    }

    @Test
    fun indent_addsFourSpaces() {
        val (t, caret) = EditorTextOps.indent("a\nb", 0, 3, outdent = false, useTab = false)
        assertEquals("    a\n    b", t)
        assertEquals(0, caret)
    }

    @Test
    fun indent_usesTabForShell() {
        val (t, _) = EditorTextOps.indent("echo hi", 0, 0, outdent = false, useTab = true)
        assertEquals("\techo hi", t)
    }

    @Test
    fun outdent_removesOneUnit_onlyWhenPresent() {
        val src = "    a\n    b\nc"
        val (t, _) = EditorTextOps.indent(src, 0, src.length, outdent = true, useTab = false)
        assertEquals("a\nb\nc", t)
    }

    @Test
    fun toggleComment_addsThenRemoves() {
        val src = "x = 1\ny = 2"
        val (commented, _) = EditorTextOps.toggleComment(src, 0, src.length, "# ")
        assertEquals("# x = 1\n# y = 2", commented)
        val (restored, _) = EditorTextOps.toggleComment(commented, 0, commented.length, "# ")
        assertEquals(src, restored)
    }

    @Test
    fun moveLines_upAndDown_withBoundary() {
        // "1\n2\n3"：行首偏移分别是 0 / 2 / 4
        val src = "1\n2\n3"
        // 第 2 行上移 → 1 与 2 交换
        assertEquals("2\n1\n3", EditorTextOps.moveLines(src, 2, 2, -1).first)
        // 第 1 行下移 → 1 与 2 交换
        assertEquals("2\n1\n3", EditorTextOps.moveLines(src, 0, 0, 1).first)
        // 已在顶部再上移 → 原样返回
        assertEquals(src, EditorTextOps.moveLines(src, 0, 0, -1).first)
        // 已在底部再下移 → 原样返回
        assertEquals(src, EditorTextOps.moveLines(src, 4, 4, 1).first)
        // 跨两行整体上移（第 2~3 行 → 顶部）
        assertEquals("2\n3\n1", EditorTextOps.moveLines(src, 2, 4, -1).first)
    }

    @Test
    fun duplicateLines_insertsBelow() {
        val (t, _) = EditorTextOps.duplicateLines("a\nb\nc", 0, 0)
        assertEquals("a\na\nb\nc", t)
    }

    @Test
    fun deleteLines_keepsAtLeastOneEmptyLine() {
        // 删第 1 行
        assertEquals("b\nc", EditorTextOps.deleteLines("a\nb\nc", 0, 0).first)
        // 只剩一行时删掉 → 留一个空行
        assertEquals("", EditorTextOps.deleteLines("only", 0, 0).first)
        // 删第 2~3 行（offset 2..4）→ 只剩 a
        assertEquals("a", EditorTextOps.deleteLines("a\nb\nc", 2, 4).first)
    }

    @Test
    fun changeCase_returnsOriginalWhenNoSelection() {
        val (t, caret) = EditorTextOps.changeCase("abc", 1, 1, upper = true)
        assertEquals("abc", t)
        assertEquals(1, caret)
        assertEquals("ABC", EditorTextOps.changeCase("abc", 0, 3, upper = true).first)
        assertEquals("abc", EditorTextOps.changeCase("ABC", 0, 3, upper = false).first)
    }

    @Test
    fun insertAndDeleteBackward() {
        assertEquals("aXb", EditorTextOps.insert("ab", 1, 1, "X").first)
        assertEquals("ab", EditorTextOps.insert("aZZb", 1, 3, "").first)
        assertEquals("ab", EditorTextOps.deleteBackward("acb", 2, 2).first)
        assertEquals("c", EditorTextOps.deleteBackward("abc", 0, 2).first)
        assertEquals("abc", EditorTextOps.deleteBackward("abc", 0, 0).first)
    }

    @Test
    fun moveCaretVertical_keepsColumnWhenPossible() {
        val src = "abcd\nx\nabcdef"
        // 第 2 行第 2 列上移 → 第 1 行第 2 列（offset 1）
        assertEquals(1, EditorTextOps.moveCaretVertical(src, 6, -1))
        // 已在顶部再上移 → 不动
        assertEquals(0, EditorTextOps.moveCaretVertical(src, 0, -1))
    }

    @Test
    fun moveCaretEdge_homeAndEnd() {
        val src = "hello\nworld"
        assertEquals(0, EditorTextOps.moveCaretEdge(src, 3, toEnd = false))
        assertEquals(5, EditorTextOps.moveCaretEdge(src, 3, toEnd = true))
        assertEquals(6, EditorTextOps.moveCaretEdge(src, 8, toEnd = false))
    }

    @Test
    fun formatJson_prettyAndInvalid() {
        assertEquals("{\n  \"a\": 1\n}", EditorTextOps.formatJson("{\"a\":1}"))
        assertEquals("[\n  1\n]", EditorTextOps.formatJson("[1]"))
        assertEquals("{\n  \"a\": {\n    \"b\": [\n      1,\n      2\n    ]\n  }\n}",
            EditorTextOps.formatJson("{\"a\":{\"b\":[1,2]}}"))
        assertEquals("{}", EditorTextOps.formatJson("{}"))
        assertNull(EditorTextOps.formatJson("{oops}"))
        assertNull(EditorTextOps.formatJson(""))
        assertNull(EditorTextOps.formatJson("{\"a\":}"))
        // 字符串里的括号/冒号不能影响结构
        val obj = EditorTextOps.formatJson("{\"k\":\"a:{b}\"}")
        assertNotNull(obj)
        assertTrue(obj!!.contains("\"a:{b}\""))
        // 深度上限：128 层可格式化，129 层按非法 JSON 返回 null（防 StackOverflowError）
        assertNotNull(EditorTextOps.formatJson("[".repeat(128) + "1" + "]".repeat(128)))
        assertNull(EditorTextOps.formatJson("[".repeat(129) + "1" + "]".repeat(129)))
        // 非 BMP 字符（代理对）走 Kotlin 回落路径也要保持原样
        val emoji = EditorTextOps.formatJson("{\"e\":\"\uD83D\uDE00\"}")
        assertNotNull(emoji)
        assertTrue(emoji!!.contains("\uD83D\uDE00"))
    }

    @Test
    fun trimTrailing_onlyTrimsLineEnds() {
        assertEquals("a\nb", EditorTextOps.trimTrailing("a  \nb\t"))
    }

    // ── 多行同列插入（列编辑在单光标编辑器里的落地形态） ──

    @Test
    fun insertAtColumn_lineEnd_skipsBlankLines() {
        val src = "a\n\nb"
        val (out, _) = EditorTextOps.insertAtColumn(src, 0, src.length, "X", atEnd = true)
        assertEquals("aX\n\nbX", out)
    }

    @Test
    fun insertAtColumn_afterIndent_keepsIndent() {
        val src = "  a\n    b\nc"
        val (out, _) = EditorTextOps.insertAtColumn(src, 0, src.length, "@", atEnd = false)
        assertEquals("  @a\n    @b\n@c", out)
    }

    @Test
    fun insertAtColumn_fixedColumn_padsShortLines() {
        val src = "abcdef\nab"
        val (out, _) = EditorTextOps.insertAtColumn(src, 0, src.length, "|", atEnd = false, column = 4)
        assertEquals("abcd|ef\nab  |", out)
    }

    @Test
    fun insertAtColumn_emptyInsertIsNoop() {
        val src = "  a"
        assertEquals(src to 0, EditorTextOps.insertAtColumn(src, 0, src.length, "", atEnd = false))
    }

    @Test
    fun selectionLineRange_edgeCases() {
        // 空串 / 光标无选区 / 末尾越界：一次扫描版本必须与两次 lineOf 等价
        assertEquals(1 to 1, EditorTextOps.selectionLineRange("", 0, 0))
        assertEquals(2 to 2, EditorTextOps.selectionLineRange("\n", 1, 1)) // 换行本身算下一行
        assertEquals(4 to 4, EditorTextOps.selectionLineRange(text, text.length, text.length))
        assertEquals(1 to 4, EditorTextOps.selectionLineRange(text, 0, 999))
        assertEquals(2 to 2, EditorTextOps.selectionLineRange(text, 6, 6))
    }

    @Test
    fun findAllIgnoreCase_keepsOriginalOffsets() {
        val src = "Alpha alpha ALPHA \u4e2d\u6587alpha"
        assertEquals(listOf(0, 6, 12, 20), EditorTextOps.findAllIgnoreCase(src, "alpha"))
        assertEquals(emptyList<Int>(), EditorTextOps.findAllIgnoreCase("abc", ""))
        assertEquals(emptyList<Int>(), EditorTextOps.findAllIgnoreCase("a", "abcdef"))
        // 与「先 lowercase 再 findAll」在 ASCII 上结果一致
        assertEquals(
            EditorTextOps.findAll(src.lowercase(), "alpha"),
            EditorTextOps.findAllIgnoreCase(src, "alpha"),
        )
    }

    @Test
    fun lineOf_noExceptionOnLargeOffset() {
        val big = "x\n".repeat(20000)
        assertEquals(20001, EditorTextOps.lineOf(big, big.length))
        assertEquals(1, EditorTextOps.lineOf(big, 0))
    }

    @Test
    fun transformLines_touchesOnlyTargetRange() {
        val t = "a\nb\nc\nd"
        val (out, caret) = EditorTextOps.transformLines(t, 2, 3) { line, idx -> "$idx:$line" }
        assertEquals("a\n1:b\n2:c\nd", out)
        assertEquals(2, caret)   // 第 2 行行首
        // 越界：夹到首/末行，不抛
        val (o2, _) = EditorTextOps.transformLines(t, 99, 99) { line, _ -> "<" + line + ">" }
        assertEquals("a\nb\nc\n<d>", o2)
        // 单行文本
        val (o3, c3) = EditorTextOps.transformLines("x", 1, 1) { line, _ -> line.uppercase() }
        assertEquals("X", o3)
        assertEquals(0, c3)
    }

    @Test
    fun trimTrailing_keepsLineStructure() {
        assertEquals("a\nb\n\nc", EditorTextOps.trimTrailing("a  \nb\t\n   \nc\t "))
        assertEquals("", EditorTextOps.trimTrailing(""))
        assertEquals("\n\n", EditorTextOps.trimTrailing("  \n\t\n"))
        assertEquals("no-newline", EditorTextOps.trimTrailing("no-newline  "))
    }
}
