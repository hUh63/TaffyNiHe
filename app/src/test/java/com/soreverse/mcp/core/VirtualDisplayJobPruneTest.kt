package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** VirtualDisplayJob.pruneBases：运行记录清理计划（纯函数）。 */
class VirtualDisplayJobPruneTest {

    private fun runEntries(n: Int, baseTime: Long = 1000L): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        for (i in 0 until n) {
            val t = baseTime + i
            out.add("run-$i.json" to t)
            out.add("run-$i.md" to t)
            out.add("run-$i.meta.json" to t)
        }
        return out
    }

    @Test
    fun metaFilesAreNotCountedAsRuns() {
        // 15 个 run 共 45 个文件：旧实现把 .meta.json 也当一次运行计数 → 约一半 run 被误删
        val entries = runEntries(15)
        assertTrue(VirtualDisplayJob.pruneBases(entries, 30).isEmpty())
    }

    @Test
    fun overLimitDropsOldestRuns() {
        val entries = runEntries(35)
        val drop = VirtualDisplayJob.pruneBases(entries, 30)
        assertEquals(5, drop.size)
        assertEquals(listOf("run-0", "run-1", "run-2", "run-3", "run-4"), drop.sortedBy { it.substringAfter("run-").toInt() })
        // base 名不带 .json / .meta 尾巴（否则删的是 run-x.meta.md / run-x.json 漏网）
        assertTrue(drop.none { it.endsWith(".json") || it.endsWith(".meta") })
    }

    @Test
    fun ignoresUnrelatedFiles() {
        val entries = runEntries(31) + listOf("notes.txt" to 999999L, "run-" to 999999L)
        val drop = VirtualDisplayJob.pruneBases(entries, 30)
        assertEquals(listOf("run-0"), drop)
    }
}
