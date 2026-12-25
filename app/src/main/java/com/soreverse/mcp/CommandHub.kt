package com.soreverse.mcp

import com.soreverse.mcp.core.runCatchingCancellable

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soreverse.mcp.core.EndpointInfo
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.service.McpForegroundService
import kotlinx.coroutines.delay

/**
 * 首页（命令台）。
 *
 * 版式对齐 Exbin / Material 3 的「工具栏 + 分组内容」结构，不再是「一堆彩色圆角卡片」：
 *  1. 顶栏只放标题（Exbin 的 MaterialToolbar 就是纯标题，56dp、TitleMedium）；
 *  2. 主状态用一张卡（surfaceVariant、12dp 圆角、无描边、elevation 0），状态点 + 一行标题
 *     + 一行说明 + 一个实心按钮，右侧不再堆第二个平级按钮；
 *  3. 工作台是 4 列图标网格（图标 40dp 底 + 11sp 标签），比 2 列大卡的信息密度高一倍，
 *     且全部用中性色 —— 8 个入口各配一个色会让整页变成调色板；
 *  4. 服务是卡内 4 行同宽列表（行高 44dp、行间 1dp 分隔线），状态文字用主色/次要色区分，
 *     不再用 2×2 格子（格子里的值经常折行，读起来比列表累）；
 *  5. 底部只有一个主 CTA（primaryContainer），是整页唯一的「大色块」。
 *
 * 字号全部走 [AppText] 档位（11/12/14/16），页边距/分区间距走 [LocalUiMetrics]，
 * 这样设置里的「密度 / 字号」才会真的改变首页，而不是只改别的页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommandHubScreen(
    t: UiText,
    settings: SettingsStore,
    onNavigate: (MainTab, String?) -> Unit,
    onNavigateSettings: (SettingsDest) -> Unit,
    /**
     * 首页「最近」只铺最近 6 条；点击直接从任务恢复（失败会弹窗说清楚）。
     * 长按可复制主文件路径或删除记录 —— 不必为此跳一次任务页。
     */
    recentTasks: List<TaskRecord> = emptyList(),
    /** 正在恢复的任务 id：卡片显示「打开中」并禁用点击，避免连点排队打开多个工作区。 */
    resumingTaskId: String? = null,
    onContinueTask: (String) -> Unit = {},
    onDeleteTask: (String) -> Unit = {},
    /** 长按菜单里切换任务状态：done=true 标记完成，false 重新打开。 */
    onSetTaskDone: (String, Boolean) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val zh = t.zh
    var running by remember { mutableStateOf(McpForegroundService.isRunning()) }
    var treeUri by remember { mutableStateOf(settings.treeUri) }
    // 端点：`NetworkInterface.getNetworkInterfaces()` 是实打实的 syscall + 遍历网卡，
    // 放在 remember 的计算块里就是在组合期（主线程）跑。改成 IO 线程 + 状态，
    // 只在「运行状态 / 端口」变化时重算一次。
    var endpoints by remember { mutableStateOf<List<EndpointInfo>>(emptyList()) }
    LaunchedEffect(running, settings.port) {
        endpoints = if (running) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatchingCancellable { filteredEndpoints(context, settings, settings.port) }.getOrDefault(emptyList())
            }
        } else {
            emptyList()
        }
    }

    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            settings.treeUri = uri
            settings.useDefaultWorkDir = false
            treeUri = uri
            EngineProvider.setWorkDirectory(context, uri)
        }
    }

    val appForeground = rememberAppForeground()
    LaunchedEffect(appForeground) {
        treeUri?.let { EngineProvider.setWorkDirectory(context, it) }
        if (!appForeground) return@LaunchedEffect
        while (true) {
            running = McpForegroundService.isRunning()
            delay(1000)
        }
    }

    val loopbackUrl = (endpoints.firstOrNull { it.url.contains("127.0.0.1") }?.url
        ?: "http://127.0.0.1:${settings.port}/mcp").let {
        if (settings.authEnabled && settings.accessToken.isNotBlank()) "$it?token=${settings.accessToken}" else it
    }

    fun toggle() {
        if (running) {
            McpForegroundService.stop(context)
            running = false
        } else {
            runCatching { McpForegroundService.start(context) }
                .onSuccess { Toast.makeText(context, if (zh) "服务启动中…" else "Starting…", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, if (zh) "启动失败" else "Failed to start", Toast.LENGTH_LONG).show() }
        }
    }

    val sats = remember(zh) { workbenchTiles(zh) }
    // 工作目录只显示末段名字，完整路径在设置里看
    val dirName = remember(treeUri) {
        val u = treeUri
        if (u == null) (if (zh) "点按选择工作目录" else "Tap to pick a folder")
        else runCatching { u.lastPathSegment }
            .getOrNull()
            ?.substringAfterLast(':')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: (if (zh) "已设置" else "set")
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 顶栏统一走 ScreenHeader（TopAppBar 56dp + titleMedium）：原来是本文件自绘的一份，
        // 和任务页/对话页各写一套，字号与副标题位置都对不齐。引擎状态压成一行副标题，
        // 首屏不再被一张大卡占掉 110dp。
        ScreenHeader(
            title = if (zh) "塔菲逆核" else "Taffy",
            subtitle = if (running) {
                (if (zh) "MCP 运行中 · 127.0.0.1:" else "MCP running · 127.0.0.1:") + settings.port
            } else {
                if (zh) "MCP 未启动 · AI 客户端暂时连不上" else "MCP stopped"
            },
            trailing = {
                // 设置是「全局目的地」而不是功能入口，放顶栏比塞进工具宫格更符合直觉
                androidx.compose.material3.IconButton(onClick = { onNavigate(MainTab.Settings, null) }) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = if (zh) "设置" else "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            },
        )

        val m = LocalUiMetrics.current
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = m.pagePad),
        ) {
            Spacer(Modifier.height(4.dp))

            // 首屏第一眼是「要做什么」，不是「引擎状态如何」：
            // 原来分析/AI 两个入口在页面最底部，要滑过一张大卡 + 8 个宫格 + 服务卡才看得到。
            HomeActions(
                zh = zh,
                onAnalyze = { onNavigate(MainTab.Tools, null) },
                onChat = { onNavigate(MainTab.Chat, null) },
            )

            // 后台虚拟屏脚本：有任务在跑才显示，点进去看进度/停止（零特权成本）
            BackgroundJobCard(
                zh = zh,
                onOpen = { onNavigateSettings(SettingsDest.VirtualDisplay) },
            )

            SectionTitle(if (zh) "引擎" else "Engine")
            EngineCard(
                running = running,
                loopbackUrl = loopbackUrl,
                lanUrl = endpoints.firstOrNull { !it.url.contains("127.0.0.1") }?.url,
                dirName = dirName,
                onToggle = { toggle() },
                onCopy = { text ->
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(
                        context,
                        if (zh) "已复制，填到 AI 客户端 MCP 地址" else "Copied",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onPickDir = {
                    try {
                        pickTree.launch(null)
                    } catch (e: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, if (zh) "没有可用的文件选择器" else "No file picker", Toast.LENGTH_LONG).show()
                    }
                },
                zh = zh,
            )

            // 「最近」只在有记录时出现：空态不该占据首屏视线，任务页里有完整空态引导。
            if (recentTasks.isNotEmpty()) {
                SectionTitle(
                    text = if (zh) "最近" else "Recent",
                    action = if (zh) "全部任务" else "All tasks",
                    onAction = { onNavigate(MainTab.Tasks, null) },
                )
                RecentStrip(
                    tasks = recentTasks,
                    zh = zh,
                    busyTaskId = resumingTaskId,
                    onContinue = onContinueTask,
                    onDelete = onDeleteTask,
                    onToggleStatus = { task -> onSetTaskDone(task.id, task.status == "active") },
                )
            }

            SectionTitle(
                text = if (zh) "工具" else "Tools",
                action = if (zh) "全部工具" else "All tools",
                onAction = { onNavigate(MainTab.Home, null) },
            )
            WorkbenchGrid(items = sats, onNavigate = onNavigate)

            SectionTitle(if (zh) "服务" else "Services")
            ServiceCard(zh = zh, settings = settings, onNavigateSettings = onNavigateSettings)
            Spacer(Modifier.height(m.sectionGap))
        }
    }
}

