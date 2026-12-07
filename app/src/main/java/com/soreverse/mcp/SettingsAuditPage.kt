package com.soreverse.mcp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.mcp.ToolCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsAuditPage(
    t: UiText,
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    var autoSnapshotBeforeEdit by remember { mutableStateOf(settings.autoSnapshotBeforeEdit) }
    var auditLogEnabled by remember { mutableStateOf(settings.auditLogEnabled) }
    var auditPersist by remember { mutableStateOf(settings.auditPersist) }
    var toolStatsPersist by remember { mutableStateOf(settings.toolStatsPersist) }
    var maxConcurrentTools by remember { mutableStateOf(settings.maxConcurrentTools.toString()) }
    var maxSnapshots by remember { mutableStateOf(settings.maxSnapshots.toString()) }
    var maxCompareRanges by remember { mutableStateOf(settings.maxCompareRanges.toString()) }
    var maxAudits by remember { mutableStateOf(settings.maxAudits.toString()) }
    var logMaxLines by remember { mutableStateOf(settings.logMaxLines.toString()) }
    var collectToolStats by remember { mutableStateOf(settings.collectToolStats) }
    var requestTimeoutMs by remember { mutableStateOf(settings.requestTimeoutMs.toString()) }
    var emulationEnabled by remember { mutableStateOf(settings.emulationEnabled) }
    var toolResultMaxChars by remember { mutableStateOf(settings.toolResultMaxChars.toString()) }
    var toolCallRateLimitPerMin by remember { mutableStateOf(settings.toolCallRateLimitPerMin.toString()) }
    var disabledTools by remember { mutableStateOf(settings.disabledTools) }
    var blockDestructiveTools by remember { mutableStateOf(settings.blockDestructiveTools) }
    SettingsScaffold(
        title = if (t.zh) "编辑校验与审计" else "Edit & audit",
        onBack = onBack,
    ) {
        item("content") {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
        GlassGroup {
            ToggleRow(if (t.zh) "编辑前自动快照" else "Auto-snapshot before edit", autoSnapshotBeforeEdit) { autoSnapshotBeforeEdit = it; settings.autoSnapshotBeforeEdit = it }
            GroupDivider()
            ToggleRow(if (t.zh) "启用审计日志" else "Enable audit log", auditLogEnabled) { auditLogEnabled = it; settings.auditLogEnabled = it }
            GroupDivider()
            ToggleRow(if (t.zh) "审计持久化到磁盘" else "Persist audit to disk", auditPersist) { auditPersist = it; settings.auditPersist = it }
            GroupDivider()
            ToggleRow(if (t.zh) "收集工具调用统计" else "Collect tool stats", collectToolStats) { collectToolStats = it; settings.collectToolStats = it }
            GroupDivider()
            ToggleRow(if (t.zh) "持久化工具统计" else "Persist tool stats", toolStatsPersist) {
                toolStatsPersist = it
                settings.toolStatsPersist = it
                com.soreverse.mcp.core.ToolStats.setPersistEnabled(it)
            }
            GroupDivider()
            ToggleRow(if (t.zh) "启用模拟执行 (Unidbg)" else "Enable emulation (Unidbg)", emulationEnabled) { emulationEnabled = it; settings.emulationEnabled = it }
            Text(
                if (t.zh) "启用模拟后允许 taffy_emulate_call / taffy_emulate_dump 验证补丁语义。" else "Emulation enables taffy_emulate_call / taffy_emulate_dump for patch validation.",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GlassGroup {
            NumberSettingRow(if (t.zh) "重型工具并发上限" else "Heavy tool concurrency cap", maxConcurrentTools, { maxConcurrentTools = it }, { settings.maxConcurrentTools = it }, if (t.zh) "个" else "tasks")
            GroupDivider()
            NumberSettingRow(if (t.zh) "最大快照数" else "Max snapshots", maxSnapshots, { maxSnapshots = it }, { settings.maxSnapshots = it }, if (t.zh) "个" else "items")
            GroupDivider()
            NumberSettingRow(if (t.zh) "最大审计文件数" else "Max audit files", maxAudits, { maxAudits = it }, { settings.maxAudits = it }, if (t.zh) "个" else "files")
            GroupDivider()
            NumberSettingRow(if (t.zh) "diff 最大范围数" else "Max diff ranges", maxCompareRanges, { maxCompareRanges = it }, { settings.maxCompareRanges = it }, if (t.zh) "段" else "ranges")
            GroupDivider()
            NumberSettingRow(if (t.zh) "日志显示上限" else "Max log lines", logMaxLines, { logMaxLines = it }, { settings.logMaxLines = it }, if (t.zh) "行" else "lines")
            GroupDivider()
            NumberSettingRow(if (t.zh) "请求超时" else "Request timeout", requestTimeoutMs, { requestTimeoutMs = it }, { settings.requestTimeoutMs = it }, "ms")
            GroupDivider()
            NumberSettingRow(if (t.zh) "工具结果上限" else "Tool result limit", toolResultMaxChars, { toolResultMaxChars = it }, { settings.toolResultMaxChars = it }, if (t.zh) "字符" else "chars")
            GroupDivider()
            NumberSettingRow(if (t.zh) "工具调用频率限制" else "Tool call rate limit", toolCallRateLimitPerMin, { toolCallRateLimitPerMin = it }, { settings.toolCallRateLimitPerMin = it }, if (t.zh) "次/分" else "/min")
        }
        GlassGroup {
            Text(if (t.zh) "禁用工具" else "Disabled tools", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            ) {
                OutlinedTextField(
                    value = disabledTools,
                    onValueChange = { disabledTools = it; settings.disabledTools = it },
                    label = { Text(if (t.zh) "禁用工具(逗号分隔)" else "Disabled tools (comma-separated)") },
                    placeholder = { Text(if (t.zh) "从下拉列表选择或直接输入" else "Select from dropdown or type directly") },
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    shape = RoundedCornerShape(AppShape.md),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    ),
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    val disabledSet = disabledTools.split(',').map(String::trim).filter(String::isNotBlank).toMutableSet()
                    ToolCatalog.names.forEach { name ->
                        val selected = name in disabledSet
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = selected, onCheckedChange = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(name)
                                }
                            },
                            onClick = {
                                val next = disabledSet.toMutableSet().apply { if (!add(name)) remove(name) }
                                disabledTools = next.sorted().joinToString(",")
                                settings.disabledTools = disabledTools
                            },
                        )
                    }
                }
            }
            // 已禁用的工具直接列出来（原来只能从输入框里看逗号串，勾了什么全靠记）。
            val disabledList = remember(disabledTools) {
                disabledTools.split(',').map(String::trim).filter(String::isNotBlank)
            }
            var pickerOpen by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (disabledList.isEmpty()) (if (t.zh) "未禁用任何工具" else "No tools disabled")
                    else (if (t.zh) "已禁用 ${disabledList.size} 个：${disabledList.joinToString(", ")}"
                    else "${disabledList.size} disabled: ${disabledList.joinToString(", ")}"),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = { pickerOpen = true },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) { Text(if (t.zh) "管理…" else "Manage…", fontSize = AppText.label) }
            }
            if (disabledList.isNotEmpty()) {
                TextButton(
                    onClick = { disabledTools = ""; settings.disabledTools = "" },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                ) { Text(if (t.zh) "全部恢复" else "Re-enable all", fontSize = AppText.label) }
            }
            if (pickerOpen) {
                DisabledToolsDialog(
                    current = disabledList.toSet(),
                    zh = t.zh,
                    onDismiss = { pickerOpen = false },
                    onApply = { picked ->
                        disabledTools = picked.sorted().joinToString(",")
                        settings.disabledTools = disabledTools
                    },
                )
            }
            Text(if (t.zh) "从下拉菜单勾选或直接输入工具名称，逗号分隔。" else "Check tools in the dropdown or type names directly, comma-separated.", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassGroup {
            ToggleRow(if (t.zh) "拦截破坏性工具（写/删/签名等）" else "Block destructive tools (write/delete/sign)", blockDestructiveTools) {
                blockDestructiveTools = it; settings.blockDestructiveTools = it
            }
            GroupDivider()
            val destructive = remember { com.soreverse.mcp.mcp.ToolSafety.destructiveToolNames() }
            Text(
                if (t.zh) "开启后，被判定为破坏性的 ${destructive.size} 个工具会被拒绝。默认关闭——不影响原有工作流。"
                else "When on, ${destructive.size} tools classed as destructive are rejected. Off by default.",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (destructive.isNotEmpty()) {
                Text(
                    destructive.joinToString(", "),
                    modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

            }
        }
    }
}

/**
 * 禁用工具的选择器：带搜索的多选列表。
 *
 * 之前只有「下拉菜单」一种入口——两百多个工具在一个长菜单里往下翻，找 `taffy_so_edit_hex`
 * 这种名字很费劲；而且菜单里的勾选不显示总数，用户不知道自己到底禁了几个。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisabledToolsDialog(
    current: Set<String>,
    zh: Boolean,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(current) }
    val all = remember { ToolCatalog.names }
    val shown = remember(query, all) {
        val q = query.trim()
        if (q.isEmpty()) all.take(240) else all.filter { it.contains(q, ignoreCase = true) }.take(240)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (zh) "禁用工具" else "Disable tools", fontSize = AppText.title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(if (zh) "搜索工具名" else "Search tool names", fontSize = AppText.label) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AppShape.sm),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (zh) "已选 ${picked.size} 个 · 共 ${all.size} 个工具" else "${picked.size} selected of ${all.size}",
                    fontSize = AppText.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shown.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (zh) "没有匹配的工具名" else "No matching tool",
                        fontSize = AppText.body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(shown, key = { it }) { name ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        picked = if (name in picked) picked - name else picked + name
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = name in picked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    name,
                                    fontSize = AppText.body,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onApply(picked); onDismiss() }) { Text(if (zh) "确定" else "OK") }
        },
        dismissButton = { TextButton(onDismiss) { Text(if (zh) "取消" else "Cancel") } },
    )
}
