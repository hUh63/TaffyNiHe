package com.soreverse.mcp.mcp

import android.content.Context
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.PermissionManager
import com.soreverse.mcp.core.SettingsStore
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
 *  - 每 [Watch.intervalSec] 秒用特权通道取最近 150 行 logcat（`logcat -d -t 150 -v brief`）；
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

    private fun load(ctx: Context): MutableList<Watch> {
        val out = ArrayList<Watch>()
        synchronized(lock) {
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
        }
        return out
    }

    private fun save(ctx: Context, list: List<Watch>) {
        synchronized(lock) {
            runCatching {
                val arr = JSONArray()
                for (w in list) arr.put(w.toJson())
                val f = file(ctx)
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(f)) {
                    f.writeText(tmp.readText())
                    tmp.delete()
                }
            }
        }
    }

    fun list(ctx: Context): List<Watch> = load(ctx)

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
        save(ctx, load(ctx) + w)
        ensureStarted(ctx)
        return w
    }

    fun remove(ctx: Context, id: String): Boolean {
        val cur = load(ctx)
        val next = cur.filterNot { it.id == id }
        if (next.size == cur.size) return false
        save(ctx, next)
        return true
    }

    fun toggle(ctx: Context, id: String, enabled: Boolean?): Watch? {
        var hit: Watch? = null
        val next = load(ctx).map {
            if (it.id == id) {
                val w = it.copy(enabled = enabled ?: !it.enabled)
                hit = w
                w
            } else it
        }
        save(ctx, next)
        if (hit != null) ensureStarted(ctx)
        return hit
    }

    private fun touch(ctx: Context, id: String, line: String?, fired: Boolean, at: Long): Watch? {
        var hit: Watch? = null
        val next = load(ctx).map {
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
        save(ctx, next)
        return hit
    }

    fun ensureStarted(ctx: Context) {
        if (thread?.isAlive == true) return
        synchronized(lock) {
            if (thread?.isAlive == true) return
            val app = ctx.applicationContext
            val t = Thread({ loop(app) }, "taffy-vd-watch").apply { isDaemon = true }
            thread = t
            t.start()
        }
    }

    /** 监听循环：1 秒一跳，每条监听按自己的 intervalSec 节拍取日志。 */
    private fun loop(ctx: Context) {
        val lastPoll = HashMap<String, Long>()
        val primed = HashSet<String>()
        while (true) {
            runCatching {
                val now = System.currentTimeMillis()
                for (w in load(ctx)) {
                    if (!w.enabled) continue
                    val prev = lastPoll[w.id] ?: 0L
                    if (now - prev < w.intervalSec * 1000L) continue
                    lastPoll[w.id] = now
                    if (w.id !in primed) {
                        primed.add(w.id)
                        prime(ctx, w)
                    } else {
                        poll(ctx, w, now)
                    }
                }
            }
            runCatching { Thread.sleep(1000) }
        }
    }

    /** 首次见到这条监听：把当前最后一条命中行记为基线，不从历史日志触发。 */
    private fun prime(ctx: Context, w: Watch) {
        val lines = readTail(ctx) ?: return
        val hit = VirtualDisplayScript.pickHit(lines, w.keyword) ?: return
        if (hit != w.lastLine) touch(ctx, w.id, hit, fired = false, at = System.currentTimeMillis())
    }

    private fun readTail(ctx: Context): List<String>? = runCatching {
        val r = PermissionManager.exec("logcat -d -t 150 -v brief", 12)
        if (!r.success && r.stdout.isBlank()) {
            null
        } else {
            r.stdout.lineSequence().filter { it.isNotBlank() }.toList()
        }
    }.getOrNull()

    private fun poll(ctx: Context, w: Watch, now: Long) {
        if (now - w.lastFiredAt < w.cooldownSec * 1000L) return
        // 虚拟屏正被脚本占用：等它空出来再看（触发型任务不抢占正在跑的巡检）
        if (VirtualDisplayJob.isRunning()) return
        if (VirtualDisplayJob.get(ctx, w.jobId) == null) return
        val lines = readTail(ctx) ?: return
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
                JSONObject().put("action", "jobrun").put("jobId", w.jobId),
            )
        }.getOrNull() ?: return
        // 只有真的启动了才记一次触发（JOB_BUSY 等失败留给下一跳重试）
        if (res.optBoolean("ok", false)) {
            touch(ctx, w.id, hit, fired = true, at = now)
        }
    }
}