// ══════════════════════════ 主状态卡 ══════════════════════════

@Composable
private fun EngineCard(
    running: Boolean,
    loopbackUrl: String,
    lanUrl: String?,
    dirName: String,
    onToggle: () -> Unit,
    onCopy: (String) -> Unit,
    onPickDir: () -> Unit,
    zh: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    // 运行中整张卡切成强调色的"软底 + 描边"：不只是按钮变，卡片本身也跟着换色
    val pal = LocalAccentPalette.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppShape.lg),
        colors = CardDefaults.cardColors(containerColor = if (running) pal.soft else cs.surfaceVariant),
        border = BorderStroke(1.dp, if (running) pal.line else cs.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (running) cs.primary else cs.outline),
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (running) (if (zh) "MCP 引擎运行中" else "Engine running")
                        else (if (zh) "MCP 引擎已停止" else "Engine stopped"),
                        fontSize = AppText.bodyStrong,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (running) (if (zh) "AI 客户端现在可以连接" else "Clients can connect now")
                        else (if (zh) "启动后 AI 客户端才能调用工具" else "Start so clients can call tools"),
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Button(
                    onClick = onToggle,
                    shape = RoundedCornerShape(AppShape.sm),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        if (running) (if (zh) "停止" else "Stop") else (if (zh) "启动" else "Start"),
                        fontSize = AppText.body,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = cs.outlineVariant)
            Spacer(Modifier.height(4.dp))

            // 端点（运行中）与工作目录（常驻）是**两条互不相关的信息**，不能做成 if/else：
            // 引擎一般是常开的，做成互斥就等于「运行中既看不到目录、也没有换目录的入口」，
            // 想换目录必须先停服务（会断掉已经连上的 AI 客户端）。
            if (running) {
                InfoRow(
                    icon = Icons.Filled.ContentCopy,
                    text = loopbackUrl,
                    monospace = true,
                    trailingChevron = false,
                    onClick = { onCopy(loopbackUrl) },
                )
                // 手机开着服务、AI 客户端在电脑上时，127.0.0.1 是连不上的 —— 局域网地址必须露出来
                if (lanUrl != null && lanUrl != loopbackUrl) {
                    InfoRow(
                        icon = Icons.Filled.ContentCopy,
                        text = lanUrl,
                        monospace = true,
                        trailingChevron = false,
                        onClick = { onCopy(lanUrl) },
                    )
                }
            }
            InfoRow(
                icon = Icons.Filled.FolderOpen,
                text = dirName,
                monospace = false,
                trailingChevron = true,
                onClick = onPickDir,
            )
        }
    }
}

