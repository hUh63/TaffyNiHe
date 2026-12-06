package com.soreverse.mcp.core

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Locale

object AppLog {
    const val ACTION_LOG = "com.soreverse.mcp.LOG"
    const val EXTRA_LINE = "line"
    private const val MAX_LINES = 500
    private const val MAX_LINE_LEN = 4096
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    // SimpleDateFormat 非线程安全，而 AppLog 是全局日志设施：任何线程都可能同时写。
    // 之前 format 调用在锁外，并发时会抛 ArrayIndexOutOfBounds / 输出错乱的时间戳。
    // DateTimeFormatter 不可变且线程安全，直接换掉，不需要再加锁。
    private val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
    private fun nowText(): String = LocalTime.now().format(formatter)
    private var app: Context? = null
    // 延迟 + 容错：部分运行环境（纯 JVM 单元测试、极早期初始化）没有 Android Looper。
    // 此时 mainHandler 为 null，分发退回同步路径 —— 日志设施绝不在初始化阶段抛错拖垮上层。
    private val mainHandler: Handler? by lazy { runCatching { Handler(Looper.getMainLooper()) }.getOrNull() }
    private val listeners = mutableListOf<(String) -> Unit>()

    /**
     * 日志级别缓存。
     *
     * 日志级别是 prefs 里一个不常变的开关，但旧实现每条日志都要 `SettingsStore(context).logLevel`
     * ——构造 SettingsStore 本身还要跑两项迁移检查，等于每条日志多两次 prefs 读取。日志量大时
     * （native 引擎 / MCP 请求）这是纯浪费。级别变化由 [invalidateLevelCache] 主动失效。
     */
    @Volatile
    private var cachedLevel: String? = null

    fun invalidateLevelCache() {
        cachedLevel = null
    }

    private fun minLevel(): String {
        cachedLevel?.let { return it }
        val v = app?.let { runCatching { SettingsStore(it).logLevel }.getOrNull() } ?: "I"
        cachedLevel = v
        return v
    }
    @Volatile private var lastDelivered: String? = null

    /**
     * 非主线程日志的主线程派发缓冲。
     *
     * 旧实现每条日志都 `handler.post { ... }`：引擎/网络重日志时等于成百上千次跨线程调度，
     * 每条都要回主线程跑一遍监听者（通常还写 Compose state，直接触发一次重组）。
     * 现在先攒进缓冲，一次 post 派发一批。
     */
    private val pendingLock = Any()
    private val pendingMain = ArrayList<String>()
    @Volatile private var mainFlushScheduled = false

    /**
     * 无监听者时的广播兜底节流。
     *
     * 每个进程内没有任何 `com.soreverse.mcp.LOG` 接收者时，每条日志仍会 sendBroadcast——
     * 包级广播也要过一次 ActivityManager（IPC）。这里压到 500ms 一条，完整历史用 [snapshot] 取。
     */
    private val broadcastLock = Any()
    private var lastBroadcastAt = 0L
    private const val BROADCAST_MIN_INTERVAL_MS = 500L

    fun init(context: Context) {
        app = context.applicationContext
        cachedLevel = null
    }

    fun addListener(l: (String) -> Unit) {
        synchronized(listeners) { listeners.add(l) }
    }

    fun removeListener(l: (String) -> Unit) {
        synchronized(listeners) { listeners.remove(l) }
    }

    @Deprecated("Use addListener/removeListener", ReplaceWith("addListener(f)"))
    fun setInprocListener(f: ((String) -> Unit?)?) {
        synchronized(listeners) {
            listeners.clear()
            if (f != null) listeners.add { s -> f(s) }
        }
    }

    fun i(message: String) = add("I", null, message)
    fun w(message: String) = add("W", null, message)
    fun e(message: String, throwable: Throwable? = null) = add("E", null, if (throwable == null) message else "$message: ${throwable.message}")

