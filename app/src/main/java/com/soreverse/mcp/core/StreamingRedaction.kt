package com.soreverse.mcp.core

import top.wkbin.taixu.core.common.logging.SensitiveDataRedactor
import top.wkbin.taixu.core.common.logging.StreamingSecretLineRedactor

/**
 * 面向「逐行流式输出」的脱敏入口（上游太墟 `StreamingSecretLineRedactor` 的接线）。
 *
 * 与 [SecretRedactor] 的区别：这里按**行**处理并保留跨行状态——
 * 进程输出被逐行泵出时，`-----BEGIN PRIVATE KEY-----` 与 `-----END ...-----`
 * 往往落在不同行，逐行调用无状态正则会漏掉中间那几十行私钥原文。
 * 同时顺手剥掉 ANSI 颜色码（控制台里显示 `[31m` 残渣也是老问题）。
 */
object StreamingRedaction {

    private val redactor = StreamingSecretLineRedactor(object : SensitiveDataRedactor {
        override fun redact(value: String): String = SecretRedactor.redactCredentials(value)
    })

    /** [StreamingSecretLineRedactor] 持有跨行状态，多线程共用必须串行。 */
    @Synchronized
    fun redact(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var start = 0
        while (true) {
            val nl = text.indexOf('\n', start)
            val end = if (nl < 0) text.length else nl
            sb.append(redactor.redactLine(text.substring(start, end)))
            if (nl < 0) break
            sb.append('\n')
            start = nl + 1
        }
        return sb.toString()
    }

    /**
     * 只脱敏尾部 [keep] 个字符。
     *
     * 控制台本身只展示最后 20000 字符，但命令输出可能有几个 MiB——整段跑一遍正则纯属浪费。
     * 起点对齐到换行，避免从半个 PEM 块中间开始。
     */
    fun redactTail(text: String, keep: Int = 48 * 1024): String {
        if (text.length <= keep) return redact(text)
        val cut = text.length - keep
        val nl = text.indexOf('\n', cut)
        val start = if (nl < 0) cut else nl + 1
        return text.substring(0, start) + redact(text.substring(start))
    }
}
