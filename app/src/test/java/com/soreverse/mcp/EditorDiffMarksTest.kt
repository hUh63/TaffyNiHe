package com.soreverse.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** EditorDiffMarks 行级标记单测（纯逻辑）。 */
class EditorDiffMarksTest {

    @Test
    fun noBaseline_returnsEmpty() {
        assertTrue(EditorDiffMarks.diff(null, "a\nb").isEmpty())
    }

    @Test
    fun identical_returnsEmpty() {
        assertTrue(EditorDiffMarks.diff("a\nb\nc", "a\nb\nc").isEmpty())
    }

    @Test
    fun pureAppend_marksAdded() {
        val m = EditorDiffMarks.diff("a\nb", "a\nb\nc\nd")
        assertEquals(EditorDiffMarks.Mark.ADDED, m[3])
        assertEquals(EditorDiffMarks.Mark.ADDED, m[4])
        assertEquals(2, m.size)
    }

    @Test
    fun pureDelete_marksDeletionPoint() {
        val m = EditorDiffMarks.diff("a\nb\nc", "a")
        assertEquals(EditorDiffMarks.Mark.DELETED, m[1])
    }

    @Test
    fun replacedLine_marksModified() {
        val m = EditorDiffMarks.diff("a\nB\nc", "a\nb\nc")
        assertEquals(EditorDiffMarks.Mark.MODIFIED, m[2])
        assertEquals(1, m.size)
    }

    @Test
    fun insertionInside_marksOnlyInsertedLine() {
        val m = EditorDiffMarks.diff("a\nc", "a\nb\nc")
        assertEquals(EditorDiffMarks.Mark.ADDED, m[2])
        assertEquals(1, m.size)
    }

    @Test
    fun mixedChange_isBoundedAndMarksMiddle() {
        val old = (1..20).joinToString("\n") { "line$it" }
        val new = (1..20).joinToString("\n") { if (it == 10) "CHANGED" else "line$it" }
        val m = EditorDiffMarks.diff(old, new)
        assertEquals(EditorDiffMarks.Mark.MODIFIED, m[10])
        assertEquals(1, m.size)
    }

    @Test
    fun oversizedText_skipsWithoutSplitting() {
        // 体积闸门必须在 split 之前：2 MB 文本不该先分配几十万个 String 再判断行数
        val big = "x".repeat(1_600_000)
        assertTrue(EditorDiffMarks.diff("a", big).isEmpty())
        assertTrue(EditorDiffMarks.diff(big, "a").isEmpty())
        assertTrue(EditorDiffMarks.diff(big, big).isEmpty())
    }

    @Test
    fun deletionAtFirstLineClampsToOne() {
        val m = EditorDiffMarks.diff("x\na\nb", "a\nb")
        assertEquals(EditorDiffMarks.Mark.DELETED, m[1])
        assertEquals(1, m.size)
    }

    @Test
    fun trailingNewlineAppendIsAnAddedLine() {
        // "a\nb" -> "a\nb\n"：多出一个空行（与 Rust linediff 同语义）
        val m = EditorDiffMarks.diff("a\nb", "a\nb\n")
        assertEquals(EditorDiffMarks.Mark.ADDED, m[3])
        assertEquals(1, m.size)
    }

    @Test
    fun moreNewLinesThanOldMarksAddedAfterModified() {
        val m = EditorDiffMarks.diff("a\nb\nz", "a\nB\nC\nD\nz")
        assertEquals(EditorDiffMarks.Mark.MODIFIED, m[2])
        assertEquals(EditorDiffMarks.Mark.ADDED, m[3])
        assertEquals(EditorDiffMarks.Mark.ADDED, m[4])
        assertEquals(3, m.size)
    }

    @Test
    fun emojiLinesDoNotBreakDiff() {
        // 代理对内容走 Kotlin 回落路径（Rust 侧 hasSurrogate 拦截），结果与纯文本一致
        val m = EditorDiffMarks.diff("a\n😀", "a\n😀x")
        assertEquals(EditorDiffMarks.Mark.MODIFIED, m[2])
        assertEquals(1, m.size)
    }
}
