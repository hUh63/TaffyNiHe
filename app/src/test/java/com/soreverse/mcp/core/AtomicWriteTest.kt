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
    fun copyFromCopiesAndLeavesNoTempFile() {
        val src = tmp.root.resolve("src.bin")
        src.writeBytes(byteArrayOf(9, 8, 7, 6))
        val dst = tmp.root.resolve("sub/dst.bin")
        assertTrue(AtomicWrite.copyFrom(dst, src))
        assertEquals(4L, dst.length())
        assertEquals(9.toByte(), dst.readBytes()[0])
        val leftovers = tmp.root.walkTopDown().filter { it.isFile && it.name.contains(".tmp") }.toList()
        assertTrue("不应留下临时文件: $leftovers", leftovers.isEmpty())
    }

    @Test
    fun copyFromMissingSourceFailsAndCleansTemp() {
        val dst = tmp.root.resolve("dst2.bin")
        assertFalse(AtomicWrite.copyFrom(dst, tmp.root.resolve("nope.bin")))
        assertFalse(dst.exists())
        val leftovers = tmp.root.listFiles()!!.filter { it.name.contains(".tmp") }
        assertTrue("失败后不应留下临时文件: $leftovers", leftovers.isEmpty())
    }

    @Test
    fun failedMoveReturnsFalseAndCleansTemp() {
        // 目标是「非空目录」→ 所有 move 路径都失败（注意：空目录会被 Files.move REPLACE_EXISTING 直接替换掉）
        val target = tmp.newFolder("target")
        java.io.File(target, "keep.txt").writeText("k")
        assertFalse(AtomicWrite.text(target, "x"))
        assertTrue("目标目录不应被破坏", java.io.File(target, "keep.txt").isFile)
        val leftovers = tmp.root.listFiles()!!.filter { it.name.contains(".tmp") }
        assertTrue("失败后不应留下临时文件: $leftovers", leftovers.isEmpty())
    }
}
