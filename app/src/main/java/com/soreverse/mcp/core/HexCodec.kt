package com.soreverse.mcp.core

object HexCodec {
    private val HEX_LOWER = "0123456789abcdef".toCharArray()

    /**
     * 字节数组 → 小写十六进制串。查表实现，零 String.format 分配 —— 给 trace / 日志这类热路径用
     * （原来 `joinToString("") { "%02x".format(it) }` 每字节都要创建一个 Formatter）。
     */
    fun hex(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        RustCore.hexEncode(bytes)?.let { return it }
        val out = CharArray(bytes.size * 2)
        var j = 0
        for (b in bytes) {
            val v = b.toInt() and 0xff
            out[j++] = HEX_LOWER[v ushr 4]
            out[j++] = HEX_LOWER[v and 0x0f]
        }
        return String(out)
    }

    fun long(value: String): Long? = value.trim()
        .removePrefix("0x")
        .removePrefix("0X")
        .takeIf(String::isNotBlank)
        ?.toLongOrNull(16)

    fun bytes(value: String): ByteArray? {
        // Rust 路径：空数组 = 无效 hex（有效 hex 至少解出 1 字节），null = 走下面的 Kotlin 实现
        RustCore.hexDecode(value)?.let { return if (it.isEmpty()) null else it }
        val clean = value.filterNot { it == ' ' || it == '\n' || it == '\r' || it == '\t' || it == ',' }
        if (clean.isBlank() || clean.length % 2 != 0) return null
        return ByteArray(clean.length / 2) { index ->
            val high = Character.digit(clean[index * 2], 16)
            val low = Character.digit(clean[index * 2 + 1], 16)
            if (high < 0 || low < 0) return null
            ((high shl 4) or low).toByte()
        }
    }
}