    /** 带 tag 的日志（与 android.util.Log 签名对齐，用于应用内精确日志收集）。 */
    fun d(tag: String, message: String) = add("D", tag, message)
    fun i(tag: String, message: String) = add("I", tag, message)
    fun w(tag: String, message: String) = add("W", tag, message)
    fun e(tag: String, message: String, throwable: Throwable? = null) =
        add("E", tag, if (throwable == null) message else "$message: ${throwable.message}")

    fun snapshot(): List<String> = synchronized(lock) { lines.toList() }

    fun clear() {
        synchronized(lock) { lines.clear() }
        deliver("__CLEAR__")
    }

    private fun add(level: String, tag: String?, message: String) {
        if (levelRank(level) < levelRank(minLevel())) return
        val raw = message
        val clipped = if (raw.length > MAX_LINE_LEN) raw.substring(0, MAX_LINE_LEN) + "…(${raw.length})" else raw
        val nextLine = if (tag.isNullOrBlank()) {
            "${nowText()} $level $clipped"
        } else {
            "${nowText()} $level $tag: $clipped"
        }
        synchronized(lock) {
            if (lines.size == MAX_LINES) lines.removeFirst()
            lines.addLast(nextLine)
        }
        deliver(nextLine)
    }

    private fun deliver(line: String) {
        val snapshot = synchronized(listeners) { listeners.toList() }
        if (snapshot.isEmpty()) {
            lastDelivered = null
            broadcastThrottled(line)
            return
        }
        if (line != "__CLEAR__" && line == lastDelivered) return
        lastDelivered = line
        val onMainThread = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        val handler = mainHandler
        if (onMainThread || handler == null) {
            snapshot.forEach { runCatching { it(line) } }
            return
        }
        synchronized(pendingLock) { pendingMain.add(line) }
        if (mainFlushScheduled) return
        mainFlushScheduled = true
        handler.post {
            val batch: List<String>
            synchronized(pendingLock) {
                batch = ArrayList(pendingMain)
                pendingMain.clear()
                mainFlushScheduled = false
            }
            // 派发时再取一次监听者：post 与投递之间可能有页面打开/关闭
            val current = synchronized(listeners) { listeners.toList() }
            for (l in batch) {
                for (f in current) runCatching { f(l) }
            }
        }
    }

    /** 无监听者时的广播兜底：节流到 500ms 一条（`__CLEAR__` 永远放行）。 */
    private fun broadcastThrottled(line: String) {
        if (line != "__CLEAR__") {
            val now = System.currentTimeMillis()
            synchronized(broadcastLock) {
                if (now - lastBroadcastAt < BROADCAST_MIN_INTERVAL_MS) return
                lastBroadcastAt = now
            }
        }
        runCatching {
            app?.let { a -> a.sendBroadcast(Intent(ACTION_LOG).putExtra(EXTRA_LINE, line).setPackage(a.packageName)) }
        }
    }

    private fun levelRank(level: String): Int = when (level) {
        "E" -> 3
        "W" -> 2
        else -> 1
    }
}

/**
 * 取 AppLog 行文本里的级别字符，不分配任何字符串。
 *
 * 行格式是 `HH:mm:ss.SSS L tag: msg`（[nowText] 只产出「时间」一个 token），级别在**第 2 个** token。
 * 两个坑：①按 `split(" ")[2]` 取到的是 tag 首字符；②用 `" E " in line` 判定会把
 * 正文里恰好出现「 E 」的行误判成错误级。字符级扫描对两个问题都免疫，日志页每秒判上千行也不产生垃圾。
 */
internal fun appLogLevelChar(line: String): Char {
    var i = 0
    var token = 0
    val n = line.length
    while (i < n) {
        while (i < n && line[i] == ' ') i++
        if (i >= n) return ' '
        if (token == 1) return line[i]
        token++
        while (i < n && line[i] != ' ') i++
    }
    return ' '
}
