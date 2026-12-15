package com.soreverse.mcp

import android.os.Handler
import android.os.Looper
import com.soreverse.mcp.core.VirtualDisplayJob
import java.util.Locale

/**
 * 虚拟屏后台脚本 → 任务历史的桥。
 *
 * core 层的 [VirtualDisplayJob] 不能依赖 UI 层（WorkspaceState 在根包），所以运行结束
 * 事件由这里注册回调、切回主线程写进任务列表：
 *  - 任务页 / 首页「最近」能看到「虚拟屏 · 脚本名」卡片，带运行结果摘要；
 *  - 同一个脚本（jobId）复用同一条记录，重跑只刷新；
 *  - 点击卡片「打开虚拟屏」回到虚拟屏页（脚本列表里直接再跑）。
 *
 * 回调用 `runCatching` 兜住：写任务失败绝不能让脚本执行器崩掉。
 */
internal object VirtualDisplayTaskBridge {

    private val main = Handler(Looper.getMainLooper())

    @Volatile private var state: WorkspaceState? = null

    fun attach(ws: WorkspaceState) {
        state = ws
        VirtualDisplayJob.onRunFinished = { ev ->
            val s = state
            if (s != null) {
                val note = describe(ev)
                main.post {
                    runCatching {
                        s.recordVirtualDisplayRun(
                            jobId = ev.jobId,
                            name = ev.name,
                            ok = ev.status == "done",
                            note = note,
                            reportPath = ev.reportPath,
                        )
                    }
                }
            }
        }
    }

    private fun describe(ev: VirtualDisplayJob.RunSummary): String {
        val head = when (ev.status) {
            "done" -> "完成"
            "stopped" -> "已停止"
            else -> "失败"
        }
        val sb = StringBuilder()
        sb.append(head).append(" · ").append(ev.stepsDone).append('/').append(ev.stepsTotal).append(" 步 · ")
        sb.append(String.format(Locale.US, "%.1fs", (ev.endedAt - ev.startedAt).coerceAtLeast(0) / 1000.0))
        if (ev.status == "failed" && ev.failedAt >= 0) {
            sb.append(" · 停在第 ").append(ev.failedAt + 1).append(" 步")
        }
        if (ev.rounds != 1) {
            if (ev.rounds <= 0) sb.append(" · 周期运行")
            else sb.append(" · 周期 ").append(ev.rounds).append(" 轮")
        }
        if (ev.note.isNotBlank()) sb.append(" · ").append(ev.note.take(40))
        return sb.toString()
    }
}
