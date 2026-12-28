package com.soreverse.mcp.mcp

import android.content.Context
import com.soreverse.mcp.core.AtomicWrite
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.PermissionManager
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.VirtualDisplay
import com.soreverse.mcp.core.VirtualDisplayJob
import com.soreverse.mcp.core.VirtualDisplayScript
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 虚拟屏「日志关键字触发」——后台自动化的事件驱动入口。
 *
 * 与周期巡检（`jobrun intervalSec`）互补：周期是「到点跑」，这里是「有事才跑」。
 * 一条监听 = 关键字 + 要跑的脚本 + 检查间隔 + 冷却：
 *  - 每 [Watch.intervalSec] 秒用特权通道取最近 150 行 logcat（`logcat -d -t 150 -v threadtime`，
 *    带时间戳：`-v brief` 没有时间戳，同一 pid 反复打完全相同的日志行时与上次的 lastLine
 *    一字不差 → 永远被判成「不是新行」，cooldownSec 形同虚设）；
 *  - 命中关键字的**新**行且不在冷却期、虚拟屏没有脚本在跑 → 调 `taffy_vdisplay(jobrun)` 起一次脚本；
 *  - 新增监听时先记下当前最后一条命中行作为基线，不会因为尾部的历史日志立刻被触发；
 *  - 监听状态（已触发次数 / 上次触发时间 / 上次命中行）持久化在 `files/vd-jobs/watches.json`。
 *
 * 线程只在 App 进程存活期间存在（daemon）；`watchlist` / `watchadd` 会确保它已启动。
 */
internal object VirtualDisplayWatch {

    data class Watch(
        val id: String,
        val jobId: String,
        val jobName: String,
        val keyword: String,
        val intervalSec: Int,
        val cooldownSec: Int,
        val enabled: Boolean,
        val firedCount: Int,
        val lastFiredAt: Long,
        val lastLine: String,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("id", id)
            .put("jobId", jobId)
            .put("jobName", jobName)
            .put("keyword", keyword)
            .put("intervalSec", intervalSec)
            .put("cooldownSec", cooldownSec)
            .put("enabled", enabled)
            .put("firedCount", firedCount)
            .put("lastFiredAt", lastFiredAt)
            .put("lastLine", lastLine)
    }

    private val lock = Any()

    /** 监听文件的写入世代：loop 用它判断缓存要不要重读（只比 mtime 在同一秒的两次写里分不出来）。 */
    @Volatile private var saveGen: Long = 0L

    @Volatile private var thread: Thread? = null

    private fun file(ctx: Context): File =
        File(File(ctx.filesDir, "vd-jobs").apply { mkdirs() }, "watches.json")

    private fun fromJson(o: JSONObject): Watch = Watch(
        id = o.optString("id"),
        jobId = o.optString("jobId"),
        jobName = o.optString("jobName"),
        keyword = o.optString("keyword"),
        intervalSec = o.optInt("intervalSec", 5).coerceIn(2, 300),
        cooldownSec = o.optInt("cooldownSec", 30).coerceIn(0, 3600),
        enabled = o.optBoolean("enabled", true),
        firedCount = o.optInt("firedCount", 0),
        lastFiredAt = o.optLong("lastFiredAt", 0L),
        lastLine = o.optString("lastLine", ""),
    )

