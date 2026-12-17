package com.soreverse.mcp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.EndpointInfo
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.NetworkInspector
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.StoragePermissionHelper
import com.soreverse.mcp.engine.WorkDirectory
import com.soreverse.mcp.service.McpForegroundService
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun SettingsServiceConfigPage(
    t: UiText,
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var treeUri by remember { mutableStateOf(settings.treeUri) }
    var portText by remember { mutableStateOf(settings.port.toString()) }
    var bindHost by remember { mutableStateOf(settings.bindHost) }
    var authEnabled by remember { mutableStateOf(settings.authEnabled) }
    var accessToken by remember { mutableStateOf(settings.accessToken) }
    var refreshKey by remember { mutableStateOf(0) }
    // 工具广告范围（只影响 tools/list，不影响可调用性）
    var leanNow by remember { mutableStateOf(settings.leanTools) }
    var advCats by remember { mutableStateOf(settings.toolAdvertiseCategories) }
    // 名字白名单（非空时优先于分类）：只在「核心 14 个」这类精确档位里用
    var advNames by remember { mutableStateOf(settings.toolAdvertiseNames) }
    // 白名单编辑草稿：改完点「应用」才生效，避免边输边改设置（每敲一个字符都会让客户端重拉 tools/list）
    var namesDraft by remember { mutableStateOf(settings.toolAdvertiseNames) }
    val selectedCats = remember(advCats) {
        com.soreverse.mcp.mcp.ToolAdvertise.catSet(advCats)
    }
    val selectedNames = remember(advNames) {
        com.soreverse.mcp.mcp.ToolAdvertise.nameSet(advNames)
    }
    val offSet = remember(settings.disabledTools, settings.virtualDisplayEnabled) {
        com.soreverse.mcp.mcp.ToolAdvertise.effectiveDisabled(
            com.soreverse.mcp.mcp.ToolAdvertise.disabledSet(settings.disabledTools),
            settings.virtualDisplayEnabled,
        )
    }
    // 与服务端 tools() 同一份判定（ToolAdvertise）：界面上的数字就是客户端实际收到的条数
    val advertisedCount = remember(selectedCats, selectedNames, leanNow, offSet) {
        com.soreverse.mcp.mcp.ToolAdvertise.count(selectedCats, selectedNames, leanNow, offSet)
    }
    val catalogCount = remember { com.soreverse.mcp.mcp.ToolCatalog.ALL.size }
    // 当前设置对应哪个快捷档位（null = 自定义）
    val activePreset = remember(advCats, advNames) {
        com.soreverse.mcp.mcp.ToolAdvertisePresets.match(advCats, advNames)
    }
    // 每档此刻实际条数：切换前就能看到代价
    val presetCounts = remember(leanNow, offSet) {
        com.soreverse.mcp.mcp.ToolAdvertisePresets.all.associate {
            it.key to com.soreverse.mcp.mcp.ToolAdvertise.countOfPreset(it, leanNow, offSet)
        }
    }
    val unknownNames = remember(selectedNames) {
        com.soreverse.mcp.mcp.ToolAdvertise.unknownNames(selectedNames)
    }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.onFailure { AppLog.w("Unable to persist directory permission: ${it.message}") }
            settings.treeUri = uri
            settings.useDefaultWorkDir = false
            treeUri = uri
            EngineProvider.setWorkDirectory(context, uri)
        }
    }
    val endpoints = remember(settings.port, settings.bindHost, refreshKey) { filteredEndpoints(context, settings, settings.port) }
    val loopback = endpoints.firstOrNull { it.url.contains("127.0.0.1") }?.url ?: "http://127.0.0.1:${settings.port}/mcp"
    val preferred = endpoints.firstOrNull { !it.url.contains("127.0.0.1") && !it.url.contains("[::1]") }?.url ?: loopback
    val publicUrl = activeServer(context)?.tunnel?.status()?.publicUrl?.takeIf { it.isNotBlank() }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var storageGranted by remember { mutableStateOf(StoragePermissionHelper.hasAllFilesAccess(context)) }
    // 当从系统授权页返回时，重新检查权限状态
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                storageGranted = StoragePermissionHelper.hasAllFilesAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SettingsScaffold(
        title = if (t.zh) "服务配置" else "Service Configuration",
        onBack = onBack,
    ) {
        item("content") {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
        GlassGroup(title = if (t.zh) "工作目录" else "Work directory") {
            NavRow(
                title = treeUri?.let(WorkDirectory::displayPath) ?: if (t.zh) "未设置" else "Not set",
                subtitle = if (t.zh) "用于扫描、打开、修改与导出 SO" else "Used to scan, open, edit and export SO files",
                icon = Icons.Default.FolderOpen,
                trailing = if (t.zh) "选择" else "Choose",
                onClick = {
                    // 上游 1.0.20 借鉴: SAF 选择器保护——部分设备(定制 ROM/无 DocumentsUI)会抛 ActivityNotFoundException
                    runCatching { pickTree.launch(null) }.onFailure {
                        Toast.makeText(context, if (t.zh) "系统文件选择器不可用" else "File picker unavailable", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            GroupDivider()
            ToggleRow(
                if (t.zh) "全部文件访问" else "All files access",
                storageGranted,
            ) {
                if (!storageGranted) {
                    StoragePermissionHelper.ensureAllFilesAccess(context) { showStorageDialog = true }
                } else {
                    showRevokeDialog = true
                }
            }
        }
        GlassGroup(title = if (t.zh) "服务端口" else "Service port", footer = portStatusText(portText.toIntOrNull() ?: settings.port, McpForegroundService.isRunning(), t.zh)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(t.port) },
                    singleLine = true,
                    shape = RoundedCornerShape(AppShape.md),
                    modifier = Modifier.weight(1f),
                )
                PrimaryActionButton(if (t.zh) "应用" else "Apply", {
                    val next = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: settings.port
                    if (isPortAvailable(next, McpForegroundService.isRunning() && next == settings.port)) {
                        val wasRunning = McpForegroundService.isRunning()
                        val changed = next != settings.port
                        settings.port = next
                        portText = next.toString()
                        refreshKey++
                        // 改端口只写设置不会重绑 socket：正在跑的服务还在旧端口上监听，
                        // 而页面（和状态文案）已经显示新端口 —— 必须真正重启一次。
                        if (wasRunning && changed) {
                            McpForegroundService.restart(context)
                            Toast.makeText(
                                context,
                                if (t.zh) "端口已改为 $next，正在重启服务" else "Port set to $next, restarting",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        Toast.makeText(context, if (t.zh) "端口不可用" else "Port unavailable", Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
        // 「网页测试」原本是独立一张卡，只有一个「打开测试」按钮 —— 而下面每个地址
        // 都有自己的「测试」按钮，属于同一功能的两个入口。合并成一张「访问入口」卡：
        // 地址列表 + 客户端配置（后者原来是第三张卡）。三张卡变一张。
        GlassGroup(
            title = if (t.zh) "访问入口" else "Endpoints",
            footer = if (t.zh) {
                "点地址复制；「测试」用浏览器打开。下方可选 NPX / UVX / 直连（HTTP）三种客户端配置，只支持 stdio 的宿主可用「导出 stdio 桥脚本」。"
            } else {
                "Tap an address to copy; Test opens it in a browser. Pick NPX, UVX or direct HTTP below; stdio-only hosts can export the bridge script."
            },
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                endpoints.forEach { endpoint ->
                    val display = displayEndpoint(endpoint, t.zh)
                    val copyUrl = if (settings.authEnabled) "${endpoint.url}?token=${settings.accessToken}" else endpoint.url
                    val testUrl = if (settings.authEnabled) "${endpoint.url}?token=${settings.accessToken}" else endpoint.url
                    EndpointCard(
                        label = display.first,
                        note = display.second,
                        url = endpoint.url,
                        zh = t.zh,
                        onCopy = { copy(context, copyUrl, t.copied) },
                        onTest = { openInBrowser(context, testUrl) },
                    )
                }
                if (publicUrl != null) {
                    val tunnelUrl = "$publicUrl/mcp"
                    val tunnelCopy = if (settings.authEnabled) "$tunnelUrl?token=${settings.accessToken}" else tunnelUrl
                    EndpointCard(
                        label = if (t.zh) "公网隧道" else "Public tunnel",
                        note = if (t.zh) "通过 Cloudflare 隧道暴露" else "Exposed via Cloudflare tunnel",
                        url = tunnelUrl,
                        zh = t.zh,
                        onCopy = { copy(context, tunnelCopy, t.copied) },
                        onTest = { openInBrowser(context, tunnelCopy) },
                    )
                }
            }
            GroupDivider()
            var clientMode by remember { mutableStateOf("npx") }
            val clientText = when (clientMode) {
                "uvx" -> clientConfigUvx(preferred, settings)
                "direct" -> clientConfigDirect(preferred, settings)
                else -> clientConfig(preferred, settings)
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolChip("NPX", selected = clientMode == "npx") { clientMode = "npx" }
                        ToolChip("UVX", selected = clientMode == "uvx") { clientMode = "uvx" }
                        ToolChip(if (t.zh) "直连" else "HTTP", selected = clientMode == "direct") { clientMode = "direct" }
                    }
                    IconButton(onClick = { copy(context, clientText, t.copied) }) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = if (t.zh) "复制配置" else "Copy config",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(clientText, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                SecondaryActionButton(if (t.zh) "导出 stdio 桥脚本" else "Export stdio bridge") {
                    val bridgePath = exportStdioBridge(context)
                    if (bridgePath != null) {
                        copy(context, bridgePath, t.copied)
                    } else {
                        Toast.makeText(
                            context,
                            if (t.zh) "导出失败" else "Export failed",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        GlassGroup(title = if (t.zh) "访问控制" else "Access control", footer = if (t.zh) "修改端口、绑定地址或 Token 后需重启服务。" else "Restart the service after changing port, bind address, or token.") {
            // v1.3.7: 原「MCP 访问控制」独立页与本分组完全重复，已合并到此处；保留其「谁能连接」说明
            Text(
                when {
                    !authEnabled && bindHost != "127.0.0.1" -> if (t.zh)
                        "⚠ 访问 Token 未启用：当前局域网内任何设备都能无凭证调用全部工具（含 root / shell）。仅在可信网络使用，或开启上方开关。"
                    else
                        "⚠ Access token is off: any device on this LAN can call all tools without credentials (including root/shell). Use only on trusted networks."
                    settings.tunnelMode != "off" -> if (t.zh) "Cloudflare 隧道已配置：公网访问必须启用 Token。" else "Cloudflare Tunnel configured: public access requires a token."
                    bindHost == "127.0.0.1" -> if (t.zh) "仅本机连接：Token 可选，适合本机客户端或 adb forward。" else "Local only: token is optional for local clients or adb forward."
                    else -> if (t.zh) "局域网连接：强烈建议启用 Token。" else "LAN access: enabling a token is strongly recommended."
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (!authEnabled && bindHost != "127.0.0.1") MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ToggleRow(if (t.zh) "启用访问 Token" else "Require access token", authEnabled) {
                authEnabled = it
                settings.authEnabled = it
            }
            GroupDivider()
            Text(if (t.zh) "绑定地址" else "Bind address", modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
            ChipRow(
                listOf("0.0.0.0" to if (t.zh) "允许局域网" else "LAN", "127.0.0.1" to if (t.zh) "仅本机" else "Local only"),
                bindHost,
            ) {
                bindHost = it
                settings.bindHost = it
                refreshKey++
            }
            GroupDivider()
            OutlinedTextField(
                value = accessToken,
                onValueChange = { accessToken = it; settings.accessToken = it },
                label = { Text(if (t.zh) "访问 Token" else "Access token") },
                supportingText = if (!authEnabled) {
                    { Text(if (t.zh) "未启用 Token 校验，此项当前不生效" else "Token is not enforced while the switch above is off") }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(AppShape.md),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                PrimaryActionButton(if (t.zh) "重新生成" else "Regenerate", { accessToken = settings.resetAccessToken() })
                SecondaryActionButton(if (t.zh) "复制 Token" else "Copy token") { copy(context, accessToken, t.copied) }
            }
            GroupDivider()
            // 重工具租约超期后（native 调用打不断）会出现"可能仍在后台跑"的僵尸任务，
            // 这里给一个显式恢复入口：释放引擎持有的工作区/会话并清掉告警。
            SecondaryActionButton(if (t.zh) "重建引擎（清理僵尸任务）" else "Rebuild engine (clear zombie tasks)") {
                runCatching { com.soreverse.mcp.core.EngineProvider.close(context) }
                com.soreverse.mcp.core.HeavyGate.clearPoisoned()
                android.widget.Toast.makeText(
                    context,
                    if (t.zh) "引擎已重建，重工具可重新调用" else "Engine rebuilt",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        GlassGroup(
            title = if (t.zh) "工具广告范围" else "Advertised tools",
            footer = if (t.zh)
                "只影响 tools/list 里的数量，不删能力：隐藏的工具仍可按名调用，也能用 taffy_tool_find 检索。改动立即生效。"
            else
                "Only affects tools/list. Hidden tools stay callable by name and discoverable via taffy_tool_find. Applies immediately.",
        ) {
            ToggleRow(
                if (t.zh) "精简广告（隐藏通用小工具）" else "Lean ads (hide generic utilities)",
                leanNow,
            ) { on ->
                leanNow = on
                settings.leanTools = on
            }
            GroupDivider()
            Text(
                if (t.zh) "快捷档位（一键切换，仍是同一份分类设置）" else "Presets (one tap; same category setting)",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 14.dp),
            ) {
                com.soreverse.mcp.mcp.ToolAdvertisePresets.all.forEach { p ->
                    ToolChip(
                        label = (if (t.zh) p.zh else p.en) + " · " + (presetCounts[p.key] ?: 0),
                        selected = activePreset == p.key,
                    ) {
                        val cats = com.soreverse.mcp.mcp.ToolAdvertisePresets.toCategories(p.key)
                        val names = com.soreverse.mcp.mcp.ToolAdvertisePresets.toNames(p.key)
                        advCats = cats
                        advNames = names
                        namesDraft = names
                        settings.toolAdvertiseCategories = cats
                        settings.toolAdvertiseNames = names
                    }
                }
            }
            Text(
                if (t.zh) "按分类微调（可多选）" else "Fine tune by category (multi-select)",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 14.dp),
            ) {
                com.soreverse.mcp.mcp.ToolCatalog.categoryDescriptions(t.zh).forEach { (cat, label) ->
                    val on = cat in selectedCats
                    ToolChip(label = label, selected = on) {
                        val next = selectedCats.toMutableSet()
                        if (on) next.remove(cat) else next.add(cat)
                        advCats = next.joinToString(",")
                        settings.toolAdvertiseCategories = advCats
                        // 白名单优先级更高：不撤掉的话「手动改分类」看起来完全没反应
                        if (advNames.isNotBlank()) {
                            advNames = ""
                            namesDraft = ""
                            settings.toolAdvertiseNames = ""
                        }
                    }
                }
            }
            GroupDivider()
            Text(
                if (t.zh) "名字白名单（可选，逗号分隔，优先于分类）" else "Name whitelist (optional, comma separated, beats categories)",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            OutlinedTextField(
                value = namesDraft,
                onValueChange = { namesDraft = it },
                singleLine = true,
                placeholder = { Text("taffy_so_open,taffy_read_disasm", fontSize = AppText.label) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            )
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolChip(if (t.zh) "应用白名单" else "Apply") {
                    val v = namesDraft.trim()
                    advNames = v
                    settings.toolAdvertiseNames = v
                    // 白名单优先于分类：同时清掉分类，避免「看着选了分类其实没生效」
                    if (v.isNotBlank()) {
                        advCats = ""
                        settings.toolAdvertiseCategories = ""
                    }
                }
                ToolChip(if (t.zh) "清空" else "Clear") {
                    namesDraft = ""
                    advNames = ""
                    settings.toolAdvertiseNames = ""
                }
            }
            Text(
                if (t.zh) "当前广告 $advertisedCount / $catalogCount 个工具"
                else "$advertisedCount of $catalogCount tools advertised",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (t.zh) "收窄只影响 tools/list：被隐藏的工具仍可按名字调用，taffy_tool_find 也仍能检索到。"
                else "Narrowing only affects tools/list: hidden tools stay callable by name and findable via taffy_tool_find.",
                modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (unknownNames.isNotEmpty()) {
                Text(
                    (if (t.zh) "白名单里有目录中不存在的工具：" else "Advertise whitelist has unknown tools: ") +
                        unknownNames.joinToString(", "),
                    modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

            }
        }
    }
    if (showStorageDialog) {
        AlertDialog(
            onDismissRequest = { showStorageDialog = false },
            title = { Text(if (t.zh) "需要所有文件访问权限" else "All files access required") },
            text = {
                Text(if (t.zh)
                    "开启后 MCP 工具在隧道开启时可访问 /sdcard 与 /storage/emulated/0。点击「去授权」前往系统设置页授予「所有文件访问」权限。"
                    else
                    "MCP tools can access /sdcard and /storage/emulated/0 when a tunnel is active. Grant \"All files access\" to continue.")
            },
            confirmButton = {
                TextButton({
                    showStorageDialog = false
                    runCatching { context.startActivity(StoragePermissionHelper.allFilesAccessIntent(context)) }
                }) { Text(if (t.zh) "去授权" else "Grant") }
            },
            dismissButton = { TextButton({ showStorageDialog = false }) { Text(if (t.zh) "取消" else "Cancel") } },
        )
    }
    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            title = { Text(if (t.zh) "关闭所有文件访问权限" else "Revoke all files access") },
            text = {
                Text(if (t.zh)
                    "需要前往系统设置页关闭「所有文件访问」权限。注意：关闭后系统会终止本应用进程（Android 系统行为），返回时应用会重新启动。"
                    else
                    "You need to go to system settings to revoke \"All files access\" permission. Note: revoking it force-stops this app (Android system behavior); the app will restart afterwards.")
            },
            confirmButton = {
                TextButton({
                    showRevokeDialog = false
                    runCatching { context.startActivity(StoragePermissionHelper.allFilesAccessIntent(context)) }
                }) { Text(if (t.zh) "去关闭" else "Revoke") }
            },
            dismissButton = { TextButton({ showRevokeDialog = false }) { Text(if (t.zh) "取消" else "Cancel") } },
        )
    }
}

private fun displayEndpoint(endpoint: EndpointInfo, zh: Boolean): Pair<String, String> {
    if (zh) return endpoint.label to endpoint.note
    val label = when (endpoint.label) {
        "本机回环" -> "Loopback"
        "IPv6 地址" -> "IPv6 address"
        "局域网地址" -> "LAN address"
        else -> endpoint.label
    }
    val note = when (endpoint.note) {
        "仅本机/ADB 端口转发可用" -> "Only local device or ADB port forwarding"
        "通常仅同一局域网可访问" -> "Usually reachable only from the same LAN"
        "地址看起来可公网路由，仍取决于运营商/防火墙/客户端网络" -> "Looks publicly routable, still depends on carrier, firewall, and client network"
        else -> endpoint.note
    }
    return label to note
}

internal fun filteredEndpoints(context: Context, settings: SettingsStore, port: Int): List<EndpointInfo> {
    val endpoints = NetworkInspector.endpoints(context, port)
    return if (settings.bindHost == "127.0.0.1") endpoints.filter { it.url.contains("127.0.0.1") } else endpoints
}

private fun clientConfig(url: String, settings: SettingsStore): String {
    val args = JSONArray().put("-y").put("mcp-remote").put(url)
    if (needsAllowHttp(url)) {
        args.put("--allow-http")
    }
    if (settings.authEnabled) {
        args.put("--header").put("Authorization: Bearer ${settings.accessToken}")
    }
    val server = JSONObject()
        .put("command", "npx")
        .put("args", args)
    return prettyJson(JSONObject().put("mcpServers", JSONObject().put("niehe", server)))
}

private fun clientConfigUvx(url: String, settings: SettingsStore): String {
    val args = JSONArray().put("mcp-proxy").put(url)
    if (settings.authEnabled) {
        args.put("--headers").put("Authorization=Bearer ${settings.accessToken}")
    }
    val server = JSONObject()
        .put("command", "uvx")
        .put("args", args)
    return prettyJson(JSONObject().put("mcpServers", JSONObject().put("niehe", server)))
}

private fun clientConfigDirect(url: String, settings: SettingsStore): String {
    val server = JSONObject().put("type", "http").put("url", url)
    if (settings.authEnabled) {
        server.put("headers", JSONObject().put("Authorization", "Bearer ${settings.accessToken}"))
    }
    return prettyJson(JSONObject().put("mcpServers", JSONObject().put("niehe", server)))
}

private fun prettyJson(obj: JSONObject): String = obj.toString(2).replace("\\/", "/")

/**
 * 把内置的 stdio 桥脚本导出到应用外部目录。
 *
 * 为什么桥在电脑侧：Android 应用没有可被外部连接的 stdin/stdout。手机端监听 HTTP，
 * 电脑侧用这个脚本做协议转换，只支持 stdio 的 MCP 宿主（Claude Desktop 等）就能用上塔菲。
 */
private fun exportStdioBridge(context: Context): String? = runCatching {
    val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "mcp-bridge").apply { mkdirs() }
    val out = File(dir, "stdio_bridge.py")
    context.assets.open("mcp/stdio_bridge.py").use { input ->
        out.outputStream().use { input.copyTo(it) }
    }
    out.absolutePath
}.getOrNull()

private fun needsAllowHttp(url: String): Boolean {
    val lower = url.lowercase()
    return lower.startsWith("http://") &&
        !lower.startsWith("http://localhost") &&
        !lower.startsWith("http://127.0.0.1") &&
        !lower.startsWith("http://[::1]")
}

@Composable
private fun EndpointCard(
    label: String,
    note: String,
    url: String,
    zh: Boolean,
    onCopy: () -> Unit,
    onTest: () -> Unit,
) {
    val shape = RoundedCornerShape(AppShape.md)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
    ) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                url,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onTest) {
                    Text(
                        if (zh) "测试" else "Test",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Default.ContentCopy, if (zh) "复制" else "Copy", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        AppLog.w("Failed to open browser: ${e.message}")
        Toast.makeText(context, if (url.isBlank()) "No service URL available" else "Failed to open browser", Toast.LENGTH_SHORT).show()
    }
}
