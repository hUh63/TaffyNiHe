package com.soreverse.mcp.core

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * PRoot 进程的三级停止（与上游太墟 v1.13/v1.14 的 SIGQUIT 链路同源）。
 *
 * PRoot 是 tracer：它对 SIGTERM 没有反应，而直接 SIGKILL 会让它 trace 的全部子进程 reparent 到
 * init 继续占用端口、锁住 rootfs 目录 —— 下一次启动就只能面对「port already in use」和
 * 「umount: target is busy」。正确顺序是：
 *
 * 1. SIGTERM —— 普通进程在这里就走完了；
 * 2. SIGQUIT —— tracer 收到后会先把自己 trace 的进程全部收掉再退出（这是唯一能自救的时机）；
 * 3. SIGKILL + 按「杀前快照」的后代逐个补刀。
 *
 * 为什么不用 `Process.pid()`：那是 API 33 才有的方法，minSdk 29 上直接 NoSuchMethodError。
 * 子进程 pid 改为在 `start()` 之后读 `/proc/self/task/<tid>/children`（children 按创建顺序排列，
 * 取最后一个即本次 fork 的子进程）。
 */
internal object ProotStop {

    /** 给 SIGTERM 的宽限：普通进程在这里退出。 */
    private const val TERM_GRACE_MS = 300L

    /** 给 SIGQUIT 的宽限：tracer 要逐个收掉 tracee，留一个短窗口。 */
    private const val QUIT_GRACE_MS = 500L

    /** 强杀后的确认窗口。 */
    private const val KILL_GRACE_MS = 1_000L

    /** 读「本线程刚 fork 的子进程」pid；不可得（非 Linux / 权限受限）返回 null。 */
    fun childPidOfThread(tid: Int): Long? = runCatching {
        File("/proc/self/task/$tid/children").readText().trim().split(' ')
            .lastOrNull { it.isNotBlank() }?.toLong()
    }.getOrNull()

    /**
     * 停掉 [proc] 及其 tracee。[pid] 为 null 时退化为「SIGTERM → 强杀」。幂等，可重复调用。
     */
    fun stop(proc: Process, pid: Long?) {
        if (!proc.isAlive) return
        // 必须在杀根之前快照：根一死，后代被 reparent 到 init，PPid 子树里就再也找不到它们
        val descendants = pid?.let { descendantsOf(it) }.orEmpty()
        runCatching { proc.destroy() }
        if (proc.waitFor(TERM_GRACE_MS, TimeUnit.MILLISECONDS)) return
        if (pid != null && pid in 1..Int.MAX_VALUE.toLong()) {
            runCatching { Os.kill(pid.toInt(), OsConstants.SIGQUIT) }
            if (proc.waitFor(QUIT_GRACE_MS, TimeUnit.MILLISECONDS)) return
        }
        runCatching { proc.destroyForcibly() }
        runCatching { proc.waitFor(KILL_GRACE_MS, TimeUnit.MILLISECONDS) }
        // tracer 没机会收尾：按快照逐个 SIGKILL（非本 uid 的 kill 会抛异常，天然跳过）
        descendants.forEach { p -> runCatching { android.os.Process.killProcess(p.toInt()) } }
    }

    /** BFS 收集 [rootPid] 的整棵后代；读不到 /proc 时返回空表。 */
    private fun descendantsOf(rootPid: Long): List<Long> = runCatching {
        val childrenOf = mutableMapOf<Long, MutableList<Long>>()
        File("/proc").listFiles().orEmpty().forEach { entry ->
            val pid = entry.name.toLongOrNull() ?: return@forEach
            val ppid = runCatching {
                File(entry, "status").readText().lineSequence()
                    .firstOrNull { it.startsWith("PPid:") }?.substringAfter('\t')?.trim()?.toLong()
            }.getOrNull() ?: return@forEach
            childrenOf.getOrPut(ppid) { mutableListOf() } += pid
        }
        val out = mutableListOf<Long>()
        val pending = ArrayDeque(childrenOf[rootPid].orEmpty())
        while (pending.isNotEmpty()) {
            val p = pending.removeFirst()
            out += p
            pending += childrenOf[p].orEmpty()
        }
        out
    }.getOrDefault(emptyList())
}
