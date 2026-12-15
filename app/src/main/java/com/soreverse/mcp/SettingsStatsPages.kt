package com.soreverse.mcp

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.BoreTunnelService
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.runCatchingCancellable
import com.soreverse.mcp.core.safeLaunch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MetricPill(label: String, value: String, color: Color) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(AppShape.md))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MetricProgressRow(label: String, value: String, progress: Float, color: Color, monospace: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default)
            Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f), fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(AppShape.pill)),
            color = color,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
/** 单个工具的聚合行：比 Triple 多留了耗时，页面才能回答「哪个工具慢」。 */
private data class ToolStatRow(
    val name: String,
    val calls: Long,
    val failed: Long,
    val avgMs: Long,
    val maxMs: Long,
)

@Composable
internal fun ToolStatsSection(t: UiText, settings: SettingsStore) {
    var refreshKey by remember { mutableStateOf(0) }
    var snapshot by remember(refreshKey) { mutableStateOf(com.soreverse.mcp.core.ToolStats.snapshot()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toolStatsExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.safeLaunch {
            runCatchingCancellable {
                val text = snapshot.toString(2)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                }
            }.onSuccess {
                Toast.makeText(context, if (t.zh) "统计已导出" else "Exported", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Toast.makeText(context, if (t.zh) "导出失败: ${e.message}" else "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(refreshKey, settings.collectToolStats) {
        if (settings.collectToolStats) {
            delay(50)
            snapshot = com.soreverse.mcp.core.ToolStats.snapshot()
        }
    }
    if (!settings.collectToolStats) {
        Text(if (t.zh) "工具调用统计已关闭，可在「编辑校验与审计」中开启。" else "Tool-call statistics are off. Enable in 'Edit validation and audit'.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        return
    }
    val totalCalls = snapshot.optLong("totalCalls", 0)
    val totalOk = snapshot.optLong("totalOk", 0)
    val totalFailed = snapshot.optLong("totalFailed", 0)
    val distinct = snapshot.optInt("distinctTools", 0)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricPill(if (t.zh) "总调用" else "Calls", totalCalls.toString(), MaterialTheme.colorScheme.primary)
        MetricPill(if (t.zh) "成功" else "OK", totalOk.toString(), AppleColors.systemGreen)
        MetricPill(if (t.zh) "失败" else "Failed", totalFailed.toString(), AppleColors.systemRed)
        // 口径：这里是「有调用记录的工具数」，不是工具目录总数（目录数在 /health 的 totalCatalogCount）
        MetricPill(if (t.zh) "调用过的工具" else "Used tools", distinct.toString(), LocalAccentPalette.current.complement)
    }
    Spacer(Modifier.height(8.dp))
    val toolsArr = snapshot.optJSONArray("tools")
    val entries = remember(snapshot) {
        (0 until (toolsArr?.length() ?: 0)).mapNotNull { i ->
            val obj = toolsArr?.optJSONObject(i) ?: return@mapNotNull null
            ToolStatRow(
                name = obj.optString("tool"),
                calls = obj.optLong("calls"),
                failed = obj.optLong("failed"),
                avgMs = obj.optDouble("avgMs", 0.0).toLong(),
                maxMs = obj.optDouble("maxMs", 0.0).toLong(),
            )
        }.sortedByDescending { it.calls }
    }
    if (entries.isEmpty()) {
        Text(if (t.zh) "暂无工具调用记录。" else "No tool calls recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
    } else {
        // 「哪个工具慢」是统计页存在的第一理由，但聚合数据里只有调用数被展示过。
        // 现在可以在三种口径间切换：调用数 / 平均耗时 / 失败数。
        var sortBy by remember { mutableStateOf(0) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                if (t.zh) "按调用" else "By calls",
                if (t.zh) "按耗时" else "By latency",
                if (t.zh) "按失败" else "By failures",
            ).forEachIndexed { idx, label ->
                FilterChip(
                    selected = sortBy == idx,
                    onClick = { sortBy = idx },
                    label = { Text(label, fontSize = AppText.label) },
                )
            }
        }
        val ordered = remember(entries, sortBy) {
            when (sortBy) {
                1 -> entries.sortedByDescending { it.avgMs }
                2 -> entries.sortedByDescending { it.failed }
                else -> entries.sortedByDescending { it.calls }
            }
        }
        val metric: (ToolStatRow) -> Long = when (sortBy) {
            1 -> { r -> r.avgMs }
            2 -> { r -> r.failed }
            else -> { r -> r.calls }
        }
        val maxMetric = ordered.maxOf { metric(it) }.coerceAtLeast(1L)
        ordered.take(14).forEach { r ->
            MetricProgressRow(
                label = r.name,
                value = buildString {
                    append(r.calls).append(if (t.zh) " 次" else "x")
                    if (r.failed > 0) append(" / ").append(r.failed)
                    if (r.avgMs > 0) append(" · ").append(r.avgMs).append("ms")
                },
                progress = metric(r).toFloat() / maxMetric.toFloat(),
                color = when {
                    sortBy == 2 && r.failed > 0 -> AppleColors.systemRed
                    sortBy == 1 && r.maxMs >= 1000 -> AppleColors.systemOrange
                    else -> MaterialTheme.colorScheme.primary
                },
                monospace = true,
            )
        }
    }
    val recent = remember(snapshot) {
        runCatching { com.soreverse.mcp.core.ToolStats.recent().asReversed().take(20) }.getOrDefault(emptyList())
    }
    // 点任一行展开：完整参数（敏感键已打码）与完整错误——聚合统计回答不了「我那次为什么失败」。
    var callDetail by remember { mutableStateOf<com.soreverse.mcp.core.ToolStats.RecentCall?>(null) }
    // 只看失败：排障时最常做的就是找红叉，滚着找很费劲
    var onlyFailed by remember { mutableStateOf(false) }
    if (recent.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (t.zh) "最近调用（新 → 旧）" else "Recent calls (newest first)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            val failCount = recent.count { !it.ok }
            if (failCount > 0) {
                FilterChip(
                    selected = onlyFailed,
                    onClick = { onlyFailed = !onlyFailed },
                    label = {
                        Text(
                            if (t.zh) "只看失败 $failCount" else "Failures ($failCount)",
                            fontSize = AppText.label,
                        )
                    },
                )
            }
        }
        val recentShown = if (onlyFailed) recent.filter { !it.ok } else recent
        recentShown.forEach { c ->
            val line = buildString {
                append(if (c.ok) "✓ " else "✗ ")
                append(c.name)
                append("  ")
                append(c.micros / 1000)
                append("ms")
                if (c.args.isNotBlank()) append("  ").append(c.args)
            }
            Text(
                line,
                style = MaterialTheme.typography.labelSmall,
                color = if (c.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { callDetail = c }
                    .padding(vertical = 4.dp),
            )
        }
        Text(
            if (t.zh) "点一行查看完整参数与错误" else "tap a row for full args and error",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
    callDetail?.let { c ->
        AlertDialog(
            onDismissRequest = { callDetail = null },
            title = { Text(if (c.ok) "✓ ${c.name}" else "✗ ${c.name}", style = MaterialTheme.typography.titleSmall) },
            text = {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    StatDetailRow(if (t.zh) "时间" else "Time", SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(c.at)))
                    StatDetailRow(if (t.zh) "耗时" else "Elapsed", "${c.micros / 1000} ms")
                    StatDetailRow(if (t.zh) "结果" else "Result", if (c.ok) (if (t.zh) "成功" else "ok") else (if (t.zh) "失败" else "failed"))
                    StatDetailRow(if (t.zh) "参数" else "Args", c.args.ifBlank { if (t.zh) "（无参数）" else "(none)" }, mono = true)
                    if (c.error.isNotBlank()) {
                        StatDetailRow(if (t.zh) "错误" else "Error", c.error, mono = true)
                    }
                }
            },
            confirmButton = { TextButton({ callDetail = null }) { Text(if (t.zh) "关闭" else "Close") } },
            dismissButton = {
                TextButton({
                    // 复制成一段可直接贴进 issue/聊天窗的文本（排障时最常用）
                    val txt = buildString {
                        append(c.name).append('\n')
                        append("at=").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(c.at))).append('\n')
                        append("elapsed_ms=").append(c.micros / 1000).append('\n')
                        append("ok=").append(c.ok).append('\n')
                        if (c.args.isNotBlank()) append("args=").append(c.args).append('\n')
                        if (c.error.isNotBlank()) append("error=").append(c.error).append('\n')
                    }
                    copyToClipboard(context, txt)
                    Toast.makeText(context, if (t.zh) "已复制调用详情" else "Copied", Toast.LENGTH_SHORT).show()
                }) { Text(if (t.zh) "复制" else "Copy") }
            },
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryActionButton(if (t.zh) "刷新" else "Refresh", { refreshKey++; snapshot = com.soreverse.mcp.core.ToolStats.snapshot() }, Modifier.weight(1f))
        SecondaryActionButton(if (t.zh) "重置" else "Reset", {
            com.soreverse.mcp.core.ToolStats.reset()
            refreshKey++
            snapshot = com.soreverse.mcp.core.ToolStats.snapshot()
            Toast.makeText(context, if (t.zh) "统计已重置" else "Reset", Toast.LENGTH_SHORT).show()
        }, Modifier.weight(1f))
        SecondaryActionButton(if (t.zh) "导出" else "Export", {
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            toolStatsExportLauncher.launch("tool_stats_$ts.json")
        }, Modifier.weight(1f))
    }
}

@Composable
internal fun TunnelStatsSection(t: UiText) {
    var refreshKey by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { SettingsStore(context) }
    var statsType by remember { mutableStateOf("cloudflare") }
    var cfStats by remember(refreshKey) { mutableStateOf(activeServer(context)?.tunnel?.tunnelStats() ?: JSONObject()) }
    var boreRunning by remember { mutableStateOf(BoreTunnelService.isRunning(context)) }
    val tunnelStatsExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.safeLaunch {
            runCatchingCancellable {
                val text = if (statsType == "cloudflare") cfStats.toString(2) else JSONObject().apply {
                    put("type", "bore")
                    put("running", boreRunning)
                    put("url", BoreTunnelService.getTunnelUrl(context) ?: JSONObject.NULL)
                }.toString(2)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                }
            }.onSuccess {
                Toast.makeText(context, if (t.zh) "隧道统计已导出" else "Exported", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Toast.makeText(context, if (t.zh) "导出失败: ${e.message}" else "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    // 只在应用可见时轮询：进后台/锁屏后组合不会销毁，旧写法会一直每 2 秒醒一次
    val appForeground = rememberAppForeground()
    LaunchedEffect(refreshKey, statsType, appForeground) {
        if (!appForeground) return@LaunchedEffect
        while (true) {
            if (statsType == "cloudflare") {
                cfStats = activeServer(context)?.tunnel?.tunnelStats() ?: JSONObject()
            } else {
                boreRunning = BoreTunnelService.isRunning(context)
            }
            delay(2000)
        }
    }

    ChipRow(listOf("cloudflare" to "Cloudflare", "bore" to "Bore"), statsType) { statsType = it }

    if (statsType == "cloudflare") {
        val totalRunningMs = cfStats.optLong("totalRunningMs", 0)
        val totalRestarts = cfStats.optInt("totalRestarts", 0)
        val keepaliveRestarts = cfStats.optInt("keepaliveRestarts", 0)
        val probeOks = cfStats.optInt("probeOks", 0)
        val probeFailures = cfStats.optInt("probeFailures", 0)
        val state = cfStats.optString("state", "STOPPED")
        val totalProbes = probeOks + probeFailures
        val lossRate = if (totalProbes > 0) (probeFailures.toFloat() / totalProbes * 1000).toInt() / 10f else 0f
        val keepaliveEnabled = cfStats.optBoolean("keepaliveEnabled")
        fun fmtDuration(ms: Long): String {
            val s = ms / 1000
            val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
            return if (h > 0) "${h}h ${m}m ${sec}s" else if (m > 0) "${m}m ${sec}s" else "${sec}s"
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill(if (t.zh) "状态" else "State", state, if (state == "RUNNING") AppleColors.systemGreen else AppleColors.systemOrange)
            MetricPill(if (t.zh) "运行" else "Uptime", fmtDuration(totalRunningMs), MaterialTheme.colorScheme.primary)
            MetricPill(if (t.zh) "保活" else "Keepalive", if (keepaliveEnabled) "ON" else "OFF", if (keepaliveEnabled) AppleColors.systemGreen else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        val maxCount = maxOf(totalRestarts, keepaliveRestarts, probeOks, probeFailures, 1)
        MetricProgressRow(if (t.zh) "总重启" else "Total restarts", totalRestarts.toString(), totalRestarts.toFloat() / maxCount, AppleColors.systemOrange)
        MetricProgressRow(if (t.zh) "保活重启" else "Keepalive restarts", keepaliveRestarts.toString(), keepaliveRestarts.toFloat() / maxCount, AppleColors.systemRed)
        MetricProgressRow(if (t.zh) "探查成功" else "Probe OK", probeOks.toString(), probeOks.toFloat() / maxCount, AppleColors.systemGreen)
        MetricProgressRow(if (t.zh) "探查失败" else "Probe failed", probeFailures.toString(), probeFailures.toFloat() / maxCount, AppleColors.systemRed)
        Spacer(Modifier.height(6.dp))
        Text(if (t.zh) "探查失败率 ≈ ${lossRate}%  ($probeFailures / $totalProbes)" else "Probe failure rate ≈ ${lossRate}%  ($probeFailures / $totalProbes)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    } else {
        val boreStats = BoreTunnelService.tunnelStats()
        val totalRunningMs = boreStats.optLong("totalRunningMs", 0)
        val totalReconnects = boreStats.optInt("totalReconnects", 0)
        val totalConnections = boreStats.optInt("totalConnections", 0)
        val totalBytes = boreStats.optLong("totalBytesTransferred", 0)
        val totalErrors = boreStats.optInt("totalErrors", 0)
        val state = boreStats.optString("state", "STOPPED")
        val boreUrl = BoreTunnelService.getTunnelUrl(context)
        fun fmtDuration(ms: Long): String {
            val s = ms / 1000
            val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
            return if (h > 0) "${h}h ${m}m ${sec}s" else if (m > 0) "${m}m ${sec}s" else "${sec}s"
        }
        fun fmtBytes(v: Long): String {
            val units = arrayOf("B", "KB", "MB", "GB"); var u = 0; var value = v.toDouble()
            while (value >= 1024 && u < units.size - 1) { value /= 1024; u++ }
            return "%.1f %s".format(value, units[u])
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricPill(if (t.zh) "状态" else "State", state, if (state == "RUNNING") AppleColors.systemGreen else AppleColors.systemOrange)
            MetricPill(if (t.zh) "运行" else "Uptime", fmtDuration(totalRunningMs), MaterialTheme.colorScheme.primary)
            MetricPill(if (t.zh) "错误" else "Errors", totalErrors.toString(), if (totalErrors > 0) AppleColors.systemRed else AppleColors.systemGreen)
        }
        Spacer(Modifier.height(10.dp))
        val maxCount = maxOf(totalReconnects, totalConnections, totalErrors, 1)
        MetricProgressRow(if (t.zh) "重连次数" else "Reconnects", totalReconnects.toString(), totalReconnects.toFloat() / maxCount, AppleColors.systemOrange)
        MetricProgressRow(if (t.zh) "数据连接" else "Connections", totalConnections.toString(), totalConnections.toFloat() / maxCount, MaterialTheme.colorScheme.primary)
        MetricProgressRow(if (t.zh) "错误次数" else "Errors", totalErrors.toString(), totalErrors.toFloat() / maxCount, AppleColors.systemRed)
        Spacer(Modifier.height(6.dp))
        Text(if (t.zh) "总传输: ${fmtBytes(totalBytes)}" else "Total transferred: ${fmtBytes(totalBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        if (boreUrl != null) {
            Spacer(Modifier.height(4.dp))
            Text(if (t.zh) "公网地址: $boreUrl" else "Public URL: $boreUrl", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryActionButton(if (t.zh) "刷新" else "Refresh", { refreshKey++ }, Modifier.weight(1f))
        if (statsType == "cloudflare") {
            SecondaryActionButton(if (t.zh) "重置" else "Reset", {
                activeServer(context)?.tunnel?.resetTunnelStats()
                refreshKey++
                Toast.makeText(context, if (t.zh) "隧道统计已重置" else "Tunnel stats reset", Toast.LENGTH_SHORT).show()
            }, Modifier.weight(1f))
        } else {
            SecondaryActionButton(if (t.zh) "重置" else "Reset", {
                BoreTunnelService.resetStats()
                refreshKey++
                Toast.makeText(context, if (t.zh) "隧道统计已重置" else "Tunnel stats reset", Toast.LENGTH_SHORT).show()
            }, Modifier.weight(1f))
        }
        SecondaryActionButton(if (t.zh) "导出" else "Export", {
            val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            tunnelStatsExportLauncher.launch("tunnel_stats_$ts.json")
        }, Modifier.weight(1f))
    }
}

/** 详情对话框里的一行「标签 / 值」，值可换行（错误信息常是多行）。 */
@Composable
private fun StatDetailRow(label: String, value: String, mono: Boolean = false) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else null,
        )
    }
}
