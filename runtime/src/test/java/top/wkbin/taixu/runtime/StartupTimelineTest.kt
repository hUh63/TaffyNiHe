package top.wkbin.taixu.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartupTimelineTest {
    @Test
    fun `includes app launch latency only within cold launch window`() {
        val timeline = StartupTimeline(processStartElapsedMs = 1_000L)
        assertNull(timeline.finishLine(nowElapsedMs = 2_000L))

        timeline.markRequested(nowElapsedMs = 1_250L)
        timeline.markPrepared(nowElapsedMs = 1_750L)
        assertEquals(
            "[taixu] startup(rootfs): app=250ms, prepare=500ms, finalize=120ms, total=620ms",
            timeline.finishLine("rootfs", nowElapsedMs = 1_870L),
        )

        // 若距离进程启动已超过 30 秒，则视为热重启，省略 app= 段
        timeline.markRequested(nowElapsedMs = 40_000L)
        timeline.markPrepared(nowElapsedMs = 40_300L)
        assertEquals(
            "[taixu] startup(rootfs): prepare=300ms, finalize=50ms, total=350ms",
            timeline.finishLine("rootfs", nowElapsedMs = 40_350L),
        )
    }
}
