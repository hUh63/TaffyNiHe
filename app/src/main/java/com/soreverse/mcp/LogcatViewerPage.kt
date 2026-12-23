package com.soreverse.mcp

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.appLogLevelChar
import com.soreverse.mcp.core.PermissionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileWriter
import java.io.InputStreamReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.soreverse.mcp.core.safeLaunch
import com.soreverse.mcp.core.runCatchingCancellable

/** 单条解析后的日志行。 */
private data class LogLine(
    val time: String,
    val pid: String,
    val tid: String,
    val level: String,
    val tag: String,
    val message: String,
    val raw: String,
)

/** 级别着色：对标 LogFox 桌面版配色。 */
/**
 * 日志级别色（当**文字**用）。深色主题用原来的亮色；浅色主题换深色等价物 ——
 * #64B5F6 / #66BB6A / #FFB74D 都是按深底设计的，放在浅色主题的白底日志上只有
 * 1.9~3.3:1，等于看不见。浅色这一列的取值都对白底 ≥5:1。
 */
private fun levelColor(level: String, dark: Boolean = true): Color = when (level) {
    "V" -> if (dark) Color(0xFF9E9E9E) else Color(0xFF616161)
    "D" -> if (dark) Color(0xFF64B5F6) else Color(0xFF1565C0)
    "I" -> if (dark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
    "W" -> if (dark) Color(0xFFFFB74D) else Color(0xFF9C5A00)
    "E" -> if (dark) Color(0xFFEF5350) else Color(0xFFC62828)
    "F" -> if (dark) Color(0xFFAB47BC) else Color(0xFF7B1FA2)
    else -> if (dark) Color(0xFF9E9E9E) else Color(0xFF616161)
}

/** 崩溃段起始行的特征串（预编译成常量：此前每行都 `uppercase()` 复制一遍整行）。 */
private val CRASH_START_KEYS = arrayOf("FATAL EXCEPTION", "FATAL SIGNAL", "ANR IN", "*** *** ***", "SIGSEGV", "SIGABRT")

/** 是否为崩溃段起始行（LogFox 风格：JAVA / NATIVE / ANR 三分类）。 */
private fun isCrashStart(raw: String): Boolean {
    if (raw.length < 5) return false
    for (k in CRASH_START_KEYS) if (raw.contains(k, ignoreCase = true)) return true
    return raw.contains("PROCESS:", ignoreCase = true) && raw.contains("PID:", ignoreCase = true)
}

/** 崩溃类型：JAVA / NATIVE / ANR。 */
private fun crashType(raw: String): String = when {
    raw.contains("FATAL SIGNAL", ignoreCase = true) ||
        raw.contains("SIGSEGV", ignoreCase = true) ||
        raw.contains("SIGABRT", ignoreCase = true) ||
        raw.contains("*** *** ***") -> "NATIVE"
    raw.contains("ANR IN", ignoreCase = true) -> "ANR"
    else -> "JAVA"
}

/** 崩溃标题（LogFox 样式）。 */
private fun crashTitle(type: String, zh: Boolean): String = when (type) {
    "NATIVE" -> if (zh) "Native 崩溃: Fatal signal" else "Native crash: Fatal signal"
    "ANR" -> if (zh) "ANR 无响应" else "ANR"
    else -> if (zh) "AndroidRuntime 错误" else "AndroidRuntime error"
}

/** 从日志流中提取崩溃段落（起始行 → 下一个起始行/结尾，截断 300 行）。 */
// 崩溃段落里取进程名。这三条正则原本写在「逐行」循环里：每个崩溃段落最多 300 行 × 3 次
// 现场编译（每次至少十几微秒），日志流每来一批就重算一次 —— 提到顶层只编译一次。
private val CRASH_PROCESS_RE = Regex("Process: ([\\w.]+)")
private val CRASH_CMDLINE_RE = Regex("Cmdline: ([\\w.]+)")
private val CRASH_BRACKET_RE = Regex("\\[([\\w.]+)\\]")

/** 录制文件名里不允许的字符。 */
private val RECORD_NAME_BAD = Regex("[^\\w\\-.]")

/**
 * 搜索框正则只编译一次。日志流持续刷新时 visible 的 remember 块会随每条新日志重跑，
 * 旧写法每次都要重新编译正则（关键字越长越贵）。
 */
private object SearchRegexMemo {
    private var key: String = ""
    private var re: Regex? = null
    @Synchronized
    fun get(pattern: String, caseSensitive: Boolean): Regex? {
        val k = (if (caseSensitive) "1|" else "0|") + pattern
        if (k == key) return re
        val r = runCatching {
            Regex(pattern, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
        }.getOrNull()
        key = k
        re = r
        return r
    }
}

private fun groupCrashesFromLogs(logs: List<LogLine>): List<CrashGroup> {
    val starts = mutableListOf<Int>()
    logs.forEachIndexed { i, l -> if (isCrashStart(l.raw)) starts.add(i) }
    if (starts.isEmpty()) return emptyList()
    val groups = mutableListOf<CrashGroup>()
    starts.forEachIndexed { idx, s ->
        val e = if (idx + 1 < starts.size) starts[idx + 1] else logs.size
        val seg = logs.subList(s, e).take(300)
        val type = crashType(seg.first().raw)
        val pkg = seg.firstNotNullOfOrNull { l ->
            CRASH_PROCESS_RE.find(l.raw)?.groupValues?.get(1)
                ?: CRASH_CMDLINE_RE.find(l.raw)?.groupValues?.get(1)
                ?: CRASH_BRACKET_RE.find(l.raw)?.groupValues?.get(1)
        } ?: ""
        groups.add(CrashGroup(type, pkg, seg.first().time, seg.toList()))
    }
    return groups.takeLast(50)
}

/** 崩溃分组（LogFox 崩溃记录卡片的数据模型）。 */
private data class CrashGroup(
    val type: String,
    val packageName: String,
    val time: String,
    val lines: List<LogLine>,
)

private fun parseLogLine(line: String): LogLine? {
    val parts = line.split(" ")
    // logcat -v time: "MM-DD HH:MM:SS.mmm  PID  TID  LEVEL TAG : msg"
    var idx = 0
    while (idx < parts.size && parts[idx].isBlank()) idx++
    if (parts.size - idx < 6) return null
    val time = "${parts[idx]} ${parts[idx + 1]}"
    val pid = parts[idx + 2]
    val tid = parts[idx + 3]
    val level = parts[idx + 4]
    val rest = parts.subList(idx + 5, parts.size).joinToString(" ")
    val colon = rest.indexOf(": ")
    val tag = if (colon > 0) rest.substring(0, colon) else rest
    val message = if (colon > 0) rest.substring(colon + 2) else ""
    if (level.length != 1 || level[0] !in "VDIWEF") return null
    return LogLine(time, pid, tid, level, tag, message, line)
}

/** 暂停状态的页面级持久（跨"离开→重进"保持，修复重进自动恢复采集）。 */
private var persistedPaused = false

/** 日志缓冲区上限（行）。 */
private const val MAX_LOG_LINES = 2000

/** 崩溃/ANR 行特征。原来在每行日志的回调里 new 一次 listOf，日志刷屏时是纯浪费。 */
private val CRASH_KEYS = listOf("FATAL EXCEPTION", "Process: ", "ANR in ", "SIGSEGV", "SIGABRT", "*** *** ***")

/** 崩溃通知的固定 id：同一槽位覆盖，不再按时间戳生成新 id 把通知栏刷爆。 */
private const val CRASH_NOTIFY_ID = 0x4C43

/** 通知渠道只建一次（每次 notify 都建一次就是一次多余的跨进程调用）。 */
@Volatile private var crashChannelReady = false

/**
 * Logcat 查看器（对标 LogFox 的 GUI 交互）：
 * 实时日志流 + 级别过滤 + 多 tag 过滤 + 关键字高亮 + 级别着色 + 暂停/清空。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogcatViewerPage(t: UiText) {
    val zh = t.zh
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logs = remember { mutableStateListOf<LogLine>() }
    // 轮询兜底的协程句柄：自检降级 + 切特权通道可能各调一次 startPolling，
    // 不取消上一路会变成两路并发轮询 → 同一行日志重复进缓冲
    val pollJob = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    var running by remember { mutableStateOf(false) }
    // 暂停状态跨"离开页面→重进"保持（页面级单例）；persistedPaused=true 时重进不自动采集
    var paused by remember { mutableStateOf(persistedPaused) }
    var tagFilter by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var levelSet by remember { mutableStateOf(setOf("V", "D", "I", "W", "E", "F")) }
    // ── LogFox 实时过滤增强 ──
    var pkgFilter by rememberSaveable { mutableStateOf("") }
    var pidFilter by rememberSaveable { mutableStateOf("") }
    var regexEnabled by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var crashOnly by remember { mutableStateOf(false) }
    var process by remember { mutableStateOf<Process?>(null) }
    var dropped by remember { mutableStateOf(0) }
    // 用数组而不是 Compose state：这个计数只给「什么时候 flush 到 dropped」用，
    // 不需要触发重组，每行改 state 反而是负担
    val pendingDrop = remember { intArrayOf(0) }
    // 当前采集通道说明（无特权时明确提示，避免"静默空日志"）
    var channelInfo by remember { mutableStateOf("") }
    // 启动自检: 权限通道是否真实可用
    var channelError by remember { mutableStateOf("") }
    // 应用日志兜底模式: 无任何系统权限(无 Root/Shizuku/READ_LOGS)时，
    // Android 11+ 连本应用 logcat 都读不到，降级显示本应用 AppLog（至少能看到软件自己的日志）
    var appLogMode by remember { mutableStateOf(false) }
    // 轮询兜底模式: 实时流(execute+pipe)无数据但一次性命令可读时，降级为 logcat -d 轮询
    var pollMode by remember { mutableStateOf(false) }
    // 实时流读取协程引用——降级轮询前必须确保实时流完全停止，
    // 否则两路采集同时写 logs 会造成日志重叠（用户报告的 bug）
    val readerJob = remember { java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>(null) }
    val appLogLines = remember { mutableStateListOf<String>() }
    val appLogListener = remember {
        { line: String ->
            if (appLogMode) synchronized(appLogLines) {
                appLogLines.add(line)
                while (appLogLines.size > 2000) appLogLines.removeAt(0)
            }
        }
    }
    DisposableEffect(Unit) {
        AppLog.addListener(appLogListener)
        onDispose { AppLog.removeListener(appLogListener) }
    }

    // ── LogFox 样式扩展状态 ──
    // 采集模式：auto=自动选择 / adb=普通进程 / root / shizuku
    var mode by remember { mutableStateOf("auto") }
    // 当前标签页：log / filter / crash / record
    var tab by remember { mutableStateOf("log") }
    // 崩溃记录（从实时流中收集）
    val crashLogs = remember { mutableStateListOf<LogLine>() }
    // 录制
    var recording by remember { mutableStateOf(false) }
    var recordName by rememberSaveable { mutableStateOf("") }
    var recordFile by remember { mutableStateOf<File?>(null) }
    var recordWriter by remember { mutableStateOf<FileWriter?>(null) }
    // 崩溃/ANR 通知去重签名
    var lastCrashSig by remember { mutableStateOf("") }
    var lastCrashNotifyAt by remember { mutableStateOf(0L) }
    // ── READ_LOGS 授权状态（访问所有设备日志）──
    var readLogsGranted by remember { mutableStateOf(false) }
    // ── 过滤器预设（保存/管理）──
    val filterPrefs = remember { context.getSharedPreferences("logcat_filters", Context.MODE_PRIVATE) }
    var filterPresets by remember { mutableStateOf(filterPrefs.all.keys.filter { it.startsWith("preset_") }.sorted()) }
    var presetNameInput by rememberSaveable { mutableStateOf("") }
    // 实时过滤面板折叠状态（LogFox: 默认折叠，展开显示完整过滤条件）
    var filterExpanded by remember { mutableStateOf(false) }
    // READ_LOGS 授权引导对话框
    var showReadLogsDialog by remember { mutableStateOf(false) }
    // ── 应用 tab（LogFox 样式：应用列表按包名过滤日志）──
    var appSearch by rememberSaveable { mutableStateOf("") }
    var appList by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // (label, packageName)
    // 应用多选（长按进入，点选切换，再点选中项取消；全选/取消/过滤所选）
    var appSelectMode by remember { mutableStateOf(false) }
    var selectedApps by remember { mutableStateOf(setOf<String>()) }
    // ── 设置 tab（LogFox 样式设置项，SharedPreferences 持久化）──
    val settingsPrefs = remember { context.getSharedPreferences("logcat_settings", Context.MODE_PRIVATE) }
    var crashNotify by remember { mutableStateOf(settingsPrefs.getBoolean("crash_notify", true)) }
    var bgCollect by remember { mutableStateOf(settingsPrefs.getBoolean("bg_collect", false)) }
    var bootRestore by remember { mutableStateOf(settingsPrefs.getBoolean("boot_restore", false)) }
    var exportDeviceInfo by remember { mutableStateOf(settingsPrefs.getBoolean("export_device_info", true)) }
    fun saveSettings() {
        settingsPrefs.edit()
            .putBoolean("crash_notify", crashNotify)
            .putBoolean("bg_collect", bgCollect)
            .putBoolean("boot_restore", bootRestore)
            .putBoolean("export_device_info", exportDeviceInfo)
            .apply()
    }

    fun notifyCrash(line: LogLine) {
        if (!crashNotify) return
        if (CRASH_KEYS.none { line.raw.contains(it, ignoreCase = true) }) return
        val sig = (line.tag + line.message).take(120)
        if (sig == lastCrashSig) return
        lastCrashSig = sig
        // 崩溃循环时几秒内会刷出几十条匹配行。旧实现每条都用 `now % 100000` 当通知 id，
        // 且每次都重新 createNotificationChannel —— 通知栏被一堆「检测到崩溃」刷爆、用户被反复
        // 挑起的横幅打断，每次 notify 还多一次跨进程建渠道。现在：固定 id（覆盖而非堆积）
        // + 15s 节流 + 渠道只建一次。
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastCrashNotifyAt < 15_000) return
        lastCrashNotifyAt = nowMs
        runCatching {
            val channelId = "logcat_crash"
            if (Build.VERSION.SDK_INT >= 26 && !crashChannelReady) {
                val channel = android.app.NotificationChannel(
                    channelId, if (zh) "Logcat 崩溃" else "Logcat crash",
                    android.app.NotificationManager.IMPORTANCE_HIGH,
                )
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                nm.createNotificationChannel(channel)
                crashChannelReady = true
            }
            val builder = androidx.core.app.NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(if (zh) "检测到崩溃/ANR" else "Crash/ANR detected")
                .setContentText("${line.level} ${line.tag}: ${line.message.take(80)}")
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(line.raw.take(500)))
                .setAutoCancel(true)
            androidx.core.app.NotificationManagerCompat.from(context).notify(
                CRASH_NOTIFY_ID,
                builder.build(),
            )
        }
    }

    fun exportZip(visibleLines: List<LogLine>) {
        // 打包 + 写文件挪到 IO 线程：旧实现整段在主线程（2000 行 joinToString + zip 压缩 + 磁盘写），
        // 日志量大时会卡住界面；分享动作必须回主线程。
        scope.safeLaunch(Dispatchers.IO) {
            val built = runCatchingCancellable {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                val zip = File(context.filesDir, "logcat_export_$stamp.zip")
                ZipOutputStream(zip.outputStream()).use { zos ->
                    // 设备信息（设置项「导出设备信息」控制）
                    if (exportDeviceInfo) {
                        val deviceInfo = buildString {
                            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                            appendLine("Kernel: ${System.getProperty("os.version", "")}")
                            appendLine("Time: $stamp")
                            appendLine("Filter: tags=[$tagFilter] keyword=[$keyword] levels=$levelSet")
                        }
                        zos.putNextEntry(ZipEntry("device_info.txt"))
                        zos.write(deviceInfo.toByteArray())
                        zos.closeEntry()
                    }
                    val logText = visibleLines.joinToString("\n") { it.raw }
                    zos.putNextEntry(ZipEntry("logcat.txt"))
                    zos.write(logText.toByteArray())
                    zos.closeEntry()
                }
                zip
            }
            withContext(Dispatchers.Main) {
                built.onSuccess { zip ->
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context, "${context.packageName}.fileprovider", zip,
                        )
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(share, if (zh) "导出 Logcat 日志" else "Export logcat")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure { e ->
                        Toast.makeText(context, "导出失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }.onFailure { e ->
                    Toast.makeText(context, "导出失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** 轮询兜底：实时流(pipe)不可用时，用 logcat -d 定时拉取（executeNow 通道已验证可用）。
     *  @param initialLastLine 切换前实时流已显示的最后一行——首轮 dump 的 500 行中
     *  该行之前的行已显示过，跳过以避免与实时流尾部重叠。 */
    fun startPolling(initialLastLine: String? = null) {
        pollJob.value?.cancel()
        pollJob.value = scope.safeLaunch(Dispatchers.IO) {
            var failCount = 0
            var lastLine: String? = initialLastLine // 上次轮询最后一行原始文本，用于去重（logcat -d 每次返回完整缓冲区）
            while (running && pollMode) {
                val r = PermissionManager.exec("logcat -d -t 500 2>&1", timeoutSec = 10)
                if (r.code == 0 && r.stdout.isNotBlank()) {
                    val lines = r.stdout.lines()
                    synchronized(logs) {
                        // 去重：logcat -d 每次 dump 完整缓冲区，只添加上次最后一行之后的新行
                        var startIdx = 0
                        if (lastLine != null) {
                            val idx = lines.indexOfLast { it == lastLine }
                            startIdx = if (idx >= 0) idx + 1
                            else if (lines.size > 50) lines.size / 2 // 找不到标记(缓冲区滚动)，从后半开始减少重复
                            else 0
                        }
                        for (line in lines.subList(startIdx, lines.size)) {
                            parseLogLine(line)?.let { parsed ->
                                logs.add(parsed)
                                if (logs.size > MAX_LOG_LINES) {
                                    val over = logs.size - MAX_LOG_LINES
                                    repeat(over) { logs.removeAt(0) }
                                    // dropped 是 Compose state：逐行 ++ 等于逐行触发重组
                                    pendingDrop[0] += over
                                    if (pendingDrop[0] >= 128) { dropped += pendingDrop[0]; pendingDrop[0] = 0 }
                                }
                                if (CRASH_KEYS.any { line.contains(it, ignoreCase = true) }) {
                                    synchronized(crashLogs) { crashLogs.add(parsed) }
                                }
                            }
                        }
                        if (lines.isNotEmpty()) lastLine = lines.last()
                    }
                    failCount = 0
                } else {
                    failCount++
                    if (failCount >= 5) {
                        if (running) channelError = "轮询拉取失败: ${r.stderr.ifBlank { r.stdout }.take(150)}"
                        break
                    }
                }
                delay(2000)
            }
        }
    }

    /** 启动日志读取协程（通道切换时对旧进程 destroy，新进程重新拉起读取循环）。 */
    fun spawnReader(proc: Process) {
        val job = scope.safeLaunch(Dispatchers.IO) {
            try {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line = reader.readLine()
                    var gotAny = false
                    // !pollMode: 降级轮询置位后立即停止实时流写入（配合 cancel 中断阻塞 readLine），
                    // 杜绝实时流与轮询两路数据同时写 logs 造成的日志重叠
                    while (line != null && running && !pollMode) {
                        gotAny = true
                        if (!paused) {
                            parseLogLine(line)?.let { parsed ->
                                synchronized(logs) {
                                    logs.add(parsed)
                                    if (logs.size > MAX_LOG_LINES) {
                                        val over = logs.size - MAX_LOG_LINES
                                        repeat(over) { logs.removeAt(0) }
                                        pendingDrop[0] += over
                                        if (pendingDrop[0] >= 128) { dropped += pendingDrop[0]; pendingDrop[0] = 0 }
                                    }
                                }
                                // 崩溃/ANR 行收集到崩溃标签页
                                if (CRASH_KEYS.any { line.contains(it, ignoreCase = true) }) {
                                    synchronized(crashLogs) { crashLogs.add(parsed) }
                                }
                                notifyCrash(parsed)
                            }
                        }
                        if (recording) {
                            runCatching { recordWriter?.write(line + "\n") }
                        }
                        line = reader.readLine()
                    }
                    // 无任何数据且仍在运行：实时流立即结束（pipe 异常）
                    // → 降级为轮询模式（用一次性 logcat -d，通道自测已证明可用）
                    if (!gotAny && running && channelError.isBlank() && !pollMode) {
                        com.soreverse.mcp.core.AppLog.w("Logcat reader got no data, fallback to polling")
                        pollMode = true
                        channelInfo = if (zh) "Shizuku 通道（轮询模式）" else "Shizuku channel (polling)"
                        startPolling(synchronized(logs) { logs.lastOrNull()?.raw })
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                // destroy()/stop()/重开会关闭流，readLine 会抛 InterruptedIOException
                // （"read interrupted by close() on another thread" 等）——这是正常路径。
                // 之前只在 running=false 时静默，导致重开采集/通道重连时把良性中断当错误弹到界面。
                val msg = e.message ?: ""
                val benign = msg.contains("interrupted by close", true) ||
                    msg.contains("Stream closed", true) ||
                    msg.contains("Socket closed", true) ||
                    msg.contains("Broken pipe", true)
                if (benign) {
                    com.soreverse.mcp.core.AppLog.w("Logcat reader closed (benign): $msg")
                    // 良性中断但仍应在采集：降级为轮询，保证日志能继续出
                    if (running && !pollMode) {
                        pollMode = true
                        channelInfo = if (zh) "Shizuku 通道（轮询模式）" else "Shizuku channel (polling)"
                        startPolling(synchronized(logs) { logs.lastOrNull()?.raw })
                    }
                } else if (running && !pollMode) {
                    com.soreverse.mcp.core.AppLog.e("Logcat reader ended: $msg")
                    if (channelError.isBlank()) {
                        channelError = "日志读取中断: $msg"
                    }
                }
            } catch (e: Exception) {
                if (running) {
                    com.soreverse.mcp.core.AppLog.e("Logcat reader failed: ${e.message}")
                    if (channelError.isBlank()) {
                        channelError = "日志读取失败: ${e.message}"
                    }
                }
            }
        }
        readerJob.set(job)
    }

    fun start() {
        if (running) return
        // 清理上一次可能残留的读取协程（防止新实时流与旧协程并存导致重叠）
        readerJob.get()?.cancel()
        readerJob.set(null)
        running = true
        paused = false
        persistedPaused = false
        channelError = ""
        // ── 立即显示：先起本地流（普通进程 / READ_LOGS），特权通道后台升级后无缝切换 ──
        // 旧实现同步等待 startPrivilegedStream（UserService 绑定 await 2s）导致进页面 2 秒无日志。
        val hasReadLogs = PermissionManager.hasReadLogs(context)
        val firstProc = ProcessBuilder("logcat", "-v", "time").redirectErrorStream(true).start()
        appLogMode = false
        channelInfo = when {
            hasReadLogs -> "READ_LOGS"
            else -> if (zh) "普通进程" else "Normal process"
        }
        if (!hasReadLogs) {
            channelError = if (zh) "正在提升权限以读取全系统日志（普通进程暂只能读部分日志）…" else "Elevating privileges for full system logs…"
        }
        process = firstProc
        spawnReader(firstProc)

        // ── 特权通道升级 ──
        // auto/adb 模式：后台绑定特权流，成功即无缝切换（Root > Shizuku > Dhizuku）
        // root/shizuku 手动模式：保持同步等待（用户显式要求该通道）
        if (mode == "root" || mode == "shizuku") {
            val priv = PermissionManager.startPrivilegedStream("logcat", listOf("-v", "time"))
            // 绑定期间用户可能已经点了「停止」：这时 priv 没人接管，必须自己销毁，
            // 否则一条特权 logcat（外加一个 root/Shizuku shell）会常驻到进程死亡。
            if (priv != null && !running) runCatching { priv.destroy() }
            if (priv != null && running) {
                runCatching { firstProc.destroy() }
                process = priv
                channelError = ""
                channelInfo = when {
                    PermissionManager.isRootAvailable() -> if (zh) "Root 通道" else "Root channel"
                    PermissionManager.isShizukuGranted() -> "Shizuku 通道"
                    else -> if (zh) "特权通道" else "Privileged channel"
                }
                spawnReader(priv)
            } else {
                channelError = when (mode) {
                    "root" -> if (PermissionManager.isRootAvailable()) "Root 通道启动失败，已降级普通进程" else "Root 不可用"
                    else -> if (PermissionManager.isShizukuGranted()) "Shizuku 通道启动失败: ${PermissionManager.lastShizukuServiceError()}" else "Shizuku 未授权"
                }
            }
        } else {
            scope.safeLaunch(Dispatchers.IO) {
                val priv = PermissionManager.startPrivilegedStream("logcat", listOf("-v", "time"))
                if (priv == null) {
                    // 特权不可用：普通流继续；无任何系统权限时降级为应用日志
                    if (!hasReadLogs) {
                        if (!PermissionManager.isRootAvailable() && !PermissionManager.isShizukuGranted() && !PermissionManager.isDhizukuAvailable()) {
                            channelError = "无 Root/Shizuku 权限，普通进程读不到系统日志（Android 8.0+）。可用 adb 授权: adb shell pm grant com.taffynihe android.permission.READ_LOGS"
                        } else if (channelError.isBlank() || channelError.startsWith("正在提升")) {
                            val diag = PermissionManager.lastShizukuServiceError()
                            channelError = if (diag.isNotBlank()) "特权通道不可用: $diag" else "特权通道不可用，已降级普通进程"
                        }
                        appLogMode = true
                        synchronized(appLogLines) {
                            appLogLines.clear()
                            appLogLines.addAll(AppLog.snapshot())
                        }
                        channelInfo = if (zh) "应用日志（无系统权限）" else "App logs (no system permission)"
                    }
                    return@safeLaunch
                }
                // 特权就绪且仍在运行：无缝切换到特权流
                if (!running || pollMode) {
                    // 同上一分支：这几秒里被停掉 / 已降级为轮询，priv 无人接管 → 销毁
                    runCatching { priv.destroy() }
                    return@safeLaunch
                }
                runCatching { firstProc.destroy() }
                process = priv
                channelError = ""
                channelInfo = when {
                    PermissionManager.isRootAvailable() -> if (zh) "Root 通道" else "Root channel"
                    PermissionManager.isShizukuGranted() -> "Shizuku 通道"
                    PermissionManager.isDhizukuAvailable() -> "Dhizuku 通道"
                    else -> if (zh) "特权通道" else "Privileged channel"
                }
                spawnReader(priv)
            }
        }
    }


    fun stop() {
        running = false
        pollMode = false
        pollJob.value?.cancel()
        pollJob.value = null
        readerJob.get()?.cancel()   // 中断阻塞中的 readLine（若在降级窗口内残留）
        readerJob.set(null)
        runCatching { process?.destroy() }
        process = null
        if (recording) {
            recording = false
            runCatching { recordWriter?.flush() }
            runCatching { recordWriter?.close() }
            recordWriter = null
        }
    }

    /** 开始录制到文件（与实时流同步写入）。 */
    fun startRecord() {
        if (recording) return
        val name = recordName.trim().ifBlank { "logcat_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())}" }
        val f = File(context.filesDir, "logcat_record_${name.replace(RECORD_NAME_BAD, "_")}.log")
        recordFile = f
        recordWriter = runCatching { FileWriter(f, false) }.getOrNull()
        recording = recordWriter != null
        if (!recording) Toast.makeText(context, "录制启动失败", Toast.LENGTH_SHORT).show()
    }

    fun stopRecord() {
        recording = false
        runCatching { recordWriter?.flush() }
        runCatching { recordWriter?.close() }
        recordWriter = null
    }

    /** 录制文件列表（filesDir 下 logcat_record_*.log）。 */
    fun recordFiles(): List<File> =
        context.filesDir.listFiles { f -> f.name.startsWith("logcat_record_") && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    // ── 过滤器预设（保存/管理）──
    fun currentFilterSpec(): String = listOf(
        keyword, tagFilter, pkgFilter, pidFilter,
        levelSet.sorted().joinToString(","),
        regexEnabled, caseSensitive, crashOnly,
    ).joinToString("|")

    fun savePreset(name: String): Boolean {
        val n = name.trim()
        if (n.isBlank()) return false
        filterPrefs.edit().putString("preset_$n", currentFilterSpec()).apply()
        filterPresets = filterPrefs.all.keys.filter { it.startsWith("preset_") }.sorted()
        presetNameInput = ""
        return true
    }

    fun applyPreset(key: String) {
        val spec = filterPrefs.getString(key, "") ?: return
        val parts = spec.split("|")
        if (parts.size >= 8) {
            keyword = parts[0]; tagFilter = parts[1]; pkgFilter = parts[2]; pidFilter = parts[3]
            levelSet = parts[4].split(",").filter { it.isNotBlank() }.toSet()
            regexEnabled = parts[5] == "true"
            caseSensitive = parts[6] == "true"
            crashOnly = parts[7] == "true"
        }
    }

    fun deletePreset(key: String) {
        filterPrefs.edit().remove(key).apply()
        filterPresets = filterPrefs.all.keys.filter { it.startsWith("preset_") }.sorted()
    }

    // ── READ_LOGS（访问所有设备日志）──
    fun refreshReadLogs() {
        readLogsGranted = PermissionManager.hasReadLogs(context)
    }

    /** 尝试通过特权通道自动授予 READ_LOGS（pm grant）；返回是否成功。 */
    fun tryGrantReadLogs(): Boolean {
        val cmd = "pm grant ${context.packageName} android.permission.READ_LOGS"
        val r = PermissionManager.exec(cmd, timeoutSec = 15)
        if (r.code == 0) {
            refreshReadLogs()
            return readLogsGranted
        }
        return false
    }

    // ── 保存 .log ──
    fun saveLogFile() {
        // 日志动辄几万行：先拼串、脱敏、落盘全放 IO 线程，主线程只弹 Toast。
        scope.safeLaunch(Dispatchers.IO) {
            val result = runCatching {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                val f = File(context.filesDir, "logcat_saved_$stamp.log")
                val text = if (appLogMode) appLogLines.joinToString("\n") else synchronized(logs) { logs.joinToString("\n") { it.raw } }
                // 落盘前过一遍脱敏：日志里常带 MCP access token / AI key / 带凭据的 URL
                com.soreverse.mcp.core.AtomicWrite.text(f, com.soreverse.mcp.core.StreamingRedaction.redact(text))
                f
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { f ->
                    Toast.makeText(context, (if (zh) "已保存: " else "Saved: ") + f.absolutePath, Toast.LENGTH_LONG).show()
                }.onFailure { e ->
                    Toast.makeText(context, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Shizuku 授权结果监听（start/stop 定义之后，避免局部函数前向引用）：
    // 授权成功后立即刷新通道并重启采集，页面状态及时更新
    DisposableEffect(Unit) {
        val listener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                scope.safeLaunch(Dispatchers.IO) {
                    if (running) stop()
                    start() // 重新探测通道：Shizuku 已授权，auto/shizuku 模式生效
                }
            }
        }
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(listener)
        onDispose { rikka.shizuku.Shizuku.removeRequestPermissionResultListener(listener) }
    }

    // 页面进入自动开始采集（暂停状态跨页面保持：persistedPaused=true 时不自动启动，
    // 保持"已暂停/待机"状态，由用户手动继续——修复"明明暂停了，重进页面又自动打开"）
    // 必须放 IO 线程: startPrivilegedStream 内 UserService 绑定会阻塞等待(await 2s),
    // 主线程执行会导致 Input dispatching timeout (ANR)
    LaunchedEffect(Unit) {
        if (persistedPaused) return@LaunchedEffect
        // 设置「后台采集」开启时，页面退出后由 LogcatTools 后台进程继续采集；
        // 进入页面时接管前台实时显示
        withContext(Dispatchers.IO) { start() }
        // 启动自检：特权通道已连但 2 秒无日志 → 用一次性命令验证通道真实可用性
        delay(2000)
        if (running && !appLogMode && logs.isEmpty() && channelError.isBlank()) {
            // 通道自测：logcat -d 一次性 dump，能返回内容说明通道可用（问题在实时流），否则通道不可用
            val test = withContext(Dispatchers.IO) {
                PermissionManager.exec("logcat -d -t 5 2>&1", timeoutSec = 10)
            }
            if (test.code == 0 && test.stdout.isNotBlank()) {
                // 通道可读但实时流无输出 → 主动降级轮询（readLine 可能阻塞不返回 null，不能等它自然结束）
                channelInfo = if (zh) "轮询模式（实时流异常，已自动降级）" else "Polling mode (stream failed, auto-fallback)"
                // 必须彻底停止实时流：destroy 是异步的，reader 协程可能仍在阻塞 readLine，
                // 不 cancel 会造成实时流与轮询两路同时写 logs → 日志重叠
                runCatching { process?.destroy() }
                pollMode = true
                readerJob.get()?.cancel()
                startPolling(synchronized(logs) { logs.lastOrNull()?.raw })
            } else {
                channelError = "通道测试失败: ${test.stderr.ifBlank { test.stdout }.take(200)}（可点「访问所有设备日志」授权 READ_LOGS 或改用 Root）"
            }
        }
    }
    // 页面退出停止（「后台采集」开启时转交 LogcatTools 后台进程继续采集）
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            if (bgCollect) {
                // 转后台：启动 LogcatTools 持久采集进程（独立于页面存活）
                Thread {
                    runCatching {
                        val appCtx = context.applicationContext
                        val ctx = com.soreverse.mcp.mcp.ToolContext(
                            appCtx, com.soreverse.mcp.core.SettingsStore(appCtx), com.soreverse.mcp.core.EngineProvider.get(appCtx),
                        )
                        com.soreverse.mcp.mcp.LogcatTools.capture.handle(
                            ctx, org.json.JSONObject().put("action", "start"),
                        )
                    }
                }.apply { isDaemon = true }.start()
            } else {
                stop()
            }
        }
    }

    // 可见日志：级别 + tag + 关键字 + 包名/PID/正则/崩溃过滤
    // 不能只用 size 当 key：缓冲区满 2000 行后 size 恒定，remember 永不失效，
    // 列表会冻结在那一刻（新日志一条都看不到）。首尾元素参与 key 才能跟随内容变化。
    val visible = remember(logs.size, logs.lastOrNull(), logs.firstOrNull(), tagFilter, keyword, levelSet, paused, pkgFilter, pidFilter, regexEnabled, caseSensitive, crashOnly) {
        val tags = tagFilter.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val kw = keyword
        // 包名支持逗号分隔多选（应用 tab 多选过滤写入）
        val pkgs = pkgFilter.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val pid = pidFilter.trim()
        val re = if (regexEnabled) SearchRegexMemo.get(kw, caseSensitive) else null
        // 只要最后 300 条：从尾部倒着扫、凑够就停，避免「过滤全部 2000 行 + 生成整表 + takeLast 再拷一遍」。
        val out = ArrayList<LogLine>(300)
        for (i in logs.indices.reversed()) {
            val line = logs[i]
            val hit = (!crashOnly || isCrashStart(line.raw)) &&
                levelSet.contains(line.level) &&
                (tags.isEmpty() || tags.any { line.tag.contains(it, ignoreCase = true) }) &&
                (pkgs.isEmpty() || pkgs.any { p -> line.raw.contains(" $p ", ignoreCase = true) || line.raw.contains("/$p:", ignoreCase = true) }) &&
                (pid.isBlank() || line.pid == pid) &&
                (kw.isBlank() || (re?.containsMatchIn(line.raw) ?: line.raw.contains(kw, ignoreCase = !caseSensitive)))
            if (hit) {
                out.add(line)
                if (out.size >= 300) break
            }
        }
        out.reverse()
        out
    }
    val clipboard = LocalClipboardManager.current


    // 日志区用 LazyColumn 独立滚动（整页滚动 300 行全量渲染会卡），
    // 控件区固定、日志区 weight 自适应——操作控件常驻可见，日志滚动流畅。
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // ── 状态条：状态胶囊 + 实时统计（统一为一行，视觉更轻盈）──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            shape = MaterialTheme.shapes.medium,
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            // 状态胶囊：圆点 + 状态文字
            val statusColor = when {
                !running -> MaterialTheme.colorScheme.outline
                paused -> statusWarning(logPageDark())
                else -> statusSuccess(logPageDark())
            }
            val statusText = when {
                !running -> if (zh) "待机" else "Standby"
                paused -> if (zh) "已暂停" else "Paused"
                else -> if (zh) "采集中" else "Running"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(statusColor))
                Text(statusText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = statusColor)
            }
            // 统计
            Text(
                (if (zh) "总行 " else "Lines ") + (if (appLogMode) appLogLines.size else logs.size) +
                    (if (zh) " · 崩溃 " else " · Crashes ") + crashLogs.size +
                    (if (dropped > 0) (if (zh) " · 丢弃 " else " · Dropped ") + dropped else ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            }
        }

        // ── 采集模式选择（自动 / ADB默认 / Root / Shizuku）──
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "auto" to (if (zh) "自动" else "Auto"),
                "adb" to (if (zh) "ADB/默认" else "ADB/Default"),
                "root" to "Root",
                "shizuku" to "Shizuku",
            ).forEach { (m, label) ->
                FilterChip(
                    selected = mode == m,
                    onClick = {
                        if (m != mode) {
                            // start() 内含特权绑定(可能 await)，须在 IO 线程
                            scope.safeLaunch(Dispatchers.IO) {
                                if (running) { stop(); mode = m; start() } else mode = m
                            }
                        }
                    },
                    label = { Text(label, fontSize = AppText.label) },
                )
            }
        }

        // ── 访问所有设备日志（READ_LOGS 授权按钮）──
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            LaunchedEffect(readLogsGranted) { refreshReadLogs() }
            TextButton(
                onClick = {
                    if (readLogsGranted) {
                        Toast.makeText(context, if (zh) "已授予 READ_LOGS" else "READ_LOGS granted", Toast.LENGTH_SHORT).show()
                    } else {
                        showReadLogsDialog = true
                    }
                },
            ) {
                Icon(Icons.Default.AdminPanelSettings, null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (zh) "访问所有设备日志" else "Read all device logs", fontSize = AppText.label)
            }
            Text(
                if (readLogsGranted) (if (zh) "已授权 ✓" else "Granted ✓") else (if (zh) "未授予" else "Not granted"),
                style = MaterialTheme.typography.labelSmall,
                color = if (readLogsGranted) statusSuccess(logPageDark()) else MaterialTheme.colorScheme.error,
                maxLines = 1,
            )
        }

        // ── 录制控制：名称 + 录制/停止（LogFox: 放在采集通道下）──
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = recordName,
                onValueChange = { recordName = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (zh) "录制名称" else "Record name", maxLines = 1) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
            )
            if (recording) {
                TextButton(onClick = { stopRecord() }) { Text(if (zh) "停止" else "Stop", color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = { startRecord() }, enabled = running) { Text(if (zh) "录制" else "Record") }
            }
        }
        // 文件操作行：保存 .log / 导出 .zip + 录制状态（实时操作按钮在日志页工具栏，避免重复）
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { saveLogFile() }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(2.dp))
                Text(if (zh) "保存.log" else "Save .log", fontSize = AppText.label)
            }
            TextButton(onClick = { exportZip(logs) }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Icon(Icons.Default.Archive, null, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(2.dp))
                Text(if (zh) "导出.zip" else "Export .zip", fontSize = AppText.label)
            }
            Text(
                when {
                    recording && recordFile != null -> (if (zh) "录制中 → ${recordFile!!.name}" else "Recording → ${recordFile!!.name}")
                    recording -> if (zh) "录制中…" else "Recording…"
                    else -> if (zh) "未录制" else "Not recording"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // ── Shizuku 授权提示（LogFox 样式）──
        if (PermissionManager.isShizukuServiceRunning() && !PermissionManager.isShizukuGranted()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Text(
                    if (zh) "Shizuku 已连接，等待应用授权" else "Shizuku connected, waiting for authorization",
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { runCatching { rikka.shizuku.Shizuku.requestPermission(10086) } }) {
                    Text(if (zh) "授权" else "Grant")
                }
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_MAIN).apply {
                            `package` = "moe.shizuku.privileged.api"
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    }
                }) { Text(if (zh) "打开" else "Open") }
                }
            }
        }

        // ── 通道状态提示（无权限时明确告知，LogFox 模式状态行）──
        if (channelError.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Text(
                    channelError + (if (zh) "。" else ". "),
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                if (!PermissionManager.isShizukuGranted()) {
                    TextButton(onClick = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_MAIN).apply {
                                `package` = "moe.shizuku.privileged.api"
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }) { Text(if (zh) "打开 Shizuku" else "Open Shizuku") }
                    TextButton(onClick = { runCatching { rikka.shizuku.Shizuku.requestPermission(10086) } }) {
                        Text(if (zh) "授权" else "Grant")
                    }
                }
                }
            }
        }
        if (channelInfo.isNotBlank()) {
            Text(
                (if (zh) "采集通道: " else "Channel: ") + channelInfo,
                style = MaterialTheme.typography.labelSmall,
                color = if (channelInfo.contains("Root") || channelInfo.contains("Shizuku") || channelInfo.contains("Dhizuku") || channelInfo.contains("READ_LOGS") || channelInfo.contains("特权"))
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (channelInfo.contains("Root") || channelInfo.contains("Shizuku") || channelInfo.contains("Dhizuku") || channelInfo.contains("READ_LOGS") || channelInfo.contains("特权"))
                    FontWeight.SemiBold else FontWeight.Normal,
            )
        }

        // ── 标签页：日志 / 过滤器 / 崩溃 / 录制 / 应用 / 设置 ──
        val tabs = listOf("log", "filter", "crash", "record", "app", "settings")
        val tabIndex = tabs.indexOf(tab).coerceAtLeast(0)
        // 应用列表加载（IO 线程，PackageManager 查询）
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val pm = context.packageManager
                    val apps = pm.getInstalledApplications(0)
                    appList = apps.mapNotNull { ai ->
                        runCatching {
                            val label = pm.getApplicationLabel(ai).toString()
                            label to ai.packageName
                        }.getOrNull()
                    }.sortedBy { it.first.lowercase() }
                }
            }
        }
        TabRow(selectedTabIndex = tabIndex, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)) {
            listOf(
                if (zh) "日志" else "Logs",
                if (zh) "过滤" else "Filter",
                if (zh) "崩溃" else "Crashes",
                if (zh) "录制" else "Record",
                if (zh) "应用" else "Apps",
                if (zh) "设置" else "Settings",
            ).forEachIndexed { i, label ->
                Tab(selected = tabIndex == i, onClick = { tab = tabs[i] }, text = { Text(label, fontSize = AppText.body, maxLines = 1, softWrap = false) })
            }
        }

        when (tab) {
            "filter" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // ── 过滤器管理：保存当前过滤条件 / 管理已保存预设（实时过滤已在日志页）──
                Text(
                    if (zh) "保存过滤器" else "Save filter",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = presetNameInput,
                        onValueChange = { presetNameInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(if (zh) "过滤器名称" else "Filter name", maxLines = 1) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
                    )
                    TextButton(
                        onClick = {
                            if (!savePreset(presetNameInput)) {
                                Toast.makeText(context, if (zh) "请输入过滤器名称" else "Enter a filter name", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, if (zh) "已保存过滤器" else "Filter saved", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = presetNameInput.isNotBlank(),
                    ) { Text(if (zh) "保存" else "Save") }
                }
                Text(
                    (if (zh) "管理过滤器" else "Manage filters") + " (${filterPresets.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (filterPresets.isEmpty()) {
                    Text(
                        if (zh) "没有已保存的过滤器\n在日志页设置过滤条件后，在这里命名保存" else "No saved filters\nSet filter conditions on the Logs tab, then name & save here",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filterPresets.forEach { key ->
                        val name = key.removePrefix("preset_")
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            AssistChip(
                                onClick = { applyPreset(key) },
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                            TextButton(onClick = { applyPreset(key) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text(if (zh) "应用" else "Apply", fontSize = AppText.label)
                            }
                            TextButton(onClick = { deletePreset(key) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text(if (zh) "删除" else "Delete", fontSize = AppText.label, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            "crash" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // ── 崩溃记录（LogFox 卡片样式：JAVA / NATIVE / ANR）──
                // 不能只用 size 当 key：缓冲满 2000 行后 size 恒定，remember 永不失效，
                // 崩溃列表会冻结在那一刻（之后真崩了也看不到）—— 上面 visible 踩过同一个坑。
                val groups = remember(logs.size, logs.lastOrNull()) { groupCrashesFromLogs(logs) }
                var expandedIdx by remember { mutableStateOf(-1) }
                Text(
                    (if (zh) "崩溃记录" else "Crash records") + " · " + groups.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                if (groups.isEmpty()) {
                    Text(
                        if (zh) "没有崩溃记录\n捕获结果会显示在这里" else "No crash records\nCaptured results will show here",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    groups.asReversed().forEachIndexed { i, g ->
                        val expanded = expandedIdx == i
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                            Column(
                                Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                // 标题行（LogFox: 图标 + 标题 + 展开）
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        when (g.type) {
                                            "NATIVE" -> Icons.Default.Memory
                                            "ANR" -> Icons.Default.Warning
                                            else -> Icons.Default.BugReport
                                        },
                                        null,
                                        tint = when (g.type) {
                                            "NATIVE" -> AppPalette.ink("red", logPageDark())
                                            "ANR" -> AppPalette.ink("orange", logPageDark())
                                            else -> AppPalette.ink("indigo", logPageDark())
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        crashTitle(g.type, zh),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    IconButton(onClick = { expandedIdx = if (expanded) -1 else i }, modifier = Modifier.size(28.dp)) {
                                        Icon(
                                            if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (zh) "展开" else "Expand",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                // 包名 + 时间 · 类型 · 行数
                                Text(
                                    (if (g.packageName.isNotBlank()) g.packageName + " · " else "") + g.time + " · " + g.type + " · " + g.lines.size + " " + (if (zh) "行" else "lines"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                // 操作按钮（LogFox: 复制 / 删除）
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(g.lines.joinToString("\n") { it.raw }))
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (zh) "复制" else "Copy", fontSize = AppText.label)
                                    }
                                    TextButton(
                                        onClick = {
                                            synchronized(logs) { logs.removeAll(g.lines.toSet()) }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Default.Delete, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (zh) "删除" else "Delete", fontSize = AppText.label)
                                    }
                                }
                                // 日志内容：深色主题用 LogFox 黑底，浅色主题跟卡片面走
                                val showLines = if (expanded) g.lines else g.lines.take(6)
                                val (logBg, logFg, logDim) = logBlockColors()
                                Column(
                                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                        .background(logBg)
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    showLines.forEach { l ->
                                        Text(
                                            l.raw,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label, fontFamily = FontFamily.Monospace),
                                            color = logFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!expanded && g.lines.size > 6) {
                                        Text(
                                            if (zh) "… 共 ${g.lines.size} 行，点击展开" else "… ${g.lines.size} lines, tap to expand",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = logDim,
                                        )
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            "record" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // ── 录制文件列表（录制控制已移到采集通道区下方；本页只显示文件与保存目录）──
                var refreshTick by remember { mutableStateOf(0) }
                val files = remember(recording, logs.size, refreshTick) { recordFiles() }
                Text(
                    (if (zh) "录制文件" else "Recordings") + " · " + files.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 保存目录详细
                Text(
                    (if (zh) "保存目录: " else "Save dir: ") + context.filesDir.absolutePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = AppText.label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (files.isEmpty()) {
                    Text(
                        if (zh) "没有录制文件\n在上方输入录制名称后点击「录制」开始，日志会保存到应用私有目录" else "No recorded files\nEnter a record name above and tap Record; logs are saved to the app-private directory",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    files.forEach { f ->
                        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(f.lastModified()))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                shape = MaterialTheme.shapes.medium,
                            ) {
                            Column(
                                Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        f.name,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    AssistChip(
                                        onClick = {
                                            runCatching { f.delete() }
                                            refreshTick++
                                        },
                                        label = {
                                            Text(
                                                if (zh) "删除" else "Delete",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                    )
                                }
                                Text(
                                    "$stamp · ${f.length() / 1024} KB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(f.absolutePath))
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (zh) "复制路径" else "Copy path", fontSize = AppText.label)
                                    }
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                                    context, "${context.packageName}.fileprovider", f,
                                                )
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(share, if (zh) "分享录制文件" else "Share recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (zh) "分享" else "Share", fontSize = AppText.label)
                                    }
                                }
                                Text(
                                    f.absolutePath,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = AppText.label),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            }
                        }
                }
            }
            "app" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // ── 应用列表（LogFox 样式：搜索应用，点击设包名过滤并跳转日志页）──
                Text(
                    (if (zh) "应用" else "Apps") + " · " + appList.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedTextField(
                    value = appSearch,
                    onValueChange = { appSearch = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (zh) "应用名或包名" else "App name or package", maxLines = 1) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
                )
                val filtered = remember(appList, appSearch) {
                    if (appSearch.isBlank()) appList
                    else appList.filter { it.first.contains(appSearch, true) || it.second.contains(appSearch, true) }
                }
                if (filtered.isEmpty()) {
                    Text(
                        if (zh) "没有匹配的应用" else "No matching apps",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    // 选中模式操作栏：已选 N · 全选 · 过滤所选 · 取消选择
                    if (appSelectMode) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                (if (zh) "已选 ${selectedApps.size} 个" else "${selectedApps.size} selected") + "  ",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = {
                                selectedApps = filtered.take(100).map { it.second }.toSet()
                            }) { Text(if (zh) "全选" else "All", style = MaterialTheme.typography.labelMedium) }
                            TextButton(
                                enabled = selectedApps.isNotEmpty(),
                                onClick = {
                                    pkgFilter = selectedApps.joinToString(",")
                                    appSelectMode = false
                                    tab = "log"
                                    filterExpanded = true
                                },
                            ) { Text(if (zh) "过滤所选" else "Filter", style = MaterialTheme.typography.labelMedium) }
                            TextButton(onClick = {
                                selectedApps = emptySet()
                                appSelectMode = false
                            }) { Text(if (zh) "取消" else "Cancel", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    filtered.take(100).forEach { (label, pkg) ->
                        val selected = pkg in selectedApps
                        Surface(
                            modifier = Modifier.fillMaxWidth().combinedClickable(
                                        onClick = {
                                            if (appSelectMode) {
                                                // 选中模式：点选切换；再点选中项取消
                                                selectedApps = if (selected) selectedApps - pkg else selectedApps + pkg
                                                if (selectedApps.isEmpty()) appSelectMode = false
                                            } else {
                                                pkgFilter = pkg
                                                tab = "log"
                                                filterExpanded = true
                                            }
                                        },
                                        onLongClick = {
                                            // 长按进入多选
                                            appSelectMode = true
                                            selectedApps = setOf(pkg)
                                        },
                                    ),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else Color.Transparent,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (appSelectMode) {
                                    Icon(
                                        if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                        contentDescription = null,
                                        modifier = Modifier.padding(end = 8.dp).size(18.dp),
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    if (appSelectMode) (if (selected) "已选" else "") else (if (zh) "过滤" else "Filter"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            }
                    }
                }
            }
            "settings" -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // ── 设置（LogFox 样式：开关 + 状态提示）──
                Text(
                    if (zh) "Logcat 设置" else "Logcat settings",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                SettingSwitchRow(if (zh) "崩溃通知" else "Crash notifications", crashNotify) { crashNotify = it; saveSettings() }
                SettingSwitchRow(if (zh) "后台采集" else "Background collect", bgCollect) { bgCollect = it; saveSettings() }
                SettingSwitchRow(if (zh) "开机恢复" else "Restore on boot", bootRestore) { bootRestore = it; saveSettings() }
                SettingSwitchRow(if (zh) "导出设备信息" else "Export device info", exportDeviceInfo) { exportDeviceInfo = it; saveSettings() }
                Text(
                    (if (zh) "Root " else "Root ") +
                        if (PermissionManager.isRootAvailable()) (if (zh) "可用" else "available") else (if (zh) "不可用" else "unavailable") +
                        " · Shizuku " +
                        if (PermissionManager.isShizukuGranted()) (if (zh) "可用" else "available") else (if (zh) "不可用" else "unavailable") +
                        "\n" + channelInfo + (if (zh) " · 缓冲上限 2000 行" else " · buffer 2000 lines"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            else -> Column(Modifier.weight(1f)) {
                // ── 日志页：搜索 + 实时过滤（可折叠）+ 工具栏 + 列表 ──
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(if (zh) "搜索" else "Search", maxLines = 1) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
                )
                // 实时过滤折叠面板（LogFox: 默认折叠，展开显示包名/PID/Tag/开关）
                Surface(
                    onClick = { filterExpanded = !filterExpanded },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    Icon(Icons.Default.Tune, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (zh) "实时过滤" else "Live filters", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (filterExpanded) (if (zh) "收起" else "Collapse") else (if (zh) "展开" else "Expand"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        if (filterExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    }
                }
                if (filterExpanded) {
                    // 包名 + PID
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = pkgFilter,
                            onValueChange = { pkgFilter = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(if (zh) "包名" else "Package", maxLines = 1) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label),
                        )
                        OutlinedTextField(
                            value = pidFilter,
                            onValueChange = { pidFilter = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("PID", maxLines = 1) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label),
                        )
                    }
                    // Tag
                    OutlinedTextField(
                        value = tagFilter,
                        onValueChange = { tagFilter = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (zh) "Tag 过滤（逗号分隔多 tag）" else "Tag filter (comma separated)", maxLines = 1) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label),
                    )
                    // 开关行
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = regexEnabled, onClick = { regexEnabled = !regexEnabled }, label = { Text(if (zh) "正则" else "Regex", fontSize = AppText.label) })
                        FilterChip(selected = caseSensitive, onClick = { caseSensitive = !caseSensitive }, label = { Text(if (zh) "区分大小写" else "Case", fontSize = AppText.label) })
                        FilterChip(selected = crashOnly, onClick = { crashOnly = !crashOnly }, label = { Text(if (zh) "仅崩溃与ANR" else "Crashes", fontSize = AppText.label) })
                    }
                }
                // 级别（中间横滑）+ 工具栏（两端固定）
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // 全部（固定左）
                    FilterChip(
                        selected = levelSet.size == 6,
                        onClick = {
                            levelSet = if (levelSet.size == 6) emptySet() else setOf("V", "D", "I", "W", "E", "F")
                        },
                        label = { Text(if (zh) "全部" else "All", fontSize = AppText.label, fontWeight = FontWeight.Bold) },
                    )
                    // 级别按钮（可左右滑动）
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("V", "D", "I", "W", "E", "F").forEach { lv ->
                            FilterChip(
                                selected = lv in levelSet,
                                onClick = { levelSet = if (lv in levelSet) levelSet - lv else levelSet + lv },
                                label = { Text(lv, fontSize = AppText.label, fontWeight = FontWeight.Bold, color = levelColor(lv, logPageDark())) },
                            )
                        }
                    }
                    // 工具栏（固定右）
                    IconButton(onClick = {
                        if (running) stop()
                        else scope.safeLaunch(Dispatchers.IO) { start() }
                    }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (running) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (zh) (if (running) "停止" else "开始") else (if (running) "Stop" else "Start"),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = {
                        paused = !paused
                        persistedPaused = paused
                        // 重进页面后处于待机态时点"继续"→ 重新开始采集
                        if (!paused && !running) scope.safeLaunch(Dispatchers.IO) { start() }
                    }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (zh) "暂停/恢复" else "Pause/Resume",
                            tint = if (paused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { logs.clear(); dropped = 0 }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = if (zh) "清空" else "Clear", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(visible.joinToString("\n") { it.raw }))
                    }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.ContentCopy, contentDescription = if (zh) "复制" else "Copy", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { exportZip(logs) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.FileDownload, contentDescription = if (zh) "导出" else "Export", modifier = Modifier.size(18.dp))
                    }
                }
                // ── 状态栏 ──
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (appLogMode) {
                            if (zh) "应用日志 · ${appLogLines.size} 行" else "App logs · ${appLogLines.size} lines"
                        } else if (zh) "共 ${logs.size} 行" + (if (dropped > 0) "（已丢弃 $dropped 行）" else "") + if (paused) " · 已暂停" else "" + if (recording) " · 录制中" else ""
                        else "${logs.size} lines" + (if (dropped > 0) " ($dropped dropped)" else "") + if (paused) " · paused" else "" + if (recording) " · recording" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

        // ── 日志列表（LazyColumn 只渲染可见行，2000 行也不卡；weight 占满剩余空间）──
        // appLogVisible 计算必须在 LazyColumn 之外（LazyListScope 非 Composable 上下文，不能调 remember）
        // 同 visible 的坑：缓冲区满 2000 行后 size 恒定，只用 size 当 key 列表会冻在那一刻
        val appLogVisible = remember(appLogLines.size, appLogLines.lastOrNull(), appLogLines.firstOrNull(), levelSet) {
            if (!appLogMode) emptyList() else {
                val full = levelSet.size == 6
                val allowed = levelSet.mapNotNull { it.firstOrNull() }.toSet()
                val out = ArrayList<String>(500)
                for (i in appLogLines.indices.reversed()) {
                    val l = appLogLines[i]
                    if (full || appLogLevelChar(l) in allowed) {
                        out.add(l)
                        if (out.size >= 500) break
                    }
                }
                out.reverse()
                out
            }
        }
        val logListState = rememberLazyListState()
        // 新日志到达自动滚到底部（暂停时不滚）
        LaunchedEffect(appLogMode, visible.size, visible.lastOrNull(), appLogLines.size, appLogLines.lastOrNull()) {
            if (!paused) {
                runCatching {
                    val total = logListState.layoutInfo.totalItemsCount
                    if (total > 0) logListState.scrollToItem(total - 1)
                }
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), MaterialTheme.shapes.medium),
            state = logListState,
        ) {
            if (appLogMode) {
                // 应用日志模式：无系统权限时的兜底（Android 11+ 普通进程 logcat 为空）
                if (appLogLines.isEmpty()) {
                    item {
                        Text(
                            if (zh) "暂无应用日志\n（应用启动后会记录运行信息。要查看全系统日志，请点击上方「访问所有设备日志」按钮，\n或连接电脑执行: adb shell pm grant com.taffynihe android.permission.READ_LOGS）" else "No app logs yet\n(App runtime logs appear here. For system-wide logs tap 'Read all device logs' above,\nor run: adb shell pm grant com.taffynihe android.permission.READ_LOGS)",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(appLogVisible) { l ->
                        Text(
                            l,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label, fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                    }
                }
            } else if (visible.isEmpty()) {
                item {
                    Text(
                        if (zh) "暂无匹配日志…（无权限时只能看到本应用日志。全系统日志需 Root/Shizuku，或 adb 授权: adb shell pm grant com.taffynihe android.permission.READ_LOGS）" else "No matching logs… (without privilege only this app's logs are visible. System-wide logs need Root/Shizuku or adb: adb shell pm grant com.taffynihe android.permission.READ_LOGS)",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(visible) { line ->
                    // 时间/pid/级别/tag 原来是写死的深色系（#90A4AE / #4DD0E1），
                    // 浅色主题下压在页面底色上只有 1.7~2.6:1 —— 整行日志等于看不见
                    val logDark = logPageDark()
                    val metaColor = MaterialTheme.colorScheme.onSurfaceVariant
                    val tagColor = if (logDark) Color(0xFF4DD0E1) else MaterialTheme.colorScheme.primary
                    SelectionContainer {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = metaColor, fontFamily = FontFamily.Monospace, fontSize = AppText.label)) {
                                    append(line.time + " ")
                                }
                                withStyle(SpanStyle(color = metaColor, fontFamily = FontFamily.Monospace, fontSize = AppText.label)) {
                                    append(line.pid + " ")
                                }
                                withStyle(SpanStyle(color = levelColor(line.level, logDark), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = AppText.label)) {
                                    append(line.level + " ")
                                }
                                withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, fontSize = AppText.label)) {
                                    append("${line.tag} ")
                                }
                                    // 消息（关键字高亮）
                                    val msg = line.message
                                    if (keyword.isNotBlank()) {
                                        var idx = msg.indexOf(keyword, ignoreCase = true)
                                        var last = 0
                                        while (idx >= 0) {
                                            append(msg.substring(last, idx))
                                            withStyle(SpanStyle(background = Color(0x66FFEB3B), fontWeight = FontWeight.Bold)) {
                                                append(msg.substring(idx, idx + keyword.length))
                                            }
                                            last = idx + keyword.length
                                            idx = msg.indexOf(keyword, last, ignoreCase = true)
                                        }
                                        append(msg.substring(last))
                                    } else {
                                        append(msg)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label, fontFamily = FontFamily.Monospace, lineHeight = 16.sp),
                                // 点击日志行=复制该行（长按仍可文本选择）
                                modifier = Modifier.fillMaxWidth()
                                    .clickable {
                                        clipboard.setText(AnnotatedString(line.raw))
                                        Toast.makeText(context, (if (zh) "已复制: " else "Copied: ") + line.raw.take(80), Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                            )
                        }
                }
            }
        }
        } // ── when(tab) 结束 ──
    }

    // ── READ_LOGS 授权引导对话框（系统保护权限无法运行时弹窗，提供自动授权/复制 adb 命令）──
    if (showReadLogsDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReadLogsDialog = false },
            title = { Text(if (zh) "访问所有设备日志" else "Read all device logs") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (zh)
                            "READ_LOGS 是系统保护权限，系统不会弹出授权窗口，需要通过 adb 或特权通道授予。\n\n⚠️ 授予后应用会自动重启（Android 系统保护权限的固有行为，非崩溃），重启后即可读取全系统日志。\n\n当前状态：${
                                if (readLogsGranted) "已授予 ✓" else "未授予"
                            }"
                        else
                            "READ_LOGS is a protected permission - no runtime dialog. Grant via adb or a privileged channel.\n\n⚠️ The app will restart after granting (Android requires a process restart for protected permissions - this is normal, not a crash). System-wide logs become readable after restart.\n\nStatus: ${
                                if (readLogsGranted) "Granted ✓" else "Not granted"
                            }",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showReadLogsDialog = false
                    scope.safeLaunch(Dispatchers.IO) {
                        val granted = tryGrantReadLogs()
                        if (granted && running) { stop(); start() }
                        withContext(Dispatchers.Main) {
                            if (granted) {
                                Toast.makeText(context, if (zh) "READ_LOGS 授予成功，已可读全系统日志" else "READ_LOGS granted", Toast.LENGTH_LONG).show()
                                refreshReadLogs()
                            } else {
                                clipboard.setText(AnnotatedString("adb shell pm grant ${context.packageName} android.permission.READ_LOGS"))
                                Toast.makeText(
                                    context,
                                    if (zh) "自动授权失败（无可用特权通道）。adb 命令已复制到剪贴板" else "Auto-grant failed (no privileged channel). adb command copied",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                }) { Text(if (zh) "自动授权" else "Auto-grant") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReadLogsDialog = false
                    clipboard.setText(AnnotatedString("adb shell pm grant ${context.packageName} android.permission.READ_LOGS"))
                    Toast.makeText(context, if (zh) "adb 命令已复制，电脑上执行即可" else "adb command copied", Toast.LENGTH_SHORT).show()
                }) { Text(if (zh) "复制 adb 命令" else "Copy adb cmd") }
            },
        )
    }
}
}

/** LogFox 样式设置开关行（标签 + Switch）。 */
@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 页面当前是否深色 —— 从实际生效的 colorScheme 判定（含 Material You / pureBlack）。 */
@Composable
private fun logPageDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** 日志内容块配色：深色主题保持 LogFox 黑底，浅色主题跟卡片面走（与编辑器同一套逻辑）。 */
@Composable
private fun logBlockColors(): Triple<Color, Color, Color> {
    val cs = MaterialTheme.colorScheme
    return if (logPageDark()) {
        Triple(Color(0xFF111111), Color(0xFFE0E0E0), Color(0xFF888888))
    } else {
        Triple(cs.surfaceVariant, cs.onSurface, cs.onSurfaceVariant)
    }
}
