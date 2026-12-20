package com.soreverse.mcp.core

import android.content.Context
import com.soreverse.mcp.mcp.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ToolStats
 *
 * In-memory per-tool call statistics with optional persistence to
 * externalFilesDir/toolstats.json. Two reasons this exists:
 *  - process restart otherwise wipes stats, so the settings-page bar chart and
 *    taffy_meta_info (action=stats) cannot answer "which tool is slow over the week" questions;
 *  - the popularity weights fed back into ToolCatalog (adaptive CORE set)
 *    need a stable view across restarts to converge.
 *
 * Persistence is throttled: at most one flush every 15 s, so a hot tool loop
 * cannot thrash the disk. reset() also deletes the file.
 */
object ToolStats {
    private data class Stat(
        var calls: Long = 0,
        var ok: Long = 0,
        var failed: Long = 0,
        var totalMicros: Long = 0,
        var maxMicros: Long = 0,
        var lastError: String = "",
        var lastAt: Long = 0,
    )

    private val stats = ConcurrentHashMap<String, Stat>()
    @Volatile private var enabled = true
    @Volatile private var startedAt = System.currentTimeMillis()
    @Volatile private var persistEnabled = true
    private var ctx: Context? = null
    @Volatile private var lastFlushAt = 0L
    private val flushBusy = AtomicBoolean(false)
    private const val FLUSH_MIN_GAP_MS = 15_000L

    fun setEnabled(v: Boolean) { enabled = v }
    fun setPersistEnabled(v: Boolean) { persistEnabled = v }
    fun attachContext(context: Context) {
        ctx = context.applicationContext
        if (!persistEnabled) return
        // 磁盘统计只是「历史」：启动主线程上不该做 JSON 解析（Application.onCreate 里调用）。
        // 放后台线程读，读完之后聚合与最近调用自然可见；这段期间的调用照常进内存表。
        Thread({ loadFromDisk() }, "toolstats-load").apply { isDaemon = true }.start()
    }

    fun reset() {
        stats.clear()
        synchronized(this) { recentCalls.clear() }
        startedAt = System.currentTimeMillis()
        runCatching { statsFile()?.delete() }
    }

    /** 一条最近调用记录：排查「客户端连上了但工具失败」时，比聚合统计有用得多。 */
    data class RecentCall(
        val at: Long,
        val name: String,
        val ok: Boolean,
        val micros: Long,
        val argKeys: String,
        /** 键=值 一行摘要（敏感键打码、长值截断），见 [ArgSummary]。 */
        val args: String,
        val error: String,
    )

    private val recentCalls = ArrayDeque<RecentCall>()
    private const val RECENT_MAX = 40

    /**
     * 单工具用量快照。给 `taffy_tool_find` 的「最近/常用」排序用：
     * 收窄到十几个工具后，模型与人都可以用「我平时常用哪些」而不是背名字。
     */
    data class Usage(val calls: Long, val failed: Long, val avgMicros: Long, val lastAt: Long)

    private fun usageOf(s: Stat): Usage = synchronized(s) {
        Usage(s.calls, s.failed, if (s.calls > 0) s.totalMicros / s.calls else 0, s.lastAt)
    }

    /** 全部工具用量（只读快照）。条目数=有调用记录的工具数，不是目录总数。 */
    fun usageSnapshot(): Map<String, Usage> {
        val out = HashMap<String, Usage>(stats.size * 2)
        stats.forEach { (k, s) -> out[k] = usageOf(s) }
        return out
    }

    /** 最近调用（旧 → 新），最多 [RECENT_MAX] 条，仅进程内。 */
    fun recent(): List<RecentCall> = synchronized(this) { recentCalls.toList() }

    private fun pushRecent(c: RecentCall) {
        synchronized(this) {
            recentCalls.addLast(c)
            while (recentCalls.size > RECENT_MAX) recentCalls.removeFirst()
        }
    }

    fun record(
        name: String,
        ok: Boolean,
        micros: Long,
        error: String = "",
        argKeys: String = "",
        argsSummary: String = "",
    ) {
        if (!enabled) return
        val s = stats.computeIfAbsent(name) { Stat() }
        synchronized(s) {
            s.calls++
            if (ok) s.ok++ else s.failed++
            s.totalMicros += micros
            if (micros > s.maxMicros) s.maxMicros = micros
            if (!ok) s.lastError = error
            s.lastAt = System.currentTimeMillis()
        }
        pushRecent(
            RecentCall(
                at = System.currentTimeMillis(),
                name = name,
                ok = ok,
                micros = micros,
                argKeys = argKeys.take(120),
                args = argsSummary.take(240),
                error = error.take(600),
            ),
        )
        maybePersist()
    }

    private fun maybePersist() {
        if (!persistEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastFlushAt < FLUSH_MIN_GAP_MS) return
        lastFlushAt = now
        // 单飞：同一时刻只允许一个 flush 线程（写的就是最新快照，叠加写没有意义）
        if (!flushBusy.compareAndSet(false, true)) return
        // daemon：统计落盘不应阻止进程退出
        Thread({
            try {
                persistToDisk()
            } finally {
                flushBusy.set(false)
            }
        }, "toolstats-flush").apply { isDaemon = true }.start()
    }

