package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessExitDiagnosticsTest {

    @Test
    fun abnormalReasonsCoverCrashAnrAndLmk() {
        assertTrue(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_CRASH))
        assertTrue(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_CRASH_NATIVE))
        assertTrue(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_ANR))
        assertTrue(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_LOW_MEMORY))
        assertTrue(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_SIGNALED))
        assertFalse(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_USER_REQUESTED))
        assertFalse(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_EXIT_SELF))
        assertFalse(ProcessExitDiagnostics.isAbnormalExit(ProcessExitDiagnostics.REASON_UNKNOWN))
    }

    @Test
    fun reasonLabelsAreStable() {
        assertEquals("JVM 未捕获崩溃", ProcessExitDiagnostics.reasonLabel(ProcessExitDiagnostics.REASON_CRASH))
        assertEquals("Native 层崩溃", ProcessExitDiagnostics.reasonLabel(ProcessExitDiagnostics.REASON_CRASH_NATIVE))
        assertEquals("主线程无响应 (ANR)", ProcessExitDiagnostics.reasonLabel(ProcessExitDiagnostics.REASON_ANR))
        assertEquals("系统低内存强杀 (LMK)", ProcessExitDiagnostics.reasonLabel(ProcessExitDiagnostics.REASON_LOW_MEMORY))
        assertTrue(ProcessExitDiagnostics.reasonLabel(99).contains("99"))
    }

    @Test
    fun summaryHandlesUnsupportedAndEmpty() {
        val unsupported = ProcessExitSnapshot(supported = false, available = false, records = emptyList())
        assertTrue(ProcessExitDiagnostics.formatSummary(unsupported).contains("Android 11"))

        val empty = ProcessExitSnapshot(supported = true, available = true, records = emptyList())
        assertTrue(ProcessExitDiagnostics.formatSummary(empty).contains("暂无"))

        val one = ProcessExitSnapshot(
            supported = true,
            available = true,
            records = listOf(
                ProcessExitRecord(
                    timestampMs = 0L,
                    reasonCode = ProcessExitDiagnostics.REASON_ANR,
                    reasonLabel = ProcessExitDiagnostics.reasonLabel(ProcessExitDiagnostics.REASON_ANR),
                    status = 0,
                    importance = 100,
                    importanceLabel = "前台",
                    pssKb = 2048L,
                    rssKb = 4096L,
                ),
            ),
        )
        val text = ProcessExitDiagnostics.formatSummary(one)
        assertTrue(text.contains("ANR"))
        assertTrue(text.contains("PSS=2.0MB"))
    }
}
