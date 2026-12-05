package com.soreverse.mcp

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
                runCatching { filteredEndpoints(context, settings, settings.port) }.getOrDefault(emptyList())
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
        TopAppBar(
            // 外层 MainActivity 的 Scaffold 已给过状态栏 padding，这里再叠一次会多出一截空白
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = {
                Text(
                    if (zh) "塔菲逆核" else "Taffy",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                // 设置是「全局目的地」而不是功能入口，放顶栏比塞进 8 格网格更符合直觉
                androidx.compose.material3.IconButton(onClick = { onNavigate(MainTab.Settings, null) }) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = if (zh) "设置" else "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.size(4.dp))
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        )

        val m = LocalUiMetrics.current
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = m.pagePad),
        ) {
            Spacer(Modifier.height(4.dp))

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

            SectionTitle(
                text = if (zh) "工作台" else "Workbench",
                action = if (zh) "全部工具" else "All tools",
                onAction = { onNavigate(MainTab.Home, null) },
            )
            WorkbenchGrid(items = sats, onNavigate = onNavigate)

            SectionTitle(if (zh) "服务" else "Services")
            ServiceCard(zh = zh, settings = settings, onNavigateSettings = onNavigateSettings)

            Spacer(Modifier.height(m.sectionGap))
            ChatCta(zh = zh) { onNavigate(MainTab.Chat, null) }
            Spacer(Modifier.height(8.dp))
            AnalyzeCta(zh = zh) { onNavigate(MainTab.Tools, null) }
            Spacer(Modifier.height(28.dp))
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
        items.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { sat ->
                    val tint = pal.chart[colorIndex % pal.chart.size]
                    colorIndex++
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(AppShape.md))
                            .background(cs.surfaceVariant)
                            .border(1.dp, cs.outlineVariant, RoundedCornerShape(AppShape.md))
                            .clickable { onNavigate(sat.tab, sat.toolCategory) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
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
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                sat.label,
                                fontSize = AppText.bodyStrong,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                sat.desc,
                                fontSize = AppText.label,
                                lineHeight = 14.sp,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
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

/** 整页唯一的大色块：进分析台。 */
/** 首页直达 AI 对话。AI 是高频入口，但底部 tab 只有图标 + 两个字，首页给一张卡更好找。 */
@Composable
private fun ChatCta(zh: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.md)).clickable { onClick() },
        shape = RoundedCornerShape(AppShape.md),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (zh) "AI 对话" else "AI Chat",
                    fontSize = AppText.bodyStrong,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (zh) "直接聊天 / 问逆向问题，不依赖 MCP 服务" else "Chat with your model, no MCP service needed",
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AnalyzeCta(zh: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.md)).clickable { onClick() },
        shape = RoundedCornerShape(AppShape.md),
        colors = CardDefaults.cardColors(containerColor = cs.primaryContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Code, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (zh) "进入分析台" else "Open workbench",
                    fontSize = AppText.bodyStrong,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onPrimaryContainer,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (zh) "选择 SO / APK 开始逆向" else "Pick an SO / APK to start",
                    fontSize = AppText.label,
                    color = cs.onPrimaryContainer.copy(alpha = 0.78f),
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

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
 * 六个入口，两列卡片。
 *
 * 上一版是 8 个 4 列小宫格（40dp 图标底 + 11sp 单词标签），问题有三个：
 * 一屏里 8 个入口权重完全相同，等于没有主次；标签只有一个词，点进去才知道是什么；
 * 40dp 图标 + 小字挤在 1/4 屏宽里，视觉上比正文还弱。
 * 「设置」也从这里拿掉了 —— 它是全局目的地，顶栏已经有入口。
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