    /** 调用方必须持有 [lock]。 */
    private fun loadLocked(ctx: Context): MutableList<Watch> {
        val out = ArrayList<Watch>()
        runCatching {
            val f = file(ctx)
            if (!f.isFile) return@runCatching
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val w = fromJson(o)
                if (w.id.isNotBlank() && w.jobId.isNotBlank()) out.add(w)
            }
        }
        return out
    }

    /** 调用方必须持有 [lock]。 */
    private fun saveLocked(ctx: Context, list: List<Watch>) {
        runCatching {
            val arr = JSONArray()
            for (w in list) arr.put(w.toJson())
            AtomicWrite.text(file(ctx), arr.toString())
        }
        // 世代号：loop 只看 mtime 不够 —— 同一秒内的两次写（add/toggle/touch 紧挨着发生）mtime 相同，
        // 监听列表会一直用旧缓存：新加的监听不生效、刚停用的还在触发。
        saveGen++
    }

    fun list(ctx: Context): List<Watch> = synchronized(lock) { loadLocked(ctx) }

    /** 新增一条监听；脚本不存在或关键字为空返回 null。 */
    fun add(ctx: Context, jobId: String, keyword: String, intervalSec: Int, cooldownSec: Int): Watch? {
        val k = keyword.trim()
        if (k.isEmpty() || k.length > 200) return null
        val job = VirtualDisplayJob.get(ctx, jobId) ?: return null
        val w = Watch(
            id = System.currentTimeMillis().toString(36) + "-" + (100..999).random(),
            jobId = job.id,
            jobName = job.name,
            keyword = k,
            intervalSec = intervalSec.coerceIn(2, 300),
            cooldownSec = cooldownSec.coerceIn(0, 3600),
            enabled = true,
            firedCount = 0,
            lastFiredAt = 0L,
            lastLine = "",
        )
        synchronized(lock) { saveLocked(ctx, loadLocked(ctx) + w) }
        ensureStarted(ctx)
        return w
    }

    fun remove(ctx: Context, id: String): Boolean = synchronized(lock) {
        val cur = loadLocked(ctx)
        val next = cur.filterNot { it.id == id }
        if (next.size == cur.size) return false
        saveLocked(ctx, next)
        true
    }

    fun toggle(ctx: Context, id: String, enabled: Boolean?): Watch? {
        var hit: Watch? = null
        synchronized(lock) {
            val next = loadLocked(ctx).map {
                if (it.id == id) {
                    val w = it.copy(enabled = enabled ?: !it.enabled)
                    hit = w
                    w
                } else it
            }
            saveLocked(ctx, next)
        }
        if (hit != null) ensureStarted(ctx)
        return hit
    }

    private fun touch(ctx: Context, id: String, line: String?, fired: Boolean, at: Long): Watch? {
        var hit: Watch? = null
        synchronized(lock) {
            val next = loadLocked(ctx).map {
                if (it.id == id) {
                    val w = if (fired) {
                        it.copy(firedCount = it.firedCount + 1, lastFiredAt = at, lastLine = line ?: it.lastLine)
                    } else {
                        it.copy(lastLine = line ?: it.lastLine)
                    }
                    hit = w
                    w
                } else it
            }
            saveLocked(ctx, next)
        }
        return hit
    }

    fun ensureStarted(ctx: Context) {
        // 虚拟屏功能关闭时不拉起监听线程（打开开关后由调用方再次 ensureStarted）
        if (!VirtualDisplay.isEnabled(ctx)) return
        if (thread?.isAlive == true) return
        synchronized(lock) {
            if (thread?.isAlive == true) return
            val app = ctx.applicationContext
            val t = Thread({ loop(app) }, "taffy-vd-watch").apply { isDaemon = true }
            thread = t
            t.start()
        }
    }

    /**
     * 监听循环：活跃时 1 秒一跳，每条监听按自己的 intervalSec 节拍取日志。
     *
     * 空闲（没有启用的监听）时 5 秒才醒一次，且 watches.json 没变就不重新解析 ——
     * 用户没配监听时这条线程的开销接近 0；App 启动时就可以安全拉起（见 SoReverseApplication）。
     */
    private fun loop(ctx: Context) {
        val lastPoll = HashMap<String, Long>()
        val primed = HashSet<String>()
        // 脚本是否存在：15s 缓存一次，避免每个监听每跳都读一遍 job 文件（磁盘 IO）
        val jobCheckedAt = HashMap<String, Long>()
        val jobExists = HashMap<String, Boolean>()
        var cachedMtime = -1L
        var cachedGen = -1L
        var cached: List<Watch> = emptyList()
        while (true) {
            var hasEnabled = false
            // 虚拟屏总开关关闭：不取日志、不轮询任何监听（线程仍存活，重新打开开关后自动继续）
            if (!VirtualDisplay.isEnabled(ctx)) {
                runCatching { Thread.sleep(5000L) }
                continue
            }
            runCatching {
                val now = System.currentTimeMillis()
                val f = file(ctx)
                val mt = if (f.isFile) f.lastModified() else 0L
                val gen = saveGen
                if (mt != cachedMtime || gen != cachedGen) {
                    cachedMtime = mt
                    cachedGen = gen
                    cached = list(ctx)
                }
                val watchList = cached
                if (watchList.isNotEmpty()) {
                    val ids = watchList.mapTo(HashSet()) { it.id }
                    lastPoll.keys.retainAll(ids)
                    primed.retainAll(ids)
                }
                // 同一跳里多条监听共享一次 logcat：原来每条到点的监听各跑一次特权 shell（N 条 = N 次 exec）。
                var tailLoaded = false
                var tailCache: List<String>? = null
                val tail: () -> List<String>? = {
                    if (!tailLoaded) {
                        tailCache = readTail(ctx)
                        tailLoaded = true
                    }
                    tailCache
                }
                for (w in watchList) {
                    if (!w.enabled) continue
                    hasEnabled = true
                    val prev = lastPoll[w.id] ?: 0L
                    if (now - prev < w.intervalSec * 1000L) continue
                    lastPoll[w.id] = now
                    if (w.id !in primed) {
                        // prime 失败（无通道/取日志超时）不算已初始化：下一跳重试，避免把历史命中行当成新事件
                        if (prime(ctx, w, tail)) primed.add(w.id)
                    } else {
                        val chk = jobCheckedAt[w.jobId] ?: 0L
                        if (now - chk > 15_000L || w.jobId !in jobExists) {
                            jobCheckedAt[w.jobId] = now
                            jobExists[w.jobId] = VirtualDisplayJob.get(ctx, w.jobId) != null
                        }
                        if (jobExists[w.jobId] == true) poll(ctx, w, now, tail)
                    }
                }
            }
            runCatching { Thread.sleep(if (hasEnabled) 1000L else 5000L) }
        }
    }

    /** 首次见到这条监听：把当前最后一条命中行记为基线，不从历史日志触发。返回是否成功建立基线。 */
    private fun prime(ctx: Context, w: Watch, tail: () -> List<String>?): Boolean {
        val lines = tail() ?: return false
        val hit = VirtualDisplayScript.pickHit(lines, w.keyword)
        if (hit != null && hit != w.lastLine) touch(ctx, w.id, hit, fired = false, at = System.currentTimeMillis())
        return true
    }

    private fun readTail(ctx: Context): List<String>? = runCatching {
        // 必须带时间戳（threadtime）：Java 侧用「行文本是否变化」判定新事件，
        // brief 格式（`E/Tag(pid): msg`）下周期性重复的同一行会被当成旧行永远不再触发。
        var r = PermissionManager.exec("logcat -d -t 150 -v threadtime", 12)
        if (!r.success && r.stdout.isBlank()) {
            // 老 ROM 的 logcat 不支持 -t N：退回「全量 | tail」（输出有界）
            r = PermissionManager.exec("logcat -d -v threadtime | tail -n 150", 15)
        }
        if (!r.success && r.stdout.isBlank()) {
            null
        } else {
            r.stdout.lineSequence().filter { it.isNotBlank() }.toList().takeLast(150)
        }
    }.getOrNull()

    private fun poll(ctx: Context, w: Watch, now: Long, tail: () -> List<String>?) {
        if (now - w.lastFiredAt < w.cooldownSec * 1000L) return
        // 虚拟屏正被脚本占用：等它空出来再看（触发型任务不抢占正在跑的巡检）
        if (VirtualDisplayJob.isRunning()) return
        val lines = tail() ?: return
        val hit = VirtualDisplayScript.pickHit(lines, w.keyword) ?: return
        if (hit == w.lastLine) return
        val toolCtx = ToolContext(
            ctx,
            SettingsStore(ctx),
            EngineProvider.get(ctx),
            runCatching { EngineProvider.getBinaryEngine(ctx) }.getOrNull(),
        )
        val res = runCatching {
            ToolCatalog.byName["taffy_vdisplay"]?.handle(
                toolCtx,
                JSONObject().put("action", "jobrun").put("jobId", w.jobId)
                    .put("note", "日志触发「${w.keyword.take(24)}」"),
            )
        }.getOrNull() ?: return
        // 只有真的启动了才记一次触发（JOB_BUSY 等失败留给下一跳重试）
        if (res.optBoolean("ok", false)) {
            touch(ctx, w.id, hit, fired = true, at = now)
        }
    }
}
