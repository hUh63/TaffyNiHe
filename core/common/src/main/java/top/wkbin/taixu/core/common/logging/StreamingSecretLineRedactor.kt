package top.wkbin.taixu.core.common.logging

/**
 * 面向进程 stdout/stderr 逐行流式泵的有状态脱敏器：
 * 在逐行转入 [SensitiveDataRedactor] 前先剥离 ANSI 控制序列，并跟踪跨行 PEM 私钥区块，
 * 避免 `-----BEGIN ... PRIVATE KEY-----` 之后的多行私钥原文逃逸；同时限定最多跟踪 128 行，
 * 防止畸形未闭合 `BEGIN` 吞没后续故障诊断输出。
 */
class StreamingSecretLineRedactor(
    private val redactor: SensitiveDataRedactor? = null,
) {
    private var privateKeyLines = 0

    fun redactLine(raw: String): String {
        if (privateKeyLines >= MAX_PRIVATE_KEY_LINES) privateKeyLines = 0
        val clean = ANSI_ESCAPE.replace(raw, "")
        val masked = maskStreamingPem(clean)
        return redactor?.redact(masked) ?: masked
    }

    private fun maskStreamingPem(text: String): String {
        val out = StringBuilder()
        var at = 0
        while (at < text.length || privateKeyLines != 0) {
            if (privateKeyLines != 0) {
                val end = PEM_END.find(text, at)
                if (end == null) {
                    privateKeyLines++
                    return out.append(REDACTED).toString()
                }
                if (end.range.first > at) out.append(REDACTED)
                out.append(end.value)
                at = end.range.last + 1
                privateKeyLines = 0
            } else {
                val begin = PEM_BEGIN.find(text, at)
                if (begin == null) {
                    return if (at == 0) text else out.append(text.substring(at)).toString()
                }
                out.append(text, at, begin.range.first)
                val end = PEM_END.find(text, begin.range.last + 1)
                if (end == null) {
                    privateKeyLines = 1
                    return out.append(begin.value).toString()
                }
                out.append(REDACTED)
                at = end.range.last + 1
            }
        }
        return out.toString()
    }

    private companion object {
        const val REDACTED = "[REDACTED]"
        const val MAX_PRIVATE_KEY_LINES = 128
        val ANSI_ESCAPE = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
        val PEM_BEGIN = Regex("""-----BEGIN [A-Z0-9 ]{0,40}PRIVATE KEY-----""")
        val PEM_END = Regex("""-----END [A-Z0-9 ]{0,40}PRIVATE KEY-----""")
    }
}
