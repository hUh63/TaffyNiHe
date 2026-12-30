package com.soreverse.mcp.core

import org.json.JSONObject

/**
 * 工具调用参数的一行摘要。
 *
 * 「最近调用」列表只存键名（`taffy_so_open,path`）时，用户看不出这一次到底传了什么；
 * 但把原始 JSON 全存下来又有两个问题：日志体积会随参数爆炸，而且 apiKey / token
 * 这类值不该在设置页明文滚动。这里做三件事：
 *  - 键=值 压成一行，值截断到 [VALUE_MAX]；
 *  - 敏感键（key/token/secret/password/auth/cookie 等）打成 `***`；
 *  - 总长受 [maxTotal] 约束，超出以 ` …` 收尾。
 *
 * 纯逻辑、无 Android 依赖，可直接单测。
 */
internal object ArgSummary {

    private const val VALUE_MAX = 60

    /** 键名里出现这些片段就视为敏感，值不落显示（宁可少显示也不要泄漏）。 */
    private val SENSITIVE_HINTS = listOf(
        "key", "token", "secret", "password", "passwd", "pwd", "auth", "cookie", "credential",
    )

    fun isSensitiveKey(key: String): Boolean {
        val lk = key.lowercase()
        return SENSITIVE_HINTS.any { lk.contains(it) }
    }

    fun of(args: JSONObject?, maxTotal: Int = 240): String {
        if (args == null || args.length() == 0) return ""
        val sb = StringBuilder()
        val names = args.keys()
        var first = true
        while (names.hasNext()) {
            val k = names.next()
            if (!first) sb.append(", ")
            first = false
            val raw = runCatching { args.opt(k)?.toString().orEmpty() }.getOrDefault("")
            // 换行/制表会把一行摘要撑成多行，压成空格
            val flat = raw.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
            val shown = if (isSensitiveKey(k)) "***" else if (flat.length > VALUE_MAX) flat.safeTake(VALUE_MAX) + "…" else flat
            sb.append(k).append('=').append(shown)
            if (sb.length >= maxTotal) {
                sb.append(" …")
                break
            }
        }
        return sb.toString().safeTake(maxTotal)
    }
}
