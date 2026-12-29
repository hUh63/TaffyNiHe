package com.soreverse.mcp.core

/**
 * 标准 hex dump 文本：`%08x` 偏移 + 16 字节 hex（第 8 字节后多一个空格）+ ASCII 列。
 *
 * 从 `AnalysisWorkspace.hexDumpBytes` 挪到这里并接上 Rust（`RustCore.hexdump`）：
 * 旧实现每字节一次 `String.format("%02x ")` + 每行一次 `"%08x".format` —— 4 KiB 就是
 * 4000+ 次 `java.util.Formatter` 解析；Rust 版逐字节查表写入（64 KiB 0.38 ms）。
 * 输出与旧实现逐字一致；库不可用时回落 [slow]（原实现原样保留）。
 */
internal object HexDump {

    fun text(bytes: ByteArray, base: Long = 0L): String {
        if (bytes.isEmpty()) return ""
        RustCore.hexdump(bytes, base)?.let { return it }
        return slow(bytes, base)
    }

    private fun slow(bytes: ByteArray, base: Long): String {
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val n = minOf(16, bytes.size - i)
            sb.append("%08x  ".format(base + i))
            for (j in 0 until 16) {
                if (j < n) sb.append("%02x ".format(bytes[i + j].toInt() and 0xff)) else sb.append("   ")
                if (j == 7) sb.append(' ')
            }
            sb.append(' ')
            for (j in 0 until n) {
                val c = bytes[i + j].toInt() and 0xff
                sb.append(if (c in 32..126) c.toChar() else '.')
            }
            sb.append('\n')
            i += 16
        }
        return sb.toString().trimEnd('\n')
    }
}