/**
 * 卡内信息条。高度固定 40dp、水平内边距 4dp（卡片已给 16dp），点按整行生效。
 */
@Composable
private fun InfoRow(
    icon: ImageVector,
    text: String,
    monospace: Boolean,
    trailingChevron: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(AppShape.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(17.dp))
        Spacer(Modifier.size(10.dp))
        Text(
            text,
            modifier = Modifier.weight(1f),
            fontSize = AppText.body,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            if (trailingChevron) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.ContentCopy,
            contentDescription = null,
            tint = cs.outline,
            modifier = Modifier.size(16.dp),
        )
    }
}

// ══════════════════════════ 分区标题 ══════════════════════════

/**
 * 分组标题：11sp、字重 Medium、onSurfaceVariant、字距 0.8sp。
 * 用主色写分组标题是 iOS「彩色小节」的做法，一页里出现三次就变调色板 —— Exbin 的
 * 分组标题一律是中性次要色，只有右侧动作是主色。
 */
@Composable
private fun SectionTitle(
    text: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 0.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            modifier = Modifier.weight(1f),
            fontSize = AppText.label,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
            color = cs.onSurfaceVariant,
        )
        if (action != null && onAction != null) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(AppShape.sm))
                    .clickable { onAction() }
                    .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(action, fontSize = AppText.label, color = cs.primary)
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

