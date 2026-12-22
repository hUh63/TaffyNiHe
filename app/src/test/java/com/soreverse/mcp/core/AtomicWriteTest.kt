package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 原子写：成功路径不留临时文件；失败路径（目标是目录）必须回 false 且不留
 * 「.xxx.tmp<n>」垃圾（每次失败攒一个，备份大文件时会持续吃满用户存储）。
 */
class AtomicWriteTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun textWritesAndLeavesNoTempFile() {
        val f = tmp.root.resolve("a.txt")
        assertTrue(AtomicWrite.text(f, "hello"))
        assertEquals("hello", f.readText())
        assertTrue(AtomicWrite.text(f, "world"))
        assertEquals("world", f.readText())
        val leftovers = tmp.root.listFiles()!!.filter { it.name.contains(".tmp") }
        assertTrue("不应留下临时文件: $leftovers", leftovers.isEmpty())
    }

    @Test
    fun bytesCreatesMissingParentDirectory() {
        val f = tmp.root.resolve("sub/dir/b.bin")
        assertTrue(AtomicWrite.bytes(f, byteArrayOf(1, 2, 3)))
        assertEquals(3L, f.length())
    }

    @Test
    fun failedMoveReturnsFalseAndCleansTemp() {
        // 目标是目录 → 无法覆盖成文件：move 全部兜底路径都失败
        val target = tmp.newFolder("target")
        assertFalse(AtomicWrite.text(target, "x"))
        val leftovers = tmp.root.listFiles()!!.filter { it.name.contains(".tmp") }
        assertTrue("失败后不应留下临时文件: $leftovers", leftovers.isEmpty())
    }
}
