package top.wkbin.taixu.core.common.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingSecretLineRedactorTest {

    @Test
    fun `strips ansi escapes and passes plain text through`() {
        val r = StreamingSecretLineRedactor()
        assertEquals("plain", r.redactLine("plain"))
        assertEquals("ab", r.redactLine("a\u001B[31mb"))
        assertEquals("", r.redactLine(""))
    }

    @Test
    fun `masks a complete single-line pem block`() {
        val r = StreamingSecretLineRedactor()
        val line = "head -----BEGIN RSA PRIVATE KEY----- MIIEsecret -----END RSA PRIVATE KEY----- tail"
        val out = r.redactLine(line)
        assertTrue(out.contains("[REDACTED]"))
        assertFalse(out.contains("MIIEsecret"))
        assertTrue(out.startsWith("head "))
        assertTrue(out.endsWith(" tail"))
    }

    @Test
    fun `masks the body of a pem block split across lines`() {
        val r = StreamingSecretLineRedactor()
        val begin = r.redactLine("-----BEGIN RSA PRIVATE KEY-----")
        val body = r.redactLine("MIIEowIBAAKCAQEAsecret")
        val end = r.redactLine("-----END RSA PRIVATE KEY-----")
        assertTrue(begin.contains("BEGIN"))
        assertEquals("[REDACTED]", body)
        assertTrue(end.contains("END"))

        // 块结束后恢复正常输出
        assertEquals("after", r.redactLine("after"))
    }

    @Test
    fun `delegates masked text to the injected redactor`() {
        val r = StreamingSecretLineRedactor(object : SensitiveDataRedactor {
            override fun redact(value: String): String = value.replace("secret", "***")
        })
        assertEquals("a *** b", r.redactLine("a secret b"))
    }
}