    private fun statsFile(): File? {
        val c = ctx ?: return null
        val dir = File(c.getExternalFilesDir(null) ?: c.filesDir, "stats")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "toolstats.json")
    }

    private fun loadFromDisk() {
        val f = statsFile() ?: return
        if (!f.exists()) return
        runCatching {
            val obj = JSONObject(f.readTextCapped(ReadLimits.META_JSON_BYTES))
            val arr = obj.optJSONArray("tools") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val name = t.optString("tool")
                if (name.isBlank()) continue
                val s = Stat()
                s.calls = t.optLong("calls")
                s.ok = t.optLong("ok")
                s.failed = t.optLong("failed")
                s.totalMicros = (t.optDouble("avgMs") * 1000.0).toLong() * s.calls
                s.maxMicros = (t.optDouble("maxMs") * 1000.0).toLong()
                s.lastError = t.optString("lastError", "")
                s.lastAt = t.optLong("lastAt")
                // 后台加载可能与启动期间的调用并发：已有内存记录更可信，不覆盖
                stats.putIfAbsent(name, s)
            }
            startedAt = obj.optLong("startedAt", System.currentTimeMillis())
            // 恢复最近调用（上次会话的最后 20 条）：重启后仍能解释「昨天为什么失败」
            val rec = obj.optJSONArray("recent")
            if (rec != null) {
                val loaded = ArrayDeque<RecentCall>()
                for (i in 0 until rec.length()) {
                    val c = rec.optJSONObject(i) ?: continue
                    val nm = c.optString("name")
                    if (nm.isBlank()) continue
                    loaded.addLast(
                        RecentCall(
                            at = c.optLong("at"),
                            name = nm,
                            ok = c.optBoolean("ok"),
                            micros = c.optLong("micros"),
                            argKeys = "",
                            args = c.optString("args"),
                            error = c.optString("error"),
                        ),
                    )
                }
                // 合并而不是覆盖：后台加载期间本进程可能已经记了新调用，那些更新，排在后面
                synchronized(this) {
                    val live = recentCalls.toList()
                    recentCalls.clear()
                    (loaded + live).takeLast(RECENT_MAX).forEach { recentCalls.addLast(it) }
                }
            }
        }.onFailure { AppLog.w("toolstats load failed: ${it.message}") }
    }

    private fun persistToDisk() {
        val f = statsFile() ?: return
        runCatching {
            // 最近调用也落盘（最多 20 条）：只放内存的话，进程一重启「上次为什么失败」就没了。
            // 原子写：写一半被杀会留下半截 JSON，下次启动整份统计读不出来
            AtomicWrite.text(f, snapshot(includeRecent = true).toString())
        }.onFailure { AppLog.w("toolstats persist failed: ${it.message}") }
    }

    /**
     * 聚合统计快照。
     *
     * @param includeRecent 是否附带「最近调用」数组（最多 20 条，新→旧）。默认不带：
     *   `/health` 等高频端点不需要这部分；落盘与 `taffy_meta_info(action=stats)` 才带。
     */
    fun snapshot(includeRecent: Boolean = false): JSONObject {
        val now = System.currentTimeMillis()
        val arr = JSONArray()
        var totalCalls = 0L
        var totalOk = 0L
        var totalFailed = 0L
        stats.entries.sortedByDescending { it.value.lastAt }.forEach { (name, s) ->
            val snapshot = s
            val avgMicros = if (snapshot.calls > 0) snapshot.totalMicros / snapshot.calls else 0
            arr.put(JSONObject()
                .put("tool", name)
                .put("calls", snapshot.calls)
                .put("ok", snapshot.ok)
                .put("failed", snapshot.failed)
                .put("avgMs", avgMicros / 1000.0)
                .put("maxMs", snapshot.maxMicros / 1000.0)
                .put("lastError", snapshot.lastError)
                .put("lastAt", snapshot.lastAt))
            totalCalls += snapshot.calls
            totalOk += snapshot.ok
            totalFailed += snapshot.failed
        }
        val out = JSONObject()
            .put("collecting", enabled)
            .put("persistEnabled", persistEnabled)
            .put("uptimeMillis", now - startedAt)
            .put("totalCalls", totalCalls)
            .put("totalOk", totalOk)
            .put("totalFailed", totalFailed)
            .put("distinctTools", stats.size)
            .put("tools", arr)
        if (includeRecent) {
            val recentArr = JSONArray()
            // 与 UI 一致：新 → 旧（recent() 本身是旧 → 新）
            recent().asReversed().take(20).forEach { c ->
                recentArr.put(
                    JSONObject()
                        .put("at", c.at)
                        .put("tool", c.name)
                        .put("ok", c.ok)
                        .put("elapsedMs", c.micros / 1000)
                        .put("args", c.args)
                        .put("error", c.error),
                )
            }
            out.put("recent", recentArr)
        }
        return out
    }

    /**
     * Popularity score per tool name used by ToolCatalog to adapt the lean
     * CORE set. Score = total calls weighted by recency (last 7 days count
     * twice as much as older calls). Failure-only tools never get into CORE.
     */
    fun popularity(): Map<String, Long> {
        val now = System.currentTimeMillis()
        val week = 7L * 24 * 3600 * 1000
        val out = HashMap<String, Long>()
        stats.forEach { (name, s) ->
            val recent = if (s.lastAt > 0 && now - s.lastAt < week) 2L else 1L
            val okRatio = if (s.calls == 0L) 0.0 else s.ok.toDouble() / s.calls
            if (okRatio < 0.5) return@forEach
            out[name] = s.calls * recent
        }
        // Always include curated registry tools with a tiny floor so adaptive
        // promotion can outrank them when usage grows.
        ToolCatalog.ALL.forEach { e ->
            if (out[e.meta.name] == null && e.meta.cls == com.soreverse.mcp.mcp.ToolClass.CORE) {
                out[e.meta.name] = 1L
            }
        }
        return out
    }
}
