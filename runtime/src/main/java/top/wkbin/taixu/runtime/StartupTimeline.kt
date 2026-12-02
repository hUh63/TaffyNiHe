package top.wkbin.taixu.runtime

import android.os.Process
import android.os.SystemClock

/**
 * 沙箱启动分阶段单调时钟耗时记录器（净室移植自 dsh-Go StartupTimeline）：
 * 仅在冷启动时间窗（30 秒内）计入 `app` 阶段，非冷启重启仅保留 `prepare` 与阶段总耗时。
 */
internal class StartupTimeline(
    private val processStartElapsedMs: Long? = runCatching { Process.getStartElapsedRealtime() }.getOrNull(),
) {
    @Volatile
    private var requestedAtMs: Long = 0L

    @Volatile
    private var preparedAtMs: Long = 0L

    fun markRequested(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        requestedAtMs = nowElapsedMs
        preparedAtMs = 0L
    }

    fun markPrepared(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        preparedAtMs = nowElapsedMs
    }

    fun finishLine(
        label: String = "rootfs",
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ): String? {
        val req = requestedAtMs
        if (req == 0L || nowElapsedMs < req) return null
        val prep = preparedAtMs.takeIf { it >= req }
        return formatLine(
            label = label,
            processStartElapsedMs = processStartElapsedMs,
            requestedAtMs = req,
            preparedAtMs = prep,
            readyAtMs = nowElapsedMs,
        )
    }

    companion object {
        const val COLD_LAUNCH_WINDOW_MS = 30_000L

        fun formatLine(
            label: String,
            processStartElapsedMs: Long?,
            requestedAtMs: Long,
            preparedAtMs: Long?,
            readyAtMs: Long,
        ): String {
            val segments = ArrayList<String>(4)
            if (processStartElapsedMs != null &&
                processStartElapsedMs in 1L..requestedAtMs &&
                requestedAtMs - processStartElapsedMs < COLD_LAUNCH_WINDOW_MS
            ) {
                segments += "app=${requestedAtMs - processStartElapsedMs}ms"
            }
            if (preparedAtMs != null && preparedAtMs >= requestedAtMs) {
                segments += "prepare=${preparedAtMs - requestedAtMs}ms"
                segments += "finalize=${(readyAtMs - preparedAtMs).coerceAtLeast(0L)}ms"
            }
            segments += "total=${(readyAtMs - requestedAtMs).coerceAtLeast(0L)}ms"
            return "[taixu] startup($label): ${segments.joinToString(", ")}"
        }
    }
}
