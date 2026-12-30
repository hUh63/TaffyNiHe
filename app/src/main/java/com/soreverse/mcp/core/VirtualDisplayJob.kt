package com.soreverse.mcp.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.Executors

/**
 * 虚拟屏「后台自动化」执行器。
 *
 * ## 为什么要有它
 * 虚拟屏真正的价值不是「看得见」，而是「App 在后台被脚本驱动」：
 * 启动 → 等它真的起来 → 点 → 等加载完 → 截图 / 拉日志 / 导出 APK / 收抓包，
 * 全程不需要用户盯着屏幕，也不需要模型每步一次往返。
 *
 * ## 为什么步骤执行要注入
 * 最有用的步骤其实是**别的工具**（日志、抓包、文件、APK 导出）。core 层不能
 * import mcp 层（架构门禁要求单向依赖），所以执行单个步骤的能力由调用方通过
 * [StepRunner] 注入 —— 既守住分层，又让脚本能驱动整个工具集。
 *
 * ## 并发与停止
 * 全局只跑一个 run：两块屏同时被两个脚本点，结果无法解释。正在跑时再 start
 * 返回 `JOB_BUSY`（带当前 runId），而不是排队等在一起。
 * 停止是「步骤之间」生效：正在执行的那一步（例如 `waitstable` 最多 30s）会跑完，
 * 之后的步骤不再执行 —— 强行打断一次特权调用只会留下半截状态。
 */
internal object VirtualDisplayJob {

    /** 单个脚本的最大步骤数（不是业务限制，是防止误把整个 JSON 大文件塞进来）。 */
    const val MAX_STEPS = 200

    /** 默认总时长上限：10 分钟。超过按超时失败处理，避免一个脚本永久占住执行线程。 */
    const val DEFAULT_MAX_MS = 10 * 60 * 1000L

    /** 保留最近多少次运行记录（结果文件是调试产物，不无限增长）。 */
    private const val MAX_RUNS = 30

    /** 单个 run 的日志上限。 */
    private const val MAX_LOG = 400

    fun interface StepRunner {
        fun run(step: JSONObject): JSONObject
    }

    data class Job(
        val id: String,
        val name: String,
        val pkg: String,
        val steps: String,
        val createdAt: Long,
        /** 脚本自带变量（JSON 对象文本），运行时 `{{name}}` 会被替换。 */
        val vars: String = "{}",
        /** 上次运行状态（done/failed/stopped）与时间，0 表示从未运行。 */
        val lastStatus: String = "",
        val lastRunAt: Long = 0L,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("pkg", pkg)
            .put("stepCount", runCatching { JSONArray(steps).length() }.getOrDefault(0))
            .put("createdAt", createdAt)
            .put("vars", runCatching { JSONObject(vars) }.getOrDefault(JSONObject()))
            .put("lastStatus", lastStatus)
            .put("lastRunAt", lastRunAt)
    }

    class Run internal constructor(
        val runId: String,
        val jobId: String,
        val name: String,
        val total: Int,
        /** 周期运行的总轮数（1 = 单次；0 = 不限，直到停止/超时）。 */
        val rounds: Int = 1,
        /** 周期运行的间隔秒数（0 = 轮与轮紧挨着跑）。 */
        val intervalSec: Int = 0,
        /** 备注（来源说明，如「日志触发」；写进任务历史摘要）。 */
        val note: String = "",
        /** 所有轮次结束后收尾关屏（由 [VirtualDisplayJob.execute] 的 finally 统一补一步 stop）。 */
        val autoStop: Boolean = false,
    ) {
        val startedAt: Long = System.currentTimeMillis()
        @Volatile var index: Int = 0
        @Volatile var status: String = "running"
        @Volatile var failedAt: Int = -1
        @Volatile var endedAt: Long = 0L
        @Volatile var stop: Boolean = false
        /** 当前第几轮（从 1 开始）。 */
        @Volatile var round: Int = 1
        /** 轮间等待时：下一轮预计开始时间（0 = 没在等）。 */
        @Volatile var nextRoundAt: Long = 0L
        internal val log = ArrayDeque<JSONObject>()
        internal var seq: Long = 0
        internal val lock = Any()

        fun running(): Boolean = status == "running"
    }

