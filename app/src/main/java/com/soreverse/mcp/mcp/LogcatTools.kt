package com.soreverse.mcp.mcp

import com.soreverse.mcp.core.TimeFmt

import com.soreverse.mcp.core.PermissionManager
import com.soreverse.mcp.core.err
import com.soreverse.mcp.core.ok
import com.soreverse.mcp.core.str
import com.soreverse.mcp.core.intValue
import org.json.JSONObject
import java.io.BufferedReader
import java.io.StringReader

/**
 * 塔菲逆核: Logcat 日志采集工具(参考 NexusBridge 的 LogFox MCP)。
 * 通过 logcat 命令采集系统日志,支持过滤/搜索/后台持久录制。
 * 有特权通道(Root/Shizuku/Dhizuku)时读全系统日志; 否则只能读本应用日志。
 *
 * 增强: 后台持久采集(start/stop/status), 录制到文件, 可回放搜索。
 */
object LogcatTools {

    // 崩溃块解析在循环里跑：正则只编译一次
    private val RE_EXCEPTION_TYPE = Regex("([A-Za-z0-9_$.]+(?:Exception|Error|Throwable))")
    /** 特权通道 exec 是字符串拼接经 shell 解释：拒绝 shell 元字符（原来每次调用都 new Regex） */
    private val RE_SHELL_META = Regex("[;&|`$<>\\n]")
    /** tag 白名单：只允许字母数字与 _ . - */
    private val RE_TAG_OK = Regex("^[A-Za-z0-9_.-]{1,64}$")