// ══════════════════════════ 工作台 4 列网格 ══════════════════════════

/**
 * 2 列入口卡：图标底 32dp（10dp 圆角）+ 主文案 + 一行说明。
 *
 * 图标底取强调色派生的六色循环（主 / 互补 / 三角 120°·240° / 邻近 / 冷灰），
 * 卡片底保持中性 —— 只有图标这一小块带色，既统一又能看出当前主题色。
 */
@Composable
private fun WorkbenchGrid(items: List<Satellite>, onNavigate: (MainTab, String?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    // 图标底用强调色派生的六色（主色 / 互补 / 三角 / 邻近 / 冷灰）循环：
    // 卡片底仍保持中性，只有图标这一小块带色 —— 既不花，又一眼看出主题是粉还是青。
    val pal = LocalAccentPalette.current
    val darkBg = cs.background.luminance() < 0.5f
    var colorIndex = 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 4 列图标宫格：2 列大卡每个 tile 有 32dp 图标 + 两行说明，8 个入口要吃掉 300dp 以上，
        // 首页一半的高度都给了入口列表。宫格化后同样是 8 个入口，高度降到约 2×76dp。
        items.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { sat ->
                    val tint = pal.chart[colorIndex % pal.chart.size]
                    colorIndex++
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(AppShape.md))
                            .background(cs.surfaceVariant)
                            .border(1.dp, cs.outlineVariant, RoundedCornerShape(AppShape.md))
                            .clickable { onNavigate(sat.tab, sat.toolCategory) }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(AppShape.sm))
                                .background(tint.copy(alpha = if (darkBg) 0.22f else 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                sat.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            sat.label,
                            fontSize = AppText.label,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                // 补齐空格：最后一行不足 4 个时不能让剩下的 tile 被 weight 拉宽
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ══════════════════════════ 服务列表 ══════════════════════════

private data class ServiceCell(
    val name: String,
    val value: String,
    val highlight: Boolean,
    val onClick: () -> Unit,
)

/**
 * 服务状态卡：卡内 4 行同宽列表。旧版是 2×2 格子，格子宽度一半、值经常折行成两行，
 * 而且每格还要塞状态点 + 箭头，读起来比列表累。
 */
@Composable
private fun ServiceCard(
    zh: Boolean,
    settings: SettingsStore,
    onNavigateSettings: (SettingsDest) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val dirConfigured = settings.treeUri != null || settings.useDefaultWorkDir
    var bridgeOnline by remember { mutableStateOf(activeBridge(context).state().online) }
    val bridgeConfigured = settings.apkMcpConfigs.isNotEmpty() || settings.apkMcpUrl.isNotBlank()
    var tunnelStatus by remember { mutableStateOf(activeServer(context)?.tunnel?.status()) }
    var boreRunning by remember { mutableStateOf(com.soreverse.mcp.core.BoreTunnelService.isRunning(context)) }
    var boreConnecting by remember { mutableStateOf(com.soreverse.mcp.core.BoreTunnelService.isConnecting(context)) }
    val appForeground = rememberAppForeground()
    LaunchedEffect(appForeground) {
        if (!appForeground) return@LaunchedEffect
        while (true) {
            bridgeOnline = activeBridge(context).state().online
            tunnelStatus = activeServer(context)?.tunnel?.status()
            boreRunning = com.soreverse.mcp.core.BoreTunnelService.isRunning(context)
            boreConnecting = com.soreverse.mcp.core.BoreTunnelService.isConnecting(context)
            delay(2000)
        }
    }
    val keepAliveReady = settings.wakeLockEnabled && settings.floatingEnabled &&
        settings.tunnelKeepAlive && settings.bootAutoStart
    val cfRunning = tunnelStatus?.state == com.soreverse.mcp.core.CloudflareTunnelManager.State.RUNNING
    val cfStarting = tunnelStatus?.state == com.soreverse.mcp.core.CloudflareTunnelManager.State.STARTING
    val anyTunnelRunning = cfRunning || boreRunning
    val anyTunnelStarting = (cfStarting || boreConnecting) && !anyTunnelRunning
    val tunnelValue = when {
        cfRunning -> if (zh) "Cloudflare 运行中" else "CF running"
        boreRunning -> if (zh) "Bore 运行中" else "Bore running"
        cfStarting || boreConnecting -> if (zh) "连接中…" else "connecting…"
        else -> if (zh) "未开启" else "off"
    }

    val cells = listOf(
        ServiceCell(
            name = if (zh) "隧道" else "Tunnel",
            value = tunnelValue,
            highlight = anyTunnelRunning || anyTunnelStarting,
            onClick = { onNavigateSettings(SettingsDest.Tunnel) },
        ),
        ServiceCell(
            name = if (zh) "工作目录" else "Work dir",
            value = if (dirConfigured) (if (zh) "已设置" else "set") else (if (zh) "未设置" else "none"),
            highlight = dirConfigured,
            onClick = { onNavigateSettings(SettingsDest.ServiceConfig) },
        ),
        ServiceCell(
            name = if (zh) "APK 桥接" else "APK bridge",
            value = if (bridgeOnline) (if (zh) "已连接" else "linked")
            else if (bridgeConfigured) (if (zh) "离线" else "offline") else (if (zh) "未配置" else "none"),
            highlight = bridgeOnline,
            onClick = { onNavigateSettings(SettingsDest.ApkBridge) },
        ),
        ServiceCell(
            name = if (zh) "后台保活" else "Keep-alive",
            value = if (keepAliveReady) (if (zh) "就绪" else "ready") else (if (zh) "未就绪" else "off"),
            highlight = keepAliveReady,
            onClick = { onNavigateSettings(SettingsDest.KeepAlive) },
        ),
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppShape.md),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            cells.forEachIndexed { index, cell ->
                if (index > 0) {
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = cs.outlineVariant)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clickable { cell.onClick() }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (cell.highlight) cs.primary else cs.outline),
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        cell.name,
                        modifier = Modifier.weight(1f),
                        fontSize = AppText.bodyStrong,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        cell.value,
                        fontSize = AppText.label,
                        color = if (cell.highlight) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = cs.outline,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

// ══════════════════════════ 主 CTA ══════════════════════════

// ══════════════════════════ 数据 ══════════════════════════

private data class Satellite(
    val icon: ImageVector,
    val label: String,
    /** 一句人话说明这个入口是干什么的 —— 4 列小宫格时代只有一个词，点进去才知道是什么。 */
    val desc: String,
    val tab: MainTab,
    val toolCategory: String? = null,
)

/**
 * 工具入口。
 *
 * 版式来回过一次，结论要写清楚：**主次靠首屏分区解决，不能靠把每个入口做大**。
 * 曾经从 4 列小宫格改成 2 列大卡（想让每个入口更有分量），代价是 8 个入口吃掉 300dp 以上，
 * 首页一半高度都给了入口列表，「分析文件 / AI 对话」被挤到最底部。
 * 现在主操作上移到首屏最上方做成两张操作卡，工具宫格退回 4 列（只留图标 + 一个词）——
 * 密度优先，[Satellite.desc] 仍保留，作为图标的无障碍描述与后续工具页的说明来源。
 * 「设置」不在这里：它是全局目的地，顶栏已经有入口。
 */
private fun workbenchTiles(zh: Boolean): List<Satellite> = listOf(
    Satellite(
        Icons.Default.Memory,
        if (zh) "SO 分析" else "SO analysis",
        if (zh) "结构 / 符号 / 反汇编 / 交叉引用" else "Sections, symbols, disasm, xrefs",
        MainTab.Tools, null,
    ),
    Satellite(
        Icons.Default.Code,
        if (zh) "伪代码" else "Decompile",
        if (zh) "把函数还原成可读的 C 代码" else "Lift functions back to C",
        MainTab.Home, "decompile",
    ),
    Satellite(
        Icons.Default.LockOpen,
        if (zh) "脱壳" else "Unpack",
        if (zh) "找加固特征，内存 dump 后重建" else "Detect hardening, dump and rebuild",
        MainTab.Home, "unpack",
    ),
    // categoryMap 里的键是 emulate（不是 unidbg）；写错会被当成「全部工具」，静默打开上百个工具
    Satellite(
        Icons.Default.FlashOn,
        if (zh) "模拟执行" else "Emulate",
        if (zh) "Unidbg 跑 JNI，看真实返回值" else "Run JNI under Unidbg",
        MainTab.Home, "emulate",
    ),
    Satellite(
        Icons.Default.Inventory2,
        if (zh) "回编" else "Rebuild",
        if (zh) "改写后重新打包并签名" else "Repack and sign after edits",
        MainTab.Home, "rebuild",
    ),
    Satellite(
        Icons.Default.RssFeed,
        if (zh) "全部工具" else "All tools",
        if (zh) "按分类浏览全部 MCP 工具" else "Browse every MCP tool",
        MainTab.Home, null,
    ),
)

// ══════════════════════════ 首屏：主操作 / 最近 ══════════════════════════

/**
 * 首屏主操作：两张并排的操作卡。
 *
 * 一张页面只能有一个主色块 —— 分析是主任务，用 primaryContainer 软底；
 * AI 对话是高频但次要的入口，用中性底 + tertiary 图标，避免两块强色互抢。
 */
@Composable
private fun HomeActions(zh: Boolean, onAnalyze: () -> Unit, onChat: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionTile(
            icon = Icons.Filled.FolderOpen,
            title = if (zh) "分析文件" else "Analyze",
            subtitle = if (zh) "APK / SO / DEX" else "APK / SO / DEX",
            container = cs.primaryContainer,
            content = cs.onPrimaryContainer,
            accent = cs.onPrimaryContainer,
            onClick = onAnalyze,
            modifier = Modifier.weight(1f),
        )
        ActionTile(
            icon = Icons.Filled.AutoAwesome,
            title = if (zh) "AI 对话" else "AI chat",
            subtitle = if (zh) "直接提问，不依赖服务" else "Chat, no service needed",
            container = cs.surfaceVariant,
            content = cs.onSurface,
            accent = cs.tertiary,
            onClick = onChat,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 操作卡：图标在上、两行文字在下，整卡点按。高度固定 92dp，两张卡并排时高度天然对齐。 */
@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    container: Color,
    content: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .height(92.dp)
            .clip(RoundedCornerShape(AppShape.md))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                fontSize = AppText.bodyStrong,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = AppText.label,
                color = content.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 「最近」横滑卡片：**点击直接继续**（重新打开主文件、重建共享工作区），长按给「复制路径 / 删除记录」。
 *
 * 恢复失败（文件被移走 / URI 授权过期）时首页只弹一句可读原因并引导去任务页，
 * 那页有完整的「重新选文件」入口 —— 首页不复制半截交互。
 */
@Composable
private fun RecentStrip(
    tasks: List<TaskRecord>,
    zh: Boolean,
    busyTaskId: String?,
    onContinue: (String) -> Unit,
    onDelete: (String) -> Unit,
    onToggleStatus: (TaskRecord) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // 长按菜单：复制路径 / 删除记录。首页不为此另开详情页，两个动作就够用。
    var menuFor by remember { mutableStateOf<String?>(null) }
    // 只铺最近 6 条：任务多起来后把全部卡片都组合进横向 Row，首屏会变成很长的滚动条，
    // 而「全部任务」就在右上角，剩下的记录去任务页看更合适。
    // 按 updatedAt 排序后再截断：标记完成/重新打开都会刷新 updatedAt，
    // 但 tasks 列表本身不重排，直接 take(6) 会出现「最近」里排的不是最近的
    val shown = tasks.sortedByDescending { it.updatedAt }.take(6)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        shown.forEach { task ->
            val icon = when (task.kind) {
                "apk" -> Icons.Filled.Inventory2
                "so" -> Icons.Filled.Memory
                WorkspaceState.KIND_VDISPLAY -> Icons.Filled.PlayArrow
                else -> Icons.Filled.FolderOpen
            }
            Box {
                Column(
                    Modifier
                        .width(168.dp)
                        .clip(RoundedCornerShape(AppShape.md))
                        .background(cs.surfaceVariant)
                        .combinedClickable(
                            enabled = busyTaskId == null,
                            onClick = { onContinue(task.id) },
                            onLongClick = { menuFor = task.id },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(
                            if (busyTaskId == task.id) (if (zh) "打开中…" else "opening…")
                            else if (task.status == "active") (if (zh) "进行中" else "active") else (if (zh) "已完成" else "done"),
                            fontSize = AppText.label,
                            color = if (busyTaskId == task.id) cs.primary else if (task.status == "active") cs.primary else cs.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        task.title.ifBlank { task.mainName },
                        fontSize = AppText.body,
                        fontWeight = FontWeight.Medium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    // 「上次看到哪个视图 · 多久前」：继续任务时心里有数
                    val lastView = analysisNavItems.firstOrNull { it.key == task.lastView }
                        ?.let { if (zh) it.short else it.en }
                    Text(
                        listOfNotNull(lastView, agoText(task.updatedAt, zh).ifBlank { null }).joinToString(" · "),
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DropdownMenu(
                    expanded = menuFor == task.id,
                    onDismissRequest = { menuFor = null },
                ) {
                    DropdownMenuItem(
                        text = { Text(if (zh) "复制主文件路径" else "Copy file path", fontSize = AppText.body) },
                        onClick = {
                            menuFor = null
                            if (task.mainPath.isBlank()) {
                                Toast.makeText(
                                    context,
                                    if (zh) "该任务没有记录路径" else "No path recorded",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                clipboard.setText(AnnotatedString(task.mainPath))
                                Toast.makeText(context, if (zh) "已复制路径" else "Path copied", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (task.status == "active") (if (zh) "标记完成" else "Mark done")
                                else (if (zh) "重新打开" else "Reopen"),
                                fontSize = AppText.body,
                            )
                        },
                        onClick = {
                            menuFor = null
                            onToggleStatus(task)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (zh) "删除任务记录" else "Delete record",
                                fontSize = AppText.body,
                                color = cs.error,
                            )
                        },
                        onClick = {
                            menuFor = null
                            onDelete(task.id)
                            Toast.makeText(context, if (zh) "已删除记录" else "Record deleted", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    }
}

/** 相对时间：首页只需要「刚刚 / N 分钟前 / N 小时前 / N 天前」。 */
private fun agoText(ms: Long, zh: Boolean): String {
    if (ms <= 0L) return ""
    val minutes = ((System.currentTimeMillis() - ms).coerceAtLeast(0L)) / 60_000L
    return when {
        minutes < 1L -> if (zh) "刚刚" else "now"
        minutes < 60L -> if (zh) "$minutes 分钟前" else "${minutes}m ago"
        minutes < 60L * 24 -> if (zh) "${minutes / 60} 小时前" else "${minutes / 60}h ago"
        else -> if (zh) "${minutes / (60 * 24)} 天前" else "${minutes / (60 * 24)}d ago"
    }
}
