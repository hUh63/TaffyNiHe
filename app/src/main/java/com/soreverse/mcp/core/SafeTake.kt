package com.soreverse.mcp.core

/**
 * 按 UTF-16 长度截断字符串，但**绝不切出孤立代理对** —— emoji / 增补平面汉字（如「𧿹」）
 * 由两个 char（高位+低位代理）组成，`String.take(n)` 在中间切开后写 UTF-8 会变成 `?`
 * 或 U+FFFD（日志里看着像乱码，JSON 里还可能是非法字符）。
 *
 * 截断点落在高位代理（即第 n 个字符是代理对的上半）时少留一个字符。
 */
internal fun safeTake(s: String, n: Int): String {
    if (n <= 0) return ""
    if (s.length <= n) return s
    return if (s[n - 1].isHighSurrogate()) s.substring(0, n - 1) else s.substring(0, n)
}

/** 扩展形式：`"…".safeTake(n)`。 */
internal fun String.safeTake(n: Int): String = safeTake(this, n)