    /**
     * 执行 logcat 一次性命令: 优先走特权通道(Root→Shizuku→Dhizuku)读全系统日志,
     * 无特权时降级为普通子进程(仅本应用日志)。返回原始输出。
     */
    private fun runLogcatRaw(cmd: List<String>): String {
        val hasPriv = PermissionManager.isRootAvailable() ||
            PermissionManager.isShizukuGranted() ||
            PermissionManager.isDhizukuAvailable() ||
            PermissionManager.hasReadLogs()
        if (hasPriv) {
            // 安全加固：特权通道按字符串拼接经 shell 解释，逐元素拒绝 shell 元字符
            if (cmd.any { RE_SHELL_META.containsMatchIn(it) }) {
                return "权限通道拒绝执行含 shell 元字符的命令"
            }
            val r = PermissionManager.exec(cmd.joinToString(" "), timeoutSec = 20)
            if (r.code == 0 && r.stdout.isNotBlank()) return r.stdout
            if (r.stderr.isNotBlank()) return r.stderr + "\n" + r.stdout
        }
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        // 安全加固：限量读取 + 超时终止，防止大输出 OOM 与永久阻塞
        // readNBytes 是 Java 9 API（Android 33+）：低版本抛 NoSuchMethodError 会跳过下面的
        // waitFor/destroy，把 logcat 子进程永久遗留。这里用自带有界读，并在异常时销毁进程。
        val out = try {
            proc.inputStream.use { ins ->
                com.soreverse.mcp.core.StreamCompat.readCapped(ins, 2_000_000).decodeToString()
            }
        } catch (t: Throwable) {
            runCatching { proc.destroy() }
            throw t
        }
        val finished = proc.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) proc.destroy()
        // 特权通道的输出上限由 RootShell/Shizuku 侧保证，这里再兜一层字符上限：
        // 一次 `logcat -d *:V` 在繁忙设备上可以产出几十 MB，raw + 行列表 + 结果会同时存在。
        val capped = if (out.length > MAX_RAW_CHARS) out.take(MAX_RAW_CHARS) else out
        return if (finished) capped else capped + "\n[logcat 超时截断]"
    }

    /** 后台采集进程引用 */
    @Volatile private var captureProcess: Process? = null

    /**
     * start / stop 串行化。
     * 旧实现是裸的 check-then-act：「captureProcess 为空吗」与 ProcessBuilder.start() 之间
     * 有窗口，UI 按钮和 MCP 请求同时 start 会起两个 logcat，第二个覆盖字段，第一个永远
     * 没人 destroy（持续吃 CPU/电量、往已删的文件里写）。
     */
    private val captureLock = Any()
    @Volatile private var captureFile: java.io.File? = null
    @Volatile private var capturePid: Int = 0
    @Volatile private var captureTag: String = ""
    @Volatile private var captureLevel: String = "V"
    @Volatile private var captureStartedAt: Long = 0L

    /** 单次 logcat 输出上限（字符）。 */
    private const val MAX_RAW_CHARS = 4_000_000

    /** 采集 logcat 日志 */
    val collect: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta("taffy_logcat_collect",
            "【Logcat 采集】采集系统 logcat 日志。action=recent 获取最近 N 行(默认200); action=search 按关键字搜索; action=dump 一次性 dump 全部日志(小心输出过大)。支持按 tag/level/pid 过滤。需 root 或 ADB 才能读全系统日志,否则只能读自己应用的。",
            "Collect system logcat logs. action=recent gets last N lines; action=search filters by keyword; action=dump gets all. Supports tag/level/pid filtering. Root or ADB needed for system-wide logs.",
            "device", ToolClass.EXTRA, heavy = true,
        ) {
            objectSchema(props {
                "action".oneOf("recent | search | dump", "recent", "search", "dump")
                "lines" int "recent: 获取行数(默认200, 最大2000)"
                "keyword" str "search: 搜索关键字"
                "tag" str "按 tag 过滤(如 ActivityManager)"
                "tags" str "多 tag 过滤(逗号分隔, 如 ActivityManager,AndroidRuntime; 正则按 \\bTAG\\b 匹配)"
                "regex" str "按正则过滤日志内容(如 SIGSEGV|FATAL)"
                "level".oneOf("日志级别过滤", "V", "D", "I", "W", "E", "F")
                "pid" int "按 PID 过滤"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val action = args.str("action", "recent")
            val maxLines = args.intValue("lines", 200).coerceAtMost(2000)
            val tag = args.str("tag")
            val tags = args.str("tags")
            val regex = args.str("regex")
            val level = args.str("level", "V")
            val pid = args.intValue("pid", 0)

            val cmd = mutableListOf("logcat", "-d")
            if (pid > 0) cmd.add("--pid=$pid")
            // 多 tag：每个 tag 一条 -e 正则（OR 关系）
            val tagList = (tags.split(',').map { it.trim() }.filter { it.isNotBlank() } +
                listOfNotNull(tag.ifBlank { null })).distinct()
            // 安全加固：特权通道 exec 是字符串拼接经 shell 解释，tag 必须白名单（字母数字下划线点连字符点号）
            if (tagList.any { !RE_TAG_OK.matches(it) }) {
                return err("INVALID_ARGUMENT", "tag 含非法字符（仅允许字母数字与 _ . -）", "action", action)
            }
            if (tagList.isNotEmpty()) {
                tagList.forEach { t ->
                    val escaped = Regex.escape(t)
                    cmd.add("-e")
                    cmd.add("\\b$escaped\\b")
                }
            }
            val filter = "*:${if (level.isNotBlank()) level else "V"}"
            cmd.add(filter)

            return runCatching {
                // 特权通道优先：root/shizuku 可读全系统日志，否则只能读本应用日志
                val rawOut = runLogcatRaw(cmd)
                val allLines = mutableListOf<String>()
                BufferedReader(StringReader(rawOut)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        allLines.add(line)
                        line = reader.readLine()
                    }
                }
                val output = StringBuilder()
                val keyword = args.str("keyword")
                // 正则只编译一次：原实现在逐行 filter 里 new Regex，几万行日志就是几万次编译，
                // 而且写错正则时会被静默当成「全部不匹配」，用户只看到空结果。
                val regexCompiled = if (regex.isBlank()) null else runCatching {
                    Regex(regex, RegexOption.IGNORE_CASE)
                }.getOrElse {
                    return err("INVALID_ARGUMENT", "regex 无效: $regex（${it.message}）", "regex", regex)
                }
                val lineFilter: (String) -> Boolean = { l ->
                    (keyword.isBlank() || l.contains(keyword, ignoreCase = true)) &&
                        (regexCompiled == null || regexCompiled.containsMatchIn(l))
                }
                val filtered = allLines.filter(lineFilter)
                val result = when (action) {
                    "recent" -> filtered.takeLast(maxLines)
                    "search" -> filtered.take(maxLines)
                    "dump" -> filtered.take(maxLines * 5)
                    else -> filtered.takeLast(maxLines)
                }
                result.forEach { output.appendLine(it) }
                ok(JSONObject()
                    .put("action", action)
                    .put("totalLines", filtered.size)
                    .put("returnedLines", result.size)
                    .put("truncated", filtered.size > result.size)
                    .put("logs", output.toString()))
            }.getOrElse { e -> err("LOGCAT_FAILED", "logcat 采集失败: ${e.message}", "action", action) }
        }
    }

    /** 采集崩溃日志 */
    val crash: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta("taffy_logcat_crash",
            "【崩溃日志】采集最近的崩溃日志(JAVA/ANR/NATIVE CRASH)。自动过滤 crash/fatal/ANR/died 关键字。",
            "Collect recent crash logs (JAVA/ANR/NATIVE CRASH). Auto-filters crash/fatal/ANR/died keywords.",
            "device", ToolClass.EXTRA, heavy = true,
        ) {
            objectSchema(props {
                "lines" int "获取行数(默认100, 最大500)"
                "keyword" str "额外过滤关键字(可选)"
                "parse" bool "是否解析崩溃堆栈为结构化 JSON(默认 true): 提取异常类型/消息/首个应用帧"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val maxLines = args.intValue("lines", 100).coerceAtMost(500)
            val extraKeyword = args.str("keyword")
            val parse = args.optBoolean("parse", true)
            return runCatching {
                val cmd = mutableListOf("logcat", "-d", "*:E")
                val rawOut = runLogcatRaw(cmd)
                val allLines = mutableListOf<String>()
                BufferedReader(StringReader(rawOut)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        allLines.add(line)
                        line = reader.readLine()
                    }
                }
                val crashKeywords = mutableListOf("CRASH", "FATAL", "ANR", "died", "AndroidRuntime", "SIGSEGV", "SIGABRT", "tombstone", "backtrace")
                if (extraKeyword.isNotBlank()) crashKeywords.add(extraKeyword)
                val matches = allLines.filter { l -> crashKeywords.any { l.contains(it, ignoreCase = true) } }
                val result = matches.takeLast(maxLines)
                if (!parse) {
                    return ok(JSONObject()
                        .put("totalCrashLines", matches.size)
                        .put("returnedLines", result.size)
                        .put("crashes", result.joinToString("\n")))
                }
                // 结构化解析：按崩溃块切分（FATAL EXCEPTION / Process: ... died 起始）
                val blocks = mutableListOf<List<String>>()
                var i = 0
                while (i < matches.size) {
                    val line = matches[i]
                    val isStart = line.contains("FATAL EXCEPTION") ||
                        (line.contains("Process: ") && line.contains(" died")) ||
                        line.contains("*** *** ***")
                    if (isStart) {
                        val block = mutableListOf<String>()
                        var j = i
                        while (j < matches.size && j < i + 80) {
                            val l = matches[j]
                            block.add(l)
                            if (j > i && (l.isBlank() || l.contains("FATAL EXCEPTION") ||
                                    (l.contains("Process: ") && l.contains(" died")))
                            ) break
                            j++
                        }
                        if (block.isNotEmpty()) blocks.add(block)
                        i = j
                    } else i++
                }
                val parsed = blocks.map { block ->
                    val text = block.joinToString("\n")
                    val exceptionType = RE_EXCEPTION_TYPE.find(text)?.groupValues?.get(1)
                    val msgLine = block.firstOrNull { it.contains("Exception") && it.contains(":") }
                    val message = msgLine?.substringAfter(": ")?.trim()
                    // 首个应用帧（非 android./java./system 框架）
                    val appFrame = block.firstOrNull {
                        it.trim().startsWith("at ") &&
                            !it.contains("android.") && !it.contains("java.") && !it.contains("dalvik.")
                    }
                    JSONObject()
                        .put("exception", exceptionType ?: "unknown")
                        .put("message", message ?: "")
                        .put("appFrame", appFrame?.trim() ?: "")
                        .put("stack", text)
                }
                ok(JSONObject()
                    .put("totalCrashLines", matches.size)
                    .put("crashCount", parsed.size)
                    .put("crashes", parsed))
            }.getOrElse { e -> err("LOGCAT_FAILED", "崩溃日志采集失败: ${e.message}", null, null) }
        }
    }

    /** 后台持久 logcat 采集 — 参考 NexusBridge LogFox 的 start/stop/status */
    val capture: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta("taffy_logcat_capture",
            "【Logcat 后台录制】后台持久采集 logcat 日志到文件。action=start 启动后台采集(指定 tag/level/pid 过滤); action=stop 停止采集; action=status 查看采集状态; action=read 读取已采集的日志(支持关键字搜索); action=clear 清空已采集日志。参考 NexusBridge LogFox 的持久录制能力。",
            "Background persistent logcat capture. action=start (with tag/level/pid filter); stop; status; read (with keyword search); clear. Inspired by NexusBridge LogFox persistent recording.",
            "device", ToolClass.EXTRA, heavy = true,
        ) {
            objectSchema(props {
                "action".oneOf("start | stop | status | read | clear", "start", "stop", "status", "read", "clear")
                "tag" str "start: 按 tag 过滤(如 ActivityManager)"
                "tags" str "start: 多 tag 过滤(逗号分隔)"
                "level".oneOf("start: 日志级别", "V", "D", "I", "W", "E", "F")
                "pid" int "start: 按 PID 过滤"
                "keyword" str "read: 搜索关键字(可选)"
                "regex" str "read: 按正则搜索(可选)"
                "lines" int "read: 返回行数(默认 500)"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val action = args.str("action", "status")

            return runCatching {
                when (action) {
                    "start" -> synchronized(captureLock) {
                        if (captureProcess != null && captureProcess!!.isAlive) {
                            return err("ALREADY_RUNNING", "后台采集已在运行, 先 stop 再 start", "action", "start")
                        }
                        captureTag = args.str("tag")
                        val tagsArg = args.str("tags")
                        captureLevel = args.str("level", "V")
                        capturePid = args.intValue("pid", 0)
                        val tagList = (tagsArg.split(',').map { it.trim() }.filter { it.isNotBlank() } +
                            listOfNotNull(captureTag.ifBlank { null })).distinct()
                        // 会话文件带时间戳命名（LogFox 式多会话管理）
                        val stamp = TimeFmt.formatNow("yyyyMMdd_HHmmss", java.util.Locale.US)
                        captureFile = java.io.File(ctx.context.filesDir, "taffy_capture_$stamp.log")
                        captureFile?.delete()
                        // 清掉更早的录制文件：旧实现只在显式 clear 时删当前文件，
                        // 历史会话永不回收，最终写满 data 分区。
                        runCatching {
                            ctx.context.filesDir.listFiles { f -> f.isFile && f.name.startsWith("taffy_capture_") }
                                ?.sortedByDescending { it.name }
                                ?.drop(3)
                                ?.forEach { it.delete() }
                        }
                        captureStartedAt = System.currentTimeMillis()

                        val cmd = mutableListOf("logcat", "-v", "time")
                        if (capturePid > 0) cmd.add("--pid=$capturePid")
                        if (tagList.isNotEmpty()) {
                            tagList.forEach { t ->
                                val escaped = Regex.escape(t)
                                cmd.add("-e")
                                cmd.add("\\b$escaped\\b")
                            }
                        }
                        cmd.add("*:$captureLevel")

                        captureProcess = ProcessBuilder(cmd)
                            .redirectErrorStream(true)
                            .redirectOutput(captureFile)
                            .start()
                        capturePid = 0 // Android Process 没有 pid() API, 用 status 查询时可用 /proc

                        ok(JSONObject()
                            .put("action", "start")
                            .put("running", true)
                            .put("pid", capturePid)
                            .put("file", captureFile?.absolutePath ?: "")
                            .put("tags", tagList.joinToString(","))
                            .put("level", captureLevel)
                            .put("hint", "后台采集已启动, 用 action=read 读取, action=stop 停止"))
                    }

                    "stop" -> synchronized(captureLock) {
                        // destroy 之后要 waitFor：只 destroy 不回收，进程在 GC 前一直是僵尸
                        val p = captureProcess
                        p?.destroy()
                        runCatching { p?.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) }
                            .onFailure { runCatching { p?.destroyForcibly() } }
                        captureProcess = null
                        // 大文件不做全量扫描：每次 status/stop 都 count() 一遍是 O(n) IO，
                        // 一个 8 小时录制的文件能让 UI 卡死；超过 8MB 按平均行宽估算
                        val lineCount = captureFile?.takeIf { it.exists() }?.let { f ->
                            if (f.length() <= 8L * 1024 * 1024) {
                                f.inputStream().bufferedReader().useLines { seq -> seq.count() }
                            } else {
                                (f.length() / 90).toInt()
                            }
                        } ?: 0
                        val durationSec = if (captureStartedAt > 0) (System.currentTimeMillis() - captureStartedAt) / 1000 else 0
                        captureStartedAt = 0
                        ok(JSONObject()
                            .put("action", "stop")
                            .put("stopped", true)
                            .put("totalLines", lineCount)
                            .put("durationSec", durationSec)
                            .put("file", captureFile?.absolutePath ?: ""))
                    }

                    "status" -> {
                        val running = captureProcess != null && captureProcess!!.isAlive
                        // 大文件不做全量扫描：每次 status/stop 都 count() 一遍是 O(n) IO，
                        // 一个 8 小时录制的文件能让 UI 卡死；超过 8MB 按平均行宽估算
                        val lineCount = captureFile?.takeIf { it.exists() }?.let { f ->
                            if (f.length() <= 8L * 1024 * 1024) {
                                f.inputStream().bufferedReader().useLines { seq -> seq.count() }
                            } else {
                                (f.length() / 90).toInt()
                            }
                        } ?: 0
                        val durationSec = if (captureStartedAt > 0) (System.currentTimeMillis() - captureStartedAt) / 1000 else 0
                        ok(JSONObject()
                            .put("action", "status")
                            .put("running", running)
                            .put("pid", capturePid)
                            .put("tag", captureTag)
                            .put("level", captureLevel)
                            .put("totalLines", lineCount)
                            .put("durationSec", durationSec)
                            .put("file", captureFile?.absolutePath ?: "")
                            .put("fileSize", captureFile?.length() ?: 0))
                    }

                    "read" -> {
                        val file = captureFile ?: return err("NOT_RUNNING", "没有采集文件, 先 start", "action", "read")
                        if (!file.exists()) return err("NO_FILE", "采集文件不存在", "action", "read")
                        val maxLines = args.intValue("lines", 500).coerceAtMost(5000)
                        val keyword = args.str("keyword")
                        val regex = args.str("regex")
                        // 安全加固：限量读取（capture 文件可能持续增长）——固定容量尾队列保留最新 5 万行
                        val tail = java.util.ArrayDeque<String>(50_000)
                        file.inputStream().bufferedReader().useLines { seq -> seq.forEach { l -> if (tail.size >= 50_000) tail.removeFirst(); tail.addLast(l) } }
                        val allLines = tail.toList()
                        val filtered = allLines.filter { l ->
                            val kwOk = keyword.isBlank() || l.contains(keyword, ignoreCase = true)
                            val reOk = regex.isBlank() || runCatching {
                                Regex(regex, RegexOption.IGNORE_CASE).containsMatchIn(l)
                            }.getOrDefault(false)
                            kwOk && reOk
                        }
                        val result = filtered.takeLast(maxLines)
                        ok(JSONObject()
                            .put("action", "read")
                            .put("totalLines", allLines.size)
                            .put("filteredLines", filtered.size)
                            .put("returnedLines", result.size)
                            .put("keyword", keyword)
                            .put("logs", result.joinToString("\n")))
                    }

                    "clear" -> {
                        captureFile?.takeIf { it.exists() }?.delete()
                        captureStartedAt = 0
                        ok(JSONObject().put("action", "clear").put("cleared", true))
                    }

                    else -> err("UNKNOWN_ACTION", "未知 action: $action", "action", action)
                }
            }.getOrElse { e -> err("LOGCAT_CAPTURE_FAILED", "操作失败: ${e.message}", "action", action) }
        }
    }


    // ── v1.3.24 整合：原多个独立工具收敛为一个 action 网关（逐 action 转发原处理器，行为不变）──

    val gateway: ToolHandler = object : ToolHandler {
        override val meta: ToolMeta = ToolMeta(
            "taffy_logcat",
            "【Logcat 网关】读取系统日志与崩溃日志：采集（最近/搜索/全量 dump）、提取崩溃堆栈、后台持续采集（开始/停止/状态/读取/清空）。需 root / Shizuku / ADB 才能读全系统日志，否则只能读本应用。  action: collect(默认) | crash | capture",
            "Unified logcat gateway: collect (recent/search/dump), crash stack extraction, and background capture (start/stop/status/read/clear). Root/Shizuku/ADB needed for system-wide logs. Actions: collect(default) | crash | capture",
            "device", ToolClass.CORE,
        ) { objectSchema(props {
            // 同一个 key 被 put 两次时后一个覆盖前一个（enum 会丢），这里合并成一条
            "action" str "collect(默认) | crash | capture；子动作见 op / captureAction"
            "op" str "collect 的子动作: recent(默认) | search | dump"
            "captureAction" str "capture 的子动作: start | stop | status(默认) | read | clear"
            "tag" str "按 tag 过滤"
            "tags" str "多 tag（逗号分隔）"
            "level" str "最低日志级别（V|D|I|W|E|F）"
            "pid" int "按进程 pid 过滤"
            "keyword" str "关键字过滤"
            "regex" bool "关键字按正则处理"
            "lines" int "返回行数（默认 200）"
            "parse" bool "解析日志结构（时间/级别/tag）"
            "maxLines" int "capture read：最多返回行数"
        }, required = listOf("action")) }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            // 旧实现把 action 既当"选哪个 handler"又原样透传给子处理器：
            // action=capture 会被 capture 处理器当成未知子动作直接报错，capture 完全不可用。
            val act = args.str("action", "collect")
            val child = JSONObject(args.toString())
            val h: ToolHandler? = when {
                act == "collect" -> { child.put("action", args.str("op", "recent")); collect }
                act == "crash" -> crash
                act == "capture" -> { child.put("action", args.str("captureAction", "status")); capture }
                act in setOf("recent", "search", "dump") -> { child.put("action", act); collect }
                act in setOf("start", "stop", "status", "read", "clear") -> { child.put("action", act); capture }
                else -> null
            }
            return h?.handle(ctx, child) ?: err("UNKNOWN_ACTION", "Unknown taffy_logcat action: $act")
        }
    }

    val ALL = listOf(gateway)
}
