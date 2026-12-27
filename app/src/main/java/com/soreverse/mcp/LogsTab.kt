package com.soreverse.mcp

import com.soreverse.mcp.core.TimeFmt

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.snapshotFlow
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.appLogLevelChar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.soreverse.mcp.core.runCatchingCancellable
import com.soreverse.mcp.core.safeLaunch

@Composable
internal fun LogsTab(t: UiText, settings: SettingsStore, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logPaused by remember { mutableStateOf(false) }
    var logFilter by remember { mutableStateOf("all") }
    var searchText by rememberSaveable { mutableStateOf("") }
    var contentVersion by remember { mutableStateOf(0L) }
    // 日志高频写入时，不要「每来一行」都触发一次全表过滤 + 逐行本地化（全在主线程）。
    // 但也不能用常驻定时器：旧实现是 while(true){ delay(200) }，页面挂着就永远 5Hz 唤醒，
    // 一行日志都没有时同样在空转（切后台也照跑）。现在改成「写入去抖」：
    // 只有真有新行时才醒一次，200ms 内的连续写入合并成一帧；后台期间不刷新，回前台补一帧。
    var pendingVersion by remember { mutableStateOf(0L) }
    val appForeground = rememberAppForeground()
    LaunchedEffect(appForeground) {
        if (!appForeground) return@LaunchedEffect
        if (pendingVersion != contentVersion) contentVersion = pendingVersion
        snapshotFlow { pendingVersion }.collectLatest {
            kotlinx.coroutines.delay(200)
            if (pendingVersion != contentVersion) contentVersion = pendingVersion
        }
    }
    // 回填上限必须和运行期上限一致：原来回填只取 120 行，而运行期上限是 settings.logMaxLines
    // （默认远大于 120），于是「刷满 → 切走 → 切回」历史会瞬间缩水到 120 行，看起来像日志被吞了。
    val logs = remember {
        mutableStateListOf<String>().also { list -> list.addAll(AppLog.snapshot().takeLast(settings.logMaxLines)) }
    }

    DisposableEffect(Unit) {
        val cap = settings.logMaxLines
        val onLine: (String) -> Unit = { line ->
            if (line == "__CLEAR__") {
                logs.clear()
            } else {
                logs.add(line)
                while (logs.size > cap) logs.removeAt(0)
            }
            pendingVersion++
        }
        AppLog.addListener(onLine)
        onDispose { AppLog.removeListener(onLine) }
    }

    // 过滤条件抽成局部函数：列表渲染用节流后的快照，而「复制 / 导出」必须取**最新**
    // 一份（节流最多落后 200ms，日志刷屏时点复制会少最后几行）。
    fun matchLine(line: String): Boolean {
        // 级别判定取「第 2 个 token 的首字符」：旧实现用 `" E " in line`，
        // 消息正文里恰好出现「 E 」就会被当成错误行；而且 AppLog 的级别只有单字符，
        // 用子串匹配还会漏掉 F（assert 级）这类应当归到错误里的行。
        val lv = appLogLevelChar(line)
        val levelMatch = when (logFilter) {
            "E" -> lv == 'E' || lv == 'F'
            "W" -> lv == 'W'
            "I" -> lv == 'I'
            else -> true
        }
        val searchMatch = searchText.isBlank() ||
            localizeLogLine(line, t.zh).contains(searchText, ignoreCase = true)
        return levelMatch && searchMatch
    }
    fun latestFiltered(): List<String> =
        AppLog.snapshot().filter(::matchLine).takeLast(settings.logMaxLines)

    val visibleLogs = remember(contentVersion, logFilter, searchText, settings.logMaxLines, t.zh) {
        logs.filter(::matchLine).takeLast(settings.logMaxLines)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.safeLaunch {
            runCatchingCancellable {
                val text = latestFiltered().joinToString("\n") { localizeLogLine(it, t.zh) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output file")
                }
            }.onSuccess {
                Toast.makeText(context, if (t.zh) "日志已导出" else "Logs exported", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(context, if (t.zh) "导出失败: ${error.message}" else "Export failed: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            showBack = onBack != null,
            onBack = onBack,
            title = t.logs,
            subtitle = if (logPaused) (if (t.zh) "已暂停自动跟随 · 日志仍在缓存" else "Auto-follow paused · still buffering") else (if (t.zh) "实时跟随 · ${visibleLogs.size} 行" else "Live follow · ${visibleLogs.size} lines"),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalUiMetrics.current.pagePad),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ChipRow(
                listOf("all" to if (t.zh) "全部" else "All", "I" to if (t.zh) "信息" else "Info", "W" to if (t.zh) "警告" else "Warnings", "E" to if (t.zh) "错误" else "Errors"),
                logFilter,
                { logFilter = it },
            )
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                placeholder = { Text(if (t.zh) "搜索日志…" else "Search logs…") },
                singleLine = true,
                shape = RoundedCornerShape(AppShape.md),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ModernLogPanel(
            lines = visibleLogs,
            zh = t.zh,
            autoFollow = !logPaused,
            contentVersion = contentVersion,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = LocalUiMetrics.current.pagePad, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogActionButton(if (logPaused) if (t.zh) "继续" else "Resume" else if (t.zh) "暂停" else "Pause", if (logPaused) Icons.Default.PlayArrow else Icons.Default.Pause, Modifier.weight(1f)) { logPaused = !logPaused }
                LogActionButton(if (t.zh) "清空" else "Clear", Icons.Default.Delete, Modifier.weight(1f)) { AppLog.clear(); logs.clear() }
                LogActionButton(if (t.zh) "复制" else "Copy", Icons.Default.ContentCopy, Modifier.weight(1f)) { copy(context, latestFiltered().joinToString("\n") { localizeLogLine(it, t.zh) }, t.copied) }
                LogActionButton(if (t.zh) "导出" else "Export", Icons.Default.FileDownload, Modifier.weight(1f)) {
                    val timestamp = TimeFmt.formatNow("yyyyMMdd_HHmmss", Locale.US)
                    exportLauncher.launch("niehe_logs_$timestamp.txt")
                }
            }
        }
    }
}

@Composable
private fun LogActionButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(AppShape.md),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val LOG_LINE_RE = Regex("^(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+([IWE])\\s+(.*)$")

private data class LogLineUi(val time: String, val level: String, val message: String)

private fun parseLogLine(line: String, zh: Boolean): LogLineUi {
    val localized = localizeLogLine(line, zh)
    val match = LOG_LINE_RE.find(localized)
    return if (match != null) {
        LogLineUi(match.groupValues[1], match.groupValues[2], match.groupValues[3])
    } else {
        LogLineUi("--:--:--.---", "I", localized)
    }
}

@Composable
private fun ModernLogPanel(lines: List<String>, zh: Boolean, autoFollow: Boolean, contentVersion: Long, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size, autoFollow, contentVersion) {
        if (autoFollow && lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }
    if (lines.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(if (zh) "暂无日志" else "No logs yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "$index:$line" }) { index, raw ->
            val line = parseLogLine(raw, zh)
            val levelColor = when (line.level) {
                "E" -> MaterialTheme.colorScheme.error
                "W" -> statusWarning()
                else -> MaterialTheme.colorScheme.primary
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (index % 2 == 0) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f))
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    (index + 1).toString().padStart(3, '0'),
                    modifier = Modifier.width(30.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    line.level,
                    modifier = Modifier
                        .clip(RoundedCornerShape(AppShape.sm))
                        .background(levelColor.copy(alpha = 0.13f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = levelColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(line.time, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    Text(line.message, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

private fun localizeLogLine(line: String, zh: Boolean): String {
    if (!zh) return line
    return line
        .replace("SOMCP initialized", "SOMCP 已初始化")
        .replace("Work directory selected:", "已选择工作目录：")
        .replace("Ktor MCP server listening on", "MCP 服务器监听于")
        .replace("Ktor MCP server stopped", "MCP 服务器已停止")
        .replace("Foreground service destroyed", "前台服务已销毁")
        .replace("Floating window shown", "悬浮窗已显示")
        .replace("Tool failed", "工具调用失败")
        .replace("Tool call", "工具调用")
        .replace("Reachability", "可达性探测")
        .replace("Opened", "已打开")
        .replace("Closed", "已关闭")
        .replace("Built", "已构建")
}
