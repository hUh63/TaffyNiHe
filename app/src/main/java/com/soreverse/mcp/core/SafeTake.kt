package com.soreverse.mcp.core

/**
 * 按 UTF-16 长度截断字符串，但**绝不切出孤立代理对** —— emoji / 增补平面汉字（如「𧿹」）
 * 由两个 char（高位+低位代理）组成，`String.take(n)` 在中间切开后写 UTF-8 会变成 `?`
 * 或 U+FFFD（日志里看着像乱码，JSON 里还可能是非法字符）。
 *
 * 截断点落在高位代理（即第 n 个字符是代理对的上半）时少留一个字符。
 * 用法：`"…".safeTake(n)`（只导出扩展形式：同名的顶层函数与扩展在 JVM 上签名相同会冲突）。
 */
internal fun String.safeTake(n: Int): String {
    if (n <= 0) return ""
    if (length <= n) return this
    return if (this[n - 1].isHighSurrogate()) substring(0, n - 1) else substring(0, n)
}