    /** 一次运行结束的摘要（给上层写进任务历史 / 通知用）。 */
    data class RunSummary(
        val runId: String,
        val jobId: String,
        val name: String,
        val pkg: String,
        val status: String,
        val stepsDone: Int,
        val stepsTotal: Int,
        val failedAt: Int,
        val startedAt: Long,
        val endedAt: Long,
        val reportPath: String,
        /** 周期运行的总轮数（1 = 单次；0 = 不限）。 */
        val rounds: Int = 1,
        /** 来源备注（如「日志触发」）。 */
        val note: String = "",
    )

    /**
     * 运行结束回调（在执行线程上调用，订阅方自行切主线程）。
     *
     * core 层不能依赖上层（任务历史 / 通知），所以这里只留一个钩子，
     * 由 App 侧的桥接对象注册 —— 脚本在后台跑完，任务页与首页「最近」都能看到它。
     */
    @Volatile var onRunFinished: ((RunSummary) -> Unit)? = null

    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "taffy-vd-job").apply { isDaemon = true }
    }

    private val startLock = Any()

    /** 脚本文件读改写（save / touchJob / remove）串行化：touchJob 与 UI 保存并发时会丢更新。 */
    private val fileLock = Any()

    @Volatile private var current: Run? = null

    /** 最近一次运行（结束后仍保留）：UI 轮询拿到 done/failed 才能正确显示结果。 */
    @Volatile private var last: Run? = null

    // ── 脚本存取 ──

    private fun dir(ctx: Context): File = File(ctx.filesDir, "vd-jobs").apply { mkdirs() }

    private fun runsDir(ctx: Context): File = File(dir(ctx), "runs").apply { mkdirs() }

    private fun validId(id: String): Boolean =
        id.isNotEmpty() && id.length <= 40 && id.all { it.isLetterOrDigit() || it == '-' }

    private fun fileOf(ctx: Context, id: String): File? =
        if (validId(id)) File(dir(ctx), "job-$id.json") else null

    fun list(ctx: Context): List<Job> {
        val out = ArrayList<Job>()
        val fs = dir(ctx).listFiles { f -> f.isFile && f.name.startsWith("job-") && f.name.endsWith(".json") }
            ?: return out
        for (f in fs) {
            val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: continue
            val id = o.optString("id")
            if (!validId(id)) continue
            out.add(
                Job(
                    id,
                    o.optString("name", id),
                    o.optString("pkg"),
                    o.optString("steps", "[]"),
                    o.optLong("createdAt"),
                    o.optString("vars", "{}"),
                    o.optString("lastStatus", ""),
                    o.optLong("lastRunAt", 0L),
                ),
            )
        }
        return out.sortedByDescending { it.createdAt }
    }

    fun get(ctx: Context, id: String): Job? {
        val f = fileOf(ctx, id) ?: return null
        if (!f.isFile) return null
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return null
        return Job(
            id,
            o.optString("name", id),
            o.optString("pkg"),
            o.optString("steps", "[]"),
            o.optLong("createdAt"),
            o.optString("vars", "{}"),
            o.optString("lastStatus", ""),
            o.optLong("lastRunAt", 0L),
        )
    }

    /**
     * 保存（新建或覆盖同 id）。[stepsJson] 必须是 JSON 数组文本；不合法直接拒绝，
     * 而不是存进去等运行时才发现。
     */
    fun save(
        ctx: Context,
        name: String,
        pkg: String,
        stepsJson: String,
        id: String = "",
        varsJson: String = "{}",
    ): Job? {
        val arr = runCatching { JSONArray(stepsJson) }.getOrNull() ?: return null
        if (arr.length() == 0) return null
        if (arr.length() > MAX_STEPS) return null
        val vars = runCatching { JSONObject(varsJson) }.getOrElse { JSONObject() }
        val jid = id.ifBlank {
            System.currentTimeMillis().toString(36) + "-" + (100..999).random()
        }
        if (!validId(jid)) return null
        synchronized(fileLock) {
            val old = get(ctx, jid)
            // 编辑保存（UI 只传 steps）时不能把已有的 vars / 上次运行状态清掉
            val varsText = if (vars.length() == 0 && old != null && old.vars.isNotBlank()) old.vars else vars.toString()
            val job = Job(
                jid, name.ifBlank { jid }, pkg, arr.toString(), System.currentTimeMillis(), varsText,
                old?.lastStatus ?: "", old?.lastRunAt ?: 0L,
            )
            val f = fileOf(ctx, jid) ?: return null
            val okWrite = AtomicWrite.text(
                f,
                JSONObject()
                    .put("id", job.id)
                    .put("name", job.name)
                    .put("pkg", job.pkg)
                    .put("steps", job.steps)
                    .put("createdAt", job.createdAt)
                    .put("vars", job.vars)
                    .put("lastStatus", job.lastStatus)
                    .put("lastRunAt", job.lastRunAt)
                    .toString(),
            )
            return if (okWrite) job else null
        }
    }

    fun remove(ctx: Context, id: String): Boolean {
        val f = fileOf(ctx, id) ?: return false
        return synchronized(fileLock) {
            runCatching { f.delete() }.getOrDefault(false)
        }
    }

    // ── 执行 ──

    /**
     * 启动一次运行（异步）。返回 `{runId, jobId, total}`；正在跑别的脚本时返回
     * `JOB_BUSY` + 当前 runId，调用方可以直接转去轮询那个 run。
     */
    fun start(
        ctx: Context,
        job: Job,
        maxMs: Long = DEFAULT_MAX_MS,
        retries: Int = 0,
        overrides: Map<String, String> = emptyMap(),
        intervalSec: Int = 0,
        rounds: Int = 1,
        keepGoing: Boolean = false,
        note: String = "",
        autoStop: Boolean = false,
        runner: StepRunner,
    ): JSONObject {
        val arr = runCatching { JSONArray(job.steps) }.getOrNull()
            ?: return err("JOB_INVALID", "脚本步骤不是合法 JSON 数组", "jobId", job.id)
        if (arr.length() == 0) return err("JOB_EMPTY", "脚本没有步骤", "jobId", job.id)
        if (arr.length() > MAX_STEPS) return err("JOB_TOO_LONG", "步骤数超过上限 $MAX_STEPS", "jobId", job.id)
        // repeat 在执行前展开：步骤数与耗时上限都能在开始前确定。
        // 展开后超上限要明确报错（旧实现静默截断：少跑一半步骤却显示 done）
        val (expanded, overflow) = VirtualDisplayScript.expandChecked(arr, MAX_STEPS)
        if (overflow) {
            return err(
                "JOB_TOO_LONG",
                "脚本无法展开：repeat 嵌套超过 2 层、缺少 steps，或展开后超过 $MAX_STEPS 步上限（拒绝执行）；请检查脚本或减小 repeat count，或用 intervalSec/rounds 做周期轮询",
                "jobId", job.id,
            )
        }
        // 占位与检查必须在同一把锁里：MCP 线程与 UI 线程同时点「运行」时，
        // 旧写法两边都能看到 current == null → 两个脚本同时操作同一块屏。
        val run = synchronized(startLock) {
            // 互斥看「有没有 run 还挂着」而不是状态字符串：current 只在 finally 里按身份清除，
            // 非空即代表有 run 尚未走完（含轮间等待、写报告尾段），状态字符串只是展示用。
            val busy = current
            if (busy != null) {
                return err("JOB_BUSY", "已有脚本在运行", "runId", busy.runId).put("currentRunId", busy.runId)
            }
            Run(
                runId = System.currentTimeMillis().toString(36) + "-" + (100..999).random(),
                jobId = job.id,
                name = job.name,
                total = expanded.length(),
                // 负数不能当「不限轮」：0 才是显式不限，负数是传错了（旧实现会连跑 maxSec 秒）
                rounds = if (rounds < 0) 1 else rounds,
                intervalSec = intervalSec.coerceIn(0, 3600),
                note = note.trim().take(120),
                autoStop = autoStop,
            ).also { current = it }
        }
        val planText = when {
            run.rounds == 1 -> ""
            run.rounds == 0 -> "，每 ${run.intervalSec}s 循环直到停止"
            else -> "，每 ${run.intervalSec}s 共 ${run.rounds} 轮"
        }
        logAt(run, 0, "run", true, 0, "开始执行「${job.name}」共 ${expanded.length()} 步$planText")
        val app = ctx.applicationContext
        exec.execute {
            execute(app, job, expanded, run, maxMs, retries.coerceIn(0, 3), overrides, runner, run.intervalSec, run.rounds, keepGoing)
        }
        return JSONObject()
            .put("ok", true)
            .put("runId", run.runId)
            .put("jobId", job.id)
            .put("name", job.name)
            .put("total", run.total)
    }

    private fun execute(
        ctx: Context,
        job: Job,
        steps: JSONArray,
        run: Run,
        maxMs: Long,
        retries: Int,
        overrides: Map<String, String>,
        runner: StepRunner,
        intervalSec: Int,
        rounds: Int,
        keepGoing: Boolean,
    ) {
        val deadline = run.startedAt + maxMs.coerceIn(30_000L, 60 * 60 * 1000L)
        val maxRounds = if (rounds <= 0) Int.MAX_VALUE else rounds
        val intervalMs = intervalSec.coerceAtLeast(0) * 1000L
        try {
            var round = 1
            while (true) {
                run.round = round
                var attempt = 0
                var roundOk = false
                while (true) {
                    val passed = attemptOnce(ctx, job, steps, run, deadline, overrides, runner)
                    if (passed) {
                        roundOk = true
                        break
                    }
                    attempt++
                    if (run.stop) break
                    if (attempt > retries) break
                    if (System.currentTimeMillis() > deadline) break
                    logAt(run, run.index, "retry", true, 0, "重试第 $attempt 次（共 ${retries + 1} 次尝试）")
                    run.index = 0
                    run.status = "running"
                }
                if (run.stop) {
                    run.status = "stopped"
                    break
                }
                when (VirtualDisplayScript.nextRound(roundOk, round, maxRounds, keepGoing)) {
                    VirtualDisplayScript.RoundPlan.DONE -> {
                        run.status = "done"
                        break
                    }
                    VirtualDisplayScript.RoundPlan.FAIL -> {
                        run.status = "failed"
                        break
                    }
                    VirtualDisplayScript.RoundPlan.NEXT_AFTER_FAIL -> {
                        logAt(run, run.index, "round", false, 0, "第 $round 轮失败（keepGoing，继续下一轮）")
                    }
                    VirtualDisplayScript.RoundPlan.NEXT -> {}
                }
                // keepGoing 的失败轮在 attemptOnce 里已把 status 写成 "failed"：进入轮间等待前
                // 必须复位回 running。否则等待期间 running()==false → start() 的互斥闸门失效
                // （可并发第二个脚本、旧脚本停不掉），UI/工具 jobrun 也会以为已经结束。
                run.status = "running"
                val nextAt = System.currentTimeMillis() + intervalMs
                if (nextAt > deadline) {
                    run.status = if (roundOk) "done" else "failed"
                    logAt(run, run.index, "timeout", false, 0, "剩余时长不足以开始下一轮，结束")
                    break
                }
                if (intervalMs > 0) {
                    logAt(run, run.index, "wait", true, 0, "第 $round 轮结束，${intervalMs / 1000}s 后开始第 ${round + 1} 轮")
                    run.nextRoundAt = nextAt
                    val slept = sleepInterruptible(run, intervalMs)
                    run.nextRoundAt = 0L
                    if (!slept) {
                        run.status = "stopped"
                        break
                    }
                }
                round++
                run.index = 0
                run.status = "running"
            }
        } catch (e: Throwable) {
            run.status = "failed"
            logAt(run, run.index, "exception", false, 0, e.message ?: "执行异常")
        } finally {
            // autoStop：所有轮次都结束后统一补一步 stop（不是塞进 steps —— 塞进去周期运行
            // 每一轮末都会关屏，下一轮直接 no_display）。stop 失败（屏已被关/通道断开）忽略。
            if (run.autoStop) {
                runCatching {
                    logAt(run, run.index, "stop", true, 0, "autoStop：收尾关闭虚拟屏")
                    runner.run(JSONObject().put("action", "stop"))
                }
            }
            run.nextRoundAt = 0L
            run.endedAt = System.currentTimeMillis()
            writeRun(ctx, job, run, steps)
            // 报告：脚本在后台跑完时用户往往不在页面上，给一份能直接打开看的 md
            var reportPath = ""
            runCatching {
                val st = statusOf(run)
                val lines = synchronized(run.lock) { run.log.toList() }
                val shotPath = runCatching { VirtualDisplay.shotDir(ctx).absolutePath }.getOrDefault("")
                VirtualDisplayReport.write(ctx, run.runId, VirtualDisplayReport.markdown(st, lines, shotDir = shotPath))?.let {
                    reportPath = it.absolutePath
                }
                // 元信息单独一份：按脚本找「最近一次运行」时只读它（几百字节）
                VirtualDisplayReport.writeMeta(ctx, st)
            }
            touchJob(ctx, job.id, run.status, run.endedAt)
            pruneRuns(ctx)
            last = run
            if (current === run) current = null
            // 运行结束事件：订阅方异常不能影响执行器（执行线程挂了后续脚本都跑不了）
            runCatching {
                onRunFinished?.invoke(
                    RunSummary(
                        runId = run.runId,
                        jobId = job.id,
                        name = run.name,
                        pkg = job.pkg,
                        status = run.status,
                        stepsDone = run.index,
                        stepsTotal = run.total,
                        failedAt = run.failedAt,
                        startedAt = run.startedAt,
                        endedAt = run.endedAt,
                        reportPath = reportPath,
                        rounds = run.rounds,
                        note = run.note,
                    ),
                )
            }
        }
    }

    /** 轮间等待：按 200ms 切片轮询 stop，保证 jobstop 能立刻生效而不是等满整个间隔。 */
    private fun sleepInterruptible(run: Run, ms: Long): Boolean {
        val end = System.currentTimeMillis() + ms
        while (true) {
            if (run.stop) return false
            val left = end - System.currentTimeMillis()
            if (left <= 0) return true
            runCatching { Thread.sleep(minOf(200L, left)) }
        }
    }

    private fun attemptOnce(
        ctx: Context,
        job: Job,
        steps: JSONArray,
        run: Run,
        deadline: Long,
        overrides: Map<String, String>,
        runner: StepRunner,
    ): Boolean {
        // 每一次尝试（首轮 / 重试 / 下一轮）都从「没有失败点」开始：
        // 旧实现只在失败时写 failedAt、从不重置，重试或下一轮成功后 status/report 里
        // 仍挂着上一遍的 failedAt（done 却显示「失败于第 N 步」）。
        run.failedAt = -1
        val vars = LinkedHashMap<String, String>()
        runCatching {
            val o = JSONObject(job.vars)
            for (k in o.keys()) vars[k] = o.optString(k)
        }
        vars.putAll(overrides)
        // 脚本自带的包名也作为变量：步骤里可以直接写 {{pkg}}，不必每次 jobrun 都传 pkg
        if (job.pkg.isNotBlank() && !vars.containsKey("pkg")) vars["pkg"] = job.pkg
        var lastOk = true
        var lastFound = false
        for (i in 0 until steps.length()) {
            if (run.stop) {
                run.status = "stopped"
                logAt(run, i, "stop", true, 0, "已停止（第 ${i} 步之前）")
                return false
            }
            if (System.currentTimeMillis() > deadline) {
                run.status = "failed"
                run.failedAt = i
                logAt(run, i, "timeout", false, 0, "超过总时长上限")
                return false
            }
            val raw = steps.optJSONObject(i) ?: JSONObject().put("action", "status")
            // 系统变量每步刷新：{{now}} / {{date}} / {{lastShot}} / {{lastOk}} / {{last}}
            vars["now"] = System.currentTimeMillis().toString()
            vars["date"] = VirtualDisplayReport.nowText()
            val step = VirtualDisplayScript.substitute(raw, vars)
            val action = step.optString("action", "status").ifBlank { "status" }
            val t0 = System.currentTimeMillis()
            // set / expect 由编排层直接处理：不产生特权调用，也不受通道可用性影响
            val r: JSONObject = when (action) {
                "sleep" -> {
                    // 固定等待：ms 优先，否则 sec（默认 1），上限 60s。
                    // 复用切片 sleep，jobstop 立刻打断，不会等满整段。
                    val rawMs = step.optLong("ms", 0L)
                    val ms = (if (rawMs > 0) rawMs else step.optLong("sec", 1L) * 1000L).coerceIn(0L, 60_000L)
                    if (sleepInterruptible(run, ms)) {
                        JSONObject().put("ok", true).put("detail", "等待 ${ms}ms")
                    } else {
                        err("STOPPED", "等待被停止")
                    }
                }
                "set" -> {
                    val n = step.optString("name")
                    if (n.isBlank()) {
                        err("ARGUMENT_REQUIRED", "set 需要 name", "name", "")
                    } else {
                        vars[n] = step.optString("value")
                        JSONObject().put("ok", true).put("value", step.optString("value"))
                    }
                }
                "expect" -> {
                    // want=ok/fail 看步骤本身成败；want=found/notfound 看上一步的 found 布尔
                    // （waittext / waitgone / ui 这类「等到了没有」的步骤，超时也是 ok=true，必须能断言）
                    val want = step.optString("want", "ok").ifBlank { "ok" }.lowercase()
                    val pass = VirtualDisplayScript.expectPass(want, lastOk, lastFound)
                    if (pass) {
                        JSONObject().put("ok", true).put("detail", "上一步符合预期（$want）")
                    } else {
                        val actual = when (want) {
                            "found", "notfound", "not_found" -> if (lastFound) "found" else "notfound"
                            else -> if (lastOk) "ok" else "fail"
                        }
                        err("EXPECT_FAILED", "上一步结果不符合预期（期望 $want，实际 $actual）", "want", want)
                    }
                }
                else -> try {
                    runner.run(step)
                } catch (e: Throwable) {
                    JSONObject().put("ok", false)
                        .put("error", JSONObject().put("code", "STEP_THREW").put("message", e.message ?: ""))
                }
            }
            val ms = System.currentTimeMillis() - t0
            val okStep = r.optBoolean("ok", false)
            run.index = i + 1
            var msg = if (okStep) detail(r) else errText(r)
            // 失败现场截图（withCrashShot 挂在结果上的 shot）也要进日志/报告：
            // 原来 errText 只看 error，截图虽然拍了却没人引用，报告「## 截图」段永远是空的。
            if (!okStep) {
                r.optJSONObject("shot")?.optString("name")?.takeIf { it.isNotBlank() }?.let { sn ->
                    msg = msg.take(160) + " shot " + sn
                }
            }
            logAt(run, i, action, okStep, ms, msg)
            lastOk = okStep
            lastFound = r.optBoolean("found", false)
            vars["lastOk"] = if (okStep) "1" else "0"
            vars["last"] = msg
            r.optJSONObject("shot")?.optString("name")?.takeIf { it.isNotBlank() }?.let { vars["lastShot"] = it }
            (r.optString("file").ifBlank { r.optString("path") }).takeIf { it.isNotBlank() }?.let {
                vars["lastFile"] = it
            }
            if (!okStep) {
                run.failedAt = i
                run.status = "failed"
                // 单步失败立即终止本遍：后续步骤几乎必然建立在「上一步成功」的前提上。
                return false
            }
        }
        return true
    }

    /** 把一次运行写盘（步骤结果 + 日志尾部），供事后追溯。 */
    private fun writeRun(ctx: Context, job: Job, run: Run, steps: JSONArray) {
        runCatching {
            val arr = JSONArray()
            for (i in 0 until steps.length()) arr.put(steps.optJSONObject(i) ?: JSONObject())
            val o = JSONObject()
                .put("runId", run.runId)
                .put("jobId", job.id)
                .put("name", run.name)
                .put("status", run.status)
                .put("startedAt", run.startedAt)
                .put("endedAt", run.endedAt)
                .put("total", run.total)
                .put("failedAt", run.failedAt)
                .put("steps", arr)
            val f = File(runsDir(ctx), "run-${run.runId}.json")
            AtomicWrite.text(f, o.toString())
        }
    }

    /**
     * 把「上次运行」写回脚本文件。
     *
     * 后台自动化的脚本是长期存在的，用户需要一眼看出「上次跑成功没有」——
     * 而不是每次点开报告才知道。失败现场截图与报告仍留在 runs/ 目录里。
     */
    private fun touchJob(ctx: Context, jobId: String, status: String, at: Long) {
        val f = fileOf(ctx, jobId) ?: return
        if (!f.isFile) return
        synchronized(fileLock) {
            runCatching {
                val o = JSONObject(f.readText())
                o.put("lastStatus", status)
                o.put("lastRunAt", at)
                AtomicWrite.text(f, o.toString())
            }
        }
    }

    /**
     * 运行记录清理计划（纯函数，可单测）：每个 run 有 `run-<id>.json` / `.md` / `.meta.json` 三份文件，
     * 只按 `run-<id>.json` 计数（`.meta.json` 也以 .json 结尾，混进来会把保留量砍半，
     * 且给它算 base 会得到 `run-x.meta` 导致原 run 的三个文件都删不掉）。返回应删除的 base 名。
     */
    internal fun pruneBases(entries: List<Pair<String, Long>>, max: Int): List<String> {
        val runs = entries.filter { (n, _) ->
            n.startsWith("run-") && n.endsWith(".json") && !n.endsWith(".meta.json")
        }
        if (runs.size <= max) return emptyList()
        return runs.sortedByDescending { it.second }.drop(max).map { it.first.removeSuffix(".json") }
    }

    private fun pruneRuns(ctx: Context) {
        runCatching {
            val dir = runsDir(ctx)
            val entries = dir.listFiles { f -> f.isFile && f.name.startsWith("run-") }
                ?.map { it.name to it.lastModified() } ?: return
            pruneBases(entries, MAX_RUNS).forEach { base ->
                File(dir, base + ".json").delete()
                File(dir, base + ".md").delete()
                File(dir, base + ".meta.json").delete()
            }
        }
    }

    // ── 查询 ──

    fun status(runId: String = "", ctx: Context? = null): JSONObject {
        val run = pick(runId)
        if (run != null) return statusOf(run)
        if (runId.isNotBlank() && ctx != null) readMeta(ctx, runId)?.let { return it }
        return JSONObject().put("running", false)
    }

    /** 进程重启 / 查历史 runId：从 run-<id>.meta.json 还原一份与 statusOf 同形的状态。 */
    private fun readMeta(ctx: Context, runId: String): JSONObject? {
        if (runId.isEmpty() || runId.length > 60 || runId.any { !(it.isLetterOrDigit() || it == '-') }) return null
        val f = File(runsDir(ctx), "run-$runId.meta.json")
        if (!f.isFile) return null
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return null
        val ended = o.optLong("endedAt", 0L)
        val started = o.optLong("startedAt", 0L)
        if (ended > 0 && started > 0) o.put("elapsedMs", ended - started)
        o.put("running", false)
        o.put("fromDisk", true)
        return o
    }

    /** 优先「正在跑的」，其次「刚跑完的」；指定了 runId 且都不匹配就返回空。 */
    private fun pick(runId: String): Run? {
        val cur = current
        if (cur != null && (runId.isBlank() || cur.runId == runId)) return cur
        val l = last
        if (l != null && (runId.isBlank() || l.runId == runId)) return l
        return null
    }

    private fun statusOf(run: Run): JSONObject = JSONObject()
        .put("runId", run.runId)
        .put("jobId", run.jobId)
        .put("name", run.name)
        .put("status", run.status)
        .put("running", run.running())
        .put("index", run.index)
        .put("total", run.total)
        .put("failedAt", run.failedAt)
        .put("startedAt", run.startedAt)
        .put("endedAt", run.endedAt)
        .put("round", run.round)
        .put("rounds", run.rounds)
        .put("intervalSec", run.intervalSec)
        .put("nextRoundAt", run.nextRoundAt)
        .put("elapsedMs", (if (run.endedAt > 0) run.endedAt else System.currentTimeMillis()) - run.startedAt)
        .put("seq", synchronized(run.lock) { run.seq })

    fun isRunning(): Boolean = current?.running() == true

    /** 增量日志：[sinceSeq] 之后的新条目。UI 每 600ms 拉一次，只传新增部分。 */
    fun logs(runId: String = "", sinceSeq: Long = 0, limit: Int = 120): JSONObject {
        val run = pick(runId)
            ?: return JSONObject().put("running", false).put("lines", JSONArray()).put("seq", 0)
        val arr = JSONArray()
        var last = sinceSeq
        synchronized(run.lock) {
            for (e in run.log) {
                val s = e.optLong("seq")
                if (s <= sinceSeq) continue
                arr.put(e)
                last = s
            }
        }
        val n = limit.coerceIn(1, MAX_LOG)
        val out = JSONArray()
        if (sinceSeq <= 0L) {
            // 首次拉取（sinceSeq=0）：取最近的 n 条
            val from = if (arr.length() > n) arr.length() - n else 0
            for (i in from until arr.length()) out.put(arr.optJSONObject(i))
        } else {
            // 增量拉取必须取 sinceSeq 之后「最早」的 n 条：旧实现固定取最后 n 条，一次新日志超过
            // limit（重试/周期轮里一步紧接着一步）时前面那截被永久跳过（seq 已推进到末尾），UI 日志缺行。
            val cnt = minOf(arr.length(), n)
            for (i in 0 until cnt) out.put(arr.optJSONObject(i))
        }
        if (out.length() > 0) last = out.optJSONObject(out.length() - 1)?.optLong("seq") ?: last
        return JSONObject()
            .put("runId", run.runId)
            .put("running", run.running())
            .put("status", run.status)
            .put("seq", last)
            .put("lines", out)
    }

    fun stop(): Boolean {
        val run = current ?: return false
        run.stop = true
        logAt(run, run.index, "stop-request", true, 0, "收到停止请求，当前步骤执行完后停止")
        return true
    }

    // ── 内部 ──

    private fun logAt(run: Run, index: Int, action: String, ok: Boolean, ms: Long, msg: String) {
        synchronized(run.lock) {
            run.seq += 1
            run.log.addLast(
                JSONObject()
                    .put("seq", run.seq)
                    .put("at", System.currentTimeMillis())
                    .put("i", index)
                    .put("action", action)
                    .put("ok", ok)
                    .put("ms", ms)
                    .put("msg", msg.take(220)),
            )
            while (run.log.size > MAX_LOG) run.log.removeFirst()
        }
    }

    /** 成功步骤的一句话摘要（不回传整段 payload，日志不膨胀）。 */
    private fun detail(r: JSONObject): String {
        val sb = StringBuilder()
        r.optString("detail").takeIf { it.isNotBlank() }?.let { sb.append(it) }
        r.optString("value").takeIf { it.isNotBlank() && sb.isEmpty() }?.let { sb.append("= ").append(it.take(60)) }
        r.optJSONObject("shot")?.let {
            sb.append("shot ").append(it.optString("name"))
        }
        if (r.has("changed")) sb.append(if (sb.isEmpty()) "" else " ").append("changed=").append(r.optBoolean("changed"))
        if (r.has("found")) sb.append(if (sb.isEmpty()) "" else " ").append("found=").append(r.optBoolean("found"))
        if (r.has("count")) sb.append(if (sb.isEmpty()) "" else " ").append("count=").append(r.optInt("count"))
        for (k in listOf("file", "path", "apk", "state", "package", "displayId")) {
            val v = r.optString(k)
            if (v.isNotBlank() && v != "null") sb.append(if (sb.isEmpty()) "" else " ").append(k).append('=').append(v.take(80))
        }
        if (sb.isEmpty()) sb.append("ok")
        return sb.toString()
    }

    private fun errText(r: JSONObject): String {
        val e = r.optJSONObject("error")
        if (e != null) {
            val code = e.optString("code")
            val m = e.optString("message")
            return if (m.isBlank()) code else "$code：$m"
        }
        return r.optString("error").ifBlank { "失败" }
    }
}
