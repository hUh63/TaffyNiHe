package com.soreverse.mcp.core

import com.soreverse.mcp.core.AppLog
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 进程级 heavy 工具闸门。
 *
 * 1) 全局单例：MCP 服务端与 `taffy_script` 内的工具调用共用同一套许可。脚本里连调
 *    `apk_analyze` / `jadx` 这类重工具原来完全绕过服务端许可，会和外部调用并发操作
 *    同一份引擎状态与文件。
 * 2) 租约 + 看门狗：`future.cancel(true)` 打断不了 native 调用。许可由任务自身在真正
 *    结束时释放，一旦某个 native 永久阻塞，许可就再也回不来（所有重工具恒返回
 *    SERVER_BUSY，只能重启进程）。现在每次获取都登记租约，看门狗回收超期槽位并计入
 *    `leaked`；任务之后若真的返回，[release] 不会重复释放（否则许可凭空变多）。
 */
internal object HeavyGate {
    /**
     * 兜底租约：调用方会按工具自身超时给更精确的值（McpHttpServer 用 timeoutSec+120s），
     * 这里只覆盖没传的场景。租约到期由看门狗回收并置 poisoned —— 因为 cancel 打不断 native，
     * 回收意味着「那个任务可能还在跑」，所以要留痕而不是静默。
     */
    private const val DEFAULT_LEASE_MS = 30L * 60L * 1000L

    private val lock = Any()
    private val seq = AtomicLong(0)
    private val leases = ConcurrentHashMap<Long, Lease>()

    @Volatile private var permitTarget = 1
    @Volatile private var appliedPermits = 1
    @Volatile private var gate = Semaphore(1, true)
    @Volatile private var leaked = 0
    /**
     * 租约到期被回收后置位：说明有 native 任务可能仍在后台跑（cancel 打不断 native）。
     * 置位后仍放行新任务（否则功能永久不可用），但会在 /health 与状态里报告；
     * 用户确认「重建引擎」后由 [clearPoisoned] 清除。
     */
    @Volatile private var poisoned = false
    @Volatile private var watcherStarted = false

    private class Lease(val startedAt: Long, val leaseMs: Long)

    /**
     * 立即尝试获取；0 表示当前没有空位。
     *
     * 取许可与登记租约必须在同一把锁里：旧实现先 `gate.tryAcquire()` 再 `register()`，
     * 两步之间另一线程 release 后 `leases.isEmpty()` 成立 → `applyPendingPermits` 换新闸；
     * 已拿到的许可落在旧信号量上永久丢失，归还时还给新闸 → 新闸许可 = target+1（并发超限）。
     */
    fun tryAcquire(leaseMs: Long = DEFAULT_LEASE_MS): Long {
        ensureWatcher()
        synchronized(lock) {
            if (!gate.tryAcquire()) return 0L
            return register(leaseMs)
        }
    }

    /** 带等待的获取（脚本内部使用，避免一次竞争就失败）。 */
    fun acquire(timeoutMs: Long, leaseMs: Long = DEFAULT_LEASE_MS): Long {
        ensureWatcher()
        val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(1_000, 600_000)
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return 0L
            // 不能持锁等（release / 换闸都要这把锁）：锁外拿当前闸实例的许可，进锁后再核对没被换过
            val g = gate
            if (!g.tryAcquire(minOf(left, 200L), TimeUnit.MILLISECONDS)) continue
            synchronized(lock) {
                if (g === gate) return register(leaseMs)
            }
            g.release()
        }
    }

    fun release(handle: Long) {
        if (handle == 0L) return
        synchronized(lock) {
            // 已被看门狗回收（或重复释放）就不还许可
            if (leases.remove(handle) == null) return
            gate.release()
            applyPendingPermitsLocked()
        }
    }

    fun setPermits(p: Int) {
        permitTarget = p.coerceIn(1, 8)
        synchronized(lock) { applyPendingPermitsLocked() }
    }

    fun inFlight(): Int = leases.size

    fun isPoisoned(): Boolean = poisoned

    /** 引擎重建后调用：僵尸任务已经和新引擎无关，可以清掉告警（旧任务仍可能持有旧对象）。 */
    fun clearPoisoned() {
        poisoned = false
        leaked = 0
    }

    /**
     * 状态里带「最老在飞租约」：只看 inFlight 分不清「有一个刚跑起来的任务」和
     * 「有一个卡了 25 分钟、再过 5 分钟就要被回收的任务」，而后者才是需要用户介入的情况。
     */
    fun stats(): JSONObject {
        val now = System.currentTimeMillis()
        var oldestSec = 0L
        var nearestExpirySec = -1L
        for (lease in leases.values) {
            val age = now - lease.startedAt
            if (age > oldestSec) oldestSec = age
            val remain = (lease.leaseMs - age) / 1000
            if (nearestExpirySec < 0 || remain < nearestExpirySec) nearestExpirySec = remain
        }
        return JSONObject()
            .put("permits", appliedPermits)
            .put("pendingPermits", permitTarget)
            .put("inFlight", leases.size)
            .put("leaked", leaked)
            .put("poisoned", poisoned)
            .put("oldestLeaseSec", oldestSec / 1000)
            .put("nearestExpirySec", nearestExpirySec)
    }

    private fun register(leaseMs: Long): Long {
        val id = seq.incrementAndGet()
        leases[id] = Lease(System.currentTimeMillis(), leaseMs.coerceAtLeast(60_000L))
        return id
    }

    /** 有任务在跑时不替换闸实例：在跑任务的 release 会还到旧实例上，新实例许可凭空翻倍。调用方须持锁。 */
    private fun applyPendingPermitsLocked() {
        if (permitTarget == appliedPermits) return
        if (leases.isNotEmpty()) return
        gate = Semaphore(permitTarget, true)
        appliedPermits = permitTarget
        AppLog.i("heavy gate permits=$permitTarget")
    }

    private fun ensureWatcher() {
        if (watcherStarted) return
        synchronized(lock) {
            if (watcherStarted) return
            watcherStarted = true
        }
        Thread({
            while (true) {
                try {
                    Thread.sleep(15_000)
                    val now = System.currentTimeMillis()
                    for ((id, lease) in leases.entries) {
                        if (now - lease.startedAt <= lease.leaseMs) continue
                        synchronized(lock) {
                            if (leases.remove(id) == null) continue
                            leaked++
                            poisoned = true
                            gate.release()
                            applyPendingPermitsLocked()
                        }
                        AppLog.e(
                            "heavy slot lease expired after ${(now - lease.startedAt) / 1000}s; " +
                                "recycled (leaked=$leaked)"
                        )
                    }
                } catch (e: InterruptedException) {
                    return@Thread
                } catch (t: Throwable) {
                    AppLog.w("heavy gate watchdog: ${t.message}")
                }
            }
        }, "heavy-gate-watchdog").apply { isDaemon = true }.start()
    }
}
