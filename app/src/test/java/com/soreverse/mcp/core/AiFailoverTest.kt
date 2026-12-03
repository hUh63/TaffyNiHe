package com.soreverse.mcp.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiFailoverTest {

    private fun result(ok: Boolean, code: Int): AiProbe.Result =
        AiProbe.Result(ok = ok, latencyMs = 0, httpCode = code, message = "")

    @Test
    fun retryableCoversNetworkAuthQuotaAndServerErrors() {
        assertTrue(AiFailover.isRetryable(result(false, 0)))
        assertTrue(AiFailover.isRetryable(result(false, 401)))
        assertTrue(AiFailover.isRetryable(result(false, 403)))
        assertTrue(AiFailover.isRetryable(result(false, 404)))
        assertTrue(AiFailover.isRetryable(result(false, 408)))
        assertTrue(AiFailover.isRetryable(result(false, 429)))
        assertTrue(AiFailover.isRetryable(result(false, 500)))
        assertTrue(AiFailover.isRetryable(result(false, 503)))
    }

    @Test
    fun successAndBusinessErrorsAreNotRetryable() {
        assertFalse(AiFailover.isRetryable(result(true, 200)))
        assertFalse(AiFailover.isRetryable(result(false, 400)))
        assertFalse(AiFailover.isRetryable(result(false, 422)))
    }

    @Test
    fun invalidateDoesNotAffectRetryClassification() {
        AiFailover.invalidate()
        assertTrue(AiFailover.isRetryable(result(false, 401)))
        assertFalse(AiFailover.isRetryable(result(true, 200)))
    }
}
