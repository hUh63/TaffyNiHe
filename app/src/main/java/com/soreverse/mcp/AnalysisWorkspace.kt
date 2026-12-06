package com.soreverse.mcp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.CoroutineScope
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TabRow
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.soreverse.mcp.core.EngineProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import org.json.JSONObject
import com.soreverse.mcp.core.safeLaunch
import com.soreverse.mcp.core.runCatchingCancellable
import com.soreverse.mcp.core.splitJsonChunks

/**
 * 选择文件的 ActivityResultContract：与 OpenDocument 相同，但额外请求
 * 读写权限（FLAG_GRANT_READ|WRITE|PERSISTABLE），以便引擎对所选文件进行读写。
 * 同包共享（AnalyzeTab 也使用），故为 internal。
 */
internal class OpenDocumentReadWriteContract : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, input)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/**
 * 恢复历史任务：按任务记录重新打开主文件、重建共享工作区（workspaceId / 文件名 / 结果标签），
 * 并把该任务重新置为当前任务。成功返回 null，失败返回可直接展示给用户的文案（本函数不抛异常）。
 *
 * 注意：主文件走的是 [EngineRuntime.open]，它会把 content:// 复制到缓存后打开，
 * 因此 URI 授权必须仍然有效（选择文件时已调 takePersistableUriPermission 持久化）。
 */
internal suspend fun resumeTaskWorkspace(
    context: android.content.Context,
    state: WorkspaceState,
    taskId: String,
    zh: Boolean,
): String? {
    val task = state.tasks.firstOrNull { it.id == taskId }
        ?: return if (zh) "任务不存在（可能已被清除），请在任务页刷新" else "Task not found (maybe cleared)"
    val tools = state.tools
    val path = task.mainPath.trim()
    if (path.isBlank()) {
        state.continueTask(taskId)
        return if (zh) "该任务未记录主文件路径，请在分析页用「选文件」重新打开一个文件" else "This task has no recorded main file; open one in the analysis page"
    }
    tools.openError = ""
    tools.opening = true
    val opened = withContext(Dispatchers.IO) {
        runCatchingCancellable<JSONObject> { EngineProvider.get(context).open(path, false) }.getOrNull()
    }
    tools.opening = false
    if (opened == null || !opened.optBoolean("ok", false)) {
        val engineMessage = opened?.optString("error").orEmpty().takeIf { it.isNotBlank() && it != "null" }
        return when {
            engineMessage != null -> if (zh) "打开失败：$engineMessage" else "Open failed: $engineMessage"
            path.startsWith("content://") -> if (zh) "无权访问该文件（URI 授权已失效），请重新选择文件后再继续" else "No access to the file (URI permission expired); pick it again"
            else -> if (zh) "文件不存在或不可读：$path" else "File missing or unreadable: $path"
        }
    }
    tools.sharedWorkspaceId = opened.optString("workspaceId")
    tools.sharedSoName = opened.optString("soFileName").ifBlank { opened.optString("fileName") }.ifBlank { task.mainName }
    tools.clearTabs()
    tools.resetForNewWorkspace()
    state.continueTask(taskId)
    return null
}

internal data class ToolDef(val key: String, val labelZh: String, val labelEn: String)

internal val toolDefs = listOf(
    ToolDef("decompile", "反编译", "Decompile"),
    ToolDef("unpack", "脱壳", "Unpack"),
    ToolDef("soanalyze", "SO分析", "SO"),
    ToolDef("emulate", "模拟", "Emulate"),
    ToolDef("frida", "Frida", "Frida"),
    ToolDef("rebuild", "回编", "Rebuild"),
    ToolDef("editor", "编辑", "Editor"),
)

/** 需要地址栏的工具功能列表 */
private val addrNeededTools = setOf("decompile", "emulate", "editor")

/**
 * 塔菲逆核 · 分析页（仿 Explorer So / Exbin 的信息架构重构）
 *
 * 布局（与 Exbin 的 NavigationRail + 内容区 一致）：
 * ```
 * ┌────┬──────────────────────────────────────────────┐
 * │ 导 │ 顶部条：当前函数名(可点换) + 地址 + 刷新/对象树/输出 │
 * │ 航 ├──────────────────────────────────────────────┤
 * │ 栏 │               当前视图内容区                    │
 * │56dp│                                              │
 * └────┴──────────────────────────────────────────────┘
 * ```
 *
 * 交互主线：左侧 56dp 图标导航切视图 → 「函数」列表里选中函数（全局唯一选中态）→
 * 「反汇编 / 伪C / CFG」三个视图都以该选中函数为目标。
 * 结果标签页（addTab / ResultStream）与工具控制台（ToolConsole）的原有机制不变，
 * 分别挂在「结果」「工具」两个导航项上；对象树与输出面板并入对应视图与顶部条，能力不丢。
 */
@Composable
internal fun AnalysisWorkspace(
    t: UiText,
    state: WorkspaceState,
    context: android.content.Context,
    onOpenTask: () -> Unit,
    /** AI 深度分析入口（对当前任务主文件发起，MainActivity 挂载聊天页）。 */
    onAiAnalyze: (String) -> Unit,
    /** 侧栏「返回」（对齐 Explorer So nav_back → finish()）：离开分析页。 */
    onLeave: () -> Unit = {},
) {
    val zh = t.zh
    val tools = state.tools

    // 载入「分析设置」（反汇编分析 / 流程图设置，对齐 Explorer So SettingsPrefs）
    LaunchedEffect(Unit) { AnalysisPrefs.load(context, tools) }

    // ── 弹层状态 ──
    var showToolPicker by remember { mutableStateOf(false) }
    var showTree by remember { mutableStateOf(false) }
    var showString by remember { mutableStateOf<AnalysisRow?>(null) }

    // 对象树状态（沿用原 loadTree / extractNames 逻辑，只是入口搬到顶部条 + 函数视图）
    val treeScope = rememberCoroutineScope()
    var treeOpen by remember { mutableStateOf(setOf<String>()) }
    var treeChildren by remember { mutableStateOf(mapOf<String, List<String>>()) }
    var treeLoading by remember { mutableStateOf("") }
    var treeSel by remember { mutableStateOf("") }

    fun loadTree(key: String) {
        val ws = tools.sharedWorkspaceId
        if (ws.isBlank()) return
        treeScope.launch {
            treeLoading = key
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable { EngineProvider.get(context).list(ws, "", key, "", 200) }.getOrNull()
            }
            treeChildren = treeChildren + (key to extractNames(res))
            treeLoading = ""
        }
    }

    fun pickName(name: String) {
        treeSel = name
        copyToClipboard(context, name, zh)
    }

    /** 全局唯一的“当前函数”选中：反汇编 / 伪C / CFG 全部跟随它。 */
    fun selectFunction(name: String, va: String) {
        tools.selectedFunctionName = name
        tools.selectedFunctionVa = va
        tools.decompileTarget = name
        tools.disasmAddr = va.ifBlank { name }
        tools.analysisView = "funcdetail"
    }

    val refreshAll: () -> Unit = {
        tools.clearViewCaches()
        tools.reloadTick = tools.reloadTick + 1
    }

    val view = tools.analysisView
    var railOpen by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
        // ── 侧栏（对齐 Explorer So 的 NavigationRail：主页 / 搜索 / 虚表 / 调用图 / 交叉引用 / …）──
        if (railOpen) {
            AnalysisRail(
                current = view, zh = zh,
                onPick = { tools.analysisView = it },
                onLeave = onLeave,
                onClose = { railOpen = false },
            )
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
        // ── 顶栏（对齐 Explorer So 的 MaterialToolbar：≡ + 标题 + 刷新 + ⋮） ──
        AnalysisAppBar(
            state = state,
            tools = tools,
            zh = zh,
            context = androidx.compose.ui.platform.LocalContext.current,
            view = view,
            onOpenDrawer = { railOpen = !railOpen },
            onOpenView = { tools.analysisView = it },
            onPickFunction = { tools.analysisView = "functions" },
            onRefresh = refreshAll,
            onOpenTree = { showTree = true },
            onOpenOutput = { tools.analysisView = "results" },
            onOpenTask = onOpenTask,
        )
        GroupDivider()
        // ── 文件 / 任务小条 ──
        AnalysisFileBar(state = state, zh = zh, onOpenTask = onOpenTask)
        GroupDivider()
        // ── 页签（对齐 Explorer So：仅「主页」有页签，即 DetailPagerAdapter 的 9 张表）──
        val tabItems: List<String> =
            if (view in analysisHomeTabKeys || view == "home") analysisHomeTabs else emptyList()
        if (tabItems.isNotEmpty()) {
            AnalysisTabRow(tabItems, view, zh) { tools.analysisView = it }
            GroupDivider()
        }

        // ── 当前视图内容区 ──
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    // 换 SO 时重建整棵视图树：视图内大量 remember { mutableStateOf(...) } 没带 ws key，
                    // 不重置会把上一个 SO 的分析结果继续显示出来（158 处逐一加 key 不现实）。
                    key(tools.sharedWorkspaceId) {
                    when (view) {
                        "home", "functions" -> FunctionsView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll, onOpenTree = { showTree = true },
                        ) { n, v -> selectFunction(n, v) }

                        "search" -> SearchView(
                            tools = tools, zh = zh, context = context,
                        ) { n, v -> selectFunction(n, v) }

                        "funcdetail" -> FuncDetailView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                            onGoFunctions = { tools.analysisView = "functions" },
                        )

                        "disasm" -> DisasmView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                            onGoFunctions = { tools.analysisView = "functions" },
                        )

                        "pseudo" -> PseudoView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                            onGoFunctions = { tools.analysisView = "functions" },
                        )

                        "settings" -> AnalysisSettingsView(tools, zh, context)

                        "cfg" -> CfgView(
                            tools = tools, zh = zh, context = context,
                            onGoFunctions = { tools.analysisView = "functions" },
                        )

                        "strings" -> StringsView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                        ) { row -> showString = row }

                        "symbols" -> SymbolsView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                        ) { row -> copyToClipboard(context, row.title, zh) }

                        "imports" -> ImportsView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                        ) { row -> copyToClipboard(context, row.title, zh) }

                        "sections" -> SectionsView(
                            tools = tools, zh = zh, context = context,
                            onRefresh = refreshAll,
                        ) { row -> copyToClipboard(context, row.title, zh) }

                        "demangle" -> DemangleView(zh = zh, context = context)

                        "base" -> BaseConvertView(zh = zh, context = context)

                        "calc" -> CalcView(zh = zh, context = context)

                        "iapp" -> IappView(zh = zh, context = context)

                        "asm" -> AsmEditorView(tools = tools, zh = zh, context = context)

                        "elfhdr" -> ElfMetaView(tools, zh, context, refreshAll)

                        "relocs" -> RelocsView(tools, zh, context, refreshAll)

                        "libraries" -> LibrariesView(tools, zh, context, refreshAll)

                        // Exbin 把 程序段 / 动态 / 版本 / 入口点 / 哈希 并进「ELF 头」一页
                        "segments", "dynamic", "versions", "entries", "hashes" ->
                            ElfMetaView(tools, zh, context, refreshAll)

                        "hex" -> AppCard(Modifier.fillMaxSize()) { HexPane(state, zh) }

                        "results" -> ResultsPane(tools, zh)

                        "tools" -> ToolsPane(
                            state = state, tools = tools, zh = zh,
                            onAiAnalyze = onAiAnalyze,
                            onPickTool = { showToolPicker = true },
                            onShowCfg = { tools.analysisView = "cfg" },
                        )

                        "xor" -> XorDecryptView(zh = zh, context = context)

                        "regs" -> ArmRegisterView(zh = zh, context = context)

                        "strdec" -> StringDecodeView(zh = zh, context = context)

                        "bytediff" -> ByteDiffView(zh = zh, context = context)

                        "sodiff" -> SoDiffView(zh = zh, context = context)

                        "dexindex" -> DexWorkbenchView(zh = zh, context = context)

                        "insnexp" -> InsnExplainView(zh = zh, context = context)

                        "asm2c" -> AsmToPseudoCView(zh = zh, context = context)

                        "asm2flow" -> AsmToFlowChartView(zh = zh, context = context)

                        "vtable" -> VtableView(tools, zh, context, refreshAll)

                        "xrefs" -> GlobalXRefView(tools, zh, context, refreshAll)

                        "addrview" -> AddrViewerView(tools, zh, context, refreshAll)

                        "funcsig" -> FuncSigView(tools, zh, context, refreshAll)

                        "jnireg" -> JniRegView(tools, zh, context, refreshAll)

                        // 静态深挖: 密文恢复（扫描密文段 + 256 变换排名）与混淆度批量判定
                        "strcipher" -> StringCipherView(tools.sharedWorkspaceId, zh, context)

                        "obfscan" -> ObfuscScanView(tools.sharedWorkspaceId, zh, context)

                        "agentrun" -> AgentRunView(tools.sharedWorkspaceId, zh, context)

                        "hardening" -> HardeningView(tools, zh, context, refreshAll)
                        "ollvm" -> OllvmView(tools, zh, context, refreshAll)

                        "callgraph" -> CallGraphView(tools, zh, context, refreshAll)

                        "export" -> ExportView(tools, zh, context, refreshAll)

                        "unpack" -> UnpackView(tools, zh, context, refreshAll)

                        "data" -> DataView(tools, zh, context, refreshAll)

                        "funcinfo" -> FuncInfoView(tools, zh, context, refreshAll)

                        "comments" -> CommentsView(tools, zh, context, refreshAll)

                        "analyze" -> AnalyzeModeView(tools, zh, context, refreshAll)

                        "flutter" -> FlutterView(state = state, tools = tools, zh = zh, context = context)

                        "edit" -> EditCenterView(tools, zh, context, refreshAll)

                        "globalc" -> GlobalPseudoCView(tools, zh, context, refreshAll)

                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (zh) "未知视图" else "Unknown view",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    }
                }
    }

    }
    }

    showString?.let { row ->
        StringDetailDialog(row = row, ws = tools.sharedWorkspaceId, zh = zh, context = context) { showString = null }
    }

    // ── 工具选择弹层（沿用原 ConsoleToolPickerDialog） ──
    if (showToolPicker) {
        ConsoleToolPickerDialog(
            zh = zh,
            onDismiss = { showToolPicker = false },
            onPick = { key ->
                state.activeTool = key
                tools.analysisView = "tools"
                showToolPicker = false
            },
        )
    }

    // ── 对象树弹层（沿用原 ObjectTreeDialog） ──
    if (showTree) {
        ObjectTreeDialog(
            zh = zh,
            workspaceId = tools.sharedWorkspaceId,
            treeOpen = treeOpen,
            treeChildren = treeChildren,
            treeLoading = treeLoading,
            treeSel = treeSel,
            onToggle = { key ->
                val open = key in treeOpen
                treeOpen = if (open) treeOpen - key else treeOpen + key
                if (!open && !treeChildren.containsKey(key)) loadTree(key)
            },
            onPickName = { name -> pickName(name) },
            onDismiss = { showTree = false },
        )
    }
}

// ============================================================
// 工作台工具选择弹层：全宽 Dialog + 搜索 + 按分类分组的 CardRow 列表
// ============================================================

private val consoleToolDescZh = mapOf(
    "decompile" to "伪代码反编译 / 函数列表 / 反汇编 / 十六进制转储",
    "unpack" to "APK 结构分析 / 提取 SO 与 DEX / 文件列表",
    "soanalyze" to "SO 概览 / 段与符号 / 导入导出表 / 加密特征",
    "emulate" to "Unidbg 模拟执行 / 寄存器 / 内存 / 校验",
    "frida" to "动态插桩：连接设备与 Hook",
    "rebuild" to "回编 SO / 十六进制补丁 / 批量重命名",
    "editor" to "十六进制编辑 / 文本编辑 / 地址对比",
)

private val consoleToolDescEn = mapOf(
    "decompile" to "Pseudocode / functions / disassembly / hex dump",
    "unpack" to "APK structure / extract SO and DEX / file list",
    "soanalyze" to "SO overview / sections & symbols / import-export / crypto",
    "emulate" to "Unidbg emulation / registers / memory / validation",
    "frida" to "Dynamic instrumentation: attach & hook",
    "rebuild" to "Rebuild SO / hex patch / bulk rename",
    "editor" to "Hex edit / text edit / address diff",
)

/** 工作台 console 工具 → 统一列表项（复用 McpToolListView.kt 的 categoryMap / 图标 / 配色）。 */
private fun consoleToolEntries(zh: Boolean): List<ToolListEntry> = toolDefs.map { def ->
    val cat = categoryMap[def.key]?.firstOrNull() ?: "utility"
    val dzh = consoleToolDescZh[def.key].orEmpty()
    val den = consoleToolDescEn[def.key].orEmpty()
    ToolListEntry(
        id = def.key,
        category = cat,
        title = if (zh) "${def.labelZh} / ${def.labelEn}" else "${def.labelEn} / ${def.labelZh}",
        subtitle = listOf(dzh, den).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { null },
        meta = "${categoryLabel(cat, zh)} · ${def.key}",
        iconKey = "tool:${def.key}",
        keywords = "${def.labelZh} ${def.labelEn} ${def.key} $dzh $den",
        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    )
}

@Composable
private fun ConsoleToolPickerDialog(
    zh: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember(zh) { consoleToolEntries(zh) }
    val shown = filterToolEntries(all, query)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 56.dp),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.Build,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (zh) "选择工具" else "Pick a tool",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (zh) "共 ${shown.size} 个工具" else "${shown.size} tools",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = if (zh) "关闭" else "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ToolSearchField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                Spacer(Modifier.size(6.dp))
                ToolEntryList(
                    entries = shown,
                    query = query,
                    zh = zh,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 18.dp),
                    onPick = { e -> onPick(e.id) },
                )
            }
        }
    }
}

// ============================================================
// 对象树弹层（原 132dp 停靠面板迁移：卡片列表项 + 展开后叶子列表）
// ============================================================

private fun treeCatIcon(key: String): ImageVector = when (key) {
    "sections" -> Icons.Filled.Inventory2
    "symbols" -> Icons.Filled.Code
    "functions" -> Icons.Filled.Memory
    "strings" -> Icons.Filled.Description
    "imports" -> Icons.Filled.Link
    else -> Icons.Filled.ListAlt
}

@Composable
private fun ObjectTreeDialog(
    zh: Boolean,
    workspaceId: String,
    treeOpen: Set<String>,
    treeChildren: Map<String, List<String>>,
    treeLoading: String,
    treeSel: String,
    onToggle: (String) -> Unit,
    onPickName: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 56.dp),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.ListAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (zh) "对象树" else "Object tree",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (zh) "点分类展开，点条目复制" else "Tap a group to expand, tap an item to copy",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = if (zh) "关闭" else "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (workspaceId.isBlank()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (zh) "未打开工作区，请先选择文件" else "No workspace opened — pick a file first",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        treeCats.forEach { cat ->
                            val open = cat.key in treeOpen
                            item(key = "cat-${cat.key}") {
                                Box(Modifier.padding(horizontal = 6.dp)) {
                                    CardRow(
                                        title = if (zh) cat.zh else cat.en,
                                        subtitle = if (open) {
                                            if (zh) "已展开，点击收起" else "Expanded — tap to collapse"
                                        } else {
                                            if (zh) "点击展开" else "Tap to expand"
                                        },
                                        meta = if (treeLoading == cat.key) {
                                            if (zh) "加载中…" else "Loading…"
                                        } else {
                                            "${treeChildren[cat.key]?.size ?: 0} ${if (zh) "项" else "items"}"
                                        },
                                        icon = treeCatIcon(cat.key),
                                        trailing = {
                                            if (treeLoading == cat.key) {
                                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(
                                                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        },
                                        onClick = { onToggle(cat.key) },
                                    )
                                }
                            }
                            if (open) {
                                val kids = treeChildren[cat.key]
                                if (kids != null) {
                                    items(kids.take(300)) { name ->
                                        TreeLeafRow(name, treeSel == name) { onPickName(name) }
                                    }
                                    if (kids.size > 300) {
                                        item(key = "more-${cat.key}") {
                                            Text(
                                                if (zh) "… 共 ${kids.size} 项" else "… ${kids.size} total",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 62.dp, bottom = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "div-${cat.key}") { GroupDivider() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TreeLeafRow(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(start = 58.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
        Text(
            name,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/** 地址栏组件：统一放在选文件下面，控制台上面 */
@Composable
private fun AddrBar(state: WorkspaceState, zh: Boolean) {
    val tools = state.tools
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (zh) "地址" else "Addr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
        OutlinedTextField(
            value = tools.disasmAddr,
            onValueChange = { tools.disasmAddr = it },
            singleLine = true,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            shape = RoundedCornerShape(AppShape.xs),
            placeholder = { Text(if (zh) "地址或符号" else "addr or sym", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong), color = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        // 根据当前工具显示不同的辅助输入
        when (state.activeTool) {
            "decompile" -> {
                Text(if (zh) "符号" else "Sym", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
                OutlinedTextField(
                    value = tools.decompileTarget,
                    onValueChange = { tools.decompileTarget = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                    shape = RoundedCornerShape(AppShape.xs),
                    placeholder = { Text(if (zh) "函数名" else "func name", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
            "emulate" -> {
                Text(if (zh) "符号" else "Sym", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
                OutlinedTextField(
                    value = tools.emulateSymbol,
                    onValueChange = { tools.emulateSymbol = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                    shape = RoundedCornerShape(AppShape.xs),
                    placeholder = { Text(if (zh) "函数名" else "func name", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
            "editor" -> {
                Text(if (zh) "对比地址" else "Diff", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
                OutlinedTextField(
                    value = tools.decompileTarget,
                    onValueChange = { tools.decompileTarget = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                    shape = RoundedCornerShape(AppShape.xs),
                    placeholder = { Text(if (zh) "对比地址" else "diff addr", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
        }
    }
}

/** 文件名短标签：去掉引擎写入 cacheDir 时加的 picked_ 前缀，过长时中间省略并保留首尾（含 .so）。 */
private fun shortSoLabel(raw: String): String {
    var n = raw.trim()
    if (n.isBlank()) return n
    if (n.startsWith("picked_")) n = n.removePrefix("picked_")
    if (n.length <= 20) return n
    return n.take(10) + "…" + n.takeLast(8)
}

@Composable
private fun WorkspacePicker(state: WorkspaceState, zh: Boolean) {
    val tools = state.tools; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }
    var manualPath by rememberSaveable { mutableStateOf("") }
    var manualError by remember { mutableStateOf("") }

    fun openWorkspaceFile(path: String, fallbackName: String) {
        scope.safeLaunch {
            tools.opening = true; tools.openError = ""
            val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).open(path, false) }.getOrNull() }
            if (r != null && r.optBoolean("ok", false)) {
                tools.sharedWorkspaceId = r.optString("workspaceId"); tools.sharedSoName = r.optString("soFileName").ifBlank { r.optString("fileName") }
                val fname = tools.sharedSoName.ifBlank { fallbackName }
                state.createTask(fname, if (fname.endsWith(".apk", true)) "apk" else "so", path, fname)
                tools.opening = false; tools.clearTabs()
                tools.resetForNewWorkspace()
            } else { tools.opening = false; tools.openError = r?.optString("error").orEmpty().ifBlank { if (zh) "打开失败" else "Open failed" } }
        }
    }

    val picker = rememberLauncherForActivityResult(OpenDocumentReadWriteContract()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        showDialog = false
        // 持久化 URI 授权：任务记录只保存路径，应用重启后「继续任务」还要能重新打开这个文件，
        // 不持久化的话 content:// 会在下次启动时报权限错误（历史任务因此无法继续）。
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        openWorkspaceFile(uri.toString(), uri.lastPathSegment ?: "file")
    }

    fun submitManual() {
        val path = manualPath.trim()
        if (path.isBlank()) {
            manualError = if (zh) "请输入文件路径" else "Please enter a file path"
            return
        }
        showDialog = false
        openWorkspaceFile(path, path.substringAfterLast('/').ifBlank { "file" })
    }

    Button(onClick = { showDialog = true; manualPath = ""; manualError = "" },
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), enabled = !tools.opening, shape = RoundedCornerShape(AppShape.sm)) {
        if (tools.opening) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary); Spacer(Modifier.size(4.dp)); Text(if (zh) "加载中…" else "Loading…", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label) }
        else { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.size(4.dp)); Text(shortSoLabel(tools.sharedSoName.ifBlank { if (zh) "选文件" else "Open" }), style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (tools.openError.isNotBlank()) Text(tools.openError, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2)

    if (showDialog) {
        Dialog(
            onDismissRequest = { showDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = RoundedCornerShape(AppShape.xl),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (zh) "选文件" else "Pick file",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(onClick = { showDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = if (zh) "关闭" else "Close")
                        }
                    }
                    Text(
                        if (zh) "选择要分析的文件（APK、SO 等），文件可读写访问。"
                        else "Select a file to analyze (APK, SO, etc.). Read-write access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            // 借鉴上游 #78（上游未修复，塔菲做得更好）：部分国产 ROM 无 SAF 文件提供方，
                            // picker.launch 会抛 ActivityNotFoundException——捕获后引导使用下方手动路径输入
                            try {
                                picker.launch(arrayOf("application/octet-stream", "application/zip", "application/vnd.android.package-archive", "*/*"))
                            } catch (e: android.content.ActivityNotFoundException) {
                                manualError = if (zh) "系统未提供文件选择器（SAF），请在下方直接输入文件路径" else "No file picker (SAF) on this device; type the path below"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AppShape.md),
                    ) {
                        Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (zh) "选择文件" else "Pick file")
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Text(
                        if (zh) "手动输入路径" else "Manual path",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = manualPath,
                        onValueChange = { manualPath = it; manualError = "" },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (zh) "输入文件路径" else "Enter file path", maxLines = 1) },
                        singleLine = true,
                        shape = RoundedCornerShape(AppShape.md),
                        isError = manualError.isNotBlank(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onDone = { submitManual() },
                        ),
                        supportingText = if (manualError.isNotBlank()) {
                            { Text(manualError, color = MaterialTheme.colorScheme.error) }
                        } else null,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showDialog = false }) {
                            Text(if (zh) "取消" else "Cancel")
                        }
                        TextButton(
                            enabled = manualPath.isNotBlank(),
                            onClick = { submitManual() },
                        ) { Text(if (zh) "打开" else "Open") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolConsole(state: WorkspaceState, zh: Boolean, onAiAnalyze: (String) -> Unit, onShowCfg: () -> Unit) {
    val tools = state.tools; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    val curDef = toolDefs.firstOrNull { it.key == state.activeTool }
    val tl = curDef?.let { if (zh) it.labelZh else it.labelEn } ?: ""

    FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val bm = Modifier.heightIn(min = 40.dp); val bp = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
        when (state.activeTool) {
            "decompile" -> {
                SmBtn(if (zh) "反编译" else "Dec", bm, bp, {
                    val loc = tools.decompileTarget.trim(); if (loc.isEmpty()) return@SmBtn
                    scope.safeLaunch { tools.decompileRunning = true; tools.decompileError = ""; tools.decompileResult = ""
                        val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).rzDecompile(tools.sharedWorkspaceId, "", loc, true) }.getOrNull() }
                        tools.decompileRunning = false
                        val text = if (r != null && r.optBoolean("ok", false)) r.optString("pseudocode").ifBlank { r.toString() }
                            else r?.optJSONObject("error")?.optString("message").orEmpty().ifBlank { r?.optString("error") ?: if (zh) "反编译失败" else "Failed" }
                        tools.addTab(tl, if (zh) "反编译" else "Decompile", text)
                    }
                }, enabled = tools.sharedWorkspaceId.isNotBlank() && tools.decompileTarget.isNotBlank() && !tools.decompileRunning, loading = tools.decompileRunning)
                // 以下三项与「函数 / 汇编 / HEX」图形化视图重复 → 直接跳转，不再倒原始 JSON。
                SmBtn(if (zh) "函数视图" else "Fns", bm, bp, { tools.analysisView = "functions" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn(if (zh) "汇编视图" else "Disasm", bm, bp, {
                    tools.disasmAddr = tools.decompileTarget.trim().ifBlank { tools.disasmAddr }
                    tools.analysisView = "disasm"
                }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn("HEX", bm, bp, {
                    tools.disasmAddr = tools.decompileTarget.trim().ifBlank { tools.disasmAddr }
                    tools.analysisView = "hex"
                }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
            "unpack" -> {
                SmBtn(if (zh) "分析" else "Analyze", bm, bp, { scope.safeLaunch { tools.unpackRunning = true
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).list(tools.sharedWorkspaceId, "", "files", "", 60) }.getOrNull() }
                    tools.unpackRunning = false; tools.addTab(tl, if (zh) "分析" else "Analyze", r?.toString() ?: if (zh) "无" else "none")
                } }, enabled = tools.sharedWorkspaceId.isNotBlank() && !tools.unpackRunning, loading = tools.unpackRunning)
                SmBtn("SO", bm, bp, { scope.safeLaunch {
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).list(tools.sharedWorkspaceId, "", "files", ".so", 60) }.getOrNull() }
                    tools.addTab(tl, "SO", r?.toString() ?: if (zh) "无" else "none")
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn("DEX", bm, bp, { scope.safeLaunch {
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).list(tools.sharedWorkspaceId, "", "classes", "", 30) }.getOrNull() }
                    tools.addTab(tl, "DEX", r?.toString() ?: if (zh) "无" else "none")
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
            "soanalyze" -> {
                SmBtn(if (zh) "概览" else "Ovw", bm, bp, { scope.safeLaunch { tools.soAnalyzeRunning = true
                    val o = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).overview(tools.sharedWorkspaceId) }.getOrNull() }
                    val c = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).rzScanCrypto(tools.sharedWorkspaceId) }.getOrNull() }
                    tools.soAnalyzeRunning = false
                    val merged = JSONObject()
                    if (o != null) merged.put("overview", o)
                    if (c != null) merged.put("cryptoFindings", c.optJSONArray("cryptoFindings") ?: c.optJSONArray("findings") ?: c.optJSONArray("scans"))
                    tools.addTab(tl, if (zh) "概览" else "Overview", if (merged.length() > 0) merged.toString() else if (zh) "无" else "none")
                } }, enabled = tools.sharedWorkspaceId.isNotBlank() && !tools.soAnalyzeRunning, loading = tools.soAnalyzeRunning)
                // 「节区/导入/导出」与文件级对象视图重复 → 直接跳转。
                SmBtn(if (zh) "节区视图" else "Sec", bm, bp, { tools.analysisView = "sections" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn(if (zh) "导入视图" else "Imp", bm, bp, { tools.analysisView = "imports" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn(if (zh) "符号视图" else "Sym", bm, bp, { tools.analysisView = "symbols" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn("CFG", bm, bp, {
                    // CFG 目标必须来自用户显式选择（函数列表选中 / 顶部条），不再有 "main" 这类魔法默认。
                    // 未选中函数时只切到 CFG 视图，由视图自身给出「请先选择函数 / 入口点兜底」空态。
                    val cfgTarget = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }.ifBlank { tools.decompileTarget.trim() }
                    tools.cfgVisible = true
                    onShowCfg()
                    if (cfgTarget.isNotBlank()) {
                        scope.safeLaunch {
                            tools.cfgLoading = true
                            tools.cfgTarget = cfgTarget
                            tools.cfgJson = ""
                            val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).rzCfg(tools.sharedWorkspaceId, "", cfgTarget) }.getOrNull() }
                            tools.cfgLoading = false
                            tools.cfgJson = r?.toString() ?: JSONObject().put("ok", false)
                                .put("error", JSONObject().put("code", "TAFFY_UI_ERROR")
                                    .put("message", if (zh) "CFG 查询失败：引擎无响应" else "CFG query failed: engine did not respond")).toString()
                        }
                    }
                }, enabled = tools.sharedWorkspaceId.isNotBlank())
                // AI 深度分析：跳转 AI 对话页（MainActivity 挂载 DeepAiChatScreen 进行对话）
                SmBtn(if (zh) "AI 深度" else "AI Deep", bm, bp, {
                    val taskPath = state.currentTask()?.mainPath
                    if (taskPath.isNullOrBlank()) {
                        tools.addTab(tl, if (zh) "AI" else "AI", if (zh) "请先从文件/任务入口选择工作区后再发起 AI 深度分析" else "pick a workspace first")
                    } else {
                        onAiAnalyze(taskPath)
                    }
                }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
            "emulate" -> {
                SmBtn(if (zh) "模拟" else "Emu", bm, bp, { val sym = tools.emulateSymbol.trim(); if (sym.isEmpty()) return@SmBtn
                    scope.safeLaunch { tools.emulateRunning = true; tools.emulateError = ""
                        val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).emulate(tools.sharedWorkspaceId, "", sym, org.json.JSONArray(), true) }.getOrNull() }
                        tools.emulateRunning = false
                        tools.addTab(tl, if (zh) "模拟" else "Emulate", r?.toString() ?: (tools.emulateError.ifBlank { if (zh) "失败" else "Failed" }))
                    }
                }, enabled = tools.sharedWorkspaceId.isNotBlank() && tools.emulateSymbol.isNotBlank() && !tools.emulateRunning, loading = tools.emulateRunning)
                SmBtn(if (zh) "寄存器" else "Regs", bm, bp, { scope.safeLaunch {
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).emulate(tools.sharedWorkspaceId, "", tools.emulateSymbol.ifBlank { "JNI_OnLoad" }, org.json.JSONArray(), true) }.getOrNull() }
                    tools.addTab(tl, if (zh) "寄存器" else "Registers", r?.toString() ?: (if (zh) "先模拟" else "emu first"))
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn("Mem", bm, bp, { scope.safeLaunch {
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).dumpMemory(tools.sharedWorkspaceId, "", 0L, 256) }.getOrNull() }
                    tools.addTab(tl, "Mem", r?.toString() ?: (if (zh) "先模拟" else "emu first"))
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
            "frida" -> {
                SmBtn(if (zh) "校验" else "Valid", bm, bp, { scope.safeLaunch {
                    val script = tools.fridaScript.trim()
                    val errors = mutableListOf<String>()
                    if (script.isBlank()) errors.add(if (zh) "脚本为空" else "empty script")
                    if (script.contains("Java.perform") && !script.contains("function")) errors.add(if (zh) "Java.perform 缺少回调" else "perform missing callback")
                    if (script.count { it == '{' } != script.count { it == '}' }) errors.add(if (zh) "花括号不匹配" else "brace mismatch")
                    if (script.count { it == '(' } != script.count { it == ')' }) errors.add(if (zh) "括号不匹配" else "paren mismatch")
                    val result = JSONObject()
                    if (errors.isEmpty()) { result.put("status", "✅ OK"); result.put("errors", JSONArray()) }
                    else { result.put("status", "❌ Error"); val e = JSONArray(); errors.forEach { e.put(it) }; result.put("errors", e) }
                    result.put("scriptLength", script.length); result.put("scriptPreview", script.take(200))
                    if (zh) result.put("tip", "连接设备需 root + frida-server 运行") else result.put("tip", "attach device requires root + frida-server")
                    tools.fridaStatus = result.toString(2); tools.addTab(tl, if (zh) "校验" else "Validate", tools.fridaStatus)
                } }, enabled = true)
                SmBtn(if (zh) "连接" else "Attach", bm, bp, {
                    val result = JSONObject()
                    result.put("status", if (zh) "⚠ 需要 root 权限" else "⚠ root required")
                    result.put("requirements", if (zh) "需要: root权限 + frida-server 运行在设备上" else "requires: root + frida-server running on device")
                    val steps = JSONArray()
                    if (zh) { steps.put("1. 确保设备已 root"); steps.put("2. adb push frida-server /data/local/tmp/"); steps.put("3. adb shell chmod 755 /data/local/tmp/frida-server"); steps.put("4. adb shell /data/local/tmp/frida-server &") }
                    else { steps.put("1. root device"); steps.put("2. adb push frida-server /data/local/tmp/"); steps.put("3. adb shell chmod 755 /data/local/tmp/frida-server"); steps.put("4. adb shell /data/local/tmp/frida-server &") }
                    result.put("steps", steps); tools.fridaStatus = result.toString(2); tools.addTab(tl, if (zh) "连接" else "Attach", tools.fridaStatus)
                }, enabled = true)
                SmBtn("Hook", bm, bp, {
                    val result = JSONObject(); result.put("status", if (zh) "⚠ 需先连接设备" else "⚠ attach first")
                    result.put("note", if (zh) "连接成功后，在此输入要 Hook 的类名和方法" else "after attach, enter class name and method to hook")
                    tools.fridaStatus = result.toString(2); tools.addTab(tl, "Hook", tools.fridaStatus)
                }, enabled = true)
            }
            "rebuild" -> {
                SmBtn(if (zh) "回编" else "Build", bm, bp, { scope.safeLaunch { tools.rebuildRunning = true
                    val c = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).editCheck(tools.sharedWorkspaceId, "") }.getOrNull() }
                    val b = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).build(tools.sharedWorkspaceId, "", tools.sharedSoName) }.getOrNull() }
                    val o = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).listBuildOutputs() }.getOrNull() }
                    tools.rebuildRunning = false
                    val merged = JSONObject()
                    if (c != null) merged.put("editCheck", c); if (b != null) merged.put("build", b); if (o != null) merged.put("outputs", o)
                    tools.addTab(tl, if (zh) "回编" else "Build", merged.toString())
                } }, enabled = tools.sharedWorkspaceId.isNotBlank() && !tools.rebuildRunning, loading = tools.rebuildRunning)
                SmBtn(if (zh) "补丁" else "Patch", bm, bp, { scope.safeLaunch {
                    val r = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).editAudit(tools.sharedWorkspaceId, "") }.getOrNull() }
                    tools.addTab(tl, if (zh) "补丁" else "Patch", r?.toString() ?: if (zh) "无" else "none")
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
                // 与「符号 / 字符串」视图重复 → 直接跳转。
                SmBtn(if (zh) "符号视图" else "Sym", bm, bp, { tools.analysisView = "symbols" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                SmBtn(if (zh) "字符串视图" else "Str", bm, bp, { tools.analysisView = "strings" }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
            "editor" -> {
                // 与「字符串」视图重复 → 直接跳转。
                SmBtn(if (zh) "字符串视图" else "Strings", bm, bp, { tools.analysisView = "strings" }, enabled = tools.sharedWorkspaceId.isNotBlank())
                // 编辑：读取地址数据展示可编辑格式
                SmBtn(if (zh) "编辑" else "Edit", bm, bp, { scope.safeLaunch {
                    val addr = tools.disasmAddr.ifBlank { "0x0" }
                    val read = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).hexdump(tools.sharedWorkspaceId, "", addr, 0, 64) }.getOrNull() }
                    val hexData = read?.optString("hex") ?: read?.optString("data") ?: read?.optString("result") ?: ""
                    val edit = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).editHex(tools.sharedWorkspaceId, "", addr, org.json.JSONArray(), false) }.getOrNull() }
                    val result = JSONObject()
                    result.put("address", addr); result.put("hexData", hexData)
                    val ascii = hexData.split(" ").filter { it.length == 2 }.map {
                        val c = it.toInt(16).toChar(); if (c.isISOControl() || c.code > 127) '.' else c.toString()
                    }.joinToString("")
                    result.put("ascii", ascii)
                    if (edit != null) result.put("editResult", edit)
                    result.put("instruction", if (zh) "在地址栏输入目标地址查看数据，输入十六进制字节修改" else "enter address to view data, enter hex bytes to modify")
                    tools.editorEditResult = result.toString(2); tools.addTab(tl, if (zh) "编辑" else "Edit", tools.editorEditResult)
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
                // 对比：对比当前文件两个地址的数据
                SmBtn(if (zh) "对比" else "Diff", bm, bp, { scope.safeLaunch {
                    val addr1 = tools.disasmAddr.ifBlank { "0x0" }
                    val addr2 = tools.decompileTarget.ifBlank { "0x100" }
                    val r1 = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).hexdump(tools.sharedWorkspaceId, "", addr1, 0, 64) }.getOrNull() }
                    val r2 = withContext(Dispatchers.IO) { runCatchingCancellable<JSONObject> { EngineProvider.get(ctx).hexdump(tools.sharedWorkspaceId, "", addr2, 0, 64) }.getOrNull() }
                    val hex1 = r1?.optString("hex") ?: r1?.optString("data") ?: ""; val hex2 = r2?.optString("hex") ?: r2?.optString("data") ?: ""
                    val result = JSONObject()
                    result.put("对比地址1(地址栏)", addr1); result.put("对比地址2(对比地址栏)", addr2)
                    // 读取 hex1 和 hex2 的原始数据文本
                    val text1 = r1?.optString("text") ?: r1?.optString("ascii") ?: ""
                    val text2 = r2?.optString("text") ?: r2?.optString("ascii") ?: ""
                    result.put("data1", hex1); result.put("data2", hex2)
                    if (text1.isNotBlank()) result.put("text1", text1)
                    if (text2.isNotBlank()) result.put("text2", text2)
                    val diffBytes = mutableListOf<String>()
                    val bytes1 = hex1.replace(" ", "").replace("\n", ""); val bytes2 = hex2.replace(" ", "").replace("\n", "")
                    val minLen = minOf(bytes1.length, bytes2.length)
                    for (i in 0 until minLen / 2) {
                        if (bytes1.length >= i*2+2 && bytes2.length >= i*2+2) {
                            val b1 = bytes1.substring(i*2, i*2+2); val b2 = bytes2.substring(i*2, i*2+2)
                            if (b1 != b2) diffBytes.add("0x${i.toString(16).padStart(4, '0')}: $b1 → $b2")
                        }
                    }
                    result.put("diffCount", diffBytes.size)
                    val diffArr = JSONArray(); diffBytes.forEach { diffArr.put(it) }; result.put("diffs", diffArr)
                    result.put("match", bytes1 == bytes2)
                    tools.editorDiffResult = result.toString(2); tools.addTab(tl, if (zh) "对比" else "Diff", tools.editorDiffResult)
                } }, enabled = tools.sharedWorkspaceId.isNotBlank())
            }
        }
    }
}

@Composable
private fun SmBtn(label: String, modifier: Modifier, padding: PaddingValues, onClick: () -> Unit, enabled: Boolean = true, loading: Boolean = false) {
    Button(onClick = onClick, enabled = enabled && !loading, contentPadding = padding, modifier = modifier, shape = RoundedCornerShape(AppShape.xs),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f), disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        if (loading) CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(label, style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong))
    }
}

@Composable
private fun ResultStream(tools: ToolPagesState, zh: Boolean) {
    val tabs = tools.resultTabs; val selectedTab = tools.selectedTabIndex
    var viewMode by remember { mutableStateOf(0) }  // 0=简洁 1=详细 2=汇编
    val current = tabs.getOrNull(selectedTab)
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (tabs.isNotEmpty()) {
                Text("${(selectedTab + 1).coerceAtMost(tabs.size)}/${tabs.size}", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(6.dp))
            }
            if (current != null) {
                Surface(onClick = { viewMode = (viewMode + 1) % 3 }, shape = RoundedCornerShape(AppShape.xs), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        when (viewMode) { 0 -> (if (zh) "简洁" else "Simple"); 1 -> (if (zh) "详细" else "Detail"); else -> (if (zh) "汇编" else "Asm") },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, fontSize = AppText.label,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Spacer(Modifier.size(4.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (current == null) {
                Text(if (zh) "暂无结果，请执行分析工具" else "No results yet, run a tool", modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (viewMode == 2) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(current.text.split("\n")) { line -> DisasmLine(line) }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    if (viewMode == 1) StructuredJsonView(current.text, zh) else TextSummary(current.text, zh)
                }
            }
        }
    }
}

// ============================================================
// 简洁模式：纯文字完整描述
// ============================================================

@Composable
private fun TextSummary(text: String, zh: Boolean) {
    if (text.isBlank()) return
    val json = runCatching { JSONObject(text) }.getOrNull()
    if (json == null) { Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.body, color = MaterialTheme.colorScheme.onSurface, lineHeight = 18.sp); return }
    val sb = StringBuilder()
    describeJson(json, sb, zh, 0)
    Text(sb.toString(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.body, color = MaterialTheme.colorScheme.onSurface, lineHeight = 18.sp)
}

/** 将任意 JSON 描述为文字，不产生问号或省略号 */
private fun describeJson(json: JSONObject, sb: StringBuilder, zh: Boolean, indent: Int) {
    val pad = "  ".repeat(indent)

    // 1. overview → 文字描述
    val ov = json.optJSONObject("overview")
    if (ov != null) { describeOverview(ov, json, sb, zh); return }

    // 2. items 数组 → 列表
    val items = json.optJSONArray("items")
    if (items != null && items.length() > 0) {
        if (zh) sb.append("共 ${items.length()} 项:\n") else sb.append("${items.length()} items:\n")
        // 先检查 items 中的字段名，确定用哪个字段展示
        val firstItem = items.optJSONObject(0)
        val hasName = firstItem?.has("name") == true
        val hasAddr = firstItem?.has("address") == true || firstItem?.has("vaddr") == true || firstItem?.has("addr") == true
        val hasOrdn = firstItem?.has("ordinal") == true
        for (i in 0 until items.length()) {
            val item = items.opt(i)
            if (item is JSONObject) {
                val name = item.optString("name", item.optString("symbol", item.optString("function", "")))
                val addr = item.optString("address", item.optString("vaddr", item.optString("addr", item.optString("offset", ""))))
                val ordn = if (hasOrdn) item.optString("ordinal", "") else ""
                val typ = item.optString("type", "")
                val display = when {
                    name.isNotBlank() -> name
                    addr.isNotBlank() -> "@$addr"
                    ordn.isNotBlank() -> "[$ordn]"
                    typ.isNotBlank() -> "[$typ]"
                    else -> (if (zh) "第${i+1}项" else "item $i")
                }
                sb.append("$pad• $display")
                if (addr.isNotBlank() && name.isNotBlank()) sb.append("  @ $addr")
                if (ordn.isNotBlank()) sb.append("  #$ordn")
                sb.append("\n")
            } else if (item is String) {
                sb.append("$pad• $item\n")
            } else {
                val s = item.toString()
                if (s.isNotBlank() && s != "null") sb.append("$pad• $s\n")
            }
        }
        return
    }

    // 3. cryptoFindings / findings / scans
    val cryptoArr = json.optJSONArray("cryptoFindings") ?: json.optJSONArray("findings") ?: json.optJSONArray("scans")
    if (cryptoArr != null && cryptoArr.length() > 0) {
        if (zh) sb.append("发现 ${cryptoArr.length()} 项加密特征:\n") else sb.append("${cryptoArr.length()} crypto findings:\n")
        for (i in 0 until cryptoArr.length()) {
            val c = cryptoArr.optJSONObject(i) ?: continue
            val name = c.optString("name", c.optString("algorithm", c.optString("type", "")))
            val count = c.optInt("count", c.optInt("matches", 0))
            val displayName = if (name.isNotBlank()) name else (if (zh) "特征#${i+1}" else "feature#${i+1}")
            sb.append("$pad• $displayName")
            if (count > 0) sb.append(" ×$count")
            sb.append("\n")
        }
        return
    }

    // 4. 通用键值
    json.keys().asSequence().filter { it != "ok" }.forEach { k ->
        val v = json.opt(k)
        when (v) {
            is JSONObject -> { sb.append("$pad$k:\n"); describeJson(v, sb, zh, indent + 1) }
            is JSONArray -> { sb.append("$pad$k: ${v.length()} 项\n") }
            else -> {
                val vStr = v?.toString() ?: ""
                sb.append("$pad${if (k.isNotBlank()) k else "?"}: ${if (vStr.isNotBlank()) vStr else "-"}\n")
            }
        }
    }
}

/** 用中文/英文描述 overview 对象 */
private fun describeOverview(ov: JSONObject, json: JSONObject?, sb: StringBuilder, zh: Boolean) {
    if (zh) {
        sb.append("文件: ").append(ov.optString("fileName", "-")).append("\n")
        sb.append("架构: ").append(ov.optString("architecture", "-"))
        if (ov.has("bits")) sb.append("/${ov.optInt("bits")}bit")
        sb.append("\n")
        sb.append("大小: ").append(fmtBytes(ov.optLong("size", 0L))).append("\n")
        sb.append("类型: ").append(ov.optString("elfType", "-")).append("\n")
        sb.append("入口点: ").append(ov.optString("entryPoint", "0x0")).append("\n")
        sb.append("字节序: ").append(ov.optString("endian", "-")).append("\n")
        val sha256 = ov.optString("sha256", "")
        if (sha256.isNotBlank()) sb.append("SHA256: $sha256\n")
        val compiler = ov.optString("compiler", "")
        if (compiler.isNotBlank()) sb.append("编译器: $compiler\n")
        val packer = ov.optString("packer", "")
        if (packer.isNotBlank()) sb.append("加壳工具: $packer\n")
    } else {
        sb.append("File: ").append(ov.optString("fileName", "-")).append("\n")
        sb.append("Arch: ").append(ov.optString("architecture", "-"))
        if (ov.has("bits")) sb.append("/${ov.optInt("bits")}bit")
        sb.append("\n")
        sb.append("Size: ").append(fmtBytes(ov.optLong("size", 0L))).append("\n")
        sb.append("Type: ").append(ov.optString("elfType", "-")).append("\n")
        sb.append("Entry: ").append(ov.optString("entryPoint", "0x0")).append("\n")
        sb.append("Endian: ").append(ov.optString("endian", "-")).append("\n")
        val sha256 = ov.optString("sha256", "")
        if (sha256.isNotBlank()) sb.append("SHA256: $sha256\n")
        val compiler = ov.optString("compiler", "")
        if (compiler.isNotBlank()) sb.append("Compiler: $compiler\n")
        val packer = ov.optString("packer", "")
        if (packer.isNotBlank()) sb.append("Packer: $packer\n")
    }

    // 结构计数
    val countLabels = listOf("sectionCount" to (if (zh) "节区" else "Sections"), "functionCount" to (if (zh) "函数" else "Functions"),
        "symbolCount" to (if (zh) "符号" else "Symbols"), "stringCount" to (if (zh) "字符串" else "Strings"),
        "importCount" to (if (zh) "导入" else "Imports"), "exportCount" to (if (zh) "导出" else "Exports"))
    val counts = countLabels.filter { ov.has(it.first) && ov.optInt(it.first, 0) > 0 }
    if (counts.isNotEmpty()) {
        if (zh) sb.append("结构分析:\n") else sb.append("Structure:\n")
        counts.forEach { (k, label) -> sb.append("  $label: ${ov.optInt(k, 0)}\n") }
    }

    // 安全特性
    val sec = ov.optJSONArray("securityFeatures")
    if (sec != null && sec.length() > 0) {
        if (zh) sb.append("安全特性:\n") else sb.append("Security:\n")
        for (i in 0 until sec.length()) {
            val s = sec.optJSONObject(i) ?: continue
            val label = s.optString("label", s.optString("id", ""))
            val active = s.optBoolean("active", false)
            val desc = s.optString("description", "")
            val displayLabel = if (label.isNotBlank()) label else (if (zh) "特性#${i+1}" else "feature#${i+1}")
            sb.append("  $displayLabel: ${if (active) (if (zh) "启用" else "Yes") else (if (zh) "未启用" else "No")}\n")
            if (desc.isNotBlank()) sb.append("    $desc\n")
        }
    }

    // 加密特征
    val crypto = ov.optJSONArray("cryptoFindings") ?: ov.optJSONArray("findings")
    if (crypto != null && crypto.length() > 0) {
        if (zh) sb.append("加密特征:\n") else sb.append("Crypto:\n")
        for (i in 0 until crypto.length()) {
            val c = crypto.optJSONObject(i) ?: continue
            val name = c.optString("name", c.optString("algorithm", ""))
            val count = c.optInt("count", c.optInt("matches", 0))
            val displayName = if (name.isNotBlank()) name else (if (zh) "特征#${i+1}" else "feature#${i+1}")
            sb.append("  $displayName")
            if (count > 0) sb.append(" ×$count")
            sb.append("\n")
        }
    }

    // 顶层加密特征
    val rootCrypto = json?.optJSONArray("cryptoFindings")
    if (rootCrypto != null && rootCrypto.length() > 0) {
        if (zh) sb.append("额外加密特征:\n") else sb.append("Extra Crypto:\n")
        for (i in 0 until rootCrypto.length()) {
            val c = rootCrypto.optJSONObject(i) ?: continue
            val name = c.optString("name", c.optString("algorithm", ""))
            val count = c.optInt("count", c.optInt("matches", 0))
            val displayName = if (name.isNotBlank()) name else (if (zh) "特征#${i+1}" else "feature#${i+1}")
            sb.append("  $displayName")
            if (count > 0) sb.append(" ×$count")
            sb.append("\n")
        }
    }

    // 其他字段：结构化字段用易懂中文文字描述（参考安全特性风格），避免倾倒原始 JSON
    describeOverviewExtras(ov, sb, zh)
}

/**
 * 用易懂中文描述 overview 中未在主要分区展示的字段。
 * 结构化对象/数组（段统计、攻击面、依赖库、熵、逆向难度、FLAGS）逐个用文字解释，
 * 标量字段走 fieldLabelCh 中文映射，避免把原始 JSON 直接倒给用户(那正是"imp 全是问号"的成因)。
 */
private fun describeOverviewExtras(ov: JSONObject, sb: StringBuilder, zh: Boolean) {
    val pad = "  "
    val zhHead = if (zh) "其他信息:\n" else "Others:\n"
    var wroteHeader = false
    fun header() { if (!wroteHeader) { sb.append(zhHead); wroteHeader = true } }

    // 依赖库（需要可读：库名 + 含义）
    val libs = ov.optJSONArray("neededLibraries")
    if (libs != null && libs.length() > 0) {
        header()
        sb.append("${pad}${if (zh) "依赖库" else "Dependencies"} (${libs.length()}):\n")
        for (i in 0 until libs.length()) {
            val l = libs.optJSONObject(i) ?: continue
            val name = l.optString("name", "")
            val desc = l.optString("description", "")
            if (name.isNotBlank()) {
                sb.append("$pad  • $name")
                if (desc.isNotBlank()) sb.append(" — $desc")
            } else if (desc.isNotBlank()) {
                sb.append("$pad  • $desc")
            } else {
                val v = l.optString("name", l.opt("text")?.toString() ?: (if (zh) "库#${i+1}" else "lib#${i+1}"))
                sb.append("$pad  • $v")
            }
            sb.append("\n")
        }
    }

    // 攻击面（attackItem 已拼好 text，直接用）
    val attack = ov.optJSONArray("attackSurface")
    if (attack != null && attack.length() > 0) {
        header()
        sb.append("${pad}${if (zh) "攻击面分析" else "Attack Surface"}:\n")
        for (i in 0 until attack.length()) {
            val a = attack.optJSONObject(i) ?: continue
            val text = a.optString("text", "")
            val title = a.optString("title", "")
            if (text.isNotBlank()) sb.append("$pad  • $text\n")
            else if (title.isNotBlank()) sb.append("$pad  • $title\n")
        }
    }

    // 逆向难度
    val diff = ov.optJSONObject("difficulty")
    if (diff != null) {
        header()
        val level = diff.optString("level", "")
        val score = diff.optString("score", diff.optString("scoreValue", ""))
        val summary = diff.optString("summary", "")
        val label = if (level.isNotBlank() && score.isNotBlank()) "$level (评分 $score/10)" else (if (level.isNotBlank()) level else score)
        sb.append("${pad}${if (zh) "逆向难度" else "Difficulty"}: $label\n")
        if (summary.isNotBlank()) sb.append("$pad  $summary\n")
        val factors = diff.optJSONArray("factors")
        if (factors != null && factors.length() > 0) {
            sb.append("$pad  ${if (zh) "关键因素" else "Key factors"}:\n")
            for (i in 0 until factors.length()) {
                val f = factors.optJSONObject(i) ?: continue
                val t = f.optString("title", f.optString("text", ""))
                val d = f.optString("detail", "")
                sb.append("$pad    - $t")
                if (d.isNotBlank()) sb.append("：$d")
                sb.append("\n")
            }
        }
    }

    // 熵分析
    val entropy = ov.optJSONObject("entropy")
    if (entropy != null) {
        header()
        val head = entropy.opt("head64k")?.toString()
        val gbl = entropy.opt("globalSample")?.toString()
        val lv = entropy.optString("level", "")
        sb.append("${pad}${if (zh) "熵分析" else "Entropy"}:\n")
        if (gh(head)) sb.append("$pad  ${if (zh) "头部64K" else "Head64K"}: $head\n")
        if (gh(gbl)) sb.append("$pad  ${if (zh) "全局抽样" else "Global"}: $gbl\n")
        if (lv.isNotBlank()) sb.append("$pad  ${if (zh) "级别" else "Level"}: $lv\n")
    }

    // 段分类统计
    val segClass = ov.optJSONObject("segmentClass")
    if (segClass != null) {
        header()
        val execC = segClass.optInt("execCount", 0)
        val readC = segClass.optInt("readCount", 0)
        val writeC = segClass.optInt("writeCount", 0)
        val otherC = segClass.optInt("otherCount", 0)
        val execP = segClass.opt("execPct")?.toString()
        val readP = segClass.opt("readPct")?.toString()
        val writeP = segClass.opt("writePct")?.toString()
        sb.append("${pad}${if (zh) "段类型分类" else "Segment classes"}:\n")
        sb.append("$pad  ${if (zh) "可执行" else "Exec"}: $execC 段${if (gh(execP)) " (${execP}%)" else ""}\n")
        sb.append("$pad  ${if (zh) "可读" else "Read"}: $readC 段${if (gh(readP)) " (${readP}%)" else ""}\n")
        sb.append("$pad  ${if (zh) "可写" else "Write"}: $writeC 段${if (gh(writeP)) " (${writeP}%)" else ""}\n")
        sb.append("$pad  ${if (zh) "其他" else "Other"}: $otherC 段\n")
    }

    // 段权限
    val segPerm = ov.optJSONObject("segmentPermissions")
    if (segPerm != null) {
        header()
        val loadable = segPerm.optInt("loadable", 0)
        val readable = segPerm.optInt("readable", 0)
        val writable = segPerm.optInt("writable", 0)
        val executable = segPerm.optInt("executable", 0)
        sb.append("${pad}${if (zh) "段权限" else "Segment permissions"}:\n")
        sb.append("$pad  ${if (zh) "可加载" else "Loadable"}: $loadable, ${if (zh) "可读" else "Read"}: $readable, ${if (zh) "可写" else "Write"}: $writable, ${if (zh) "可执行" else "Exec"}: $executable\n")
    }

    // FLAGS 一键安全开关汇总（relro 是字符串，其余是布尔）
    val flags = ov.optJSONObject("flags")
    if (flags != null) {
        header()
        val pieces = mutableListOf<String>()
        fun addBool(key: String, zhLabel: String) {
            if (flags.has(key)) {
                val v = flags.opt(key)
                val on = when (v) {
                    is Boolean -> v
                    is String -> v.equals("true", true)
                    else -> false
                }
                if (on) pieces.add(zhLabel)
            }
        }
        val relro = flags.optString("relro", "")
        if (relro.isNotBlank()) pieces.add("RELRO:$relro")
        addBool("pie", if (zh) "PIE" else "PIE")
        addBool("nx", if (zh) "NX" else "NX")
        addBool("canary", if (zh) "Canary" else "Canary")
        addBool("fortify", if (zh) "FORTIFY" else "FORTIFY")
        addBool("cfi", if (zh) "CFI" else "CFI")
        addBool("antiDebug", if (zh) "反调试" else "anti-debug")
        addBool("rootDetect", if (zh) "Root检测" else "root-det")
        addBool("emulatorDetect", if (zh) "模拟器检测" else "emulator")
        addBool("dynLoad", if (zh) "动态加载" else "dlopen")
        addBool("sslPinning", if (zh) "SSL固定" else "SSL-pin")
        addBool("ollvm", if (zh) "OLLVM" else "OLLVM")
        addBool("strEncrypt", if (zh) "字符串加密" else "str-encrypt")
        addBool("initArray", if (zh) ".init_array" else ".init_array")
        addBool("textRel", if (zh) "TEXTREL" else "TEXTREL")
        sb.append("${pad}${if (zh) "安全标志汇总" else "Flag summary"}:\n")
        sb.append("$pad  " + (if (pieces.isEmpty()) (if (zh) "无" else "none") else pieces.joinToString(", ")) + "\n")
    }

    // 其余标量字段（非对象/数组）：中文映射 + 布尔化值
    val structuredKeys = setOf("neededLibraries", "attackSurface", "difficulty", "entropy",
        "segmentClass", "segmentPermissions", "flags")
    val shown = setOf("fileName", "size", "architecture", "bits", "elfType", "entryPoint",
        "endian", "sha256", "sha1", "md5", "compiler", "packer",
        "sectionCount", "functionCount", "symbolCount", "stringCount", "importCount",
        "exportCount", "securityFeatures", "cryptoFindings", "findings", "difficulty", "ok", "items")
    ov.keys().asSequence()
        .filter { it !in shown && it !in structuredKeys && !ov.isNull(it) }
        .filter { ov.opt(it) !is JSONObject && ov.opt(it) !is JSONArray }
        .forEach { k ->
            header()
            val v = ov.opt(k)
            val label = if (zh) fieldLabelCh(k) else k
            val vStr = when (v) {
                is Boolean -> if (v) (if (zh) "是" else "Yes") else (if (zh) "否" else "No")
                is Number -> if (k == "size") fmtBytes(v.toLong()) else v.toString()
                else -> v?.toString() ?: "-"
            }
            sb.append("$pad$label: $vStr\n")
        }
}

/** 判断字符串是否非空 */
private fun gh(s: String?): Boolean = !s.isNullOrBlank()

/** 组装 overview "其他信息" 的可读文字（供详细模式卡片显示；简洁模式直接写入 StringBuilder） */
private fun overviewExtrasText(ov: JSONObject, zh: Boolean): String {
    val sb = StringBuilder()
    describeOverviewExtras(ov, sb, zh)
    return sb.toString()
}

@Composable
private fun ExtraInfoText(ov: JSONObject, zh: Boolean) {
    val text = remember(ov, zh) { overviewExtrasText(ov, zh) }
    if (text.isNotBlank()) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** 字段名中文映射 */
private fun fieldLabelCh(k: String): String = when (k) {
    "timestamp" -> "时间戳"
    "compilerVersion" -> "编译器版本"
    "linkerVersion" -> "链接器版本"
    "debugInfo" -> "调试信息"
    "relocations" -> "重定位"
    "tls" -> "线程局部存储"
    "notes" -> "注释"
    "flags" -> "标志"
    "osAbi" -> "操作系统ABI"
    "abiVersion" -> "ABI版本"
    "machine" -> "机器类型"
    "linkFlags" -> "链接标志"
    "segmentCount" -> "段数量"
    "programHeaders" -> "程序头"
    "sections" -> "节区"
    "segments" -> "段"
    "libraries" -> "依赖库"
    "runpaths" -> "运行路径"
    "soname" -> "SO名称"
    "interpreter" -> "解释器"
    "baseAddr" -> "基址"
    "buildId" -> "Build ID"
    "stripped" -> "是否剥离符号"
    "totallyStripped" -> "符号几乎全无"
    "hasDebugInfo" -> "含调试信息"
    "hasJniOnLoad" -> "含JNI_OnLoad"
    "hasOriginalSectionHeaders" -> "保留节区头"
    "neededCount" -> "依赖库数"
    "dynsymCount" -> "动态符号数"
    "visibilityPct" -> "符号可见比例"
    "namedFunctionCount" -> "具名函数数"
    "jniCount" -> "JNI函数数"
    "elfTypeCode" -> "ELF类型编码"
    "architectureCode" -> "架构编码"
    "endianCode" -> "字节序编码"
    "hasDwarf" -> "含DWARF调试"
    "hasTextRel" -> "代码段可写"
    else -> k
}

// ============================================================
// 详细模式：结构化数据展示
// ============================================================

@Composable
private fun StructuredJsonView(text: String, zh: Boolean) {
    if (text.isBlank()) return
    val json = runCatching { JSONObject(text) }.getOrNull()
    if (json == null) { Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface, lineHeight = 16.sp); return }

    val ov = json.optJSONObject("overview")
    if (ov != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionCard(if (zh) "📦 基础属性" else "📦 Basics") { JsonKeyValues(ov, zh, listOf("fileName","size","architecture","bits","elfType","entryPoint","endian","sha256","sha1","md5","compiler","packer")) }
            val countKeys = listOf("sectionCount","functionCount","symbolCount","stringCount","importCount","exportCount").filter { ov.has(it) }
            if (countKeys.isNotEmpty()) { SectionCard(if (zh) "📊 结构与规模" else "📊 Structure") { MetricRowFull(*countKeys.map { k -> (if (zh) k.replace("Count","") else k.replace("Count","")) to ov.optInt(k, 0).toString() }.toTypedArray()) } }
            val sec = ov.optJSONArray("securityFeatures")
            if (sec != null && sec.length() > 0) {
                SectionCard(if (zh) "🔒 安全特性" else "🔒 Security") {
                    for (i in 0 until sec.length()) {
                        val s = sec.optJSONObject(i) ?: continue; val label = s.optString("label", s.optString("id", "?"))
                        val active = s.optBoolean("active", false); val desc = s.optString("description", "")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface); Text(if (active) (if (zh) "✓ 启用" else "✓ Yes") else (if (zh) "✗ 未启用" else "✗ No"), style = MaterialTheme.typography.bodySmall, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
                        if (desc.isNotBlank()) Text("  $desc", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
                    }
                }
            }
            val crypto = ov.optJSONArray("cryptoFindings")
            if (crypto != null && crypto.length() > 0) {
                SectionCard(if (zh) "🔐 加密特征" else "🔐 Crypto") {
                    for (i in 0 until crypto.length()) {
                        val c = crypto.optJSONObject(i) ?: continue; val name = c.optString("name", c.optString("algorithm", "?")); val count = c.optInt("count", c.optInt("matches", 0))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface); if (count > 0) Text("×$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            val shown = setOf("fileName","size","architecture","bits","elfType","entryPoint","endian","sha256","sha1","md5","compiler","packer","sectionCount","functionCount","symbolCount","stringCount","importCount","exportCount","securityFeatures","cryptoFindings","findings","difficulty","ok","items")
            val extra = ov.keys().asSequence().filter { it !in shown && !ov.isNull(it) }.toList()
            if (extra.isNotEmpty()) { SectionCard(if (zh) "📋 其他信息" else "📋 Others") { ExtraInfoText(ov, zh) } }
        }
        val extCrypto = json.optJSONArray("cryptoFindings")
        if (extCrypto != null && extCrypto.length() > 0) { StructuredCryptoCard(extCrypto, zh) }
        return
    }
    val items = json.optJSONArray("items")
    if (items != null && items.length() > 0) {
        ItemsTable(items, zh)
        return
    }
    val cryptoArr = json.optJSONArray("cryptoFindings") ?: json.optJSONArray("findings") ?: json.optJSONArray("scans")
    if (cryptoArr != null && cryptoArr.length() > 0) { StructuredCryptoCard(cryptoArr, zh); return }
    val keys = json.keys().asSequence().filter { it != "ok" && it != "pagination" }.toList()
    if (keys.isEmpty()) { Text(json.toString(2), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface); return }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        keys.forEach { k -> val v = json.opt(k); val vStr = when (v) { is JSONObject -> "{${v.length()} fields}\n${v.toString(2).take(500)}"; is org.json.JSONArray -> "[${v.length()} items]\n${(0 until v.length()).joinToString("\n") { i -> "  [$i] ${v.opt(i)}" }.take(500)}"; null -> "—"; else -> v.toString() }; Kv(k, vStr) }
    }
}

@Composable
private fun ItemsTable(items: JSONArray, zh: Boolean) {
    // 收集标量列(排除嵌套对象/数组), 最多 8 列
    val columns = remember(items.length()) {
        val cols = LinkedHashSet<String>()
        for (i in 0 until minOf(items.length(), 50)) {
            val o = items.optJSONObject(i) ?: continue
            val ks = o.keys()
            while (ks.hasNext() && cols.size < 8) {
                val k = ks.next()
                val v = o.opt(k)
                if (v != null && v !is JSONObject && v !is org.json.JSONArray) cols.add(k)
            }
            if (cols.size >= 8) break
        }
        cols.toList()
    }
    if (columns.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 0 until minOf(items.length(), 300)) {
                val item = items.opt(i)
                val line = when (item) {
                    is JSONObject -> item.toString()
                    is org.json.JSONArray -> "[${item.length()} sub-items]"
                    else -> item.toString()
                }
                Text("• $line", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    val colW = 130.dp
    val rows = minOf(items.length(), 300)
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Text(if (zh) "共 ${items.length()} 项 · 表格视图" else "${items.length()} items · table", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
        Row(Modifier.fillMaxWidth()) {
            columns.forEach { c -> Text(c, modifier = Modifier.width(colW).padding(horizontal = 4.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        androidx.compose.material3.HorizontalDivider()
        for (i in 0 until rows) {
            val o = items.optJSONObject(i)
            if (o == null) {
                Text("• ${items.opt(i)}", modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                continue
            }
            Row(Modifier.fillMaxWidth()) {
                columns.forEach { c ->
                    val v = o.opt(c)
                    Text(v?.toString() ?: "—", modifier = Modifier.width(colW).padding(horizontal = 4.dp, vertical = 1.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (items.length() > rows) Text(if (zh) "… 仅显示前 $rows 项（共 ${items.length()} 项）" else "… showing first $rows of ${items.length()}", modifier = Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StructuredCryptoCard(cryptoArr: JSONArray, zh: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(if (zh) "共 ${cryptoArr.length()} 项发现" else "${cryptoArr.length()} findings", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (i in 0 until cryptoArr.length()) {
            val c = cryptoArr.optJSONObject(i) ?: continue; val name = c.optString("name", c.optString("algorithm", c.optString("type", "?"))); val count = c.optInt("count", c.optInt("matches", 0)); val detail = c.optString("detail", c.optString("description", ""))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("• $name", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface); if (count > 0) Text("×$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
            if (detail.isNotBlank()) Text("  $detail", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label)
        }
    }
}

@Composable
private fun JsonKeyValues(json: JSONObject, zh: Boolean, keys: List<String>) {
    keys.filter { json.has(it) && !json.isNull(it) }.forEach { k -> val v = json.opt(k); val label = when (k) { "fileName" -> if (zh) "名称" else "Name"; "size" -> if (zh) "大小" else "Size"; "architecture" -> if (zh) "架构" else "Arch"; "bits" -> if (zh) "位数" else "Bits"; "elfType" -> if (zh) "类型" else "Type"; "entryPoint" -> if (zh) "入口" else "Entry"; "endian" -> if (zh) "字节序" else "Endian"; "sha256" -> "SHA256"; "sha1" -> "SHA1"; "md5" -> "MD5"; "compiler" -> if (zh) "编译器" else "Compiler"; "packer" -> if (zh) "加壳" else "Packer"; else -> k }; val vStr = when (v) { is Number -> { if (k == "size") fmtBytes(v.toLong()) else v.toString() }; is Boolean -> if (v) (if (zh) "是" else "Yes") else (if (zh) "否" else "No"); else -> v.toString() }; Kv(label, vStr) }
}

@Composable
private fun SectionCard(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(AppShape.sm), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.6f))) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary); content() }
    }
}

@Composable
private fun Kv(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun MetricRowFull(vararg pairs: Pair<String, String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { pairs.forEach { (label, value) -> Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary); Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppText.label) } } }
}

private fun fmtBytes(v: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB"); var u = 0; var value = v.toDouble()
    while (value >= 1024 && u < units.size - 1) { value /= 1024; u++ }
    return "%.1f %s".format(value, units[u])
}

/** 工作台顶层标签（IDA 风格）：可选带关闭按钮。 */
@Composable
private fun WbTab(label: String, selected: Boolean, onClose: (() -> Unit)? = null, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(AppShape.sm), color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
        Row(
            Modifier.clickable(onClick = onClick).padding(start = 8.dp, end = if (onClose != null) 2.dp else 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onClose != null) {
                // 22dp 的点击区手指基本点不中，放大到 40dp（图标仍保持小尺寸）
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "close", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun monoStyle() = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label)

/**
 * 十六进制视图：按偏移转储（纯 Java hexdump 工具，等宽显示，支持分页/跳转）。
 * 目标文件取当前任务主文件；若是 content:// 或为空，则提供文件路径输入。
 */
@Composable
private fun HexPane(state: WorkspaceState, zh: Boolean) {
    val ctx = LocalContext.current
    val task = state.currentTask()
    val scope = rememberCoroutineScope()
    var path by remember(task?.id) { mutableStateOf(task?.mainPath.orEmpty()) }
    var offsetText by remember { mutableStateOf("0") }
    var lengthText by remember { mutableStateOf("512") }
    var dump by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    // offset 用 Long：窗口读已经支持任意大文件，clamp 到 Int.MAX 会让 >2GB 的 APK/SO
    // 只能看前 2GB（原来整份读时这条永远走不到，现在走到了）。
    fun parseOffset(s: String): Long = runCatching {
        val v = s.trim()
        if (v.startsWith("0x", true)) v.substring(2).toLong(16) else v.toLong()
    }.getOrDefault(0L).coerceAtLeast(0L)

    fun load(off: Long) {
        val p = path.trim()
        if (p.isBlank()) { error = if (zh) "请先选择文件或填入绝对路径" else "Pick a file or enter an absolute path"; return }
        scope.safeLaunch {
            loading = true; error = ""
            val len = (lengthText.trim().toIntOrNull() ?: 512).coerceIn(16, 65536)
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val isUri = p.startsWith("content://")
                    val displayName = if (isUri) (android.net.Uri.parse(p).lastPathSegment ?: p) else java.io.File(p).name
                    // 随机访问窗口读：文件多大都只读 [off, off+len)，不再整份进内存。
                    val win = com.soreverse.mcp.core.HexSourceReader.readWindow(ctx, p, off, len)
                    val data = win.data
                    if (data == null) {
                        JSONObject().put("error", win.error.ifBlank { "file not found: $p" })
                    } else {
                        JSONObject()
                            .put("file", displayName)
                            .put("fileSize", win.totalSize)
                            .put("offset", win.offset)
                            .put("length", data.size)
                            .put("hexdump", com.soreverse.mcp.engine.standalone.HexDump.dump(data, win.offset, 0, data.size))
                    }
                }.getOrElse { e -> JSONObject().put("error", e.message ?: "hexdump failed") }
            }
            val e = res.optString("error")
            if (e.isNotBlank()) {
                error = e; dump = ""
            } else {
                dump = res.optString("hexdump")
                val at = res.optLong("offset")
                info = res.optString("file") + " · size=" + res.optLong("fileSize") + " · off=0x" + java.lang.Long.toHexString(at) + " · len=" + res.optInt("length")
                offsetText = "0x" + java.lang.Long.toHexString(at)
            }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().padding(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = offsetText, onValueChange = { offsetText = it }, label = { Text("offset", fontSize = AppText.label) }, singleLine = true, modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label))
            OutlinedTextField(value = lengthText, onValueChange = { lengthText = it }, label = { Text("len", fontSize = AppText.label) }, singleLine = true, modifier = Modifier.width(76.dp), textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label))
            TextButton(onClick = { load(parseOffset(offsetText)) }, enabled = !loading) { Text(if (zh) "转储" else "Dump", fontSize = AppText.label) }
        }
        if (path.isBlank() || path.startsWith("content://")) {
            OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text(if (zh) "文件绝对路径" else "Absolute file path", fontSize = AppText.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label))
        }
        Spacer(Modifier.size(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val step = (lengthText.trim().toIntOrNull() ?: 512).coerceIn(16, 65536)
            TextButton(onClick = { load((parseOffset(offsetText) - step).coerceAtLeast(0L)) }, enabled = !loading) { Text("◀", fontSize = AppText.label) }
            TextButton(onClick = { load(0L) }, enabled = !loading) { Text(if (zh) "顶部" else "Top", fontSize = AppText.label) }
            TextButton(onClick = { load(parseOffset(offsetText) + step) }, enabled = !loading) { Text("▶", fontSize = AppText.label) }
            AddrSectionsMenu(ctx, path, zh) { at -> offsetText = "0x" + java.lang.Long.toHexString(at); load(at) }
            Spacer(Modifier.weight(1f))
            if (loading) CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp)
            Text(info, style = monoStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.size(4.dp))
        Surface(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(AppShape.sm), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)) {
            if (dump.isBlank()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (zh) "点「转储」加载数据" else "Tap Dump to load", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(6.dp)) {
                    items(dump.split("\n")) { line -> HexLine(line) }
                }
            }
        }
    }
}

/** 单行 hexdump：偏移 / 字节 / ASCII 三段分色（优先走语法高亮）。 */
@Composable
private fun HexLine(line: String) {
    if (line.isBlank()) { Spacer(Modifier.height(2.dp)); return }
    val hl = highlightHexLine(line)
    if (hl != null) { Text(hl, style = monoStyle()); return }
    val parts = line.split(CodeRe.ws2, limit = 3)
    Row(Modifier.fillMaxWidth()) {
        Text(parts.getOrElse(0) { "" }, style = monoStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (parts.size > 1) { Spacer(Modifier.size(8.dp)); Text(parts[1], style = monoStyle(), color = MaterialTheme.colorScheme.primary) }
        if (parts.size > 2) { Spacer(Modifier.size(8.dp)); Text(parts[2], style = monoStyle(), color = MaterialTheme.colorScheme.onSurface) }
    }
}

/** 单行 hexdump 的等宽分色（偏移 / 字节 / ASCII）；不像 hexdump 行则返回 null。 */
@Composable
private fun highlightHexLine(line: String): AnnotatedString? {
    val parts = line.split(CodeRe.ws2, limit = 3)
    if (parts.size < 2 || !CodeRe.hexOffset.matches(parts[0])) return null
    val offColor = MaterialTheme.colorScheme.onSurfaceVariant
    val hexColor = MaterialTheme.colorScheme.primary
    val ascColor = MaterialTheme.colorScheme.onSurface
    return buildAnnotatedString {
        withStyle(SpanStyle(color = offColor, fontFamily = FontFamily.Monospace)) { append(parts[0]) }
        append("  ")
        withStyle(SpanStyle(color = hexColor, fontFamily = FontFamily.Monospace)) { append(parts[1]) }
        if (parts.size > 2) {
            append("  ")
            withStyle(SpanStyle(color = ascColor, fontFamily = FontFamily.Monospace)) { append(parts[2]) }
        }
    }
}

private data class TreeCat(val key: String, val zh: String, val en: String)

private val treeCats = listOf(
    TreeCat("sections", "节区", "Sections"),
    TreeCat("symbols", "符号", "Symbols"),
    TreeCat("functions", "函数", "Functions"),
    TreeCat("strings", "字符串", "Strings"),
    TreeCat("imports", "导入", "Imports"),
)

/** 容错提取列表类返回里的名字/地址。 */
private fun extractNames(o: JSONObject?): List<String> {
    if (o == null) return emptyList()
    val arr = o.optJSONArray("items") ?: o.optJSONArray("values") ?: o.optJSONArray("list")
        ?: o.optJSONArray("entries") ?: o.optJSONArray("data") ?: o.optJSONArray("result") ?: return emptyList()
    val out = ArrayList<String>(arr.length())
    for (i in 0 until arr.length()) {
        when (val v = arr.opt(i)) {
            is String -> out.add(v)
            is JSONObject -> {
                val n = v.optString("name").ifBlank { v.optString("va").ifBlank { v.optString("address").ifBlank { v.optString("id") } } }
                if (n.isNotBlank()) out.add(n)
            }
            else -> {}
        }
    }
    return out
}

/** 反汇编单行：地址 / 助记符 / 寄存器 / 立即数 / 注释 分色（IDA 风格）。 */
@Composable
private fun DisasmLine(line: String) {
    if (line.isBlank()) { Spacer(Modifier.height(2.dp)); return }
    val cs = MaterialTheme.colorScheme
    val out = buildAnnotatedString {
        val ci = line.indexOf(';')
        val code = if (ci >= 0) line.substring(0, ci) else line
        val comment = if (ci >= 0) line.substring(ci) else ""
        var first = true
        val tokens = code.split(" ")
        tokens.forEachIndexed { ti, tk ->
            if (ti > 0) append(" ")
            if (tk.isEmpty()) return@forEachIndexed
            val isAlpha = CodeRe.mnemonic.matches(tk)
            val color = when {
                CodeRe.addrTok.matches(tk) -> cs.onSurfaceVariant
                tk.startsWith("#") || CodeRe.hexImm.matches(tk) -> cs.secondary
                CodeRe.regTok.matches(tk) -> cs.tertiary
                first && isAlpha -> cs.primary
                else -> cs.onSurface
            }
            withStyle(SpanStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = AppText.body, fontWeight = if (first && isAlpha) FontWeight.SemiBold else FontWeight.Normal)) { append(tk) }
            if (isAlpha) first = false
        }
        if (comment.isNotEmpty()) {
            withStyle(SpanStyle(color = cs.onSurfaceVariant.copy(alpha = 0.55f), fontFamily = FontFamily.Monospace, fontSize = AppText.body)) { append(comment) }
        }
    }
    Text(out, style = monoStyle())
}

// ============================================================
// 分析页 · 仿 Exbin 布局的导航栏 / 顶部条 / 各视图
// ============================================================

/** 列表行（由引擎 JSON 归一化而来，供 CardRow 渲染）。 */
private data class AnalysisRow(
    val key: String,
    val title: String,
    val meta: String,
    val va: String,
    val text: String,
    val enc: String = "",
    val sec: String = "",
    val len: Int = -1,
    /** 副标题（Exbin item_detail 的 tv_subtitle：签名 / 节区 / N bytes）。 */
    val sub: String = "",
    /** 右侧来源 chip（Exbin item_detail 的 tv_type：Symbol / LinearSweep）。 */
    val badge: String = "",
)


private fun analysisViewLabel(view: String, zh: Boolean): String =
    analysisNavItems.firstOrNull { it.key == view }?.let { if (zh) it.short else it.en } ?: view

private fun analysisViewIcon(view: String): ImageVector =
    analysisNavItems.firstOrNull { it.key == view }?.icon ?: Icons.Filled.ListAlt

// ───────────────────────── 通用小工具 ─────────────────────────

/** 工具页标题行（与 ToolPageScaffold 同一视觉：名称 + 说明）。 */
@Composable
private fun ToolPageHeader(title: String, hint: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            fontSize = AppText.bodyStrong,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
        )
        Text(
            hint,
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 小号动作按钮（Exbin 风：圆角 + 1dp 描边 + 无阴影）。 */
/**
 * Exbin `XRefTabFragment.createTabButton` 的等价实现：等宽、高 36dp、圆角、选中用 primaryContainer
 * （旧实现用流式 chip + 行尾文字按钮，窄屏会挤压、也抄不出 Exbin 的页签观感）。
 */
@Composable
private fun XrefTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AppShape.sm)
    Box(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .height(36.dp)
            .clip(shape)
            .background(if (selected) cs.primaryContainer else cs.surfaceVariant.copy(alpha = 0.35f))
            .border(
                BorderStroke(1.dp, if (selected) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant),
                shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = AppText.bodyStrong,
            fontWeight = FontWeight.Medium,
            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 次要动作按钮 —— M3 [OutlinedButton]（active 时用 [FilledTonalButton] 表示"当前选中/可切换状态"）。
 * 旧实现是自绘 Surface + 11sp 文字，窄屏会被压成省略号（用户反馈过"文字显示不全"）；M3 按钮自带内边距与最小高度。
 */
@Composable
private fun SmallAction(
    label: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    active: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
    val body: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(6.dp))
        } else if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    if (active) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 40.dp),
            contentPadding = contentPadding,
            content = body,
        )
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 40.dp),
            contentPadding = contentPadding,
            content = body,
        )
    }
}

/** Explorer So `GlowButton` 式主操作按钮：整宽、56dp、主色。 */
@Composable
private fun BigActionButton(
    label: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Button(
        onClick = { if (enabled && !loading) onClick() },
        enabled = enabled && !loading,
        shape = RoundedCornerShape(AppShape.md),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(8.dp))
        } else if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
        }
        Text(label, style = MaterialTheme.typography.titleMedium, fontSize = AppText.bodyStrong, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AnalysisLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun AnalysisEmptyState(
    title: String,
    hint: String,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EmptyArt()
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontSize = AppText.title,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                fontSize = AppText.body,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (primaryLabel != null && onPrimary != null) SmallAction(primaryLabel, onClick = onPrimary)
                if (secondaryLabel != null && onSecondary != null) SmallAction(secondaryLabel, onClick = onSecondary)
            }
        }
    }
}

/** 错误横幅（把引擎 error.message 明确显示出来，而不是只留空白）。 */
@Composable
private fun AnalysisErrorBanner(message: String) {
    if (message.isBlank()) return
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(AppShape.sm))
            .background(cs.errorContainer.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.Warning, null, tint = cs.error, modifier = Modifier.size(15.dp))
        Text(
            message,
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            color = cs.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun copyToClipboard(context: android.content.Context, text: String, zh: Boolean) {
    if (text.isBlank()) return
    runCatching {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("taffy", text))
    }
    val shown = text.take(60)
    Toast.makeText(context, if (zh) "已复制：$shown" else "Copied: $shown", Toast.LENGTH_SHORT).show()
}

private fun errJson(message: String): String = JSONObject()
    .put("ok", false)
    .put("error", JSONObject().put("code", "TAFFY_UI_ERROR").put("message", message))
    .toString()

/** 从引擎返回的 JSON 里取出 error.message（无错返回空串）。 */
/** org.json 的 optString 遇到 JSON null 会返回字面量 "null"，这里统一洗掉。 */
private fun String?.cleanNull(): String =
    if (this == null || this == "null" || this == "None" || this == "undefined") "" else this

private fun errMessageOf(json: String?): String {
    if (json.isNullOrBlank()) return ""
    val o = runCatching { JSONObject(json) }.getOrNull() ?: return ""
    if (o.optBoolean("ok", true)) return ""
    return o.optJSONObject("error")?.optString("message").orEmpty().cleanNull()
        .ifBlank { o.optJSONObject("error")?.optString("code").orEmpty().cleanNull() }
        .ifBlank { o.optString("message").cleanNull() }
}

private fun buildMeta(addr: String, size: Long, kind: String): String {
    val parts = ArrayList<String>(3)
    if (addr.isNotBlank()) parts.add(addr)
    if (size >= 0L) parts.add("$size B")
    if (kind.isNotBlank()) parts.add(kind)
    return parts.joinToString(" · ")
}

/** 引擎 JSON → 归一化列表行（兼容 items / functions 两种数组字段）。 */
private fun rowsOf(json: String?, view: String): List<AnalysisRow> {
    if (json.isNullOrBlank()) return emptyList()
    val o = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
    val arr = o.optJSONArray("items") ?: o.optJSONArray("functions") ?: return emptyList()
    val out = ArrayList<AnalysisRow>(arr.length())
    for (i in 0 until arr.length()) {
        val it = arr.optJSONObject(i) ?: continue
        val loc = it.optString("locator")
        when (view) {
            "functions" -> out.add(
                AnalysisRow(
                    key = "f$i|$loc",
                    title = it.optString("name").ifBlank { it.optString("startAddr") }.ifBlank { "func $i" },
                    meta = buildMeta(
                        it.optString("startAddr").ifBlank { it.optString("addr") },
                        it.optLong("size", -1L),
                        it.optString("kind").ifBlank { it.optString("section") },
                    ),
                    va = it.optString("startAddr").ifBlank { it.optString("addr") },
                    text = it.optString("name"),
                ),
            )
            "strings" -> out.add(
                AnalysisRow(
                    key = "s$i|$loc",
                    title = it.optString("value").ifBlank { "(空)" },
                    meta = buildMeta(
                        it.optString("offset"),
                        it.optLong("length", -1L),
                        it.optString("encoding").ifBlank { it.optString("section") },
                    ),
                    va = it.optString("offset"),
                    text = it.optString("value"),
                ),
            )
            "sections" -> out.add(
                AnalysisRow(
                    key = "sec$i|$loc",
                    title = it.optString("name").ifBlank { "section $i" },
                    meta = buildMeta(
                        it.optString("addr").ifBlank { it.optString("virtualAddr") },
                        it.optLong("size", -1L),
                        it.optString("flags").ifBlank { it.optString("type") },
                    ),
                    va = it.optString("addr").ifBlank { it.optString("virtualAddr") },
                    text = it.optString("name"),
                ),
            )
            "imports" -> out.add(
                AnalysisRow(
                    key = "i$i|$loc",
                    title = it.optString("symbol").ifBlank { it.optString("name") },
                    meta = buildMeta(
                        "",
                        -1L,
                        listOf(it.optString("type"), it.optString("bind"), it.optString("section"))
                            .filter { s -> s.isNotBlank() }.joinToString(" / "),
                    ),
                    va = "",
                    text = it.optString("symbol"),
                ),
            )
            else -> out.add(
                AnalysisRow(
                    key = "g$i|$loc",
                    title = it.optString("name").ifBlank { it.optString("symbol") }
                        .ifBlank { it.optString("value") }.ifBlank { "item ${i + 1}" },
                    meta = buildMeta(
                        it.optString("value").ifBlank { it.optString("startAddr") },
                        it.optLong("size", -1L),
                        it.optString("type").ifBlank { it.optString("bind") }
                            .ifBlank { it.optString("visibility") },
                    ),
                    va = it.optString("value").ifBlank { it.optString("startAddr") },
                    text = it.optString("name").ifBlank { it.optString("symbol") },
                ),
            )
        }
    }
    return out
}

// ───────────────────────── 取数（均在工作区内，失败一律落成 error JSON） ─────────────────────────

private fun rawListCall(
    context: android.content.Context,
    ws: String,
    view: String,
    prefix: String,
    limit: Int,
): JSONObject = when (view) {
    "functions" -> EngineProvider.get(context).rzFunctions(ws, "", limit)
    else -> EngineProvider.get(context).list(ws, "", view, prefix, limit)
}

/** 列表视图统一取数（带 viewCache 去重：已有缓存则不发请求）。 */
private suspend fun loadListCache(
    context: android.content.Context,
    tools: ToolPagesState,
    view: String,
    ws: String,
    cacheKey: String,
    limit: Int,
    prefix: String = "",
) {
    if (ws.isBlank()) return
    if (tools.viewCache.containsKey(cacheKey)) return
    tools.viewLoading = cacheKey
    val r = withContext(Dispatchers.IO) {
        runCatchingCancellable { rawListCall(context, ws, view, prefix, limit) }.getOrNull()
    }
    tools.viewLoading = ""
    tools.cacheView(
        cacheKey,
        r?.toString() ?: errJson("失败：引擎无响应"),
    )
}

private suspend fun fetchDisasm(
    context: android.content.Context,
    tools: ToolPagesState,
    zh: Boolean,
    ws: String,
    target: String,
    key: String,
    limit: Int,
) {
    if (ws.isBlank() || target.isBlank()) return
    tools.viewLoading = key
    val annotate = tools.disasmAnnotate
    val r = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            EngineProvider.get(context).disasm(ws, "", target, limit, "", 0, 0, 65536, "", null, "auto", annotate)
        }.getOrNull()
    }
    tools.viewLoading = ""
    tools.disasmKey = key
    tools.disasmJson = r?.toString()
        ?: errJson(if (zh) "反汇编失败：引擎无响应" else "disassembly failed: engine did not respond")
}

private suspend fun fetchPseudo(
    context: android.content.Context,
    tools: ToolPagesState,
    zh: Boolean,
    ws: String,
    target: String,
    key: String,
    engineMode: String = "auto",
) {
    if (ws.isBlank() || target.isBlank()) return
    tools.viewLoading = key
    // 统一走 taffy_so_decompile 工具：支持 ghidra(pdg) / native(pdc) / java(纯 Kotlin 启发式) / auto 降级
    val r = callMcpTool(context, "taffy_so_decompile", JSONObject()
        .put("workspaceId", ws)
        .put("locator", target)
        .put("strict", engineMode == "ghidra")
        .put("engine", engineMode))
    tools.viewLoading = ""
    tools.pseudoKey = key
    tools.pseudoJson = r?.toString()
        ?: errJson(if (zh) "反编译失败：引擎无响应" else "decompile failed: engine did not respond")
}

/** CFG 查询：locator 必须是函数入口（符号名或 hex VA）。错误 JSON 会原样透传给画布。 */
private fun loadCfg(
    context: android.content.Context,
    tools: ToolPagesState,
    zh: Boolean,
    scope: CoroutineScope,
    target: String,
) {
    val ws = tools.sharedWorkspaceId
    if (ws.isBlank() || target.isBlank()) return
    val key = "$ws|$target"
    val token = java.util.UUID.randomUUID().toString()
    tools.cfgReqToken = token
    tools.cfgKey = key
    tools.cfgTarget = target
    tools.cfgVisible = true
    scope.safeLaunch {
        tools.cfgLoading = true
        tools.cfgJson = ""
        val r = withContext(Dispatchers.IO) {
            runCatchingCancellable { EngineProvider.get(context).rzCfg(ws, "", target) }.getOrNull()
        }
        // 只有最新的请求能回写：连点两个函数时 A 的请求可能晚于 B 完成，
        // 旧实现会把 A 的图写进 B 的页面，而且"是否需要重取"的判定还会因此成立而不再自愈。
        if (tools.cfgReqToken != token) return@safeLaunch
        tools.cfgLoading = false
        tools.cfgJson = r?.toString()
            ?: errJson(if (zh) "CFG 查询失败：引擎无响应" else "CFG query failed: engine did not respond")
    }
}

private fun funcVaAt(arr: JSONArray?, i: Int): String {
    val o = arr?.optJSONObject(i) ?: return ""
    return o.optString("startAddr").ifBlank { o.optString("addr") }
}

private fun funcNameAt(arr: JSONArray?, i: Int): String {
    val o = arr?.optJSONObject(i) ?: return ""
    return o.optString("name").ifBlank { funcVaAt(arr, i) }
}

/**
 * 入口点兜底：优先「ELF 入口点恰好是某个函数入口」，其次「函数列表第一个」（rizin 已识别，必然能出图），
 * 函数列表为空时才试「ELF 入口点本身」，最后「list(functions) 第一项」。
 * 旧顺序会先拿入口点跑一遍 rzCfg 验证 —— 那是又一次 3~10 秒的全量分析，而入口点不在函数列表里时它多半也失败。
 */
private suspend fun resolveCfgEntry(
    context: android.content.Context,
    tools: ToolPagesState,
): Pair<String, String>? = withContext<Pair<String, String>?>(Dispatchers.IO) {
    val ws = tools.sharedWorkspaceId
    if (ws.isBlank()) return@withContext null
    val engine = EngineProvider.get(context)
    val funcs = runCatching { engine.rzFunctions(ws, "", 160) }.getOrNull()?.optJSONArray("functions")
    val entry = runCatching { engine.readElf(ws, "") }.getOrNull()?.optString("entryPoint").orEmpty()

    if (entry.isNotBlank() && funcs != null) {
        for (i in 0 until funcs.length()) {
            val va = funcVaAt(funcs, i)
            if (va.isNotBlank() && va.equals(entry, ignoreCase = true)) {
                return@withContext (funcNameAt(funcs, i) to va)
            }
        }
    }
    if (funcs != null && funcs.length() > 0) {
        val va = funcVaAt(funcs, 0)
        if (va.isNotBlank()) return@withContext (funcNameAt(funcs, 0) to va)
    }
    if (entry.isNotBlank()) {
        val r = runCatching { engine.rzCfg(ws, "", entry) }.getOrNull()
        if (r != null && r.optBoolean("ok", false)) return@withContext (entry to entry)
    }
    val item = runCatching { engine.list(ws, "", "functions", "", 1) }.getOrNull()
        ?.optJSONArray("items")?.optJSONObject(0)
    if (item != null) {
        val va = item.optString("startAddr")
        return@withContext (item.optString("name").ifBlank { va } to va)
    }
    null
}

// ───────────────────────── 计算器（内置高精度计算引擎 taffy_calculate 的 UI） ─────────────────────────

private data class CalcField(val key: String, val label: String, val kind: String, val options: List<String> = emptyList(), val placeholder: String = "")

private fun calcOpLabel(op: String): String = when (op) {
    "add" -> "+"; "subtract" -> "−"; "multiply" -> "×"; "division" -> "÷"; "sum" -> "Σ"; "modulo" -> "%"
    "floor" -> "⌊⌋"; "ceiling" -> "⌈⌉"; "round" -> "≈"
    "mean" -> "均值"; "median" -> "中位"; "min" -> "最小"; "max" -> "最大"
    "sin" -> "sin"; "cos" -> "cos"; "tan" -> "tan"
    "int_convert" -> "进制"; "bitwise" -> "位运算"; "endian_swap" -> "端序"; "ieee754_convert" -> "IEEE754"
    "crypto_calc" -> "哈希/CRC"; "data_codec" -> "编解码"
    else -> op
}

private fun calcFieldsFor(op: String): List<CalcField> = when (op) {
    "add", "multiply" -> listOf(CalcField("firstNumber", "第一数", "num"), CalcField("secondNumber", "第二数", "num"))
    "subtract" -> listOf(CalcField("minuend", "被减数", "num"), CalcField("subtrahend", "减数", "num"))
    "division", "modulo" -> listOf(CalcField("numerator", "被除数", "num"), CalcField("denominator", "除数", "num"))
    "sum", "mean", "median", "mode", "min", "max" -> listOf(CalcField("numbers", "数字数组", "arr", placeholder = "1, 2, 3, 0x10"))
    "floor", "ceiling", "round", "sin", "cos", "tan", "arcsin", "arccos", "arctan", "radiansToDegrees", "degreesToRadians" ->
        listOf(CalcField("number", "数值", "num"))
    "int_convert" -> listOf(CalcField("value", "单值", "str", placeholder = "0x1A / -42"), CalcField("values", "多值(逗号分隔)", "arrStr", placeholder = "0x1A, 12345"))
    "bitwise" -> listOf(
        CalcField("operation", "运算", "enum", listOf("and", "or", "xor", "not", "shl", "shr", "sar", "rol", "ror")),
        CalcField("a", "a", "str", placeholder = "0x1234"), CalcField("b", "b", "str", placeholder = "0x5A"),
        CalcField("bitWidth", "位宽", "enum", listOf("8", "16", "32", "64")))
    "endian_swap" -> listOf(CalcField("value", "值 / hex", "str", placeholder = "0x12345678"), CalcField("widthBytes", "字节数", "int", placeholder = "2/4/8"))
    "ieee754_convert" -> listOf(
        CalcField("value", "浮点 / hex", "str", placeholder = "3.14159 / 0x3f800000"),
        CalcField("precision", "精度", "enum", listOf("both", "float32", "float64")))
    "crypto_calc" -> listOf(
        CalcField("action", "动作", "enum", listOf("hash", "crc32", "crc16", "mod_pow", "mod_inverse", "gcd")),
        CalcField("algorithm", "哈希算法", "enum", listOf("md5", "sha1", "sha256")),
        CalcField("data", "数据", "str"), CalcField("inputFormat", "数据格式", "enum", listOf("text", "hex")),
        CalcField("crcVariant", "CRC16 变体", "enum", listOf("modbus", "ccitt")),
        CalcField("a", "a", "str"), CalcField("b", "b", "str"), CalcField("modulus", "模数", "str"))
    "data_codec" -> listOf(
        CalcField("action", "动作", "enum", listOf("to_base64", "from_base64", "to_hex", "from_hex", "url_encode", "url_decode")),
        CalcField("input", "输入", "str"), CalcField("format", "格式", "enum", listOf("text", "hex")),
        CalcField("urlSafe", "URL-safe", "enum", listOf("false", "true")))
    else -> emptyList()
}

@Composable
private fun CalcView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var op by remember { mutableStateOf("add") }
    var inputs by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val fields = remember(op) { calcFieldsFor(op) }

    fun run() {
        val args = JSONObject().put("op", op)
        for (f in fields) {
            val v = inputs[f.key].orEmpty().trim()
            if (v.isBlank()) continue
            when (f.kind) {
                "num" -> v.toDoubleOrNull()?.let { args.put(f.key, it) }
                "int" -> v.toIntOrNull()?.let { args.put(f.key, it) }
                "bool" -> args.put(f.key, v == "true")
                "arr" -> {
                    val a = JSONArray()
                    v.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { t -> a.put(t.toDoubleOrNull() ?: t) }
                    args.put(f.key, a)
                }
                "arrStr" -> {
                    val a = JSONArray()
                    v.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { t -> a.put(t) }
                    args.put(f.key, a)
                }
                else -> args.put(f.key, v)
            }
        }
        scope.safeLaunch {
            loading = true; error = ""; result = ""
            val r = callMcpTool(context, "taffy_calculate", args)
            loading = false
            if (r == null) error = if (zh) "计算失败：引擎无响应" else "calc failed: no response"
            else if (!r.optBoolean("ok", true)) error = r.optString("error").ifBlank { r.optString("message") }
            else result = r.toString(2)
        }
    }

    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "add", "subtract", "multiply", "division", "sum", "modulo", "floor", "ceiling", "round",
                "mean", "median", "min", "max", "sin", "cos", "tan",
                "int_convert", "bitwise", "endian_swap", "ieee754_convert", "crypto_calc", "data_codec",
            ).forEach { o -> TabChip(calcOpLabel(o), selected = o == op) { op = o } }
        }
        Spacer(Modifier.size(8.dp))
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            fields.forEach { f ->
                if (f.kind == "enum") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(f.label, style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant, modifier = Modifier.width(64.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val cur = inputs[f.key].orEmpty().ifBlank { f.options.first() }
                            f.options.forEach { o -> TabChip(o, selected = cur == o) { inputs = inputs + (f.key to o) } }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = inputs[f.key].orEmpty(),
                        onValueChange = { inputs = inputs + (f.key to it) },
                        singleLine = f.kind != "arr" && f.kind != "arrStr",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(AppShape.sm),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                        label = { Text(f.label, fontSize = AppText.label) },
                        placeholder = {
                            if (f.placeholder.isNotBlank()) Text(f.placeholder, style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label), color = cs.onSurfaceVariant)
                        },
                    )
                }
            }
            Spacer(Modifier.size(4.dp))
            BigActionButton(if (zh) "计算" else "Calc", loading = loading) { run() }
            Spacer(Modifier.size(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete) { inputs = emptyMap(); result = ""; error = "" }
                SmallAction(if (zh) "复制结果" else "Copy", enabled = result.isNotBlank()) { copyToClipboard(context, result, zh) }
            }
            if (error.isNotBlank()) { Spacer(Modifier.size(4.dp)); AnalysisErrorBanner(error) }
            if (result.isNotBlank()) {
                Spacer(Modifier.size(6.dp))
                ToolResultBlock(if (zh) "结果" else "Result", result, zh = zh, onCopy = { copyToClipboard(context, result, zh) })
            }
        }
    }
}

// ───────────────────────── iApp v3 解密（内置 taffy_iapp_decrypt 的 UI） ─────────────────────────

@Composable
private fun IappView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var apkPath by rememberSaveable { mutableStateOf("") }
    var soPath by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun run(action: String) {
        val args = JSONObject().put("action", action)
        if (apkPath.isNotBlank()) args.put("path", apkPath.trim())
        if (soPath.isNotBlank()) args.put("soPath", soPath.trim())
        scope.safeLaunch {
            loading = true; error = ""; result = ""
            val r = callMcpTool(context, "taffy_iapp_decrypt", args)
            loading = false
            when {
                r == null -> error = if (zh) "解密服务无响应" else "no response"
                !r.optBoolean("ok", true) -> error = r.optString("error").ifBlank { r.optString("message") }
                else -> result = r.toString(2)
            }
        }
    }

    ToolPageScaffold(
        title = if (zh) "iApp v3 解密" else "iApp v3 decrypt",
        hint = if (zh) "外层 AES-CBC 容器 + 内层成员源码" else "AES-CBC container + inner sources",
        actions = {
            SmallAction(if (zh) "提取参数" else "Extract", enabled = !loading) { run("extract") }
            SmallAction(if (zh) "复制结果" else "Copy", enabled = result.isNotBlank()) { copyToClipboard(context, result, zh) }
        },
        content = {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (zh) "解密 iApp v3 打包 APK 的 assets/lib.so（外层 AES-CBC 容器 + 内层成员源码）。先「提取参数」再「解密导出」。"
                    else "Decrypt iApp v3 packed assets/lib.so. Run Extract first, then Decrypt.",
                    style = MaterialTheme.typography.bodySmall, fontSize = AppText.label, color = cs.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = apkPath, onValueChange = { apkPath = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp), shape = RoundedCornerShape(AppShape.sm),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                    label = { Text(if (zh) "APK 绝对路径" else "APK path", fontSize = AppText.label) },
                )
                OutlinedTextField(
                    value = soPath, onValueChange = { soPath = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp), shape = RoundedCornerShape(AppShape.sm),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                    label = { Text(if (zh) "lib.so 路径（可选，缺省取 APK 内 assets/lib.so）" else "lib.so path (optional)", fontSize = AppText.label) },
                )
                BigActionButton(
                    label = if (zh) "解密导出" else "Decrypt",
                    enabled = apkPath.isNotBlank() || soPath.isNotBlank(),
                    loading = loading,
                ) { run("decrypt") }
                if (error.isNotBlank()) AnalysisErrorBanner(error)
                if (result.isNotBlank()) ToolResultBlock(if (zh) "结果" else "Result", result, zh = zh, onCopy = { copyToClipboard(context, result, zh) })
            }
        },
    )
}

// ───────────────────── 导航（域 → 工具，两级；工具内的各视图用页内 chip 切换） ─────────────────────

/** 主页页签：完全对齐 Explorer So DetailPagerAdapter（函数/节区/符号/导入/依赖库/重定位/字符串/数据/ELF 头）。 */
private val analysisHomeTabs = listOf(
    "functions", "sections", "symbols", "imports", "libraries", "relocs",
    "strings", "data", "elfhdr",
)
private val analysisHomeTabKeys = analysisHomeTabs.toSet()

/** 对齐 Explorer So 的 TabLayout：可滚动页签，选中=主色加粗。 */
@Composable
private fun AnalysisTabRow(items: List<String>, current: String, zh: Boolean, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    ScrollableTabRow(
        selectedTabIndex = items.indexOf(current).coerceAtLeast(0),
        edgePadding = 8.dp,
        containerColor = cs.surface,
        contentColor = cs.primary,
        divider = {},
    ) {
        items.forEach { k ->
            Tab(
                selected = k == current,
                onClick = { onPick(k) },
                text = {
                    Text(
                        analysisViewLabel(k, zh),
                        fontSize = AppText.bodyStrong,
                        fontWeight = if (k == current) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (k == current) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

/**
 * 筛选 / 切换 chip —— 直接用 M3 [FilterChip]（Exbin 的筛选一律是 Material 组件）。
 * 旧实现是自绘胶囊（主色 15% 底 + 描边），观感与 M3 不一致、也不符合 Exbin 的组件选型。
 */
@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}



/**
 * 侧栏条目：完全对齐 Explorer So `@menu/menu_so_detail_nav` 的六项
 * （主页 / 搜索 / 虚表 / 调用图 / 交叉引用 / 返回）。
 *
 * Explorer So 把「地址查看 / 快速跳转 / 全量分析 / 全局伪 C / 静态数据流追踪」放在 toolbar ⋮ 菜单里，
 * 塔菲沿用同一范式：Exbin 没有的分析页（加固 / 脱壳 / 导出 / Flutter / AI / 转码 …）只在 ⋮ 菜单出现，
 * 侧栏与主页页签保持与 Exbin 一一对应。
 */
private val analysisRailItems = listOf("home", "dexindex", "search", "vtable", "callgraph", "xrefs", "settings", "back")

/**
 * 左侧导航栏：对齐 Explorer So 的 NavigationRailView
 * （宽 80dp、labelVisibilityMode=labeled、图标 24dp + 文字在下、选中 pill = secondaryContainer、
 * 选中 tint = primary / 未选 = onSurfaceVariant、menuGravity=top、推开式）。
 */
@Composable
private fun AnalysisRail(
    current: String,
    zh: Boolean,
    onPick: (String) -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit,
) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        analysisRailItems.forEach { k ->
            val isBack = k == "back"
            val selected = if (k == "home") current == "home" || current in analysisHomeTabKeys
            else !isBack && k == current
            NavigationRailItem(
                selected = selected,
                onClick = {
                    if (isBack) {
                        onLeave()
                    } else {
                        onPick(if (k == "home") "functions" else k)
                        onClose()
                    }
                },
                icon = { Icon(analysisViewIcon(k), null) },
                label = {
                    Text(
                        analysisViewLabel(k, zh),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
            )
        }
    }
}

/** 顶栏下方「文件 / 任务」小条（Explorer So 在进入详情前已选好文件；塔菲在此提供入口）。 */
@Composable
private fun AnalysisFileBar(state: WorkspaceState, zh: Boolean, onOpenTask: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WorkspacePicker(state, zh)
        TaskChip(state, zh, onOpenTask)
    }
}

// ══════════════════ 分析页导航（完全复刻 Explorer So SoDetailActivity） ══════════════════

/**
 * ⋮ 溢出菜单里的塔菲自有分析页（Explorer So 没有这些页，因此不在侧栏/页签里单列）。
 * 与 Exbin 把「地址查看 / 快速跳转 / 全量分析 / 全局伪 C / 静态数据流追踪」放进 toolbar 菜单同一范式。
 */
private val analysisOverflowViews = listOf(
    "hardening", "unpack", "export", "flutter", "analyze", "edit", "calc", "iapp", "ollvm",
    "hex", "results", "tools", "funcdetail", "funcinfo", "comments", "funcsig",
    "asm", "insnexp", "regs", "asm2c", "asm2flow", "base", "demangle", "strdec", "xor", "bytediff", "strcipher", "obfscan", "agentrun",
    // 上一批的 sodiff 漏登记在这里 → 视图存在但菜单点不到，本轮补上
    "sodiff", "dexindex",
)

/** 菜单分组标题（不可点）。 */
@Composable
private fun AnalysisMenuHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontSize = AppText.label,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp),
    )
}

/** ⋮ 菜单「控制流画布」用的标签。 */
private fun cfgContentLabel(zh: Boolean, mode: String): String = when (mode) {
    "asm" -> if (zh) "汇编块" else "ASM blocks"
    "pseudo" -> if (zh) "伪C块" else "PseudoC blocks"
    else -> if (zh) "摘要块" else "Summary blocks"
}

private fun cfgLayoutLabel(mode: String): String = when (mode) {
    "layered" -> "Layered"
    "dagre" -> "Dagre"
    "grid" -> "Grid"
    "force" -> "Force"
    else -> "ELK"
}

/** 布局引擎循环：ELK → 分层 → Dagre → 网格 → 力导向 → ELK。 */
private fun nextCfgLayout(cur: String): String = when (cur) {
    "elk" -> "layered"
    "layered" -> "dagre"
    "dagre" -> "grid"
    "grid" -> "force"
    else -> "elk"
}

/** 菜单项（图标 + 名称）。 */
@Composable
private fun AnalysisMenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontSize = AppText.body) },
        leadingIcon = { Icon(icon, null, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

// ── ELF 元数据（Exbin HeaderTabFragment：一页可搜索的键值列表）──

/** 一个元数据分区：取数命令 + 显示名。 */
private data class MetaSection(val key: String, val zhTitle: String, val enTitle: String, val cmd: String)

/** Explorer So 把段 / 动态 / 版本 / 入口 / 哈希都并进「ELF 头」一页。 */
private val elfMetaSections = listOf(
    MetaSection("elfhdr", "ELF 头", "ELF header", "ihj"),
    MetaSection("hashes", "哈希", "Hashes", "iTj"),
    MetaSection("entries", "入口点", "Entries", "iej"),
    MetaSection("segments", "程序段", "Segments", "iSSj"),
    MetaSection("dynamic", "动态表", "Dynamic", "iHj"),
    MetaSection("versions", "版本需求", "Versions", "iVj"),
)

/** 扁平化后的一行元数据（分组 / 字段 / 值）。 */
private data class MetaRow(val group: String, val field: String, val value: String)

/** 把某分区的 rizin 返回（对象 / 数组）摊平成行（对象一层展开，数组取每项的标量字段）。 */
private fun metaRows(sec: MetaSection, d: Any?, zh: Boolean): List<MetaRow> {
    if (d == null) return emptyList()
    val g = if (zh) sec.zhTitle else sec.enTitle
    val out = ArrayList<MetaRow>()
    if (d is JSONObject) {
        val ks = ArrayList<String>()
        val it = d.keys()
        while (it.hasNext()) ks.add(it.next())
        ks.sort()
        ks.forEach { k ->
            when (val v = d.opt(k)) {
                is JSONObject -> {
                    val it2 = v.keys()
                    while (it2.hasNext()) {
                        val k2 = it2.next()
                        val s = jsonScalar(v.opt(k2))
                        if (s.isNotBlank()) out.add(MetaRow("$g · $k", k2, s))
                    }
                }
                is JSONArray -> out.add(MetaRow(g, k, if (zh) "数组 · ${v.length()} 项" else "arr · ${v.length()}"))
                else -> {
                    val s = jsonScalar(v)
                    if (s.isNotBlank()) out.add(MetaRow(g, k, s))
                }
            }
        }
    } else if (d is JSONArray) {
        for (i in 0 until d.length()) {
            when (val e = d.opt(i)) {
                is JSONObject -> {
                    val name = e.optString("name").ifBlank { if (zh) "第 ${i + 1} 项" else "#${i + 1}" }
                    val parts = ArrayList<String>()
                    val ks = e.keys()
                    while (ks.hasNext()) {
                        val k = ks.next()
                        val raw = e.opt(k)
                        if (raw is JSONObject || raw is JSONArray) continue
                        val s = jsonScalar(raw)
                        if (s.isNotBlank()) parts.add("$k=$s")
                    }
                    out.add(MetaRow(g, name, parts.joinToString("   ")))
                }
                is String -> out.add(MetaRow(g, "#${i + 1}", e))
                else -> {
                    val s = jsonScalar(e)
                    if (s.isNotBlank()) out.add(MetaRow(g, "#${i + 1}", s))
                }
            }
        }
    }
    return out
}

/**
 * 「ELF 头」页：Explorer So 的单列表元数据页 —— 一个搜索框 + 分组键值表，
 * ELF 头 / 哈希 / 入口点 / 程序段 / 动态表 / 版本需求 全在这一页（不再各占一个页签）。
 */
@Composable
private fun ElfMetaView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val tick = tools.reloadTick
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var loaded by remember(ws, tick) { mutableStateOf<List<Pair<MetaSection, Any?>>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) { loaded = emptyList(); return@LaunchedEffect }
        loading = true
        error = ""
        val acc = ArrayList<Pair<MetaSection, Any?>>(elfMetaSections.size)
        elfMetaSections.forEach { sec ->
            val (d, e) = withContext(Dispatchers.IO) { rzFetch(context, ws, sec.cmd) }
            if (e.isNotBlank() && error.isBlank()) error = e
            acc.add(sec to d)
        }
        loaded = acc
        loading = false
    }

    val rows = remember(loaded) { loaded.flatMap { (sec, d) -> metaRows(sec, d, zh) } }
    val shown = remember(rows, query) {
        if (query.isBlank()) rows
        else rows.filter {
            it.field.contains(query, true) || it.value.contains(query, true) || it.group.contains(query, true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
            placeholder = {
                Text(
                    if (zh) "搜索字段 / 值（如 machine、hash、段名）" else "search field / value",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                    color = cs.onSurfaceVariant,
                )
            },
        )
        Spacer(Modifier.size(6.dp))
        MonoLine(
            // 对齐 Exbin HeaderTabFragment：未过滤「ELF 文件头」，过滤后「ELF 文件头 · n / m」
            if (query.isBlank()) (if (zh) "ELF 文件头" else "ELF header")
            else (if (zh) "ELF 文件头 · " else "ELF header · ") + shown.size + " / " + rows.size,
            cs.onSurfaceVariant, AppText.label,
        )
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Tap Open (top bar) to pick a file",
                )
                loading -> AnalysisLoading()
                rows.isEmpty() && error.isNotBlank() -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnalysisErrorBanner(error)
                    Text(
                        if (zh) "点「刷新」重试" else "Tap Refresh to retry",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.body,
                        color = cs.onSurfaceVariant,
                    )
                }
                rows.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无元数据" else "No metadata",
                    hint = if (zh) "引擎未返回内容，点「刷新」重试" else "Engine returned nothing; tap Refresh",
                    primaryLabel = if (zh) "刷新" else "Refresh",
                    onPrimary = onRefresh,
                )
                shown.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配项" else "No match",
                    hint = if (zh) "换个关键字再试" else "Try another keyword",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(AppShape.md))
                        .background(cs.surfaceContainerHigh)
                        .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md)),
                    contentPadding = PaddingValues(bottom = 10.dp),
                ) {
                    var lastGroup = ""
                    shown.forEach { r ->
                        if (r.group != lastGroup) {
                            lastGroup = r.group
                            item {
                                Text(
                                    r.group,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.primary,
                                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 3.dp),
                                )
                            }
                        }
                        item {
                            // 对齐 Exbin HeaderTabFragment + item_detail：单列卡片（标题=字段 / 副标题=值）
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cs.surfaceVariant)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    r.field,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    r.value,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = cs.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


// ───────────────────────── 顶部条 ─────────────────────────

@Composable
private fun AnalysisAppBar(
    state: WorkspaceState,
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    view: String,
    onOpenDrawer: () -> Unit,
    onOpenView: (String) -> Unit,
    onPickFunction: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTree: () -> Unit,
    onOpenOutput: () -> Unit,
    onOpenTask: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val fnName = tools.selectedFunctionName
    val fnVa = tools.selectedFunctionVa
    val busy = tools.viewLoading.isNotBlank() || tools.cfgLoading
    var menu by remember { mutableStateOf(false) }

    // 自绘顶栏，但尺寸严格对齐 M3 TopAppBar：高度 64dp（不是 56dp —— 其它页面的 TopAppBar
    // 就是 64dp，两套高度并排切换时会「跳一下」）、左右 4dp、标题 16sp 常规字重。
    // 不直接换成 TopAppBar 组件是因为本文件有架构行数基线，换容器要连带改 25 处缩进。
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Filled.Menu, contentDescription = if (zh) "导航" else "Navigation", tint = cs.onSurfaceVariant)
        }
        // 标题区（对齐 Explorer So：SO 详情标题 + 当前视图副标题）
        Column(
            Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Text(
                tools.sharedSoName.ifBlank { if (zh) "SO 详情" else "SO detail" },
                // Exbin 的 MaterialToolbar 标题是 TitleMedium 16sp + **常规字重**：加粗 +
                // 14sp 会让顶栏看起来像「列表项标题」，跟下面的视图内容抢层级。
                style = MaterialTheme.typography.titleMedium,
                fontSize = AppText.headline,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = cs.onSurface,
            )
            Text(
                (analysisViewLabel(view, zh) + if (fnName.isNotBlank()) " · " + fnVa.ifBlank { fnName } else ""),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = cs.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRefresh) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            // 刷新是全局动作，用次要色；主色留给「当前选中」和主按钮
            else Icon(Icons.Filled.Refresh, contentDescription = if (zh) "刷新" else "Refresh", tint = cs.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = if (zh) "更多" else "More", tint = cs.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                // ── Explorer So toolbar 溢出菜单（menu_so_detail_addr.xml）──
                AnalysisMenuHeader(if (zh) "SO 详情" else "SO detail")
                AnalysisMenuItem(if (zh) "地址查看" else "Address view", Icons.Filled.MyLocation) { menu = false; onOpenView("addrview") }
                AnalysisMenuItem(if (zh) "快速跳转" else "Quick jump", Icons.Filled.Search) { menu = false; onOpenView("search") }
                AnalysisMenuItem(if (zh) "全量分析" else "Full analysis", Icons.Filled.FlashOn) { menu = false; onRefresh() }
                AnalysisMenuItem(if (zh) "全局伪 C" else "Global pseudo-C", Icons.Filled.Description) { menu = false; onOpenView("globalc") }
                AnalysisMenuItem(if (zh) "静态数据流追踪" else "Static data flow", Icons.Filled.DataObject) { menu = false; onOpenView("jnireg") }
                // ── 当前目标 ──
                AnalysisMenuHeader(if (zh) "当前目标" else "Target")
                AnalysisMenuItem(if (zh) "换函数" else "Pick function", Icons.Filled.Memory) { menu = false; onPickFunction() }
                AnalysisMenuItem(if (zh) "对象树" else "Object tree", Icons.Filled.ListAlt) { menu = false; onOpenTree() }
                AnalysisMenuItem(if (zh) "输出结果" else "Results", Icons.Filled.Terminal) { menu = false; onOpenOutput() }
                AnalysisMenuItem(if (zh) "当前任务" else "Task", Icons.Filled.FolderOpen) { menu = false; onOpenTask() }
                // ── 控制流画布显示（画布本身只留右下角工具条 + 左下角小地图，显示项收进这里）──
                AnalysisMenuHeader(if (zh) "控制流画布" else "CFG canvas")
                AnalysisMenuItem(
                    (if (zh) "块内容：" else "Blocks: ") + cfgContentLabel(zh, tools.cfgUi.contentMode),
                    Icons.Filled.Code,
                ) {
                    menu = false
                    tools.cfgUi.contentMode = when (tools.cfgUi.contentMode) {
                        "summary" -> "asm"
                        "asm" -> "pseudo"
                        else -> "summary"
                    }
                }
                AnalysisMenuItem((if (zh) "布局方向：" else "Direction: ") + tools.cfgUi.rankDir, Icons.Filled.SwapHoriz) {
                    menu = false
                    tools.cfgUi.rankDir = if (tools.cfgUi.rankDir.equals("TB", true)) "LR" else "TB"
                }
                AnalysisMenuItem(bgStyleLabel(zh, tools.cfgUi.bgStyle), Icons.Filled.Storage) {
                    menu = false; tools.cfgUi.bgStyle = nextBgStyle(tools.cfgUi.bgStyle)
                }
                AnalysisMenuItem(routeStyleLabel(zh, tools.cfgUi.routing), Icons.Filled.CompareArrows) {
                    menu = false; tools.cfgUi.routing = nextRouting(tools.cfgUi.routing)
                }
                AnalysisMenuItem(
                    (if (zh) "布局引擎：" else "Layout: ") + cfgLayoutLabel(tools.cfgUi.layoutMode),
                    Icons.AutoMirrored.Filled.Sort,
                ) {
                    menu = false; tools.cfgUi.layoutMode = nextCfgLayout(tools.cfgUi.layoutMode)
                }
                AnalysisMenuItem(
                    (if (zh) "拖动节点：" else "Drag: ") + (if (tools.cfgUi.dragNode) (if (zh) "开" else "on") else (if (zh) "关" else "off")),
                    Icons.Filled.Transform,
                ) {
                    menu = false; tools.cfgUi.dragNode = !tools.cfgUi.dragNode
                }
                AnalysisMenuItem(
                    (if (zh) "小地图：" else "Minimap: ") + (if (tools.cfgUi.minimap) (if (zh) "开" else "on") else (if (zh) "关" else "off")),
                    Icons.Filled.MyLocation,
                ) {
                    menu = false; tools.cfgUi.minimap = !tools.cfgUi.minimap
                }
                AnalysisMenuItem(if (zh) "重新生成控制流图" else "Rebuild CFG", Icons.Filled.Refresh) { menu = false; onRefresh() }
                AnalysisMenuItem(if (zh) "导出 CFG JSON" else "Export CFG JSON", Icons.Filled.Save) {
                    menu = false
                    if (tools.cfgJson.isNotBlank()) copyToClipboard(context, tools.cfgJson, zh)
                }
                // ── Explorer So 没有、塔菲自有的分析页（Exbin 没有的分析页不单列，只在此入口）──
                AnalysisMenuHeader(if (zh) "塔菲工具" else "Taffy tools")
                analysisOverflowViews.forEach { key ->
                    AnalysisMenuItem(analysisViewLabel(key, zh), analysisViewIcon(key)) {
                        menu = false; onOpenView(key)
                    }
                }
            }
        }
    }
}

/** 当前任务小条（点击 → 任务页）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskChip(state: WorkspaceState, zh: Boolean, onOpenTask: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val task = state.currentTask()
    AssistChip(
        onClick = onOpenTask,
        label = {
            Text(
                shortSoLabel(task?.title ?: (if (zh) "选择任务" else "Pick task")),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (task != null) cs.onSurface else cs.primary,
            )
        },
        leadingIcon = { Icon(Icons.Filled.FolderOpen, null, tint = cs.primary, modifier = Modifier.size(13.dp)) },
        trailingIcon = if (task != null && state.tools.sharedWorkspaceId.isBlank()) {
            { Text("⚠", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.error) }
        } else null,
    )
}

// ───────────────────────── 函数列表（默认视图 / 页面入口） ─────────────────────────

/** 函数行的结构化数据（直接来自引擎 functions 数组，不再经 meta 字符串拆解）。 */
private data class FnItem(val addr: String, val name: String, val size: Long, val kind: String)

private fun parseFunctions(json: String?): List<FnItem> {
    if (json.isNullOrBlank()) return emptyList()
    val o = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
    val arr = o.optJSONArray("functions") ?: o.optJSONArray("items") ?: return emptyList()
    val out = ArrayList<FnItem>(arr.length())
    for (i in 0 until arr.length()) {
        val it = arr.optJSONObject(i) ?: continue
        val addr = it.optString("startAddr").ifBlank { it.optString("addr") }
        val name = it.optString("name").ifBlank { it.optString("locator") }.ifBlank { "sub_$addr" }
        out.add(FnItem(addr, name, it.optLong("size", -1L), it.optString("kind").ifBlank { it.optString("type") }))
    }
    return out
}

/**
 * 常见函数签名表（对齐 Explorer So FuncListAdapter.KNOWN_SIGS 的裁剪版）：
 * 命中时函数行显示完整签名，并据此推导返回类型 chip。
 */
private val funcKnownSigs: Map<String, String> = linkedMapOf(
    "JNI_OnLoad" to "jint JNI_OnLoad(JavaVM* vm, void* reserved)",
    "JNI_OnUnload" to "void JNI_OnUnload(JavaVM* vm, void* reserved)",
    "malloc" to "void* malloc(size_t size)",
    "calloc" to "void* calloc(size_t n, size_t size)",
    "realloc" to "void* realloc(void* ptr, size_t size)",
    "free" to "void free(void* ptr)",
    "memcpy" to "void* memcpy(void* dst, const void* src, size_t n)",
    "memmove" to "void* memmove(void* dst, const void* src, size_t n)",
    "memset" to "void* memset(void* dst, int c, size_t n)",
    "memcmp" to "int memcmp(const void* a, const void* b, size_t n)",
    "strlen" to "size_t strlen(const char* s)",
    "strcmp" to "int strcmp(const char* a, const char* b)",
    "strncmp" to "int strncmp(const char* a, const char* b, size_t n)",
    "strcpy" to "char* strcpy(char* dst, const char* src)",
    "strncpy" to "char* strncpy(char* dst, const char* src, size_t n)",
    "strstr" to "char* strstr(const char* h, const char* n)",
    "atoi" to "int atoi(const char* s)",
    "abs" to "int abs(int n)",
    "abort" to "void abort(void)",
    "exit" to "void exit(int code)",
    "printf" to "int printf(const char* fmt, ...)",
    "snprintf" to "int snprintf(char* buf, size_t n, const char* fmt, ...)",
    "pthread_create" to "int pthread_create(pthread_t* t, const void* attr, void* (*fn)(void*), void* arg)",
    "pthread_join" to "int pthread_join(pthread_t t, void** ret)",
    "dlopen" to "void* dlopen(const char* path, int mode)",
    "dlsym" to "void* dlsym(void* handle, const char* sym)",
    "dlclose" to "int dlclose(void* handle)",
    "__stack_chk_fail" to "void __stack_chk_fail(void)",
    "__android_log_print" to "int __android_log_print(int prio, const char* tag, const char* fmt, ...)",
)

/** 命中常见签名表则返回签名文本（否则 null；函数名可能带 sym.imp. / sym. 前缀）。 */
private fun funcKnownSig(name: String): String? {
    val bare = name.substringAfterLast('.')
    return funcKnownSigs[name] ?: funcKnownSigs[bare]
}

/** 返回类型 chip（对齐 Exbin extractRetTypeChip：v/i/l/b/c/s/f/d/P/R 或首字母小写；无签名时 '?'）。 */
private fun funcRetChip(name: String, sig: String?): String {
    if (sig.isNullOrBlank()) return "?"
    val paren = sig.indexOf('(')
    val before = if (paren > 0) sig.substring(0, paren).trim() else ""
    val retType = before.substringBeforeLast(' ').trim()
    if (retType.isEmpty()) return "v"
    return when (retType) {
        "void" -> "v"
        "int", "jint" -> "i"
        "long", "jlong" -> "l"
        "bool", "jboolean" -> "b"
        "char", "jchar" -> "c"
        "short", "jshort" -> "s"
        "float", "jfloat" -> "f"
        "double", "jdouble" -> "d"
        else -> when {
            retType.contains("*") -> "P"
            retType.contains("&") -> "R"
            else -> retType.first().lowercaseChar().toString()
        }
    }
}

/** 十六进制地址 → Long（排序用；解析不了按 0）。 */
private fun hexVal(s: String): Long = runCatching {
    val v = s.trim()
    if (v.startsWith("0x", true)) v.substring(2).toLong(16) else v.toLong()
}.getOrDefault(0L)

/** 函数列表：卡片范式（图标 + 名称 + 地址/大小 + 类型 chip），搜索 + 排序。 */
@Composable
private fun FunctionsView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onOpenTree: () -> Unit,
    onSelect: (String, String) -> Unit,
) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val cacheKey = "functions|$ws|"

    LaunchedEffect(cacheKey, tools.reloadTick) {
        loadListCache(context, tools, "functions", ws, cacheKey, 300)
    }

    val all = remember(tools.viewCache[cacheKey]) { parseFunctions(tools.viewCache[cacheKey]) }

    // Exbin 式批量签名还原（对标 FunctionSignatureAnalyzer.batchRestoreSignaturesAsync）：
    // 函数列表首次就绪后，后台逐个还原前 40 个函数的签名（Exbin FSA：JNI 特判 + 寄存器
    // read-before-write 反汇编分析），结果缓存进 tools.sigCache，行副标题直接显示签名。
    LaunchedEffect(ws, all.isNotEmpty()) {
        if (ws.isBlank() || all.isEmpty() || tools.sigRestoreWs == ws) return@LaunchedEffect
        val targets = all.take(40)
        tools.sigRestoreWs = ws
        tools.sigRestoreDone = 0
        tools.sigRestoreTotal = targets.size
        val acc = HashMap<String, String>(tools.sigCache)
        try {
        withContext(Dispatchers.IO) {
            targets.forEachIndexed { i, r ->
                val res = runCatching {
                    callMcpTool(
                        context, "taffy_so_func_sig",
                        JSONObject().put("workspaceId", ws).put("locator", r.addr.ifBlank { r.name }),
                    )
                }.getOrNull()
                val row = res?.optJSONArray("signatures")?.optJSONObject(0)
                val sig = row?.optString("signature").orEmpty().ifBlank {
                    val rt = row?.optString("returnType").orEmpty()
                    if (retIsReal(rt)) rt + " " + r.name + "()" else ""
                }
                if (sig.isNotBlank()) {
                    acc[r.name] = sig
                    if (r.addr.isNotBlank()) acc[r.addr] = sig
                }
                withContext(Dispatchers.Main) {
                    tools.sigRestoreDone = i + 1
                    tools.sigCache = acc.toMap()
                }
            }
        }
        } finally {
            // 被打断（切视图/切工作区）也要复位，否则计数行永久停在 x/40
            tools.sigRestoreTotal = 0
        }
    }
    val query = tools.functionQuery
    var sortBy by remember { mutableStateOf("addr") }
    var asc by remember { mutableStateOf(true) }
    var sortMenu by remember { mutableStateOf(false) }
    // 子页签：0=全部 / 1=符号表（排除 sub_*）/ 2=线性扫描（仅 sub_*）
    var subTab by remember { mutableStateOf(0) }

    val shown = remember(all, query, sortBy, asc, subTab) {
        val byTab = when (subTab) {
            1 -> all.filter { !it.name.startsWith("sub_") }
            2 -> all.filter { it.name.startsWith("sub_") }
            else -> all
        }
        val fl = if (query.isBlank()) byTab
        else byTab.filter { it.name.contains(query, true) || it.addr.contains(query, true) }
        val sorted = when (sortBy) {
            "name" -> fl.sortedBy { it.name.lowercase() }
            "size" -> fl.sortedBy { it.size }
            else -> fl.sortedBy { hexVal(it.addr) }
        }
        if (asc) sorted else sorted.reversed()
    }

    fun toggleSort(key: String) {
        if (sortBy == key) asc = !asc else { sortBy = key; asc = !(key == "size") }
    }

    Column(Modifier.fillMaxSize()) {
        // 子页签（对齐 Exbin FuncListTabFragment：TabLayout tabMode=fixed，全部 / 符号表 / 线性扫描）
        TabRow(
            selectedTabIndex = subTab,
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = { GroupDivider() },
        ) {
            listOf(
                if (zh) "全部" else "All",
                if (zh) "符号表" else "Symtab",
                if (zh) "线性扫描" else "Linear",
            ).forEachIndexed { i, label ->
                Tab(
                    selected = subTab == i,
                    onClick = { subTab = i },
                    text = {
                        Text(
                            label,
                            fontSize = AppText.bodyStrong,
                            fontWeight = if (subTab == i) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (subTab == i) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    },
                )
            }
        }
        // 工具栏行（对齐 fragment_func_tab：marginH 12 / marginTop 8 / marginBottom 4）
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { tools.functionQuery = it },
                singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                shape = RoundedCornerShape(4.dp),
                textStyle = MaterialTheme.typography.bodyLarge,
                leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { tools.functionQuery = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                },
                placeholder = {
                    Text(
                        if (zh) "搜索函数 (按名称 / 地址 / 节区)" else "search fn (name / addr / section)",
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            // 过滤 / 排序（对齐 btn_filter）
            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = if (zh) "过滤/排序" else "filter/sort", tint = cs.primary)
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    listOf(
                        "addr" to (if (zh) "按地址" else "by address"),
                        "name" to (if (zh) "按名称" else "by name"),
                        "size" to (if (zh) "按大小" else "by size"),
                    ).forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label + if (sortBy == key) (if (asc) " ↑" else " ↓") else "", fontSize = AppText.body) },
                            onClick = { sortMenu = false; toggleSort(key) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (asc) (if (zh) "改为降序" else "descending") else (if (zh) "改为升序" else "ascending"), fontSize = AppText.body) },
                        onClick = { sortMenu = false; asc = !asc },
                    )
                }
            }
            // 导出函数列表：写到导出目录（图标是 Save，语义就该是落文件）。
            // 原来是复制到剪贴板——列表一大就截断，而且和 Save 图标不符。
            IconButton(onClick = {
                val name = "functions_${System.currentTimeMillis()}.tsv"
                val body = shown.joinToString("\n") { "${it.addr}\t${it.name}\t${it.size}" }
                runCatching { java.io.File(exportsDir(context), name).writeText(body) }
                    .onSuccess {
                        android.widget.Toast.makeText(
                            context,
                            if (zh) "已导出 $name" else "Exported $name",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                    .onFailure { e ->
                        android.widget.Toast.makeText(context, e.message ?: "export failed", android.widget.Toast.LENGTH_SHORT).show()
                    }
            }) {
                Icon(Icons.Filled.Save, contentDescription = if (zh) "导出函数列表到文件" else "export list to file", tint = cs.primary)
            }
        }
        // 状态行（tv_status：paddingH 14 / paddingTop 4，labelSmall 主色；仅筛选/排序非默认时显示）
        if (subTab != 0 || sortBy != "addr" || !asc) {
            Text(
                (when (subTab) {
                    1 -> if (zh) "符号表" else "symtab"
                    2 -> if (zh) "线性扫描" else "linear sweep"
                    else -> if (zh) "全部" else "all"
                }) + "  ·  " + (if (zh) "按" else "by ") +
                    (when (sortBy) {
                        "name" -> if (zh) "名称" else "name"
                        "size" -> if (zh) "大小" else "size"
                        else -> if (zh) "地址" else "addr"
                    }) + (if (asc) " ↑" else " ↓"),
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // 计数行（tv_count：paddingH 14 / paddingTop 2 / paddingBottom 6，labelSmall）
        Text(
            (if (zh) "${shown.size} 个函数" else "${shown.size} functions") +
                (if (tools.sigRestoreTotal > 0) {
                    if (zh) "  ·  还原签名 ${tools.sigRestoreDone}/${tools.sigRestoreTotal}"
                    else "  ·  restoring signatures ${tools.sigRestoreDone}/${tools.sigRestoreTotal}"
                } else "") +
                (if (tools.sigRestoreTotal == 0 && tools.sigCache.isNotEmpty()) {
                    if (zh) "  ·  已还原 ${tools.sigCache.size} 条签名" else "  ·  ${tools.sigCache.size} signatures"
                } else ""),
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
        )
        GroupDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Open the ≡ rail (top-left) to pick a file",
                )
                tools.viewLoading == cacheKey && all.isEmpty() -> AnalysisLoading()
                all.isEmpty() && !tools.viewCache.containsKey(cacheKey) -> {
                    val err = errMessageOf(tools.viewCache[cacheKey])
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AnalysisErrorBanner(err.ifBlank { if (zh) "函数列表加载失败" else "failed to load functions" })
                        Text(
                            if (zh) "点「刷新」重试" else "Tap Refresh to retry",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = AppText.body,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                shown.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配函数" else "No match",
                    hint = if (zh) "换个关键字，或点「刷新」重新拉取" else "Try another keyword, or Refresh",
                    primaryLabel = if (zh) "刷新" else "Refresh",
                    onPrimary = onRefresh,
                )
                else -> AnalysisCardList(
                    rows = shown.map { r ->
                        val sig = tools.sigCache[r.name] ?: tools.sigCache[r.addr] ?: funcKnownSig(r.name)
                        AnalysisRow(
                            key = r.addr + "|" + r.name,
                            title = r.name,
                            va = funcRetChip(r.name, sig),
                            sub = sig ?: (if (r.size >= 0L) (if (zh) "${r.size} 字节" else "${r.size} bytes") else ""),
                            badge = r.kind.ifBlank { if (r.name.startsWith("sub_")) "LinearSweep" else "Symbol" },
                            meta = (if (r.addr.isNotBlank()) r.addr else "0x0") +
                                (if (r.size >= 0L) "  ·  ${r.size} B" else ""),
                            text = r.addr,
                        )
                    },
                    icon = Icons.Filled.Memory,
                    onPick = { row -> onSelect(row.title, row.text) },
                    onLongPick = { row -> copyToClipboard(context, "${row.text}\t${row.title}", zh) },
                )
            }
        }
    }
}

// ───────────────────────── 搜索 ─────────────────────────


// ───────────────────────── 搜索页（完全对齐 Explorer So `SearchTabFragment`）─────────────────────────
//
// Exbin 语义：标题「功能」→ 功能条（发起新搜索 / 在当前结果中搜索 / 撤销搜索 / 清除搜索）
// → 搜索结果标题「搜索结果 ("q") — N 个」→ 结果卡片（签名 / 元信息 / 展开提示）；
// 「发起新搜索」弹出搜索窗体（搜索内容 + 搜索类型 + 搜索方式 + 区分大小写 / 正则表达式）。

/** Exbin `SearchTabFragment.SEARCH_TYPES`。 */
private val exbinSearchTypesZh = listOf("代码", "符号名", "立即数", "类名", "引用字符串", "引用常量", "引用全局变量", "引用函数")
private val exbinSearchTypesEn = listOf("Code", "Symbol", "Immediate", "Class", "String ref", "Const ref", "Global var", "Function ref")

/** Exbin `SearchTabFragment.SEARCH_METHODS`（每种搜索类型对应的搜索方式）。 */
private val exbinSearchMethodsZh = listOf(
    listOf("地址", "指令"),                                    // 0 代码
    listOf("函数地址", "函数名", "函数参数", "函数返回类型"),     // 1 符号名
    listOf("数值"),                                            // 2 立即数
    listOf("类名文本"),                                        // 3 类名
    listOf("字符串地址", "字符串内容"),                          // 4 引用字符串
    listOf("常量值", "常量地址"),                               // 5 引用常量
    listOf("变量地址", "变量名"),                               // 6 引用全局变量
    listOf("函数地址", "函数名", "函数参数", "函数返回类型"),     // 7 引用函数
)
private val exbinSearchMethodsEn = listOf(
    listOf("Address", "Instruction"),
    listOf("Fn address", "Fn name", "Fn params", "Fn return"),
    listOf("Number"),
    listOf("Class text"),
    listOf("Str address", "Str content"),
    listOf("Const value", "Const address"),
    listOf("Var address", "Var name"),
    listOf("Fn address", "Fn name", "Fn params", "Fn return"),
)

/**
 * 搜索类型 / 方式 → 引擎数据源。
 * @return (引擎 view, 匹配字段)；null = 引擎没有该数据源（UI 会明确说明，绝不伪造结果）
 */
private fun exbinSearchSource(typeIdx: Int, methodIdx: Int): Pair<String, String>? = when (typeIdx) {
    0 -> null                                    // 代码：地址 → 直接跳汇编；指令 → rzCommand /a（见 runRzSearch）
    1, 7 -> when (methodIdx) {                   // 符号名 / 引用函数
        0 -> "functions" to "addr"
        1 -> "functions" to "name"
        2 -> "functions" to "params"
        else -> "functions" to "return"
    }
    2 -> null                                    // 立即数 → rzCommand /v（见 runRzSearch）
    3 -> "symbols" to "name"                     // 类名
    4 -> if (methodIdx == 0) "strings" to "addr" else "strings" to "content"
    5 -> if (methodIdx == 1) "data" to "addr" else "data" to "auto"  // 引用常量（常量地址 / 常量值）
    6 -> if (methodIdx == 0) "symbols" to "addr" else "symbols" to "name"
    else -> null
}

/** Exbin 结果过滤（auto / 地址 / 名称 / 内容 / 参数 / 返回类型）。 */
private fun exbinFilterRows(
    rows: List<AnalysisRow>, q: String, caseSensitive: Boolean, useRegex: Boolean,
    field: String = "auto", sigCache: Map<String, String> = emptyMap(),
): List<AnalysisRow> {
    if (q.isBlank()) return emptyList()
    val re = if (useRegex) runCatching {
        Regex(q, if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
    }.getOrNull() else null
    if (useRegex && re == null) return emptyList()
    fun hit(v: String): Boolean = when {
        useRegex -> re!!.containsMatchIn(v)
        caseSensitive -> v.contains(q)
        else -> v.contains(q, true)
    }
    val out = rows.filter { r ->
        when (field) {
            "addr" -> hit(r.text) || hit(r.meta)
            "name" -> hit(r.title)
            "content" -> hit(r.title) || hit(r.sub)
            "params" -> hit(sigCache[r.title] ?: sigCache[r.text] ?: "")
            "return" -> hit((sigCache[r.title] ?: sigCache[r.text] ?: "").substringBefore(' '))
            else -> hit(r.title) || hit(r.text) || hit(r.sub) || hit(r.meta)
        }
    }
    return out.take(400)
}

/** Exbin 功能条按钮（`createFunctionButton`）：13sp / 全宽 / padding 16×11 / 圆角 8dp；主按钮 primaryContainer。 */
@Composable
private fun ExbinFunctionButton(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val pad = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
    val m = Modifier.fillMaxWidth().padding(bottom = 4.dp)
    val body: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Text(
            label,
            fontSize = AppText.bodyStrong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
    }
    if (primary) {
        FilledTonalButton(onClick = onClick, enabled = enabled, shape = shape, contentPadding = pad, modifier = m, content = body)
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, shape = shape, contentPadding = pad, modifier = m, content = body)
    }
}

/** Exbin 下拉字段（OutlinedBox 形态，点击弹选项；标签由外部单独一行给出）。 */
@Composable
private fun ExbinDropdownField(value: String, options: List<String>, onPick: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            trailingIcon = {
                Icon(Icons.Filled.KeyboardArrowDown, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant)
            },
        )
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o, fontSize = AppText.body) }, onClick = { open = false; onPick(i) })
            }
        }
    }
}

/** Exbin 复选框行（CheckBox 形态：☑ / ☐ + 14sp onSurface）。 */
@Composable
private fun ExbinCheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, fontSize = AppText.bodyStrong, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Exbin 结果卡片（`createResultCard`）：surfaceContainer / 圆角 8dp / padding 14×10。 */
@Composable
private fun ExbinResultCard(
    title: String,
    meta: String,
    hint: String,
    hintColor: Color,
    mono: Boolean = true,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                title,
                fontSize = AppText.body,
                fontFamily = if (mono) FontFamily.Monospace else null,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Text(
                    meta, fontSize = AppText.label, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (hint.isNotBlank()) {
                Text(
                    hint, fontSize = AppText.label, color = hintColor,
                    modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SearchView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onSelect: (String, String) -> Unit,
) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var typeIdx by remember { mutableStateOf(1) }
    var methodIdx by remember { mutableStateOf(1) }
    var formQuery by rememberSaveable { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }
    var dialogOpen by remember { mutableStateOf(false) }
    var dialogInResults by remember { mutableStateOf(false) }
    var lastQuery by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<AnalysisRow>>(emptyList()) }
    var undoStack by remember { mutableStateOf<List<Pair<String, List<AnalysisRow>>>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    /** 用 rzCommand 做全文搜索（代码·指令 = rizin /a；立即数 = rizin /v），
     *  只从输出里提取地址，命中多少报多少，绝不伪造结果。 */
    fun runRzSearch(cmd: String, label: String, q: String) {
        // 连点两次时慢请求会后到并覆盖新结果，表头与列表就不一致了
        if (busy) return
        busy = true
        header = if (zh) "搜索中…" else "searching…"
        scope.safeLaunch {
            val hits = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    var text = ""
                    for (c in listOf("s 0; $cmd", cmd)) {
                        val r = eng.rzCommand(ws, "", c)
                        text = r.optString("stdout").ifBlank { r.optString("text") }
                        if (text.isNotBlank()) break
                    }
                    val re = CodeRe.codeAddr
                    val seen = LinkedHashSet<String>()
                    re.findAll(text).forEach { seen.add(it.value.lowercase()) }
                    seen.take(3000).map { a ->
                        AnalysisRow(key = "rz|$a", title = a, meta = label, va = a, text = a)
                    }
                }.getOrDefault(emptyList())
            }
            rows = hits
            header = if (zh) "搜索结果 (\"$q\") — ${hits.size} 个" else "search results (\"$q\") — ${hits.size}"
            notice = if (hits.isEmpty()) (if (zh) "没有匹配结果（或引擎不支持该搜索命令）" else "no matches") else ""
            busy = false
        }
    }

    fun runSearch(inResults: Boolean) {
        val q = formQuery.trim()
        undoStack = undoStack + (lastQuery to rows)
        lastQuery = q
        notice = ""
        if (q.isBlank()) {
            rows = emptyList(); header = ""
            return
        }
        if (inResults) {
            val sel = exbinFilterRows(rows, q, caseSensitive, useRegex)
            rows = sel
            header = if (zh) "搜索结果（在当前结果中 \"$q\"）— ${sel.size} 个"
            else "search results (in results \"$q\") — ${sel.size}"
            if (sel.isEmpty()) notice = if (zh) "当前结果里没有匹配项" else "no match in current results"
            return
        }
        // 代码 · 地址：直接跳到汇编（Exbin 的「代码」类型 + 「地址」方式）
        if (typeIdx == 0 && methodIdx == 0) {
            rows = emptyList(); header = ""
            val hex = q.removePrefix("0x").removePrefix("0X")
            val va = runCatching { hex.toLong(16) }.getOrNull()
            if (va != null) {
                notice = if (zh) "已在汇编视图打开 0x${hex.lowercase()}" else "opened 0x${hex.lowercase()} in disasm"
                onSelect("", "0x" + hex.lowercase())
            } else {
                notice = if (zh) "地址格式无效（示例：0x1234）" else "invalid address (e.g. 0x1234)"
            }
            return
        }
        // 代码 · 指令：在全部代码里按指令文本搜索（rizin /a）
        if (typeIdx == 0 && methodIdx == 1) {
            runRzSearch("/a $q", if (zh) "指令" else "instruction", q)
            return
        }
        // 立即数：搜索数值（rizin /v）
        if (typeIdx == 2) {
            runRzSearch("/v $q", if (zh) "立即数" else "immediate", q)
            return
        }
        val src = exbinSearchSource(typeIdx, methodIdx)
        if (src == null) {
            rows = emptyList()
            header = if (zh) "搜索结果 (\"$q\") — 0 个" else "search results (\"$q\") — 0"
            notice = if (zh) "该搜索类型 / 方式引擎暂无数据源（可用：代码·地址 / 代码·指令 / 符号名、立即数、类名、引用字符串、引用常量、引用全局变量、引用函数）"
            else "no data source for this type/method in the engine"
            return
        }
        busy = true
        header = if (zh) "搜索中…" else "searching…"
        scope.safeLaunch {
            val json = withContext(Dispatchers.IO) {
                runCatchingCancellable { rawListCall(context, ws, src.first, "", 3000) }.getOrNull()
            }
            val base = rowsOf(json?.toString(), src.first)
            val sel = exbinFilterRows(base, q, caseSensitive, useRegex, src.second, tools.sigCache)
            rows = sel
            header = if (zh) "搜索结果 (\"$q\") — ${sel.size} 个" else "search results (\"$q\") — ${sel.size}"
            if (sel.isEmpty()) notice = if (zh) "没有匹配结果" else "no matches"
            busy = false
        }
    }

    // 「快速跳转」（⋮ → 快速跳转）带来的预置查询：进入即按函数名搜索（对齐 Exbin setPendingQuery / searchByName）
    LaunchedEffect(ws) {
        // 切换分析目标后必须清空上一个文件的搜索结果：否则列表还显示 A 的地址，
        // 点进去会在 B 里打开完全不相干的位置。
        rows = emptyList()
        header = ""
        notice = ""
        lastQuery = ""
        undoStack = emptyList()
        busy = false
        val pending = tools.searchQuery
        if (pending.isNotBlank() && lastQuery.isBlank()) {
            tools.searchQuery = ""
            formQuery = pending
            typeIdx = 1
            methodIdx = 1
            runSearch(false)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            if (zh) "功能" else "Actions",
            fontSize = AppText.bodyStrong,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        )
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            ExbinFunctionButton(if (zh) "发起新搜索" else "New search", primary = true, enabled = ws.isNotBlank()) {
                formQuery = lastQuery
                dialogInResults = false
                dialogOpen = true
            }
            ExbinFunctionButton(if (zh) "在当前结果中搜索" else "Search in results", enabled = rows.isNotEmpty()) {
                if (rows.isEmpty()) {
                    Toast.makeText(context, if (zh) "没有当前结果，请先发起新搜索" else "no current results, run a new search first", Toast.LENGTH_SHORT).show()
                } else {
                    formQuery = ""
                    dialogInResults = true
                    dialogOpen = true
                }
            }
            ExbinFunctionButton(if (zh) "撤销搜索" else "Undo search", enabled = undoStack.isNotEmpty()) {
                val last = undoStack.lastOrNull()
                undoStack = undoStack.dropLast(1)
                if (last != null) {
                    rows = last.second
                    lastQuery = last.first
                    header = if (last.first.isBlank()) ""
                    else if (zh) "搜索结果 (\"${last.first}\") — ${last.second.size}"
                    else "results \"${last.first}\" — ${last.second.size}"
                    notice = ""
                }
            }
            ExbinFunctionButton(if (zh) "清除搜索" else "Clear search", enabled = lastQuery.isNotBlank() || rows.isNotEmpty()) {
                rows = emptyList(); lastQuery = ""; header = ""; undoStack = emptyList(); notice = ""
            }
        }
        if (header.isNotBlank()) {
            Text(
                header,
                fontSize = AppText.body,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Open the ≡ rail (top-left) to pick a file",
                )
                busy && rows.isEmpty() -> AnalysisLoading()
                rows.isEmpty() && notice.isNotBlank() -> AnalysisEmptyState(
                    title = notice,
                    hint = if (zh) "换个搜索类型 / 方式，或点「发起新搜索」" else "try another type/method, or New search",
                )
                rows.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "还没有搜索结果" else "No results yet",
                    hint = if (zh) "点「发起新搜索」：搜索类型（代码 / 符号名 / 立即数 / 类名 / 引用字符串 / 引用常量 / 引用全局变量 / 引用函数）+ 搜索方式，可叠加区分大小写 / 正则表达式。"
                        else "Tap New search: pick a type (code / symbol / immediate / class / string / const / global / function) plus a method, with case-sensitivity and regex options.",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(rows, key = { it.key }) { r ->
                        ExbinResultCard(
                            title = r.title,
                            meta = listOf(r.text, r.meta).filter { it.isNotBlank() }.joinToString("  ·  "),
                            hint = r.sub.ifBlank { r.badge },
                            hintColor = cs.primary,
                        ) { onSelect(r.title, r.text) }
                    }
                }
            }
        }
    }

    // 搜索窗体（对齐 Exbin `showSearchDialog`：搜索内容 + 搜索类型 + 搜索方式 + 两个复选框）
    if (dialogOpen) {
        AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = {
                Text(
                    if (dialogInResults) (if (zh) "在当前结果中搜索" else "Search in results")
                    else (if (zh) "搜索" else "Search"),
                    fontSize = AppText.title,
                )
            },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = formQuery,
                        onValueChange = { formQuery = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(AppShape.sm),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                        label = {
                            Text(
                                if (dialogInResults) (if (zh) "在当前结果中搜索" else "in results")
                                else (if (zh) "搜索内容" else "query"),
                                fontSize = AppText.label,
                            )
                        },
                    )
                    if (!dialogInResults) {
                        Text(if (zh) "搜索类型" else "Type", fontSize = AppText.bodyStrong, color = cs.onSurfaceVariant)
                        val types = if (zh) exbinSearchTypesZh else exbinSearchTypesEn
                        ExbinDropdownField(types.getOrElse(typeIdx) { types.first() }, types) {
                            typeIdx = it
                            methodIdx = 0
                        }
                        Text(if (zh) "搜索方式" else "Method", fontSize = AppText.bodyStrong, color = cs.onSurfaceVariant)
                        val methods = if (zh) exbinSearchMethodsZh[typeIdx] else exbinSearchMethodsEn[typeIdx]
                        ExbinDropdownField(methods.getOrElse(methodIdx) { methods.first() }, methods) { methodIdx = it }
                    }
                    ExbinCheckRow(if (zh) "区分大小写" else "Case sensitive", caseSensitive) { caseSensitive = it }
                    ExbinCheckRow(if (zh) "正则表达式" else "Regex", useRegex) { useRegex = it }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialogOpen = false; runSearch(dialogInResults) }) { Text(if (zh) "确定" else "OK") }
            },
            dismissButton = {
                TextButton(onClick = { dialogOpen = false }) { Text(if (zh) "取消" else "Cancel") }
            },
        )
    }
}

// ───────────────────────── 反汇编 ─────────────────────────

/** 拆一行反汇编：地址 / 机器码 / 指令。机器码判定保守（连续十六进制字节）。 */
private fun splitDisasmLine(line: String): Triple<String, String, String> {
    val trimmed = line.trimStart()
    if (trimmed.isEmpty()) return Triple("", "", "")
    // 兼容两种写法：
    //   0x16c8: ff 83 02 d1    sub sp, sp, #0xa0   （原生 rizin 文本：地址后带冒号，机器码与指令之间为多个空格）
    //   0x16c8  sub sp, sp, #0xa0                  （无机器码）
    val m = CodeRe.addrColonInsn.find(trimmed) ?: return Triple("", "", trimmed)
    val addrOut = m.groupValues[1]
    val rest = m.groupValues[2]
    // 机器码与指令之间由 2+ 个空格分隔（native 输出 4 个空格）
    val gap = CodeRe.ws2.find(rest)
    if (gap != null) {
        val head = rest.substring(0, gap.range.first).trim()
        val tail = rest.substring(gap.range.last + 1).trim()
        val hexTok = CodeRe.hexBytesTok
        if (head.isNotEmpty() && tail.isNotEmpty() && hexTok.matches(head)) {
            val bytes = if (head.contains(' ')) head else head.chunked(2).joinToString(" ")
            return Triple(addrOut, bytes.lowercase(), tail)
        }
    }
    return Triple(addrOut, "", rest)
}

// noreturn 启发式：调用这些目标后面的代码不会执行（对齐 Exbin 的 noreturn 灰化）。
private val noReturnRe = Regex(
    "(?:^|[^A-Za-z0-9_])(abort|_?exit|_Exit|__assert_fail|__assert2|__stack_chk_fail|__stack_chk_fail_local" +
        "|__cxa_throw|__cxa_rethrow|__cxa_bad_cast|__cxa_bad_typeid|longjmp|siglongjmp|pthread_exit" +
        "|__builtin_trap|android_set_abort_message|__fortify_fail|__android_log_assert|raise" +
        "|_ZSt9terminatev|_ZSt20__throw_length_errorPKc)(?:@[A-Za-z0-9_.]+)?(?:\$|[^A-Za-z0-9_])"
)

/** 该指令是否调用 noreturn 目标（纯文本启发式，无需引擎支持）。 */
private fun instrIsNoreturn(instr: String): Boolean = noReturnRe.containsMatchIn(instr)

/** 指令文本按 token 分色（助记符 primary / 寄存器 tertiary / 立即数 secondary / 注释弱化）。 */
private fun disasmInstrAnnotated(instr: String, cs: androidx.compose.material3.ColorScheme): AnnotatedString {
    val ci = instr.indexOf(';')
    val code = if (ci >= 0) instr.substring(0, ci) else instr
    val comment = if (ci >= 0) instr.substring(ci) else ""
    return buildAnnotatedString {
        var first = true
        code.split(" ").forEachIndexed { ti, tk ->
            if (ti > 0) append(" ")
            if (tk.isEmpty()) return@forEachIndexed
            val isAlpha = CodeRe.mnemonic.matches(tk)
            val color = when {
                tk.startsWith("#") || CodeRe.hexImm.matches(tk) -> cs.secondary
                CodeRe.regTok.matches(tk) -> cs.tertiary
                first && isAlpha -> cs.primary
                else -> cs.onSurface
            }
            withStyle(
                SpanStyle(
                    color = color,
                    fontFamily = FontFamily.Monospace,
                    fontSize = AppText.body,
                    fontWeight = if (first && isAlpha) FontWeight.SemiBold else FontWeight.Normal,
                ),
            ) { append(tk) }
            if (isAlpha) first = false
        }
        if (comment.isNotEmpty()) {
            withStyle(SpanStyle(color = cs.onSurfaceVariant.copy(alpha = 0.55f), fontFamily = FontFamily.Monospace, fontSize = AppText.body)) { append(comment) }
        }
    }
}

/** rizin axtj/axfj 条目是否代码引用（type=CODE）。 */
/**
 * rizin 交叉引用是否属于「代码引用」。
 * ⚠ rizin 把调用记成 `call`、分支/跳转记成 `code`（见 native `xrefTypeStr`）——
 * 只认 "CODE" 会把**所有函数调用**都过滤掉，表现就是「交叉引用：没有找到调用关系」。
 */
private fun xrefIsCode(o: JSONObject): Boolean {
    val t = o.optString("type")
    return t.equals("CODE", true) || t.equals("CALL", true)
}

/** 原生 `rzXrefs`（from/to 为十进制数字）→ 与 axtj/axfj 同形（hex 字符串 + addr 字段）。 */
private fun nativeXrefRows(arr: JSONArray?, pick: String): List<JSONObject> {
    if (arr == null) return emptyList()
    // native 同时返回 incoming（别人引用我）与 outgoing（我引用别人）；不按方向过滤时，
    // outgoing 条目的 from 恒为「我自己」，会把自己混进调用者列表（反之亦然）。
    val want = if (pick == "from") "incoming" else "outgoing"
    val out = ArrayList<JSONObject>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val dir = o.optString("direction")
        if (dir.isNotBlank() && dir != want) continue
        val f = o.optLong("from", -1L)
        val t = o.optLong("to", -1L)
        val other = if (pick == "from") f else t
        if (other <= 0L) continue
        out.add(
            JSONObject()
                .put("addr", "0x" + java.lang.Long.toHexString(other))
                .put("from", if (f > 0L) "0x" + java.lang.Long.toHexString(f) else "")
                .put("to", if (t > 0L) "0x" + java.lang.Long.toHexString(t) else "")
                .put("type", o.optString("type").ifBlank { "code" })
                .put("opcode", o.optString("sourceType")),
        )
    }
    return out
}

/** 合并两路交叉引用（按对方地址去重，primary 优先）。 */
private fun mergeXrefs(primary: List<JSONObject>, extra: List<JSONObject>, pick: String): List<JSONObject> {
    val out = ArrayList<JSONObject>(primary.size + extra.size)
    val seen = HashSet<String>()
    fun key(o: JSONObject): String =
        o.optString("addr").ifBlank { o.optString("name") }.ifBlank { o.optString(pick) }
            .lowercase().removePrefix("0x").trimStart('0')
    primary.forEach { o -> val k = key(o); if (k.isNotBlank() && seen.add(k)) out.add(o) }
    extra.forEach { o -> val k = key(o); if (k.isNotBlank() && seen.add(k)) out.add(o) }
    return out
}

/** axtj/axfj 条目 → 列表行。pick 取 "from"（谁引用我）或 "to"（我引用谁）。 */
private fun xrefRows(list: List<JSONObject>, pick: String): List<AnalysisRow> =
    list.mapNotNull { o ->
        // native 路统一写成 addr；axtj/axfj 只有 from/to（数字）—— 旧实现直接取十进制字符串，
        // 列表里会显示一串神秘数字，必须 hex 化（有函数名时优先显示名字）。
        val addrVa = o.opt("addr")?.let { hexAddr(it) }.orEmpty()
        val va = addrVa.ifBlank { hexAddr(o.opt(pick)) }
        val name = o.optString("name").ifBlank { va }
        val type = o.optString("type")
        val op = o.optString("opcode").ifBlank { o.optString("text") }
        val meta = listOf(type, op).filter { it.isNotBlank() }.joinToString("  ")
        if (name.isBlank() && va.isBlank()) null
        else AnalysisRow(key = "$va|$name", title = name, meta = meta, va = va, text = name)
    }

/**
 * 从全局调用图（`agC json` 的 FUNCALL 图）推导某函数的一侧调用关系。
 * incoming = true → callers（谁调用我）；false → callees（我调用谁）。
 * 这条路径不依赖当前 core 的 xref 分析库状态，是「交叉引用」最稳的来源。
 */
private fun graphXrefRows(
    nodes: List<JSONObject>,
    edges: List<Pair<String, String>>,
    loc: String,
    incoming: Boolean,
): List<JSONObject> {
    if (nodes.isEmpty() || edges.isEmpty()) return emptyList()
    // parseCfgAddr 同时吃 0x… 与十进制，比 LocatorParser.address/hex 组合更稳（后者只认 X@0x… 形式）
    val locVa = parseCfgAddr(loc).takeIf { it > 0L }
    val vaOf = HashMap<String, Long>()
    var locName = ""
    nodes.forEach { nd ->
        val nm = nd.optString("name").ifBlank { nd.optString("title") }
        val va = nd.optLong("offset", -1L)
        if (nm.isNotBlank() && va > 0L) vaOf[nm] = va
        if (locName.isBlank() && nm.isNotBlank() && (nm == loc || (locVa != null && locVa > 0L && va == locVa))) {
            locName = nm
        }
    }
    if (locName.isBlank()) return emptyList()
    val outs = if (incoming) edges.filter { it.second == locName } else edges.filter { it.first == locName }
    val seen = HashSet<String>()
    return outs.mapNotNull { e ->
        val other = if (incoming) e.first else e.second
        if (other.isBlank() || other == locName || !seen.add(other)) return@mapNotNull null
        val va = vaOf[other]
        JSONObject()
            .put("addr", if (va != null && va > 0L) "0x" + java.lang.Long.toHexString(va) else "")
            .put("name", other)
            .put("type", "CALL")
    }
}

/** 把线性 pdfj 指令按「所属基本块起始地址」归并（块列表来自已解析的 CFG）。 */
/** 单一返回指令（`ret` / `ret.w`，不匹配 `retxx` 之类）。 */
private val RET_INSN = Regex("\\bret(\\.w)?\\b")

private fun mergeLinearInsns(
    linear: List<Pair<Long, String>>,
    graph: CfgGraph?,
): Map<Long, List<String>> {
    if (linear.isEmpty() || graph == null || graph.blocks.isEmpty()) return emptyMap()
    val starts = graph.blocks.map { it.addrValue }.sorted()
    if (starts.isEmpty()) return emptyMap()
    // 块上界：pDj 会一路线性反汇编到相邻函数，靠 endText 把越界指令丢掉
    val endOf = HashMap<Long, Long>(graph.blocks.size * 2)
    graph.blocks.forEach { b ->
        val e = parseCfgAddr(b.endText)
        if (e > b.addrValue) endOf[b.addrValue] = e
    }
    fun owner(off: Long): Long {
        var lo = 0
        var hi = starts.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (starts[mid] <= off) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        val b = if (ans >= 0) starts[ans] else -1L
        if (b < 0L) return -1L
        val e = endOf[b] ?: -1L
        if (e > b && off >= e) return -1L
        return b
    }
    val m = LinkedHashMap<Long, MutableList<String>>()
    // 块没有 endAddr 时（「整个函数被识别成一个块」就是这种情况）没有上界，
    // 线性反汇编会一路吃到下一个函数 —— 用户看到的就是「loc_d2c 1000 条指令」。
    // 退化成「遇到 ret 就封口」：ret 是块末尾，之后的指令不可能还属于这个块。
    val closed = HashSet<Long>()
    linear.forEach { (off, txt) ->
        val b = owner(off)
        if (b >= 0 && b !in closed) {
            m.getOrPut(b) { ArrayList() }.add(txt)
            if (endOf[b] == null && RET_INSN.containsMatchIn(txt)) closed.add(b)
        }
    }
    return m
}

/**
 * 函数详情 · 交叉引用页（对齐 Explorer So `XRefTabFragment`）：
 * 4 个子页签 —— 外部引用 / 内部引用 / 数据引用 / 图形化（默认图形化）；
 * 列表页有搜索 + 状态行，图形化页有方向 / 深度 / 重置 + 邻域画布。
 */
@Composable
private fun FuncXRefView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ws = tools.sharedWorkspaceId
    val tick = tools.reloadTick
    val loc = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }

    // 默认「外部引用」列表页（对齐 Exbin XRefTabFragment：currentTab = TAB_EXTERNAL），
    // 旧实现默认图形化 —— 图形化在无邻域时只显示一屏空态，看起来就是「看不到调用」。
    var tab by rememberSaveable { mutableStateOf("external") }
    var query by rememberSaveable { mutableStateOf("") }
    var ext by remember(loc, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var int by remember(loc, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var data by remember(loc, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var gNodes by remember(ws, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var gEdges by remember(ws, tick) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember(loc, tick) { mutableStateOf(false) }
    // 默认「我调用的」（对齐 Exbin XRefTabFragment：currentGraphType = GRAPH_CALLEES）
    var dir by remember { mutableStateOf("callees") }
    var depth by remember { mutableStateOf(1) }
    var showCross by remember { mutableStateOf(true) }

    LaunchedEffect(loc, ws, tick) {
        if (ws.isBlank() || loc.isBlank()) return@LaunchedEffect
        loading = true
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = EngineProvider.get(context)
                // ⓪ 全局调用图（agC = FUNCALL 图）：节点是函数、边是调用关系。native 侧每次命令都会
                //    先跑 rz_core_analysis_all，所以这份数据最稳 —— 作为「调用关系」的主来源。
                var g: Pair<List<JSONObject>, List<Pair<String, String>>> = emptyList<JSONObject>() to emptyList()
                for (c in listOf("s $loc; af; aac; agC json", "agC json", "aac; agC json", "agc json")) {
                    g = parseRizinGraph(rzText(eng.rzCommand(ws, "", c)))
                    if (g.first.isNotEmpty()) break
                }
                // ① 分析库 xref（axtj/axfj）：字段是 from/to（数字），没有 addr。
                val a = parseRzArray(eng.rzCommand(ws, "", "s $loc; axtj")) ?: emptyList()
                val b = parseRzArray(eng.rzCommand(ws, "", "s $loc; axfj")) ?: emptyList()
                // ② 原生 BL/B 扫描（自带完整分析 + 直接分支回填，PIC 代码也能命中调用方）。
                val nat = runCatching { eng.rzXrefs(ws, "", loc, "both").optJSONArray("xrefs") }.getOrNull()
                // ③ 由全局调用图推导：callers = 指向本函数的边源；callees = 从本函数出发的边目标。
                val gIn = graphXrefRows(g.first, g.second, loc, incoming = true)
                val gOut = graphXrefRows(g.first, g.second, loc, incoming = false)
                val extRows = mergeXrefs(
                    gIn,
                    mergeXrefs(a.filter { xrefIsCode(it) }, nativeXrefRows(nat, "from").filter { xrefIsCode(it) }, "from"),
                    "from",
                )
                val intRows = mergeXrefs(
                    gOut,
                    mergeXrefs(b.filter { xrefIsCode(it) }, nativeXrefRows(nat, "to").filter { xrefIsCode(it) }, "to"),
                    "to",
                )
                var dataRows = mergeXrefs(
                    (b + a).filter { !xrefIsCode(it) },
                    nativeXrefRows(nat, "from").filter { !xrefIsCode(it) } +
                        nativeXrefRows(nat, "to").filter { !xrefIsCode(it) },
                    "from",
                )
                // ④ 数据引用兜底：指令里携带的 ptr（pdfj 每条指令的引用地址）。
                //    axtj/axfj 常常分析不出数据引用（返回空），这时用指令自身的 ptr 补上。
                //    仅在其它来源为空时才拉 pdfj —— 省掉一次「新 core + 全量分析」的代价。
                if (dataRows.isEmpty()) {
                    val ops = parsePdfjOps(rzText(eng.rzCommand(ws, "", "e scr.color=0; s " + loc + "; pdfj")))
                    val fromPdfj = ops.filter { it.ptr > 0L }.map { op ->
                        val hexPtr = "0x" + java.lang.Long.toHexString(op.ptr)
                        JSONObject()
                            .put("addr", hexPtr)
                            .put("name", hexPtr)
                            .put("type", "DATA")
                            .put("opcode", op.text)
                    }
                    if (fromPdfj.isNotEmpty()) dataRows = mergeXrefs(fromPdfj, dataRows, "from")
                }
                Triple(extRows, intRows, dataRows to g)
            }.getOrNull()
        }
        loading = false
        if (res != null) {
            val (a, b, dg) = res
            val (d, g) = dg
            ext = a
            int = b
            data = d
            gNodes = g.first
            gEdges = g.second
        }
    }

    if (ws.isBlank() || loc.isBlank()) {
        AnalysisEmptyState(
            title = if (zh) "请先选择一个函数" else "Pick a function first",
            hint = if (zh) "交叉引用以当前选中函数为目标" else "XRefs target the selected function",
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        // 子页签（Explorer So：外部引用 / 内部引用 / 数据引用 / 图形化）
        // 页签用 M3 TabRow（Exbin 这页也是 TabLayout；不再自绘按钮行）
        val xrefTabs = listOf(
            "external" to (if (zh) "外部引用" else "Callers"),
            "internal" to (if (zh) "内部引用" else "Callees"),
            "data" to (if (zh) "数据引用" else "Data"),
            "graph" to (if (zh) "图形化" else "Graph"),
        )
        // 等分 TabRow 会把 4 个中文标签各压到 1/4 屏宽 → 「外部引用」被截成「外部引...」。
        // 改成可滚动页签：每个 Tab 按内容取宽（保底 90dp），窄屏也永远显示完整标签。
        ScrollableTabRow(
            selectedTabIndex = xrefTabs.indexOfFirst { it.first == tab }.coerceAtLeast(0),
            edgePadding = 0.dp,
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = { HorizontalDivider(color = cs.outlineVariant) },
        ) {
            xrefTabs.forEach { (k, l) ->
                Tab(
                    selected = tab == k,
                    onClick = { tab = k },
                    text = {
                        Text(
                            l,
                            style = MaterialTheme.typography.titleSmall,
                            fontSize = AppText.bodyStrong,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }
        }
        // 搜索（图形化页签隐藏，对齐 Explorer So）
        if (tab != "graph") {
            Spacer(Modifier.size(6.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                shape = RoundedCornerShape(28.dp),
                textStyle = MaterialTheme.typography.bodyMedium,
                leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                placeholder = {
                    Text(
                        if (zh) "搜索函数名称或地址" else "search name or address",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                        color = cs.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                },
            )
        }
        Spacer(Modifier.size(6.dp))

        val cur: List<JSONObject> = when (tab) {
            "external" -> ext
            "internal" -> int
            "data" -> data
            else -> emptyList()
        }
        val curRows = remember(cur, query, tab) {
            val r = xrefRows(cur, if (tab == "internal" || tab == "data") "to" else "from")
            if (query.isBlank()) r else r.filter { it.title.contains(query, true) || it.va.contains(query, true) }
        }

        if (tab != "graph") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 状态行文案完全对齐 Exbin：showExternalRefs/showInternalRefs/showDataRefs
                Text(
                    when (tab) {
                        "external" -> if (zh) "找到 ${curRows.size} 个外部引用 (调用者)" else "${curRows.size} external refs (callers)"
                        "internal" -> if (zh) "找到 ${curRows.size} 个内部引用 (被调用)" else "${curRows.size} internal refs (callees)"
                        else -> if (zh) "找到 ${curRows.size} 个数据/字符串引用" else "${curRows.size} data refs"
                    },
                    modifier = Modifier.weight(1f),
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (curRows.isEmpty() && !loading) {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = if (zh) "重新分析" else "Re-analyze", modifier = Modifier.size(16.dp), tint = cs.primary)
                    }
                }
            }
            Spacer(Modifier.size(4.dp))
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && cur.isEmpty() && tab != "graph" -> AnalysisLoading()
                tab == "graph" -> Column(Modifier.fillMaxSize()) {
                    // 控制条（对齐 Explorer So：我调用的 / 调用者 / 深度 − N + / 重置）
                    // Exbin XRefTabFragment 的图形化控件本来就有「方向」与「深度/重置/交叉边」两组，
                    // 挤成一行在窄屏上会被截断（交叉边按钮直接看不见）——这里拆成两行。
                    // 第 1 行：方向（等宽两段，一眼可辨）
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        XrefTabButton(if (zh) "我调用的" else "Callees", selected = dir == "callees", modifier = Modifier.weight(1f)) { dir = "callees" }
                        XrefTabButton(if (zh) "调用者" else "Callers", selected = dir == "callers", modifier = Modifier.weight(1f)) { dir = "callers" }
                    }
                    Spacer(Modifier.size(6.dp))
                    // 第 2 行：深度 − N + / 重置 / 交叉边
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SmallAction("−", enabled = depth > 1) { depth-- }
                        SmallAction(if (zh) "深度 $depth" else "depth $depth", active = true) {}
                        SmallAction("+", enabled = depth < 5) { depth++ }
                        Spacer(Modifier.weight(1f))
                        SmallAction(if (zh) "重置" else "Reset", icon = Icons.Filled.Refresh) { depth = 1; dir = "callees"; showCross = true }
                        TabChip(if (zh) "交叉边" else "Cross", selected = showCross) { showCross = !showCross }
                    }
                    Spacer(Modifier.size(6.dp))
                    val sub = remember(gNodes, gEdges, loc, depth, dir) {
                        buildEgoSubgraph(gNodes, gEdges, loc, depth, 200, dir)
                    }
                    if (sub.first.isEmpty()) {
                        AnalysisEmptyState(
                            title = if (zh) "无调用关系" else "No relations",
                            hint = if (zh) "该函数没有找到调用关系（可能尚未分析出调用图）。" else "No call relations found.",
                            primaryLabel = if (zh) "重新分析" else "Re-analyze",
                            onPrimary = onRefresh,
                        )
                    } else {
                        val tc = remember(sub) { classifyCallEdges(sub.first.size, sub.second) }
                        MonoLine(
                            if (zh) "邻域 · ${sub.first.size} 节点 · ${sub.second.size} 边 · 树边 ${tc.first.size} · 交叉边 ${tc.second.size} · 显示 ${if (showCross) "全部" else "仅树边"}"
                            else "ego · ${sub.first.size} nodes · ${sub.second.size} edges · tree ${tc.first.size} · cross ${tc.second.size} · ${if (showCross) "all" else "tree only"}",
                            cs.onSurfaceVariant, AppText.label,
                        )
                        Spacer(Modifier.size(6.dp))
                        CallGraphCanvas(sub.first, if (showCross) sub.second else sub.second.filterIndexed { i, _ -> i in tc.first }, "TB", query, zh, "curve", Modifier.fillMaxWidth().weight(1f))
                    }
                }
                curRows.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无引用" else "No refs",
                    hint = if (zh) "该函数在此类别下没有找到交叉引用。" else "No xrefs in this category.",
                    primaryLabel = if (zh) "重新分析" else "Re-analyze",
                    onPrimary = onRefresh,
                )
                else -> AnalysisCardList(curRows, analysisViewIcon("xrefs")) { row ->
                    copyToClipboard(context, row.va.ifBlank { row.title }, zh)
                }
            }
        }
    }
}

/** 函数详情的 4 个页签（对齐 Explorer So FuncDetailActivity）。 */
private val funcDetailTabs = listOf(
    Triple("disasm", "汇编", "Asm"),
    Triple("cfg", "控制流", "CFG"),
    Triple("pseudo", "伪C", "Pseudo"),
    Triple("xrefs", "交叉引用", "XRef"),
)

/**
 * 函数详情页（对齐 Explorer So `FuncDetailActivity` / `activity_func_detail.xml`）：
 * MaterialToolbar（高 ?attr/actionBarSize + 返回导航 + 等宽标题）+ TabLayout（fixed，指示器/选中色 primary）
 * + 4 个页签内容（汇编 / 控制流 / 伪C / 交叉引用）。
 */
@Composable
private fun FuncDetailView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onGoFunctions: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val fn = tools.selectedFunctionName
    val va = tools.selectedFunctionVa
    var tab by rememberSaveable { mutableStateOf("disasm") }
    var menu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        // MaterialToolbar：高 56dp（?attr/actionBarSize）/ navigationIcon 返回 / 标题等宽字体
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onGoFunctions, modifier = Modifier.size(44.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (zh) "返回函数列表" else "Back to functions",
                    tint = cs.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    fn.ifBlank { if (zh) "未选择函数" else "No function" },
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (fn.isBlank()) cs.primary else cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 还原签名（Exbin FuncDetailActivity：工具栏标题即为函数签名）
                val fnSig = tools.sigCache[fn] ?: tools.sigCache[va]
                if (!fnSig.isNullOrBlank()) {
                    Text(
                        fnSig,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (va.isNotBlank()) {
                Text(
                    va,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            // ⋮ 菜单（对齐 Exbin FuncDetailActivity：复制全部汇编 / 复制伪 C / 文本编辑 / 重新加载）
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = if (zh) "更多" else "More", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (zh) "复制全部汇编" else "Copy all asm", fontSize = AppText.body) },
                        onClick = {
                            menu = false
                            val txt = runCatching { JSONObject(tools.disasmJson).optJSONObject("textWindow")?.optString("text").orEmpty() }.getOrDefault("")
                            if (txt.isNotBlank()) copyToClipboard(context, txt, zh)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (zh) "复制伪 C" else "Copy pseudo-C", fontSize = AppText.body) },
                        onClick = {
                            menu = false
                            if (tools.decompileResult.isNotBlank()) copyToClipboard(context, tools.decompileResult, zh)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (zh) "文本编辑模式" else "Text edit mode", fontSize = AppText.body) },
                        onClick = { menu = false; tools.analysisView = "asm" },
                    )
                    DropdownMenuItem(
                        text = { Text(if (zh) "编辑函数签名" else "Edit signature", fontSize = AppText.body) },
                        onClick = { menu = false; tools.analysisView = "funcsig" },
                    )
                    DropdownMenuItem(
                        text = { Text(if (zh) "重新加载" else "Reload", fontSize = AppText.body) },
                        onClick = { menu = false; onRefresh() },
                    )
                }
            }
        }
        // TabLayout（tabMode=fixed）：4 个页签等分，指示器 = colorPrimary
        TabRow(
            selectedTabIndex = funcDetailTabs.indexOfFirst { it.first == tab }.coerceAtLeast(0),
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = { GroupDivider() },
        ) {
            funcDetailTabs.forEach { (k, lzh, len) ->
                Tab(
                    selected = tab == k,
                    onClick = { tab = k },
                    text = {
                        Text(
                            if (zh) lzh else len,
                            fontSize = AppText.bodyStrong,
                            fontWeight = if (tab == k) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (tab == k) cs.primary else cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                    },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (fn.isBlank() && va.isBlank()) {
                AnalysisEmptyState(
                    title = if (zh) "请先在函数列表里选择一个函数" else "Pick a function first",
                    hint = if (zh) "函数详情包含：汇编 / 控制流 / 伪C / 交叉引用" else "detail = disasm / CFG / pseudo-C / xrefs",
                    primaryLabel = if (zh) "去函数列表" else "Function list",
                    onPrimary = onGoFunctions,
                )
            } else when (tab) {
                "cfg" -> CfgView(tools, zh, context, onGoFunctions)
                "pseudo" -> PseudoView(tools, zh, context, onRefresh, onGoFunctions, embedded = true)
                "xrefs" -> FuncXRefView(tools, zh, context, onRefresh)
                else -> DisasmView(tools, zh, context, onRefresh, onGoFunctions, embedded = true)
            }
        }
    }
}

/** 反汇编（对齐 Explorer So fragment_asm_code_tab.xml）：
 *  计数行（tv_count：padding 12dp / labelSmall）→ 搜索框（til_search：marginH 12 / marginBottom 8）
 *  → MaterialDivider → 列表（addr | bytes | asm，monospace 12sp，行 padding 8dp）。 */
@Composable
private fun DisasmView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onGoFunctions: () -> Unit,
    embedded: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val ws = tools.sharedWorkspaceId
    val target = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    val key = "disasm|$ws|$target|${tools.disasmAnnotate}"

    LaunchedEffect(key, tools.reloadTick) {
        if (tools.disasmKey != key || tools.disasmJson.isBlank()) {
            fetchDisasm(context, tools, zh, ws, target, key, tools.disasmLimit)
        }
    }

    val body = tools.disasmJson
    val err = errMessageOf(body)
    val obj = remember(body) { runCatching { JSONObject(body) }.getOrNull() }
    val text = remember(body) { obj?.optJSONObject("textWindow")?.optString("text").orEmpty() }
    val lines = remember(text) { if (text.isBlank()) emptyList() else text.split("\n").filter { it.isNotBlank() } }
    val addr = obj?.optString("addr").orEmpty()
    val count = obj?.optInt("instructionCount", lines.size) ?: lines.size
    val parsed = remember(lines) { lines.map { splitDisasmLine(it) } }
    var query by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(emptySet<Int>()) }
    var showBytes by rememberSaveable { mutableStateOf(false) }   // 机器码列开关（窄屏挤掉指令列，默认关）
    val shown = remember(parsed, query) {
        if (query.isBlank()) parsed
        else parsed.filter { t ->
            t.first.contains(query, true) || t.second.contains(query, true) || t.third.contains(query, true)
        }
    }
    val mono12 = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body)

    Column(Modifier.fillMaxSize()) {
        // 函数头（在「函数详情」容器内由容器统一显示）
        if (!embedded && target.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    tools.selectedFunctionName.ifBlank { target },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (addr.isNotBlank()) {
                    Text(
                        addr,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        // 计数行（tv_count：padding 12dp / labelSmall / onSurfaceVariant；Exbin 文案 = 「N 条指令」）
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "${shown.size} " + (if (zh) "条指令" else "insns"),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (shown.isNotEmpty()) {
                SmallAction(
                    if (showBytes) (if (zh) "机器码 ✓" else "Bytes ✓") else (if (zh) "机器码" else "Bytes"),
                    active = showBytes,
                ) { showBytes = !showBytes }
                SmallAction(
                    if (selecting) (if (zh) "退出多选" else "Exit select") else (if (zh) "多选" else "Select"),
                    active = selecting,
                ) { selecting = !selecting; if (!selecting) sel = emptySet() }
            }
        }
        if (selecting) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SmallAction(if (zh) "全选" else "All") { sel = shown.indices.toSet() }
                SmallAction(if (zh) "清除" else "Clear", enabled = sel.isNotEmpty()) { sel = emptySet() }
                SmallAction(if (zh) "复制 ${sel.size}" else "Copy ${sel.size}", enabled = sel.isNotEmpty()) {
                    val sb = StringBuilder()
                    sel.sorted().forEach { i ->
                        shown.getOrNull(i)?.let { t -> sb.append("${t.first}  ${t.second}  ${t.third}").append('\n') }
                    }
                    copyToClipboard(context, sb.toString().trimEnd(), zh)
                }
            }
        }
        // 搜索框（til_search：OutlinedBox / marginH 12dp / marginBottom 8dp）
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 56.dp),
            shape = RoundedCornerShape(4.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
            placeholder = {
                Text(
                    if (zh) "搜索 (按名称 / 地址 / 类型)" else "search (name / addr / type)",
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        GroupDivider()
        if (ws.isBlank() || target.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "请先在函数列表里选择一个函数" else "Pick a function first",
                hint = if (zh) "反汇编以当前选中函数为目标" else "Disassembly follows the selected function",
                primaryLabel = if (zh) "去函数列表" else "Function list",
                onPrimary = onGoFunctions,
            )
        } else if (tools.viewLoading == key && lines.isEmpty()) {
            AnalysisLoading()
        } else if (err.isNotBlank()) {
            AnalysisErrorBanner(err)
        } else if (lines.isEmpty()) {
            AnalysisEmptyState(
                title = if (zh) "无指令输出" else "No instructions",
                hint = if (zh) "该地址可能不是可执行代码，换个函数再试" else "Address may not be executable code",
                primaryLabel = if (zh) "函数列表" else "Function list",
                onPrimary = onGoFunctions,
            )
        } else if (shown.isEmpty()) {
            AnalysisEmptyState(
                title = if (zh) "无匹配项" else "No match",
                hint = if (zh) "换个关键字再试" else "Try another keyword",
            )
        } else {
            // 两列自适应：地址 + 指令（自动换行）。旧实现是 addr/bytes/asm 三列塞进
            // 横向滚动里（bytes 140dp + addr 100dp 占掉 240dp，指令列在 360dp 屏上只剩 100dp，
            // `stp fp, lr, [sp, #-0x40]!` 这类指令全部被截断，必须往右滑才看得全）。
            // 机器码是 patch 时才偶尔要用的信息，不该挤占指令列 —— 指令完整可见优先。
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
            ) {
                shown.forEachIndexed { idx, (a, hexBytes, instr) ->
                    val nr = instrIsNoreturn(instr)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (selecting) Modifier.clickable { sel = if (idx in sel) sel - idx else sel + idx } else Modifier)
                            .then(if (idx in sel) Modifier.background(cs.primaryContainer) else Modifier)
                            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            a,
                            style = mono12,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(96.dp).clickable { if (!selecting && a.isNotBlank()) copyToClipboard(context, a, zh) },
                        )
                        if (showBytes && hexBytes.isNotBlank()) AsmBytesCell(hexBytes, cs.onSurfaceVariant.copy(alpha = 0.7f))
                        Text(
                            disasmInstrAnnotated(instr, cs),
                            style = mono12,
                            color = if (nr) cs.onSurfaceVariant.copy(alpha = 0.55f) else cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (nr) {
                            Spacer(Modifier.size(6.dp))
                            TypeBadge(if (zh) "不返回" else "noreturn", cs.tertiary)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── 去平坦化（OLLVM 控制流平坦化，只读分析） ─────────────────────────

private class FlattenReport(
    val flattened: Boolean,
    val dispatcherAddr: String,
    val dispatcherInDeg: Int,
    val blockCount: Int,
    val edgeCount: Int,
    val states: List<Triple<Long, Int, String>>,
    val note: String,
)

/** 从基本块指令摘要里取最后一个较小的立即数（状态常量）。 */
private fun parseStateConst(summary: String): Long? {
    val re = CodeRe.immConst
    var last: Long? = null
    re.findAll(summary).forEach { m ->
        val t = m.groupValues[1]
        val v = if (t.startsWith("0x", true)) t.substring(2).toLongOrNull(16) else t.toLongOrNull()
        if (v != null && v in 0..0xFFFFFFL) last = v
    }
    return last
}

/**
 * 控制流平坦化检测（OLLVM 风格）：
 *  1) 入度最大的基本块视为「分发器」；
 *  2) 跳回分发器的块，其指令摘要里最后一个较小立即数视为「状态常量」；
 *  3) 状态常量 ↔ 块 即恢复出的状态机（按状态值排序给出可读序）。
 * 只读分析，不重写二进制（塔菲编辑会话不允许改变文件大小）。
 */
private fun analyzeFlattening(g: CfgGraph): FlattenReport {
    val n = g.blocks.size
    if (n < 3) {
        return FlattenReport(false, "", 0, n, g.edges.size, emptyList(), if (n == 0) "无基本块" else "基本块过少")
    }
    val indeg = IntArray(n)
    g.edges.forEach { e -> if (e.to in 0 until n) indeg[e.to]++ }
    var disp = -1
    var best = 0
    for (i in 0 until n) if (indeg[i] > best) { best = indeg[i]; disp = i }
    val states = ArrayList<Triple<Long, Int, String>>()
    if (disp >= 0 && best >= 3) {
        g.edges.forEach { e ->
            if (e.to == disp && e.from != disp) {
                val b = g.blocks.getOrNull(e.from) ?: return@forEach
                val v = parseStateConst(b.summary) ?: return@forEach
                states.add(Triple(v, b.index, b.addrText))
            }
        }
    }
    val distinct = states.distinctBy { it.second }.sortedBy { it.first }
    val flat = disp >= 0 && best >= 3 && distinct.size >= 3
    val note = when {
        flat -> ""
        disp >= 0 && best >= 3 -> "分发器候选入度 $best，但可识别的状态常量不足（可能未混淆，或状态由寄存器间接计算）"
        else -> "未找到明显的分发器（最大入度 $best）"
    }
    return FlattenReport(flat, if (disp in 0 until n) g.blocks[disp].addrText else "", best, n, g.edges.size, distinct, note)
}

@Composable
private fun OllvmView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ws = tools.sharedWorkspaceId
    val scope = rememberCoroutineScope()
    val target = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    val fn = tools.selectedFunctionName.ifBlank { target }

    LaunchedEffect(ws, target, tools.reloadTick) {
        if (ws.isNotBlank() && target.isNotBlank()) loadCfg(context, tools, zh, scope, target)
    }

    val graph = remember(tools.cfgJson) {
        if (tools.cfgJson.isBlank()) null else runCatching { parseCfgGraph(tools.cfgJson) }.getOrNull()
    }
    val rep = remember(graph) { graph?.let { analyzeFlattening(it) } }
    var deFlatJson by remember { mutableStateOf("") }
    var scanJson by remember { mutableStateOf("") }
    var deFlatBusy by remember { mutableStateOf(false) }
    val deFlatObj = remember(deFlatJson) { runCatching { JSONObject(deFlatJson) }.getOrNull() }

    Column(Modifier.fillMaxSize()) {
        ToolPageHeader(
            if (zh) "去平坦化（OLLVM）" else "De-flatten (OLLVM)",
            if (zh) "检测控制流平坦化分发器并恢复状态机映射（只读分析，不重写二进制）"
            else "detect the CFF dispatcher and recover the state machine (read-only)",
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionVa.isNotBlank()) {
                loadCfg(context, tools, zh, scope, tools.selectedFunctionVa)
            }
            SmallAction(if (zh) "重新计算" else "Recompute", loading = tools.cfgLoading) {
                if (target.isNotBlank()) loadCfg(context, tools, zh, scope, target)
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        if (fn.isNotBlank()) {
            Spacer(Modifier.size(4.dp))
            MonoLine(if (zh) "目标函数：$fn" else "target: $fn", cs.onSurfaceVariant, AppText.label)
        }
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> NeedWorkspace(zh)
                tools.cfgLoading && rep == null -> AnalysisLoading()
                target.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "请先选择一个函数" else "Pick a function first",
                    hint = if (zh) "去平坦化以当前选中函数的控制流图为输入" else "de-flatten uses the selected function's CFG",
                )
                rep == null || rep.blockCount == 0 -> AnalysisEmptyState(
                    title = if (zh) "无法解析控制流" else "CFG unavailable",
                    hint = if (zh) "引擎未返回可用的基本块，请重新计算或确认该地址是函数入口。" else "engine returned no basic blocks",
                    primaryLabel = if (zh) "重新计算" else "Recompute",
                    onPrimary = { if (target.isNotBlank()) loadCfg(context, tools, zh, scope, target) },
                )
                !rep.flattened -> AnalysisEmptyState(
                    title = if (zh) "未检测到控制流平坦化" else "No flattening detected",
                    hint = if (zh) rep.note.ifBlank { "未在该函数里找到 OLLVM 分发器特征。" } else rep.note.ifBlank { "no OLLVM dispatcher pattern" },
                    primaryLabel = if (zh) "重新计算" else "Recompute",
                    onPrimary = { if (target.isNotBlank()) loadCfg(context, tools, zh, scope, target) },
                )
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MonoLine(
                        if (zh) "控制流平坦化：分发器 ${rep.dispatcherAddr}（入度 ${rep.dispatcherInDeg}）· ${rep.blockCount} 块 · ${rep.edgeCount} 边 · 恢复 ${rep.states.size} 个状态"
                        else "CFF: dispatcher ${rep.dispatcherAddr} (in-deg ${rep.dispatcherInDeg}) · ${rep.blockCount} blocks · ${rep.edgeCount} edges · ${rep.states.size} states",
                        cs.primary, AppText.label,
                    )
                    Spacer(Modifier.size(2.dp))
                    Text(
                        if (zh) "恢复的状态机（状态值 → 基本块，按状态值排序）" else "recovered state machine (state value -> block)",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = AppText.label,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurfaceVariant,
                    )
                    rep.states.forEachIndexed { i, (v, bi, addr) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.sm)).background(cs.surfaceContainerHigh)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TypeBadge("#$i", cs.tertiary)
                            MonoLine("state 0x" + java.lang.Long.toHexString(v), cs.onSurface, AppText.bodyStrong)
                            TypeBadge("b$bi", cs.onSurfaceVariant)
                            MonoLine(addr, cs.onSurfaceVariant, AppText.label)
                        }
                    }
                    Spacer(Modifier.size(2.dp))
                    MonoLine(
                        if (zh) "提示：状态值未必等于真实执行序（分发器可用 switch/cmp 链分派）；本页给出「状态 → 块」映射，供人工还原。"
                        else "note: state value is only an approximation of execution order.",
                        cs.onSurfaceVariant, AppText.label,
                    )
                    Spacer(Modifier.size(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallAction(if (zh) "生成计划" else "Build plan", loading = deFlatBusy) {
                            scope.safeLaunch {
                                deFlatBusy = true
                                deFlatJson = ""
                                val rr = callMcpTool(context, "taffy_so_deflatten", JSONObject()
                                    .put("workspaceId", ws)
                                    .put("locator", target)
                                    .put("dryRun", "true"))
                                deFlatJson = rr?.toString()
                                    ?: errJson(if (zh) "去平坦化工具无响应" else "de-flatten: no response")
                                deFlatBusy = false
                            }
                        }
                        val safeCount = deFlatObj?.optJSONArray("patches")?.length() ?: 0
                        SmallAction(
                            if (zh) "写入出口重定向（$safeCount）" else "Apply ($safeCount)",
                            enabled = safeCount > 0 && !deFlatBusy,
                        ) {
                            scope.safeLaunch {
                                deFlatBusy = true
                                val rr = callMcpTool(context, "taffy_so_deflatten", JSONObject()
                                    .put("workspaceId", ws)
                                    .put("locator", target)
                                    .put("dryRun", "false"))
                                deFlatJson = rr?.toString()
                                    ?: errJson(if (zh) "去平坦化写入无响应" else "de-flatten apply: no response")
                                deFlatBusy = false
                            }
                        }
                        SmallAction(if (zh) "扫描 SO" else "Scan SO", loading = deFlatBusy) {
                            scope.safeLaunch {
                                deFlatBusy = true
                                scanJson = ""
                                val rr = callMcpTool(context, "taffy_so_deflatten", JSONObject()
                                    .put("workspaceId", ws)
                                    .put("action", "scan")
                                    .put("maxFunctions", "20"))
                                scanJson = rr?.toString()
                                    ?: errJson(if (zh) "去平坦化扫描无响应" else "de-flatten scan: no response")
                                deFlatBusy = false
                            }
                        }
                    }
                    if (scanJson.isNotBlank()) {
                        val so = runCatching { JSONObject(scanJson) }.getOrNull()
                        val se = if (so == null) (if (zh) "扫描结果无法解析" else "scan result unparsable") else errMessageOf(scanJson)
                        if (se.isNotBlank()) {
                            MonoLine(se, cs.error, AppText.label)
                        } else if (so != null) {
                            val arr = so.optJSONArray("functions") ?: JSONArray()
                            MonoLine(
                                (if (zh) "扫描 " else "scanned ") + so.optInt("scanned") +
                                    (if (zh) " 个函数 · 平坦化 " else " fns · flattened ") + so.optInt("flattened") +
                                    (if (zh) " · 可重定向 " else " · patchable ") + so.optInt("patchableTotal"),
                                cs.primary, AppText.label,
                            )
                            for (i in 0 until arr.length()) {
                                val f = arr.optJSONObject(i) ?: continue
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.sm)).background(cs.surfaceContainerHigh)
                                        .clickable {
                                            val fva = f.optString("va")
                                            if (fva.isNotBlank()) {
                                                tools.selectedFunctionVa = fva
                                                loadCfg(context, tools, zh, scope, fva)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    MonoLine(f.optString("name"), cs.onSurface, AppText.bodyStrong)
                                    MonoLine(f.optString("va"), cs.onSurfaceVariant, AppText.label)
                                    TypeBadge(f.optString("dispatchMode"), cs.tertiary)
                                    MonoLine(if (zh) "可重定向 " + f.optInt("patchable") else "patchable " + f.optInt("patchable"), cs.onSurfaceVariant, AppText.label)
                                }
                            }
                        }
                    }
                    deFlatObj?.let { o ->
                        val de = errMessageOf(o.toString())
                        if (de.isNotBlank()) {
                            MonoLine(de, cs.error, AppText.label)
                        } else if (!o.optBoolean("flattened", false)) {
                            MonoLine((if (zh) "未检测到平坦化：" else "not flattened: ") + o.optString("reason"), cs.onSurfaceVariant, AppText.label)
                        } else {
                            val applied = o.optInt("applied", -1)
                            MonoLine(
                                if (applied >= 0) {
                                    (if (zh) "已写入 $applied 处出口重定向 · 编辑会话 " else "applied $applied · session ") + o.optString("editSessionId")
                                } else {
                                    (if (zh) "分发器 " else "dispatcher ") + o.optString("dispatcher") +
                                        (if (zh) " · 可重定向 " else " · patchable ") + o.optInt("patchable") +
                                        (if (zh) " · 不可用 " else " · skipped ") + o.optInt("unpatchable")
                                },
                                cs.primary, AppText.label,
                            )
                            if (o.optInt("emuChecked", 0) > 0) {
                                MonoLine(
                                    (if (zh) "动态验证：核对 " else "verify: checked ") + o.optInt("emuChecked") +
                                        (if (zh) " 个状态 · 不一致 " else " states · mismatch ") + o.optInt("emuMismatch") +
                                        (if (o.optBoolean("verified", false)) (if (zh) " · 已验证" else " · verified") else (if (zh) " · 未验证" else " · unverified")),
                                    if (o.optBoolean("verified", false)) cs.primary else cs.error,
                                    AppText.label,
                                )
                            }
                            val arr = o.optJSONArray("patches") ?: JSONArray()
                            if (arr.length() > 0) {
                                Text(
                                    if (zh) "出口重定向（块 · 指令 · 分发器 → 真实后继）" else "retarget plan (block / insn / dispatcher -> successor)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                )
                                for (i in 0 until arr.length()) {
                                    val p = arr.optJSONObject(i) ?: continue
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.sm)).background(cs.surfaceContainerHigh)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        TypeBadge("b" + p.optInt("block"), cs.secondary)
                                        MonoLine(p.optString("insn").ifBlank { p.optString("oldTarget") }, cs.onSurfaceVariant, AppText.label)
                                        MonoLine("→ " + p.optString("newTarget"), cs.primary, AppText.bodyStrong)
                                        TypeBadge(p.optString("kind"), cs.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    if (zh) "指令级对比（改写处的 before / after）" else "per-instruction diff (before / after)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                )
                                for (i in 0 until arr.length()) {
                                    val p = arr.optJSONObject(i) ?: continue
                                    Column(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.sm))
                                            .background(cs.surfaceContainerHigh).padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        MonoLine(
                                            "- " + p.optString("insn") + "  " + p.optString("beforeAsm").ifBlank { p.optString("oldHex") },
                                            cs.error, AppText.label,
                                        )
                                        MonoLine(
                                            "+ " + p.optString("insn") + "  " + p.optString("afterAsm").ifBlank { p.optString("newHex") },
                                            cs.primary, AppText.label,
                                        )
                                    }
                                }
                            }
                            val skip = o.optJSONArray("skipped") ?: JSONArray()
                            if (skip.length() > 0) {
                                Text(
                                    if (zh) "未处理（不在本页改写）" else "skipped (not rewritten)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                )
                                for (i in 0 until skip.length()) {
                                    val p = skip.optJSONObject(i) ?: continue
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(AppShape.sm)).background(cs.surfaceContainer)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        TypeBadge("b" + p.optInt("block"), cs.onSurfaceVariant)
                                        MonoLine(p.optString("insn").ifBlank { p.optString("oldTarget") }, cs.onSurfaceVariant, AppText.label)
                                        Text(p.optString("reason"), style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
                                    }
                                }
                            }
                            val afterBlocksN = o.optJSONObject("afterCfg")?.optJSONArray("basicBlocks")?.length() ?: 0
                            if (afterBlocksN > 1) {
                                val cmp = o.optJSONObject("compare")
                                Spacer(Modifier.size(8.dp))
                                if (cmp != null) {
                                    MonoLine(
                                        (if (zh) "对比：块 " else "compare: blocks ") + cmp.optInt("beforeBlocks") + " \u2192 " + cmp.optInt("afterBlocks") +
                                            (if (zh) " · 边 " else " · edges ") + cmp.optInt("beforeEdges") + " \u2192 " + cmp.optInt("afterEdges"),
                                        cs.primary, AppText.label,
                                    )
                                }
                                Text(
                                    if (zh) "原控制流" else "before",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                )
                                Box(
                                    Modifier.fillMaxWidth().height(230.dp)
                                        .clip(RoundedCornerShape(AppShape.md)).background(cs.surfaceContainerHigh),
                                ) {
                                    CfgCanvas(json = tools.cfgJson, zh = zh, modifier = Modifier.fillMaxSize())
                                }
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    if (zh) "去平坦化后（分发器已移除）" else "after (dispatcher removed)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                )
                                Box(
                                    Modifier.fillMaxWidth().height(230.dp)
                                        .clip(RoundedCornerShape(AppShape.md)).background(cs.surfaceContainerHigh),
                                ) {
                                    CfgCanvas(json = o.optJSONObject("afterCfg")?.toString().orEmpty(), zh = zh, modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── 伪 C ─────────────────────────

/** C 风格伪代码的轻量高亮（关键字 / 类型 / 字符串 / 数字 / 注释 / 函数调用）。 */
private val cKeywords = setOf(
    "if", "else", "while", "for", "do", "return", "switch", "case", "default", "break",
    "continue", "goto", "sizeof", "static", "const", "extern", "struct", "union", "enum",
    "typedef", "register", "volatile", "inline", "null", "NULL", "true", "false",
)
private val cTypes = setOf(
    "void", "char", "short", "int", "long", "float", "double", "unsigned", "signed", "bool",
    "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int8_t", "int16_t", "int32_t", "int64_t",
    "size_t", "ssize_t", "byte", "word", "qword",
)

private fun highlightPseudo(line: String, cs: androidx.compose.material3.ColorScheme): AnnotatedString {
    val ci = line.indexOf("//")
    val code = if (ci >= 0) line.substring(0, ci) else line
    val comment = if (ci >= 0) line.substring(ci) else ""
    val mono = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = AppText.label)
    return buildAnnotatedString {
        val re = CodeRe.pseudoToken
        var last = 0
        for (m in re.findAll(code)) {
            if (m.range.first > last) {
                withStyle(mono.copy(color = cs.onSurface)) { append(code.substring(last, m.range.first)) }
            }
            val tok = m.value
            val color = when {
                tok.startsWith("\"") || tok.startsWith("'") -> cs.secondary
                tok.startsWith("0x") -> cs.secondary
                tok[0].isDigit() -> cs.secondary
                tok in cKeywords -> cs.primary
                tok in cTypes -> cs.tertiary
                else -> {
                    val after = code.substring(m.range.last + 1)
                    if (after.trimStart().startsWith("(")) cs.primary else cs.onSurface
                }
            }
            val weight = if (tok in cKeywords) FontWeight.SemiBold else FontWeight.Normal
            withStyle(mono.copy(color = color, fontWeight = weight)) { append(tok) }
            last = m.range.last + 1
        }
        if (last < code.length) {
            withStyle(mono.copy(color = cs.onSurface)) { append(code.substring(last)) }
        }
        if (comment.isNotEmpty()) {
            withStyle(mono.copy(color = cs.onSurfaceVariant.copy(alpha = 0.6f))) { append(comment) }
        }
    }
}

/** 伪 C 代码视图（对齐 Explorer So fragment_pseudo_c.xml）：
 *  顶部 meta 行（padding 8dp / bg surfaceVariant / labelSmall）放转换器与范围信息 + 复制全部 / 导出；
 *  下方两栏：行号槽（bg surfaceVariant / monospace 13sp / 右对齐）+ 代码区（monospace 13sp / 行距 +2dp）。 */
@Composable
private fun PseudoView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onGoFunctions: () -> Unit,
    embedded: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val ws = tools.sharedWorkspaceId
    val target = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    var engineMode by remember { mutableStateOf("auto") }
    val key = "pseudo|$ws|$target|$engineMode"

    LaunchedEffect(key, tools.reloadTick) {
        fetchPseudo(context, tools, zh, ws, target, key, engineMode)
    }

    val body = tools.pseudoJson
    val err = errMessageOf(body)
    val obj = remember(body) { runCatching { JSONObject(body) }.getOrNull() }
    val pseudo = remember(body) { obj?.optString("pseudocode").cleanNull().orEmpty() }
    val bounds = remember(body) { obj?.optJSONObject("functionBounds") }
    val coverage = remember(body) { obj?.optJSONObject("pseudocodeCoverage") }
    val typeInf = remember(body) { obj?.optJSONObject("typeInference") }
    val warn = obj?.optString("boundaryWarning").cleanNull().orEmpty()
    val usedEngine = obj?.optString("engine").cleanNull().orEmpty()

    val rawLines = remember(pseudo) { if (pseudo.isBlank()) emptyList() else pseudo.split("\n") }
    // 反编译警告（rz-ghidra / r2dec 的 `// WARNING: …` 注释）从代码里抽出来集中展示：
    // 旧实现把它们混在代码行里，窄屏上每行都被 Ellipsis 截断，看起来像「满屏报错」。
    val pseudoWarns = remember(rawLines) {
        rawLines.map { it.trim() }
            .filter { it.startsWith("// WARNING") || it.startsWith("//WARNING") }
            .map { it.removePrefix("//").trim().removePrefix("WARNING:").trim() }
            .filter { it.isNotEmpty() }
    }
    val allLines = remember(rawLines) {
        rawLines.filter {
            val t = it.trim()
            !(t.startsWith("// WARNING") || t.startsWith("//WARNING"))
        }
    }
    val truncated = allLines.size > 3000
    val lines = remember(allLines) { if (truncated) allLines.take(3000) else allLines }
    var warnsOpen by remember(pseudo) { mutableStateOf(false) }
    val codeStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong)
    val gutterW = (lines.size.toString().length.coerceAtLeast(2) * 9 + 20).dp

    Column(Modifier.fillMaxSize()) {
        if (ws.isBlank() || target.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "请先在函数列表里选择一个函数" else "Pick a function first",
                hint = if (zh) "伪代码以当前选中函数为目标" else "Pseudocode follows the selected function",
                primaryLabel = if (zh) "去函数列表" else "Function list",
                onPrimary = onGoFunctions,
            )
        } else if (tools.viewLoading == key && pseudo.isBlank()) {
            AnalysisLoading()
        } else if (err.isNotBlank()) {
            AnalysisErrorBanner(err)
        } else if (pseudo.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "无伪代码输出" else "No pseudocode",
                hint = if (zh) "该地址可能不是函数入口，换个函数或点「重新生成」" else "Address may not be a function entry",
                primaryLabel = if (zh) "函数列表" else "Function list",
                onPrimary = onGoFunctions,
            )
        } else {
            // 顶部 meta 行（padding 8dp / bg surfaceVariant / labelSmall）
            Row(
                Modifier.fillMaxWidth().background(cs.surfaceVariant).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val metaParts = ArrayList<String>(6)
                metaParts.add(if (zh) "伪 C" else "Pseudo-C")
                if (usedEngine.isNotBlank()) metaParts.add(usedEngine)
                metaParts.add(if (zh) "${lines.size} 行" else "${lines.size} lines")
                bounds?.let { b ->
                    val s = b.optString("startAddr")
                    val e = b.optString("endAddr")
                    if (s.isNotBlank()) metaParts.add("$s-$e")
                }
                coverage?.let { c ->
                    val oob = c.optJSONArray("outOfBoundsAddrs")?.length() ?: 0
                    if (oob > 0) metaParts.add(if (zh) "越界 $oob" else "oob $oob")
                }
                typeInf?.let { ti ->
                    val ks = ti.keys()
                    val ps = ArrayList<String>()
                    while (ks.hasNext()) { val kk = ks.next(); ps.add("$kk=${ti.opt(kk)}") }
                    if (ps.isNotEmpty()) metaParts.add(ps.joinToString(" · "))
                }
                Text(
                    metaParts.joinToString("  ·  "),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tools.viewLoading == key) {
                    CircularProgressIndicator(
                        Modifier.padding(start = 6.dp).size(16.dp),
                        strokeWidth = 2.dp,
                        color = cs.primary,
                    )
                }
                TonalMiniButton(if (zh) "复制全部" else "Copy", Modifier.padding(start = 8.dp)) {
                    copyToClipboard(context, pseudo, zh)
                }
                TonalMiniButton(if (zh) "导出" else "Export", Modifier.padding(start = 8.dp)) {
                    scope.safeLaunch {
                        val f = withContext(Dispatchers.IO) {
                            runCatchingCancellable {
                                val dir = exportsDir(context)
                                if (!dir.exists()) dir.mkdirs()
                                val nm = tools.selectedFunctionName.ifBlank { target }
                                    .replace(Regex("[^A-Za-z0-9_.-]"), "_").take(48)
                                val out = java.io.File(dir, (nm.ifBlank { "func" }) + ".c")
                                out.writeText(pseudo)
                                out
                            }.getOrNull()
                        }
                        if (f != null) shareExportFile(context, f, zh)
                    }
                }
            }
            if (warn.isNotBlank() || pseudoWarns.isNotEmpty()) {
                PseudoWarnPanel(
                    boundary = warn,
                    warns = pseudoWarns,
                    open = warnsOpen,
                    onToggle = { warnsOpen = !warnsOpen },
                    zh = zh,
                )
            }
            // 代码区（行号槽 + 代码，共用一套竖向滚动）
            // 代码区：LazyColumn 虚拟化。旧实现把最多 3000 行 Row+Text 一次性组合，
            // 超大函数进伪C 页要卡好几秒（而且全在内存里）。
            // 行号槽固定不动，代码区共享同一个横向滚动 state —— Lazy 只组合可见的十几行，
            // 所以「共享 state」不会带来多组件争抢的开销。
            val codeHScroll = rememberScrollState()
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(lines.size) { idx ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Box(
                            Modifier.width(gutterW).fillMaxHeight()
                                .background(cs.surfaceVariant)
                                .padding(start = 12.dp, end = 8.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Text(
                                "${idx + 1}",
                                style = codeStyle,
                                color = cs.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(codeHScroll)) {
                            Text(
                                highlightPseudo(lines[idx], cs),
                                style = codeStyle,
                                color = cs.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                            )
                        }
                    }
                }
                if (truncated) {
                    item {
                        Text(
                            if (zh) "… 已截断，仅显示前 3000 行（完整内容点「复制全部」）"
                            else "… truncated to first 3000 lines (use Copy for full text)",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────── CFG ─────────────────────────

/** 把整函数伪C 按「块首行下标」切分为 块地址 → 伪C 行（r2dec convertWithBlockMap 输出）。 */
private fun splitPseudoBlocks(body: List<String>, firstLine: Map<Long, Int>): Map<Long, List<String>> {
    if (body.isEmpty() || firstLine.isEmpty()) return emptyMap()
    val sorted = firstLine.entries.sortedBy { it.value }
    val m = LinkedHashMap<Long, List<String>>()
    for (i in sorted.indices) {
        val addr = sorted[i].key
        val from = sorted[i].value.coerceIn(0, body.size)
        val to = (if (i + 1 < sorted.size) sorted[i + 1].value else body.size).coerceIn(from, body.size)
        if (to > from) {
            val lines = body.subList(from, to).map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) m[addr] = lines
        }
    }
    return m
}

/**
 * 控制流页（完全对齐 Explorer So `ControlFlowTabFragment` / `CfgGraphFragment` / `CfgNodeListFragment`）：
 * 二级 TabLayout（MODE_FIXED + tabGravity=FILL，两个等分页签「图形化 / 节点列表」）+
 * 全屏内容：图形化 = 整屏 CFG 画布；节点列表 = 可搜索/可排序的缩进树（点行 → 切图形化并高亮该块）。
 */
@Composable
private fun CfgView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onGoFunctions: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    // 布局引擎（默认 ELK）与块内容由 tools.cfgUi 提供（分析页 ⋮ 菜单「控制流画布」切换）；
    // 画布本身只保留右下角工具条 + 左下角小地图（完全对齐 Exbin CfgCanvasView）。
    var cfgInsns by remember { mutableStateOf<Map<Long, List<String>>>(emptyMap()) }
    val scope = rememberCoroutineScope()
    val ws = tools.sharedWorkspaceId
    val target = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    // 二级页签 + 列表态
    var cwTab by remember { mutableStateOf("graph") }
    var listQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(0) }
    var focusAddr by remember { mutableStateOf("") }
    var focusTok by remember { mutableStateOf(0) }
    // 进入「控制流」页（或切换函数）时，若当前 CFG 不属于本函数就自动重新生成 ——
    // 否则会沿用上一位目标留下的 CFG（典型症状：函数详情 0x16c8 的控制流却显示别的块 loc_d30）。
    LaunchedEffect(ws, target, tools.reloadTick) {
        if (ws.isBlank() || target.isBlank()) return@LaunchedEffect
        // 判定必须带 workspaceId：不同 SO 里同名同址函数（sub_xxxx/JNI_OnLoad）会命中
        // 上一个文件的 CFG，且之后不会自愈。
        val same = tools.cfgKey == "$ws|$target" && tools.cfgJson.isNotBlank() && errMessageOf(tools.cfgJson).isBlank()
        if (!same) loadCfg(context, tools, zh, scope, target)
    }
    // 块级指令（pdfj）：画布「汇编块」模式要用它，控制流「节点列表」的「N 条指令」也要用它
    // —— 所以三种内容模式（summary/asm/pseudo）都要取，不能只在非 summary 时取（那样节点列表恒显 0 条指令）。
    // 单块兜底重建的图（rzCfg 只给 1 个块时用线性指令自己切块）
    var rebuiltCfg by remember { mutableStateOf<CfgGraph?>(null) }
    // 尾跳调用点展开要用整函数线性指令（数据流靠它做栈槽配对）
    var cfgLinear by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    val funcVaLong = remember(target) { parseCfgAddr(target) }
    LaunchedEffect(tools.cfgUi.contentMode, tools.cfgJson, target, ws) {
        rebuiltCfg = null
        if (ws.isBlank() || tools.cfgJson.isBlank() || target.isBlank()) return@LaunchedEffect
        val m = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                when (tools.cfgUi.contentMode) {
                    "pseudo" -> {
                        // 优先：r2dec 精确块映射（对标 Exbin BlockPseudoCProvider.convertWithBlockMap）
                        val engP = EngineProvider.get(context)
                        val agTxt = rzText(engP.rzCommand(ws, "", "s $target; agf json"))
                        val mapped = com.soreverse.mcp.engine.R2DecEngine.decompileBlocks(agTxt, target)
                        if (mapped != null) {
                            splitPseudoBlocks(mapped.first, mapped.second)
                        } else {
                            // 兜底：启发式伪 C 按 label_<hex>: 切分
                            val r = callMcpTool(context, "taffy_so_decompile", JSONObject()
                                .put("workspaceId", ws).put("locator", target)
                                .put("strict", false).put("engine", "java"))
                            parsePseudoBlocks(r?.optString("pseudocode").orEmpty())
                        }
                    }
                    else -> {
                        val eng = EngineProvider.get(context)
                        // `e scr.color=0`：rizin disasm 默认带 ANSI 颜色码，会以 `[31m` 形式泄漏到界面。
                        // `agf json`：块级图、节点带 body；`pdfj`：线性指令数组（无 blocks 字段）——
                        // 两者取并集：agf 有 body 的块用它，没有的用 pdfj 按块区间归并补齐
                        //（只看 agf 时部分块会显示「0 条指令」）。
                        val g = runCatching { parseCfgGraph(tools.cfgJson) }.getOrNull()
                        // 一次调用跑完 agf + pdfj：native 每条命令都要重建 RzCore 并全量分析
                        //（6.7MB 的 SO 要 3~10 秒），合并后 CFG 重建从 2~3 次分析降到 1 次。
                        val chunks = splitJsonChunks(
                            rzText(eng.rzCommand(ws, "", "e scr.color=0; s $target; agf json; s $target; pdfj")),
                        )
                        val byGraph = parseGraphInsns(chunks.getOrElse(0) { "{}" })
                        // `pdfj` 只覆盖「已被 af 分析的函数」内的指令；函数没进分析库时它返回空数组，
                        // 这正是节点列表一片「0 条指令」的根因 → 退化为从函数入口线性反汇编（pDj）。
                        var linear = parsePdfjLinear(chunks.getOrElse(1) { "[]" })
                        if (linear.isEmpty()) {
                            linear = parsePdfjLinear(
                                rzText(eng.rzCommand(ws, "", "e scr.color=0; s $target; pDj 4000")),
                            )
                        }
                        val byLinear = mergeLinearInsns(linear, g)
                        val merged = LinkedHashMap<Long, List<String>>()
                        g?.blocks?.forEach { b ->
                            // pdfj 是**逐指令**的（每条一项），计数最准；agf 的 body 是按块渲染的文本，
                            // 行数可能与真实指令数不一致（旧实现优先 agf → 用户看到「N 条指令」数字不对）。
                            val pick = byLinear[b.addrValue]?.takeIf { it.isNotEmpty() }
                                ?: byGraph[b.addrValue]?.takeIf { it.isNotEmpty() }
                            if (pick != null) merged[b.addrValue] = pick
                        }
                        byLinear.forEach { (k, v) -> if (k !in merged) merged[k] = v }
                        byGraph.forEach { (k, v) -> if (k !in merged) merged[k] = v }
                        // rzCfg 只给 1 个块（函数边界没切）而线性指令很多 → 按跳转自己重建：
                        // 否则「控制流图形化」只有一个框，节点列表里那一个块挂着上千条指令。
                        val rebuilt = if ((g?.blocks?.size ?: 0) <= 1 && linear.size > 8) {
                            // pageSize>8：说明 rizin 把整段当一块，才需要自己切。
                            // memReader 供 AArch64 跳表解析（`adrp`+`add`+`br xN`）读表项：每次读都是一次
                            // rzCommand 全量分析，所以按表地址缓存，一个函数最多读几次。
                            val readMem = AnalysisCfgRebuild.memReaderOf { cmd ->
                                rzText(eng.rzCommand(ws, "", cmd))
                            }
                            // irj 走 lazy：函数里没有 br 时不必为它跑一次全量分析
                            val relocs by lazy { AnalysisCfgRebuild.parseRelocNames(rzText(eng.rzCommand(ws, "", "irj"))) }
                            AnalysisCfgRebuild.rebuild(
                                tools.selectedFunctionName.ifBlank { target }, target, linear,
                                memReader = readMem,
                                slotReader = AnalysisCfgRebuild.makeSlotReader(readMem, relocs),
                            )
                        } else null
                        cfgLinear = linear
                        rebuiltCfg = rebuilt
                        // 重建出的块换了起点，块内指令要按新块区间重新归并，否则列表全是 0 条
                        if (rebuilt != null) mergeLinearInsns(linear, rebuilt) else merged
                    }
                }
            }.getOrNull() ?: emptyMap()
        }
        cfgInsns = m
    }
    val err = errMessageOf(tools.cfgJson)
    val hasGraph = tools.cfgJson.isNotBlank() && err.isBlank()
    val fnLabel = tools.selectedFunctionName.ifBlank { tools.cfgTarget }

    // 兜底：一键定位入口点（ELF 入口 → 首个函数 → 列表第一项）
    fun useEntryPoint() {
        scope.safeLaunch {
            tools.cfgLoading = true
            val p = resolveCfgEntry(context, tools)
            tools.cfgLoading = false
            if (p != null) {
                tools.selectedFunctionName = p.first
                tools.selectedFunctionVa = p.second
                tools.decompileTarget = p.first
                tools.disasmAddr = p.second.ifBlank { p.first }
                loadCfg(context, tools, zh, scope, p.second.ifBlank { p.first })
            } else {
                tools.cfgJson = errJson(
                    if (zh) "无法自动定位入口点：未找到任何函数" else "Could not auto-locate an entry point",
                )
            }
        }
    }

    val graph = remember(tools.cfgJson, rebuiltCfg) {
        rebuiltCfg ?: if (tools.cfgJson.isBlank()) null
        else runCatching { parseCfgGraph(tools.cfgJson) }.getOrNull()
    }
    val treeRows = remember(graph) { buildCfgTree(graph) }

    // 按需拉取单个块的指令（有些块不在本函数体内、pdfj 归并拿不到，展开时才补一次）。
    fun loadBlockInsns(addr: Long) {
        if (ws.isBlank() || addr <= 0L) return
        scope.safeLaunch {
            val list = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    val txt = rzText(eng.rzCommand(ws, "", "e scr.color=0; s " + java.lang.Long.toHexString(addr) + "; pdj"))
                    parsePdfjOps(txt).map { it.text }
                }.getOrDefault(emptyList())
            }
            if (list.isNotEmpty()) cfgInsns = cfgInsns + (addr to list)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ── 二级页签（TabLayout fixed + fill：两个等分页签）──
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TabRow(
                selectedTabIndex = if (cwTab == "list") 1 else 0,
                modifier = Modifier.weight(1f),
                containerColor = cs.surface,
                contentColor = cs.primary,
                divider = {},
            ) {
                listOf(
                    "graph" to (if (zh) "图形化" else "Graph"),
                    "list" to (if (zh) "节点列表" else "Nodes"),
                ).forEach { (k, l) ->
                    Tab(
                        selected = cwTab == k,
                        onClick = { cwTab = k },
                        text = {
                            Text(
                                l,
                                fontSize = AppText.bodyStrong,
                                fontWeight = if (cwTab == k) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (cwTab == k) cs.primary else cs.onSurfaceVariant,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
            TailExpandButton(context, ws, funcVaLong, cfgLinear, zh)
        }
        GroupDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Pick a file from the top bar",
                )
                target.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "请先在函数列表里选择一个函数" else "Pick a function first",
                    hint = if (zh) "控制流图以选中函数的入口地址为目标；也可以直接点「入口点」自动定位"
                        else "CFG targets the selected function entry; or tap Entry",
                    primaryLabel = if (zh) "去函数列表" else "Function list",
                    onPrimary = onGoFunctions,
                    secondaryLabel = if (zh) "入口点" else "Entry",
                    onSecondary = { useEntryPoint() },
                )
                tools.cfgLoading -> AnalysisLoading()
                tools.cfgJson.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "尚未生成控制流图" else "No CFG yet",
                    hint = if (zh) "点「重新生成」为当前函数生成控制流图" else "Tap Rebuild to generate a CFG for the current function",
                    primaryLabel = if (zh) "重新生成" else "Rebuild",
                    onPrimary = { loadCfg(context, tools, zh, scope, target) },
                )
                !hasGraph -> AnalysisEmptyState(
                    title = if (zh) "无法生成控制流图" else "CFG unavailable",
                    hint = err.ifBlank { if (zh) "引擎未返回可用的基本块数据" else "No usable basic blocks were returned" },
                    primaryLabel = if (zh) "入口点" else "Entry",
                    onPrimary = { useEntryPoint() },
                    secondaryLabel = if (zh) "重试" else "Retry",
                    onSecondary = { loadCfg(context, tools, zh, scope, target) },
                )
                cwTab == "list" -> CfgNodeListView(
                    graph = graph,
                    insns = cfgInsns,
                    query = listQuery,
                    onQuery = { listQuery = it },
                    sortMode = sortMode,
                    onSort = { sortMode = it },
                    zh = zh,
                    onNeedInsns = { addr -> loadBlockInsns(addr) },
                    onPickBlock = { addr ->
                        focusAddr = addr
                        focusTok++
                        cwTab = "graph"
                    },
                )
                else -> CfgCanvas(
                    json = tools.cfgJson,
                    zh = zh,
                    modifier = Modifier.fillMaxSize(),
                    ui = tools.cfgUi,
                    blockLines = cfgInsns,
                    fnLabel = fnLabel,
                    highlightTexts = if (focusAddr.isBlank()) emptySet() else setOf(focusAddr),
                    focusText = focusAddr,
                    focusToken = focusTok,
                )
            }
        }
    }
}

// ── 控制流「节点列表」：树行模型（对齐 Exbin CfgNodeListFragment.buildTreeNodes） ──

/** 一个 CFG 树行：depth 缩进、kids 子节点下标、ref 是否已访问过的引用边、entry 是否入口。 */
private class CfgTreeRow(
    /** 行 id（唯一）：同一块可能因多条边出现多次（对齐 Exbin buildTreeNodes），不能用块下标做 key。 */
    val rowId: Int,
    val index: Int,
    val depth: Int,
    val kids: List<Int>,
    val ref: Boolean,
    val entry: Boolean,
    /** 父行到本行的边类型标签（Exbin：true / false / next），根为 null。 */
    val edgeLabel: String? = null,
)

/**
 * 从 CFG 图构建树（对齐 Exbin `CfgNodeListFragment.buildTreeNodes`）：
 * 从入口 BFS，**每条出边生成一个子行**（同一块被多条边指向时会出现多行，重复行标 `(ref)`）；
 * 子边排序 TRUE_BRANCH < FALSE_BRANCH < 其它；BFS 后未被访问的块补为 depth=0 根。
 */
private fun buildCfgTree(graph: CfgGraph?): List<CfgTreeRow> {
    if (graph == null || graph.blocks.isEmpty()) return emptyList()
    val n = graph.blocks.size
    val rank = { e: CfgEdge -> if (e.kind == "jump") 0 else if (e.kind == "fail") 1 else 2 }
    val outEdges = Array(n) { i -> graph.edges.filter { it.from == i && it.to in 0 until n && it.to != i } }
    val sortedKids = Array(n) { i -> outEdges[i].sortedBy { rank(it) }.map { it.to }.distinct() }
    val visited = BooleanArray(n)
    val rows = ArrayList<CfgTreeRow>(n)
    val kidsOf = HashMap<Int, MutableList<Int>>()
    val depthOf = HashMap<Int, Int>()
    val blockOf = HashMap<Int, Int>()
    var nextId = 0
    fun addRow(index: Int, depth: Int, ref: Boolean, entry: Boolean, label: String?): Int {
        val id = nextId++
        rows.add(CfgTreeRow(id, index, depth, emptyList(), ref, entry, label))
        depthOf[id] = depth
        blockOf[id] = index
        return id
    }
    val rootId = addRow(0, 0, false, true, null)
    visited[0] = true
    val queue = ArrayDeque<Int>()
    queue.add(rootId)
    while (queue.isNotEmpty()) {
        val rid = queue.removeFirst()
        val u = blockOf[rid] ?: continue
        val d = depthOf[rid] ?: 0
        // Exbin：只有「真·条件分支」（jump 与 fail 指向不同目标）才标 true/false，否则标 next
        val jumpTo = outEdges[u].firstOrNull { it.kind == "jump" }?.to
        val failTo = outEdges[u].firstOrNull { it.kind == "fail" }?.to
        val conditional = jumpTo != null && failTo != null && jumpTo != failTo
        val ids = ArrayList<Int>()
        sortedKids[u].forEach { v ->
            val k = outEdges[u].firstOrNull { it.to == v && it.kind == "jump" }?.kind
                ?: outEdges[u].firstOrNull { it.to == v }?.kind ?: "edge"
            val lbl = when {
                !conditional -> "next"
                k == "jump" -> "true"
                k == "fail" -> "false"
                else -> "next"
            }
            val isRef = visited[v]
            val cid = addRow(v, d + 1, isRef, false, lbl)
            ids.add(cid)
            if (!isRef) {
                visited[v] = true
                queue.add(cid)
            }
        }
        kidsOf[rid] = ids
    }
    for (i in 0 until n) {
        if (!visited[i]) {
            visited[i] = true
            addRow(i, 0, false, false, null)
        }
    }
    return rows.map { r ->
        CfgTreeRow(r.rowId, r.index, r.depth, kidsOf[r.rowId]?.toList() ?: emptyList(), r.ref, r.entry, r.edgeLabel)
    }
}

/**
 * 控制流「节点列表」页（完全对齐 Exbin CfgNodeListFragment）：
 * 搜索框（hint「搜索节点地址、指令…」）+ 排序（树序/地址升序/地址降序/指令数升序/指令数降序）+
 * 缩进树行（toggle ▼/▶/●、标题 loc_xxxx [Entry]/(ref)、副标题「N 条指令 | mnemonic opStr」）。
 */
@Composable
private fun CfgNodeListView(
    graph: CfgGraph?,
    insns: Map<Long, List<String>>,
    query: String,
    onQuery: (String) -> Unit,
    sortMode: Int,
    onSort: (Int) -> Unit,
    zh: Boolean,
    onNeedInsns: (Long) -> Unit = {},
    onPickBlock: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val rows = remember(graph) { buildCfgTree(graph) }
    val blocks = graph?.blocks ?: emptyList()
    val collapsed = remember(graph) { mutableStateOf(setOf<Int>()) }
    // 行点击 = 展开/收起该块的「每一条指令」（旧实现点行直接跳到图形化 → 用户看不到详细指令）
    val expandedInsn = remember(graph) { mutableStateOf(setOf<Int>()) }
    val visible = remember(rows, collapsed.value, query, sortMode) {
        val q = query.trim().lowercase()
        if (sortMode != 0) {
            val base = blocks.mapNotNull { b -> rows.firstOrNull { it.index == b.index } }
            val sorted = when (sortMode) {
                1 -> base.sortedBy { blocks[it.index].addrValue }
                2 -> base.sortedByDescending { blocks[it.index].addrValue }
                3 -> base.sortedBy { insns[blocks[it.index].addrValue]?.size ?: 0 }
                else -> base.sortedByDescending { insns[blocks[it.index].addrValue]?.size ?: 0 }
            }
            if (q.isEmpty()) sorted else sorted.filter { m ->
                val b = blocks[m.index]
                b.addrText.lowercase().contains(q) || b.summary.lowercase().contains(q)
            }
        } else {
            // 树序：某行可见 ⟺ 它所有祖先都没被折叠（对齐 Exbin isParentExpanded 的递归语义）。
            // 旧实现只把「折叠行的直接子节点」加入 hidden，孙节点照样显示 —— 这就是「收起有 bug」。
            val parentOf = HashMap<Int, Int>()
            rows.forEach { r -> r.kids.forEach { k -> if (k !in parentOf) parentOf[k] = r.rowId } }
            fun anyAncestorCollapsed(rowId: Int): Boolean {
                var p = parentOf[rowId]
                while (p != null) {
                    if (p in collapsed.value) return true
                    p = parentOf[p]
                }
                return false
            }
            val out = ArrayList<CfgTreeRow>()
            rows.forEach { r ->
                if (anyAncestorCollapsed(r.rowId)) return@forEach
                if (q.isEmpty() || rowMatches(r, blocks, insns, q)) out.add(r)
            }
            out
        }
    }
    fun blockTitle(b: CfgBlock, r: CfgTreeRow?): String {
        var s = "loc_" + java.lang.Long.toHexString(b.addrValue)
        if (r?.entry == true) s += if (zh) " [Entry]" else " [Entry]"
        if (r?.ref == true) s += " (ref)"
        if (r?.edgeLabel != null) s += " — " + r.edgeLabel
        return s
    }
    fun insnOf(b: CfgBlock): Pair<Int, String> {
        // 首行摘要直接用整条指令（旧实现只取前两个词，"mov w0, #0" 会变成 "mov w0,"）
        fun brief(raw: String): String {
            val t = raw.trim()
            return if (t.length > 44) t.take(44) + "…" else t
        }
        val list = insns[b.addrValue].orEmpty()
        if (list.isNotEmpty()) return list.size to brief(list.first())
        val lines = b.summary.split("\n").filter { it.isNotBlank() }
        return lines.size to brief(lines.firstOrNull().orEmpty())
    }

    Column(Modifier.fillMaxSize()) {
        // 搜索 + 排序（Exbin：toolbar padding 16/12/16/8，hint「搜索节点地址、指令…」+ Spinner）
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.bodyMedium,
                leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { onQuery("") }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                },
                placeholder = {
                    Text(
                        if (zh) "搜索节点地址、指令…" else "search node addr / insn",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            // Exbin CfgNodeListFragment：排序是「树序 ▼」下拉 Spinner，不是一排 chip
            SortDropdown(sortMode, onSort, zh)
        }
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                blocks.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无节点" else "No nodes",
                    hint = if (zh) "先生成控制流图" else "build a CFG first",
                )
                visible.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配项" else "No match",
                    hint = if (zh) "换个关键字再试" else "Try another keyword",
                )
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp)) {
                    items(visible, key = { it.rowId }) { r ->
                        val b = blocks.getOrNull(r.index) ?: return@items
                        val leaf = r.kids.isEmpty()
                        val collapsedNow = r.rowId in collapsed.value
                        val insnOpen = r.index in expandedInsn.value
                        Column(Modifier.fillMaxWidth()) {
                            // 行即整宽（旧实现给 ListItem 加了 widthIn(min = 360.dp)，窄屏直接横向溢出 →
                            // 标题被切、「N 条指令 | mnemonic」被切、展开的指令看起来「挂到别的节点下面」）。
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        expandedInsn.value = if (insnOpen) expandedInsn.value - r.index
                                        else expandedInsn.value + r.index
                                    }
                                    .padding(
                                        start = (10 + minOf(r.depth, 8) * 14).dp,
                                        end = 8.dp,
                                        top = 5.dp,
                                        bottom = 5.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !leaf) {
                                            val next = !collapsedNow
                                            collapsed.value =
                                                if (next) collapsed.value + r.rowId else collapsed.value - r.rowId
                                            if (next) expandedInsn.value = expandedInsn.value - r.index
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (leaf) "●" else if (collapsedNow) "▶" else "▼",
                                        fontSize = AppText.label,
                                        color = if (leaf) cs.onSurfaceVariant else cs.primary,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        blockTitle(b, r),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = AppText.body,
                                        fontWeight = if (r.entry || r.ref) FontWeight.SemiBold else FontWeight.Normal,
                                        color = when {
                                            r.ref -> cs.error
                                            r.entry -> cs.primary
                                            else -> cs.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val (cnt, head) = insnOf(b)
                                    Text(
                                        "$cnt " + (if (zh) "条指令" else "insns") +
                                            (if (head.isBlank()) "" else "  ·  $head"),
                                        fontSize = AppText.label,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                                Text(
                                    if (insnOpen) (if (zh) "收起" else "Hide") else (if (zh) "指令" else "Insns"),
                                    fontSize = AppText.label,
                                    color = if (insnOpen) cs.primary else cs.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }

                        // ── 块内指令明细（点「指令」按钮展开）──
                        if (insnOpen) {
                            val detail = insns[b.addrValue].orEmpty()
                            Column(
                                Modifier.fillMaxWidth().padding(
                                    start = (10 + minOf(r.depth, 8) * 14 + 28 + 2).dp,
                                    end = 8.dp, bottom = 8.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (detail.isEmpty()) {
                                    // 该块不在 pdfj 覆盖范围内（例如跨函数/PLT 目标）→ 展开时按需拉一次
                                    LaunchedEffect(r.index, insnOpen) {
                                        if (insnOpen) onNeedInsns(b.addrValue)
                                    }
                                    Text(
                                        if (zh) "正在加载本块指令…" else "loading instructions…",
                                        fontSize = AppText.label,
                                        color = cs.onSurfaceVariant,
                                    )
                                } else {
                                    detail.forEachIndexed { i, ins ->
                                        Text(
                                            "${i + 1}.  $ins",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = AppText.body,
                                            color = cs.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}

/** 控制流「节点列表」排序下拉（对齐 Exbin CfgNodeListFragment 的 sortSpinner）。 */
@Composable
private fun SortDropdown(sortMode: Int, onSort: (Int) -> Unit, zh: Boolean) {
    val cs = MaterialTheme.colorScheme
    val labels = if (zh) listOf("树序", "地址升序", "地址降序", "指令数升序", "指令数降序")
    else listOf("tree", "addr+", "addr-", "insn+", "insn-")
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clickable { open = true }.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(labels.getOrElse(sortMode) { labels[0] }, style = MaterialTheme.typography.bodyMedium, color = cs.primary, maxLines = 1)
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = cs.primary, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            labels.forEachIndexed { i, l ->
                DropdownMenuItem(text = { Text(l, fontSize = AppText.body) }, onClick = { onSort(i); open = false })
            }
        }
    }
}

/** 树序搜索时判断某行是否命中（地址 / 指令 / 摘要）。 */
private fun rowMatches(r: CfgTreeRow, blocks: List<CfgBlock>, insns: Map<Long, List<String>>, q: String): Boolean {
    val b = blocks.getOrNull(r.index) ?: return false
    if (b.addrText.lowercase().contains(q) || b.summary.lowercase().contains(q)) return true
    return insns[b.addrValue].orEmpty().any { it.lowercase().contains(q) }
}

// ───────────────────────── 列表视图（字符串 / 符号 / 导入 / 节区） ─────────────────────────

/** 卡片列表（结构类视图共用：图标 + 标题 + 地址/元信息 + 类型 chip）。 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AnalysisCardList(
    rows: kotlin.collections.List<AnalysisRow>,
    icon: ImageVector,
    /** 长按动作（可选）：列表里快速复制地址/名称，不必点进详情页。 */
    onLongPick: ((AnalysisRow) -> Unit)? = null,
    // onPick 必须保持最后一个参数：多处调用点用的是尾随 lambda，插到它后面会把 lambda 绑错。
    onPick: (AnalysisRow) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
    ) {
        items(rows, key = { r -> r.key }) { row ->
            val shape = RoundedCornerShape(10.dp)
            Column(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .clip(shape)
                    .background(cs.surfaceVariant)
                    .then(
                        if (onLongPick != null) {
                            Modifier.combinedClickable(onClick = { onPick(row) }, onLongClick = { onLongPick(row) })
                        } else {
                            Modifier.clickable { onPick(row) }
                        }
                    )
                    .padding(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (row.va.isNotBlank()) {
                        Text(
                            row.va,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            fontWeight = FontWeight.Bold,
                            color = cs.onPrimaryContainer,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .defaultMinSize(minWidth = 22.dp)
                                .clip(RoundedCornerShape(AppShape.xs))
                                .background(cs.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        row.title.ifBlank { "--" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // 右侧来源 chip（Exbin tv_type：Symbol / LinearSweep）
                    if (row.badge.isNotBlank()) {
                        Text(
                            row.badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                if (row.sub.isNotBlank()) {
                    Text(
                        row.sub,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (row.meta.isNotBlank()) {
                    Text(
                        row.meta,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/** 列表视图通用外壳（取数 + 状态分支 + 卡片列表）。 */
/** Explorer So 式列表页：视图显示名（统计行用）。 */
private fun analysisListTitle(view: String, zh: Boolean): String = when (view) {
    "functions" -> if (zh) "函数" else "Functions"
    "strings" -> if (zh) "字符串" else "Strings"
    "symbols" -> if (zh) "符号" else "Symbols"
    "imports" -> if (zh) "导入" else "Imports"
    "sections" -> if (zh) "节区" else "Sections"
    "segments" -> if (zh) "程序段" else "Segments"
    "relocs" -> if (zh) "重定位" else "Relocations"
    "dynamic" -> if (zh) "动态段" else "Dynamic"
    "libraries" -> if (zh) "依赖库" else "Libraries"
    "hashes" -> if (zh) "哈希" else "Hashes"
    "versions" -> if (zh) "版本" else "Versions"
    "entries" -> if (zh) "入口点" else "Entries"
    "elfhdr" -> if (zh) "ELF 头" else "ELF header"
    else -> analysisViewLabel(view, zh)
}

/** Explorer So 式搜索框说明：明确可搜范围，替代光秃秃的输入框。 */
private fun analysisListHint(view: String, zh: Boolean): String = when (view) {
    "functions" -> if (zh) "搜索函数（按名称 / 地址 / 节区）" else "search functions (name / addr / section)"
    "strings" -> if (zh) "搜索字符串内容" else "search string content"
    "symbols" -> if (zh) "搜索符号（按名称 / 地址）" else "search symbols (name / addr)"
    "imports" -> if (zh) "搜索导入（按名称 / 库）" else "search imports (name / lib)"
    "sections" -> if (zh) "搜索节区（按名称）" else "search sections (name)"
    "segments" -> if (zh) "搜索程序段（按名称 / 类型）" else "search segments (name / type)"
    "relocs" -> if (zh) "搜索重定位（按符号 / 地址）" else "search relocations (symbol / addr)"
    "dynamic" -> if (zh) "搜索动态项（按名称 / 值）" else "search dynamic entries (name / value)"
    "libraries" -> if (zh) "搜索依赖库" else "search libraries"
    "hashes" -> if (zh) "搜索哈希" else "search hashes"
    "versions" -> if (zh) "搜索版本符号" else "search version symbols"
    "entries" -> if (zh) "搜索入口（按名称 / 地址）" else "search entries (name / addr)"
    "elfhdr" -> if (zh) "搜索字段" else "search fields"
    else -> if (zh) "搜索" else "Search"
}

@Composable
private fun ListScaffold(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    view: String,
    limit: Int,
    onRefresh: () -> Unit,
    rowsFromJson: (String?) -> kotlin.collections.List<AnalysisRow>,
    onPick: (AnalysisRow) -> Unit,
    filterBar: (@Composable () -> Unit)? = null,
    rowFilter: ((kotlin.collections.List<AnalysisRow>) -> kotlin.collections.List<AnalysisRow>)? = null,
) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val cacheKey = "$view|$ws|"

    LaunchedEffect(cacheKey, tools.reloadTick) {
        loadListCache(context, tools, view, ws, cacheKey, limit)
    }
    val rows = remember(tools.viewCache[cacheKey]) { rowsFromJson(tools.viewCache[cacheKey]) }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(rows, query) {
        if (query.isBlank()) rows
        else rows.filter {
            it.title.contains(query, true) || it.meta.contains(query, true) || it.text.contains(query, true)
        }
    }
    // 视图专属过滤（如字符串的 编码 / 节区 / 长度），在关键字过滤之后叠加。
    val shown = if (rowFilter == null) filtered else rowFilter(filtered)

    Column(Modifier.fillMaxSize()) {
        // 计数行（对齐 fragment_list_tab：tv_count，padding 12dp / labelSmall / onSurfaceVariant）
        Text(
            analysisListTitle(view, zh) + " · " + (if (zh) "共" else "total") + " ${rows.size} " + (if (zh) "项" else "items") +
                (if (query.isNotBlank()) " · " + (if (zh) "匹配" else "match") + " ${filtered.size}" else "") +
                (if (rowFilter != null) " · " + (if (zh) "显示" else "shown") + " ${shown.size}" else ""),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
        )
        filterBar?.invoke()
        // 搜索框（对齐 fragment_list_tab：OutlinedBox / marginH 12dp / marginBottom 8dp）
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 56.dp),
            shape = RoundedCornerShape(4.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
            placeholder = {
                Text(
                    analysisListHint(view, zh),
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        GroupDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Open the ≡ rail (top-left) to pick a file",
                )
                tools.viewLoading == cacheKey && rows.isEmpty() -> AnalysisLoading()
                rows.isEmpty() && !tools.viewCache.containsKey(cacheKey) -> AnalysisErrorBanner(
                    errMessageOf(tools.viewCache[cacheKey]).ifBlank {
                        if (zh) "加载失败，点「刷新」重试" else "Load failed, tap Refresh"
                    },
                )
                rows.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "暂无数据" else "No data",
                    hint = if (zh) "该文件可能不含这一类内容" else "This file may not contain this kind of data",
                    primaryLabel = if (zh) "刷新" else "Refresh",
                    onPrimary = onRefresh,
                )
                filtered.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配项" else "No match",
                    hint = if (zh) "换个关键字再试" else "Try another keyword",
                )
                else -> AnalysisCardList(
                    rows = shown,
                    icon = analysisViewIcon(view),
                    onPick = onPick,
                )
            }
        }
    }
}

/** Explorer So 字符串过滤按钮（MaterialButtonToggleGroup：编码 / 节区 / 长度，点击弹选项列表）。 */
@Composable
private fun FilterChipMenu(label: String, value: String, options: kotlin.collections.List<String>, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val all = options.firstOrNull().orEmpty()
    val active = value != all
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(AppShape.sm),
            color = if (active) cs.secondaryContainer else Color.Transparent,
            contentColor = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant,
            border = BorderStroke(1.dp, if (active) Color.Transparent else cs.outlineVariant),
            modifier = Modifier.heightIn(min = 32.dp),
        ) {
            Row(Modifier.padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (active) "$label: $value" else label, fontSize = AppText.body, maxLines = 1)
                Spacer(Modifier.size(4.dp))
                Icon(Icons.Filled.KeyboardArrowDown, null, modifier = Modifier.size(14.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.take(60).forEach { o ->
                DropdownMenuItem(
                    text = { Text(o, fontSize = AppText.body) },
                    onClick = { onPick(o); open = false },
                )
            }
        }
    }
}

/** 取 JSON 数组里某字段的去重取值（供过滤按钮列表）。 */
private fun distinctOf(arr: JSONArray, key: String): kotlin.collections.List<String> =
    (0 until arr.length()).mapNotNull { i ->
        arr.optJSONObject(i)?.optString(key)?.takeIf { t -> t.isNotBlank() }
    }.distinct().sorted().take(40)

/** 字符串：地址 | 长度 | 内容（点行复制内容）。 */
@Composable
private fun StringsView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onPick: (AnalysisRow) -> Unit,
) {
    val all = if (zh) "全部" else "All"
    val cacheKey = "strings|${tools.sharedWorkspaceId}|"
    val arr = remember(tools.viewCache[cacheKey], tools.reloadTick) { itemsArray(tools.viewCache[cacheKey]) }
    val encOptions = remember(arr) { distinctOf(arr, "encoding") }
    val secOptions = remember(arr) { distinctOf(arr, "section") }
    var encF by remember { mutableStateOf(all) }
    var secF by remember { mutableStateOf(all) }
    var minLen by remember { mutableStateOf(0) }
    ListScaffold(
        tools = tools, zh = zh, context = context, view = "strings", limit = 400,
        onRefresh = onRefresh,
        rowsFromJson = { json ->
            val a = itemsArray(json)
            (0 until a.length()).mapNotNull { i ->
                val it = a.optJSONObject(i) ?: return@mapNotNull null
                val off = it.optString("offset").ifBlank { it.optString("addr") }
                val len = it.optLong("length", -1L)
                val enc = it.optString("encoding")
                val sec = it.optString("section")
                val value = it.optString("value")
                AnalysisRow(
                    key = "s$i|$off",
                    title = value,
                    meta = listOf("${if (len >= 0) len else "-"}", enc.ifBlank { sec })
                        .filter { t -> t.isNotBlank() }.joinToString(" · "),
                    va = off,
                    text = value,
                    enc = enc,
                    sec = sec,
                    len = if (len >= 0) len.toInt() else -1,
                )
            }
        },
        filterBar = {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChipMenu(if (zh) "编码" else "Encoding", encF, listOf(all) + encOptions) { encF = it }
                FilterChipMenu(if (zh) "节区" else "Section", secF, listOf(all) + secOptions) { secF = it }
                FilterChipMenu(
                    if (zh) "长度" else "Length",
                    if (minLen == 0) all else "≥$minLen",
                    listOf(all, "≥4", "≥8", "≥16", "≥32"),
                ) { v -> minLen = if (v.startsWith("≥")) v.drop(1).toIntOrNull() ?: 0 else 0 }
            }
        },
        rowFilter = { list ->
            list.filter { r ->
                (encF == all || r.enc.equals(encF, true)) &&
                    (secF == all || r.sec == secF) &&
                    (minLen == 0 || r.len >= minLen)
            }
        },
        onPick = onPick,
    )
}

/** 符号：地址 | 类型 | 绑定 | 名称（demangled 优先）。 */
@Composable
private fun SymbolsView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onPick: (AnalysisRow) -> Unit,
) {
    ListScaffold(
        tools = tools, zh = zh, context = context, view = "symbols", limit = 400,
        onRefresh = onRefresh,
        rowsFromJson = { json ->
            val arr = itemsArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                // optString 对 JSONObject.NULL 在 Android 上返回字符串 "null"，必须 cleanNull 过滤。
                val va = it.optString("value").cleanNull().ifBlank { it.optString("addr").cleanNull() }.ifBlank { it.optString("startAddr").cleanNull() }
                val name = it.optString("demangled").cleanNull().ifBlank { it.optString("name").cleanNull() }.ifBlank { it.optString("symbol").cleanNull() }
                    .ifBlank { if (va.isNotBlank()) va else if (zh) "（未命名）" else "(unnamed)" }
                val type = it.optString("type").cleanNull()
                val bind = it.optString("bind").cleanNull().ifBlank { it.optString("visibility").cleanNull() }
                val size = it.optLong("size", -1L)
                AnalysisRow(
                    key = "y$i|$va|$name",
                    title = name,
                    meta = listOf(type, bind, if (size >= 0) "$size B" else "").filter { t -> t.isNotBlank() }.joinToString(" · "),
                    va = va,
                    text = name,
                )
            }
        },
        onPick = onPick,
    )
}

/** 导入：名称 | 类型 | 绑定 | 库/节。 */
@Composable
private fun ImportsView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onPick: (AnalysisRow) -> Unit,
) {
    ListScaffold(
        tools = tools, zh = zh, context = context, view = "imports", limit = 400,
        onRefresh = onRefresh,
        rowsFromJson = { json ->
            val arr = itemsArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = it.optString("symbol").ifBlank { it.optString("name") }
                val type = it.optString("type")
                val bind = it.optString("bind")
                val lib = it.optString("library").ifBlank { it.optString("section") }
                AnalysisRow(
                    key = "m$i|$name",
                    title = name,
                    meta = listOf(type, bind, lib).filter { t -> t.isNotBlank() }.joinToString(" · "),
                    va = it.optString("value").ifBlank { it.optString("addr") },
                    text = name,
                )
            }
        },
        onPick = onPick,
    )
}

/** 节区：名称 | 地址 | 大小 | 权限徽标。 */
@Composable
private fun SectionsView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
    onPick: (AnalysisRow) -> Unit,
) {
    ListScaffold(
        tools = tools, zh = zh, context = context, view = "sections", limit = 400,
        onRefresh = onRefresh,
        rowsFromJson = { json ->
            val arr = itemsArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = it.optString("name")
                val addr = it.optString("addr").ifBlank { it.optString("virtualAddr") }
                val size = it.optLong("size", -1L)
                val flags = it.optString("flags").ifBlank { it.optString("perm") }
                AnalysisRow(
                    key = "c$i|$name",
                    title = name,
                    meta = listOf(if (size >= 0) "$size" else "-", flags).joinToString(" · "),
                    va = addr,
                    text = name,
                )
            }
        },
        onPick = onPick,
    )
}
/** 从列表 JSON 里取数组（items 优先，functions 兼容）。 */
private fun itemsArray(json: String?): JSONArray {
    if (json.isNullOrBlank()) return JSONArray()
    val o = runCatching { JSONObject(json) }.getOrNull() ?: return JSONArray()
    return o.optJSONArray("items") ?: o.optJSONArray("functions") ?: JSONArray()
}

// ───────────────────────── 结果 / 工具 ─────────────────────────

/** 结果视图：保留 addTab / ResultStream 机制，补回标签切换与关闭。 */
@Composable
private fun ResultsPane(tools: ToolPagesState, zh: Boolean) {
    Column(Modifier.fillMaxSize()) {
        ToolPageHeader(
            if (zh) "结果" else "Results",
            if (zh) "控制台输出流（按标签分页）" else "console output stream (tabbed)",
        )
        Spacer(Modifier.size(6.dp))
        if (tools.resultTabs.isNotEmpty()) {
            FlowRow(
                Modifier.fillMaxWidth().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tools.resultTabs.forEachIndexed { idx, tb ->
                    WbTab(
                        label = tb.label,
                        selected = tools.selectedTabIndex == idx,
                        onClose = { tools.closeTab(idx) },
                    ) { tools.selectedTabIndex = idx }
                }
                WbTab(if (zh) "清空" else "Clear", false) { tools.clearTabs() }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ResultStream(tools, zh)
        }
    }
}

/** 工具视图：保留工具控制台（ToolConsole）与工具选择弹层。 */
@Composable
private fun ToolsPane(
    state: WorkspaceState,
    tools: ToolPagesState,
    zh: Boolean,
    onAiAnalyze: (String) -> Unit,
    onPickTool: () -> Unit,
    onShowCfg: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val curDef = toolDefs.firstOrNull { it.key == state.activeTool }
    val title = curDef?.let { if (zh) it.labelZh else it.labelEn } ?: ""

    Column(Modifier.fillMaxSize()) {
        ToolPageHeader(
            if (zh) "工具台" else "Tool console",
            if (zh) "MCP 工具控制台" else "MCP tool console",
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SmallAction(
                label = if (state.activeTool.isBlank()) {
                    if (zh) "选择工具" else "Pick tool"
                } else {
                    (if (zh) "换工具 · " else "Switch · ") + title
                },
                onClick = onPickTool,
            )
            if (state.activeTool.isNotBlank()) {
                SmallAction(if (zh) "结果" else "Results") { tools.analysisView = "results" }
                SmallAction(if (zh) "清空结果" else "Clear") { tools.clearTabs() }
            }
        }
        Spacer(Modifier.size(6.dp))

        if (state.activeTool.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "未选择工具" else "No tool selected",
                hint = if (zh) "从工具列表里挑一个：反编译 / 脱壳 / SO 分析 / 模拟 / Frida / 回编 / 编辑" else "Pick one: decompile / unpack / SO / emulate / frida / rebuild / editor",
                primaryLabel = if (zh) "选择工具" else "Pick tool",
                onPrimary = onPickTool,
            )
        } else {
            // 需要地址的工具：地址栏（与原实现一致）
            if (state.activeTool in addrNeededTools) {
                AddrBar(state, zh)
                Spacer(Modifier.size(6.dp))
            }
            AppCard(Modifier.fillMaxWidth()) {
                ToolConsole(state, zh, onAiAnalyze, onShowCfg)
            }
            Spacer(Modifier.size(6.dp))
            Text(
                if (zh) "工具输出会进入「结果」标签页" else "Tool output goes to the Results tabs",
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

// ───────────────────────── C++ 符号（demangle） ─────────────────────────

/** C++ 符号：输入 Itanium mangled 名 → 还原可读签名；也可扫描当前工作区批量还原。 */
@Composable
private fun DemangleView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    fun run() {
        val sym = input.trim()
        if (sym.isBlank()) return
        scope.safeLaunch {
            working = true
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val handler = com.soreverse.mcp.mcp.ToolCatalog.byName["taffy_so_demangle"]
                        ?: return@runCatchingCancellable null
                    val tcx = com.soreverse.mcp.mcp.ToolContext(
                        context,
                        com.soreverse.mcp.core.SettingsStore(context),
                        EngineProvider.get(context),
                        null,
                    )
                    handler.handle(tcx, JSONObject().put("symbol", sym))
                }.getOrNull()
            }
            working = false
            if (res == null) {
                original = sym
                result = ""
                note = if (zh) "引擎未就绪（native 库未加载）" else "engine not ready (native lib not loaded)"
            } else {
                original = res.optString("mangled").ifBlank { sym }
                result = res.optString("demangled")
                note = res.optString("note")
                if (res.optBoolean("ok", false) && result == original) {
                    note = if (zh) "已是最可读形式（可能不是 Itanium 编码）" else "already readable (not Itanium?)"
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Transform, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
            placeholder = {
                Text(
                    if (zh) "粘贴 mangled 符号，如 _ZN4Test3fooEi" else "paste a mangled symbol, e.g. _ZN4Test3fooEi",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingIcon = {
                if (input.isNotBlank()) {
                    IconButton(onClick = { input = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
        )
        Spacer(Modifier.size(6.dp))
        BigActionButton(
            label = if (zh) "还原" else "Demangle",
            enabled = input.isNotBlank(),
            loading = working,
        ) { run() }
        Spacer(Modifier.size(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(
                label = if (zh) "清空" else "Clear",
                enabled = input.isNotBlank() || result.isNotBlank(),
                onClick = { input = ""; result = ""; original = ""; note = "" },
            )
            SmallAction(
                label = if (zh) "复制结果" else "Copy",
                enabled = result.isNotBlank(),
                onClick = { copyToClipboard(context, result, zh) },
            )
        }
        Spacer(Modifier.size(8.dp))
        if (result.isBlank() && original.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "C++ 符号还原" else "C++ symbol demangle",
                hint = if (zh) "输入 Itanium ABI 的 mangled 名（通常以 _Z 开头），还原成可读的类名/函数名/参数表。"
                    else "Enter an Itanium ABI mangled name (usually starting with _Z) to get a readable signature.",
            )
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ResultCard(if (zh) "Mangled（输入）" else "Mangled (input)") { original }
                if (result.isNotBlank()) ResultCard(if (zh) "Demangled（还原）" else "Demangled") { result }
                if (note.isNotBlank()) {
                    AnalysisErrorBanner(note)
                }
            }
        }
    }
}

@Composable
private fun ResultCard(label: String, mono: Boolean = true, value: () -> String) {
    val cs = MaterialTheme.colorScheme
    val v = value()
    if (v.isBlank()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppShape.md),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
            Text(
                v,
                style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body)
                else MaterialTheme.typography.bodyMedium.copy(fontSize = AppText.bodyStrong),
                color = cs.onSurface,
            )
        }
    }
}

// ───────────────────────── 进制转换 ─────────────────────────

/** 把任意进制的输入解析成 BigInteger（去前缀/下划线/空格；自动识别 0x/0b/0o）。 */
private fun parseBaseValue(raw: String, base: Int): java.math.BigInteger? {
    var t = raw.trim().replace("_", "").replace(" ", "")
    if (t.isEmpty()) return null
    var neg = false
    if (t.startsWith("-")) { neg = true; t = t.substring(1) }
    var b = base
    if (b == 0) {
        val low = t.lowercase()
        b = when {
            low.startsWith("0x") -> { t = t.substring(2); 16 }
            low.startsWith("0b") -> { t = t.substring(2); 2 }
            low.startsWith("0o") -> { t = t.substring(2); 8 }
            else -> 10
        }
    } else {
        val low = t.lowercase()
        if (b == 16 && low.startsWith("0x")) t = t.substring(2)
        if (b == 2 && low.startsWith("0b")) t = t.substring(2)
        if (b == 8 && low.startsWith("0o")) t = t.substring(2)
    }
    val v = runCatching { java.math.BigInteger(t, b) }.getOrNull() ?: return null
    return if (neg) v.negate() else v
}

/** 进制转换：数值 ↔ 2/8/10/16 进制 + ASCII + 常见字节序。 */
@Composable
private fun BaseConvertView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    var input by rememberSaveable { mutableStateOf("") }
    var base by remember { mutableStateOf(0) } // 0=自动
    val parsed = remember(input, base) { parseBaseValue(input, base) }

    val baseLabels = listOf(0 to "Auto", 16 to "HEX", 10 to "DEC", 8 to "OCT", 2 to "BIN")

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Calculate, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
            placeholder = {
                Text(
                    if (zh) "输入数值，如 0x1F / 255 / 0b1111" else "value, e.g. 0x1F / 255 / 0b1111",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingIcon = {
                if (input.isNotBlank()) {
                    IconButton(onClick = { input = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            baseLabels.forEach { (b, label) ->
                SmallAction(label, active = base == b) { base = b }
            }
        }
        Spacer(Modifier.size(8.dp))
        if (parsed == null) {
            AnalysisEmptyState(
                title = if (zh) "进制转换" else "Base converter",
                hint = if (zh) "输入一个数值，选择来源进制（或自动识别 0x / 0o / 0b 前缀），即可得到 HEX / DEC / OCT / BIN 以及字节序表示。"
                    else "Enter a value and pick its base (auto-detects 0x / 0o / 0b) to get HEX / DEC / OCT / BIN and endianness views.",
            )
        } else {
            val v = parsed
            val hex = v.toString(16)
            val bits = (v.bitLength() + 7) / 8
            val bytes = ((bits + 7) / 8) * 8 / 8
            val beHex = padBytes(hex, bytes, bigEndian = true)
            val leHex = padBytes(hex, bytes, bigEndian = false)
            val ascii = hexToAscii(hex, bytes)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyValueCard(zh, listOf(
                    ("HEX" to "0x" + hex.uppercase()),
                    ("DEC" to v.toString(10)),
                    ("OCT" to "0o" + v.toString(8)),
                    ("BIN" to "0b" + v.toString(2)),
                ))
                KeyValueCard(zh, listOf(
                    (if (zh) "字节数" else "bytes") to "$bytes",
                    (if (zh) "大端" else "BE") to ("0x" + beHex.uppercase()),
                    (if (zh) "小端" else "LE") to ("0x" + leHex.uppercase()),
                    ("ASCII" to ascii),
                ))
                SmallAction(if (zh) "复制 HEX" else "Copy HEX") { copyToClipboard(context, "0x" + hex, zh) }
            }
        }
    }
}

/** 把 hex 串按字节数左侧补零（可选字节序翻转）。 */
private fun padBytes(hex: String, byteCount: Int, bigEndian: Boolean): String {
    var h = hex.lowercase()
    if (h.length % 2 == 1) h = "0$h"
    val padded = h.padStart(byteCount * 2, '0')
    if (bigEndian) return padded
    return padded.chunked(2).reversed().joinToString("")
}

/** hex（按字节）→ 可打印 ASCII，非可打印显示 '.'。 */
private fun hexToAscii(hex: String, byteCount: Int): String {
    var h = hex.lowercase()
    if (h.length % 2 == 1) h = "0$h"
    val padded = h.padStart(byteCount * 2, '0')
    val sb = StringBuilder()
    padded.chunked(2).forEach { b ->
        val code = runCatching { b.toInt(16) }.getOrDefault(0)
        sb.append(if (code in 32..126) code.toChar() else '.')
    }
    return sb.toString()
}

@Composable
private fun KeyValueCard(zh: Boolean, pairs: List<Pair<String, String>>) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppShape.md),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            pairs.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        k,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.width(64.dp),
                    )
                    Text(
                        v,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body),
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ───────────────────────── 汇编工作台（实时编码 + 写回编辑会话） ─────────────────────────

private val asmArchs = listOf("arm64" to "AArch64", "arm32" to "ARM", "x86" to "x86", "x86_64" to "x86_64")

/** 汇编工作台：本地实时编码预览（不依赖工作区）+ 把汇编写入工作区编辑会话（可预览/校验/导出）。 */
@Composable
private fun AsmEditorView(tools: ToolPagesState, zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val ws = tools.sharedWorkspaceId

    var asm by rememberSaveable { mutableStateOf("") }
    var arch by remember { mutableStateOf("arm64") }
    var addrText by remember { mutableStateOf("0x1000") }

    // 本地编码预览（实时）
    var outHex by remember { mutableStateOf("") }
    var outSize by remember { mutableStateOf(-1) }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    // 写回编辑会话
    var locator by rememberSaveable { mutableStateOf("") }
    var sessionId by remember { mutableStateOf("") }
    var patchMsg by remember { mutableStateOf("") }
    var patchErr by remember { mutableStateOf("") }
    var patching by remember { mutableStateOf(false) }

    val addr = remember(addrText) { hexVal(addrText.ifBlank { "0" }) }

    // 实时预览：文本/架构/地址变化 400ms 后自动编码
    LaunchedEffect(asm, arch, addr) {
        if (asm.isBlank()) { outHex = ""; outSize = -1; status = ""; return@LaunchedEffect }
        kotlinx.coroutines.delay(400)
        val src = asm.trim()
        val r = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = com.soreverse.mcp.nativecore.NativeEngine.active()
                if (!eng.available()) return@runCatchingCancellable null
                eng.assemble(src, arch, addr, false)
            }.getOrNull()
        }
        if (r == null) {
            outHex = ""; outSize = -1
            status = if (zh) "native 汇编引擎不可用" else "native assembler unavailable"
        } else if (r.isEmpty()) {
            outHex = ""; outSize = 0
            status = if (zh) "无法编码该指令（检查架构 / 语法）" else "could not encode (check arch / syntax)"
        } else {
            outHex = r.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
            outSize = r.size
            status = ""
        }
    }

    fun applyToSession(dryRun: Boolean) {
        if (ws.isBlank()) { patchErr = if (zh) "需先打开工作区才能写回" else "open a workspace first"; return }
        if (asm.isBlank() || locator.isBlank()) { patchErr = if (zh) "需要汇编内容与目标地址" else "need assembly + target address"; return }
        scope.safeLaunch {
            patching = true
            patchErr = ""; patchMsg = ""
            var sid = sessionId
            val r = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    if (sid.isBlank()) {
                        val eo = eng.editOpen(ws)
                        sid = eo.optString("editSessionId")
                            .ifBlank { eo.optJSONObject("data")?.optString("editSessionId").orEmpty() }
                        if (sid.isNotBlank()) sessionId = sid
                    }
                    if (sid.isBlank()) return@runCatchingCancellable JSONObject()
                        .put("error", JSONObject().put("message", if (zh) "无法创建编辑会话" else "could not open edit session"))
                    val edit = JSONObject()
                        .put("writeAsm", asm.trim())
                        .put("mode", "replace_instructions")
                        .put("instructionIndex", 0)
                    eng.editAsm(ws, sid, locator.trim(), JSONArray().put(edit), dryRun)
                }.getOrElse { JSONObject().put("error", JSONObject().put("message", it.message ?: "failed")) }
            }
            patching = false
            val err = errMessageOf(r.toString())
            if (err.isNotBlank()) {
                patchErr = err
            } else {
                val cnt = r.optJSONArray("previews")?.length()
                    ?: r.optJSONArray("patches")?.length()
                    ?: r.optInt("patchCount", -1)
                val applied = r.optBoolean("dryRun", dryRun) == false
                patchMsg = buildString {
                    append(if (dryRun) (if (zh) "预览通过" else "preview ok") else (if (zh) "已写入编辑会话" else "written to edit session"))
                    if (cnt >= 0) append(" · $cnt ${if (zh) "处改动" else "edits"}")
                    if (sid.isNotBlank()) append("\nsession: $sid")
                }
                tools.clearViewCaches()
                tools.reloadTick = tools.reloadTick + 1
                if (!dryRun && applied) Unit
            }
        }
    }


    /** 变长支持入口: 把当前编码结果追加到文件末尾(触发内核 append 编辑, 走快照/undo/redo)。 */
    fun applyAppend() {
        if (ws.isBlank()) { patchErr = if (zh) "需先打开工作区" else "open a workspace first"; return }
        if (outHex.isBlank()) { patchErr = if (zh) "请先输入可编码的汇编" else "assemble something first"; return }
        scope.safeLaunch {
            patching = true
            patchErr = ""; patchMsg = ""
            var sid = sessionId
            val r = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    if (sid.isBlank()) {
                        val eo = eng.editOpen(ws)
                        sid = eo.optString("editSessionId")
                            .ifBlank { eo.optJSONObject("data")?.optString("editSessionId").orEmpty() }
                        if (sid.isNotBlank()) sessionId = sid
                    }
                    if (sid.isBlank()) return@runCatchingCancellable JSONObject()
                        .put("error", JSONObject().put("message", if (zh) "无法创建编辑会话" else "could not open edit session"))
                    eng.editAppend(ws, sid, outHex)
                }.getOrElse { JSONObject().put("error", JSONObject().put("message", it.message ?: "failed")) }
            }
            patching = false
            val err = errMessageOf(r.toString())
            if (err.isNotBlank()) {
                patchErr = err
            } else {
                patchMsg = (if (zh) "已追加到文件末尾" else "appended to EOF") +
                    " · +${r.optInt("appendLength", -1)}B · ${r.optInt("sizeBefore", -1)} → ${r.optInt("sizeAfter", -1)}" +
                    (if (sid.isNotBlank()) "\nsession: $sid" else "")
                tools.clearViewCaches()
                tools.reloadTick = tools.reloadTick + 1
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = asmArchs.indexOfFirst { it.first == arch }.coerceAtLeast(0),
            edgePadding = 8.dp,
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = {},
            modifier = Modifier.fillMaxWidth(),
        ) {
            asmArchs.forEach { (key, label) ->
                Tab(
                    selected = arch == key,
                    onClick = { arch = key },
                    text = { Text(label, fontSize = AppText.bodyStrong, color = if (arch == key) cs.primary else cs.onSurfaceVariant, maxLines = 1) },
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = asm,
                    onValueChange = { asm = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    label = { Text(if (zh) "汇编指令（分号或换行分隔）" else "assembly (';' or newline)", fontSize = AppText.label) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body),
                    shape = RoundedCornerShape(AppShape.sm),
                    placeholder = {
                        Text(
                            if (zh) "mov x0, x1" else "mov x0, x1",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                            color = cs.onSurfaceVariant,
                        )
                    },
                )
                OutlinedTextField(
                    value = addrText,
                    onValueChange = { addrText = it },
                    singleLine = true,
                    label = { Text(if (zh) "编码地址" else "encode addr", fontSize = AppText.label) },
                    modifier = Modifier.width(160.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                    shape = RoundedCornerShape(AppShape.sm),
                )
            }
        }
        Spacer(Modifier.size(8.dp))

        // 实时编码结果
        if (outHex.isNotBlank()) {
            ResultCard(if (zh) "机器码（实时）" else "Machine code (live)") { "$outHex" }
            Spacer(Modifier.size(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (outSize >= 0) "$outSize ${if (zh) "字节" else "bytes"}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                )
                SmallAction(if (zh) "复制机器码" else "Copy bytes") { copyToClipboard(context, outHex, zh) }
            }
        } else if (status.isNotBlank()) {
            AnalysisErrorBanner(status)
        } else if (asm.isBlank()) {
            AnalysisEmptyState(
                title = if (zh) "汇编工作台" else "Assembly workshop",
                hint = if (zh) "输入汇编即实时看到机器码；打开工作区后还能把改动写回（先预览、再写入编辑会话）。"
                    else "Type assembly to see machine code live; with a workspace open you can also write the change back (preview first).",
            )
        }

        Spacer(Modifier.size(10.dp))
        GroupDivider()
        Spacer(Modifier.size(10.dp))

        // 写回编辑会话
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (zh) "写回工作区" else "Write back to workspace",
                style = MaterialTheme.typography.labelMedium,
                fontSize = AppText.label,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            OutlinedTextField(
                value = locator,
                onValueChange = { locator = it },
                singleLine = true,
                enabled = ws.isNotBlank(),
                label = { Text(if (zh) "目标函数/地址（如 sub_1234 或 0x1234）" else "target function / address", fontSize = AppText.label) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                shape = RoundedCornerShape(AppShape.sm),
            )
            BigActionButton(
                label = if (zh) "追加到文件末尾（变长）" else "Append to EOF (var-length)",
                enabled = ws.isNotBlank() && outHex.isNotBlank(),
                loading = patching,
                onClick = { applyAppend() },
            )
            BigActionButton(
                label = if (zh) "写入编辑会话" else "Apply",
                enabled = ws.isNotBlank() && asm.isNotBlank() && locator.isNotBlank(),
                loading = patching,
            ) { applyToSession(false) }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallAction(
                    label = if (zh) "预览改动" else "Preview",
                    enabled = ws.isNotBlank() && asm.isNotBlank() && locator.isNotBlank(),
                    loading = patching,
                    onClick = { applyToSession(true) },
                )
                if (sessionId.isNotBlank()) {
                    Text(
                        "session ${sessionId.take(12)}…",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = AppText.label,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            if (ws.isBlank()) {
                Text(
                    if (zh) "未打开工作区：编码预览仍可用，写回不可用。" else "No workspace: encode preview works, write-back disabled.",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                )
            }
            if (patchErr.isNotBlank()) AnalysisErrorBanner(patchErr)
            if (patchMsg.isNotBlank()) {
                Text(
                    patchMsg,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                    color = cs.primary,
                )
            }
        }
    }
}

// ───────────────────────── rizin 结构视图（ELF 头 / 段 / 重定位 / 动态 / 依赖库 / 哈希 / 版本 / 入口） ─────────────────────────
//
// 这些视图统一由 rizin 的只读 JSON 命令驱动（rzCommand），不依赖 native 侧 list(view) 扩展：
//   ihj  → 二进制字段(ELF 头)      iSSj → 段(programs)     irj  → 重定位
//   iHj  → 结构化数据(动态)        ilj  → 依赖库           iTj  → 文件哈希
//   iVj  → 版本信息                iej  → 入口点

/** rizin 表格列定义（width=null 表示弹性列）。 */
private data class RzCol(
    val key: String,
    val zh: String,
    val en: String,
    val width: androidx.compose.ui.unit.Dp?,
    val end: Boolean = false,
)

/** 跑一条 rizin 只读命令并解析成 JSON（返回 值 to 错误）。 */
private suspend fun rzFetch(
    context: android.content.Context,
    ws: String,
    cmd: String,
): Pair<Any?, String> = withContext(Dispatchers.IO) {
    runCatchingCancellable {
        val r = EngineProvider.get(context).rzCommand(ws, "", cmd)
        val err = errMessageOf(r.toString())
        if (err.isNotBlank()) return@runCatchingCancellable (null as Any?) to err
        val out = r.optString("stdout").ifBlank { r.optString("text") }.trim()
        if (out.isBlank()) return@runCatchingCancellable (null as Any?) to ""
        val parsed: Any = runCatching {
            if (out.startsWith("[")) JSONArray(out) as Any else JSONObject(out) as Any
        }.getOrElse { return@runCatchingCancellable (null as Any?) to "输出不是 JSON：${out.take(120)}" }
        parsed to ""
    }.getOrElse { (null as Any?) to (it.message ?: "command failed") }
}

/** JSON 值 → 展示字符串（数组/对象做紧凑处理）。 */
private fun jsonScalar(v: Any?): String = when (v) {
    null, JSONObject.NULL -> ""
    is String -> v
    is Double -> if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
    is JSONArray -> (0 until v.length()).joinToString(", ") { jsonScalar(v.opt(it)) }
    else -> v.toString()
}

/** 从行对象取列值（支持 "a.b" 点路径）。 */
private fun jsonField(o: JSONObject, key: String): String {
    if (!key.contains('.')) return jsonScalar(o.opt(key))
    var cur: Any? = o
    for (part in key.split('.')) {
        cur = (cur as? JSONObject)?.opt(part) ?: return ""
    }
    return jsonScalar(cur)
}

/** 通用 rizin 视图外壳：取数 + 状态分支 + 表格 / 键值 / 列表。 */
@Composable
private fun RzViewScaffold(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    view: String,
    cmd: String,
    cols: List<RzCol>,
    onRefresh: () -> Unit,
) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val tick = tools.reloadTick
    var data by remember(view, ws, tick) { androidx.compose.runtime.mutableStateOf<Any?>(null) }
    var error by remember(view, ws, tick) { androidx.compose.runtime.mutableStateOf("") }
    var loading by remember(view, ws, tick) { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(view, ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true
        val (d, e) = rzFetch(context, ws, cmd)
        data = d
        error = e
        loading = false
    }

    val rows: List<JSONObject> = remember(data) {
        when (val d = data) {
            is JSONArray -> (0 until d.length()).mapNotNull { d.optJSONObject(it) }
            else -> emptyList()
        }
    }
    val strList: List<String> = remember(data) {
        when (val d = data) {
            is JSONArray -> (0 until d.length()).mapNotNull { i ->
                when (val v = d.opt(i)) {
                    is String -> v
                    is JSONObject -> jsonScalar(v.opt("name")).ifBlank { v.toString() }
                    else -> jsonScalar(v).ifBlank { null }
                }
            }
            else -> emptyList()
        }
    }
    val kv: JSONObject? = remember(data) { data as? JSONObject }
    val count = if (rows.isNotEmpty()) rows.size else strList.size
    var query by rememberSaveable { mutableStateOf("") }
    val fRows = remember(rows, query) { if (query.isBlank()) rows else rows.filter { o -> o.toString().contains(query, true) } }
    val fStrs = remember(strList, query) { if (query.isBlank()) strList else strList.filter { it.contains(query, true) } }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
            placeholder = {
                Text(
                    analysisListHint(view, zh),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                    color = cs.onSurfaceVariant,
                )
            },
        )
        Spacer(Modifier.size(6.dp))
        MonoLine(
            analysisListTitle(view, zh) + " · " + (if (zh) "共" else "total") + " $count " + (if (zh) "项" else "items") +
                (if (query.isNotBlank()) " · " + (if (zh) "匹配" else "match") + " " + (if (fRows.isNotEmpty()) fRows.size else fStrs.size) else ""),
            cs.onSurfaceVariant, AppText.label,
        )
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ws.isBlank() -> AnalysisEmptyState(
                    title = if (zh) "未打开工作区" else "No workspace",
                    hint = if (zh) "点顶部「选文件」按钮选择文件" else "Open the ≡ rail (top-left) to pick a file",
                )
                loading -> AnalysisLoading()
                error.isNotBlank() -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnalysisErrorBanner(error)
                    Text(
                        if (zh) "点「刷新」重试" else "Tap Refresh to retry",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.body,
                        color = cs.onSurfaceVariant,
                    )
                }
                data == null -> AnalysisEmptyState(
                    title = if (zh) "无数据" else "No data",
                    hint = if (zh) "引擎未返回内容，点「刷新」重试" else "Engine returned nothing; tap Refresh",
                    primaryLabel = if (zh) "刷新" else "Refresh",
                    onPrimary = onRefresh,
                )
                kv != null -> RzKeyValueTable(kv, zh)
                fStrs.isNotEmpty() && fRows.isEmpty() -> RzStringList(fStrs)
                fRows.isNotEmpty() -> RzObjectTable(fRows, effectiveCols(cols, fRows), zh, context)
                query.isNotBlank() && fRows.isEmpty() && fStrs.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配项" else "No match",
                    hint = if (zh) "换个关键字再试" else "Try another keyword",
                )
                else -> AnalysisEmptyState(
                    title = if (zh) "空清单" else "Empty list",
                    hint = if (zh) "该文件可能不含这一类内容" else "This file may not contain this kind of data",
                )
            }
        }
    }
}

/** 键/值表（ELF 头、哈希、版本、动态等）。嵌套对象/数组折叠为可展开子块，不再倒原始 JSON。 */
@Composable
private fun RzKeyValueTable(obj: JSONObject, zh: Boolean) {
    val cs = MaterialTheme.colorScheme
    val keys = remember(obj) {
        val ks = ArrayList<String>()
        val it = obj.keys()
        while (it.hasNext()) ks.add(it.next())
        ks.sorted()
    }
    Column(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(if (zh) "字段" else "FIELD", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant, modifier = Modifier.width(116.dp))
            Text(if (zh) "值" else "VALUE", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
        }
        GroupDivider()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(keys) { k ->
                val raw = obj.opt(k)
                if (raw is JSONObject) {
                    RzNestedRow(k, raw, zh)
                } else if (raw is JSONArray) {
                    RzNestedRow(k, raw, zh)
                } else {
                    val v = jsonScalar(raw)
                    if (v.isBlank()) return@items
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            k,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.width(116.dp),
                        )
                        Text(
                            v,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    GroupDivider()
                }
            }
        }
    }
}

/** 嵌套值的摘要（如 "对象 · 6 项" / "数组 · 12 项"）。 */
private fun nestedSummary(v: Any, zh: Boolean): String = when (v) {
    is JSONObject -> if (zh) "对象 · ${v.length()} 项" else "obj · ${v.length()}"
    is JSONArray -> if (zh) "数组 · ${v.length()} 项" else "arr · ${v.length()}"
    else -> ""
}

/** 嵌套行：点开显示缩进美化后的结构化内容（限 120 行防卡顿）。 */
@Composable
private fun RzNestedRow(key: String, value: Any, zh: Boolean) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AppShape.sm)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(if (open) "▾" else "▸", color = cs.primary, fontSize = AppText.bodyStrong)
            Text(
                key,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            TypeChip(nestedSummary(value, zh), cs.onSurfaceVariant)
        }
        if (open) {
            val full = remember(value) {
                runCatching {
                    when (value) {
                        is JSONObject -> value.toString(2)
                        is JSONArray -> value.toString(2)
                        else -> value.toString()
                    }
                }.getOrNull().orEmpty()
            }
            val lines = remember(full) { full.split("\n") }
            val capped = lines.size > 120
            val shown = if (capped) lines.take(120).joinToString("\n") else full
            Box(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                    .clip(shape)
                    .background(cs.surface)
                    .border(BorderStroke(1.dp, cs.outlineVariant), shape)
                    .padding(8.dp),
            ) {
                Column {
                    Text(
                        shown,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                        color = cs.onSurface,
                        lineHeight = 14.sp,
                    )
                    if (capped) {
                        Text(
                            if (zh) "… 共 ${lines.size} 行（已截断）" else "… ${lines.size} lines (truncated)",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        GroupDivider()
    }
}

/** 字符串列表（依赖库等）。 */
@Composable
private fun RzStringList(items0: List<String>) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md)),
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(items0) { s ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Link, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(13.dp))
                    Text(
                        s,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GroupDivider()
            }
        }
    }
}

/** 对象表格（列由各视图指定）。 */
/** 视图未定义列时从数据自动推导列，避免对象数组渲染成空白（如 ELF 头的字段数组）。 */
private fun effectiveCols(cols: List<RzCol>, rows: List<JSONObject>): List<RzCol> {
    if (cols.isNotEmpty() || rows.isEmpty()) return cols
    val first = rows.first()
    if (first.has("name") && first.has("value"))
        return listOf(RzCol("name", "字段", "FIELD", 128.dp), RzCol("value", "值", "VALUE", null))
    val keys = LinkedHashSet<String>()
    for (r in rows.take(8)) {
        val it = r.keys()
        while (it.hasNext()) keys.add(it.next())
    }
    return keys.take(6).map { RzCol(it, it, it, null) }
}

@Composable
private fun RzObjectTable(rows: List<JSONObject>, cols: List<RzCol>, zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            cols.forEach { c ->
                Text(
                    if (zh) c.zh else c.en,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    textAlign = if (c.end) TextAlign.End else TextAlign.Start,
                    modifier = if (c.width == null) Modifier.weight(1f) else Modifier.width(c.width),
                )
            }
        }
        GroupDivider()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(rows) { row ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cols.forEach { c ->
                        val v = jsonField(row, c.key)
                        Text(
                            v.ifBlank { "--" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                            color = if (c.key == "perm" || c.key == "type") cs.tertiary else cs.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (c.end) TextAlign.End else TextAlign.Start,
                            modifier = if (c.width == null) Modifier.weight(1f) else Modifier.width(c.width),
                        )
                    }
                }
                GroupDivider()
            }
        }
    }
}

// ── 各视图（列定义即页面的“字段设计”，互不共用） ──
// 注：ELF 头 / 哈希 / 入口点 / 程序段 / 动态表 / 版本需求 已按 Explorer So 合并到 ElfMetaView 一页。

@Composable
private fun RelocsView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) =
    // 对齐 Exbin DetailListTabFragment(KIND_RELOCATION)：单列卡片（标题=类型 / 副标题=symbol@addr / meta=offset）
    ListScaffold(
        tools = tools, zh = zh, context = context, view = "relocs", limit = 400,
        onRefresh = onRefresh,
        rowsFromJson = { json ->
            val arr = itemsArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val it = arr.optJSONObject(i) ?: return@mapNotNull null
                val type = it.optString("type")
                val name = it.optString("name").ifBlank { it.optString("symbol") }
                val vaddr = it.optString("vaddr").ifBlank { it.optString("offset") }
                val paddr = it.optString("paddr")
                val addend = it.optString("addend")
                AnalysisRow(
                    key = "r$i|$vaddr|$name",
                    title = type.ifBlank { name.ifBlank { "RELOC" } },
                    sub = listOf(name, vaddr).filter { s -> s.isNotBlank() }.joinToString("@"),
                    meta = listOf(
                        if (vaddr.isNotBlank()) "offset=$vaddr" else "",
                        if (paddr.isNotBlank()) "paddr=$paddr" else "",
                        if (addend.isNotBlank()) "addend=$addend" else "",
                    ).filter { s -> s.isNotBlank() }.joinToString("  "),
                    va = vaddr,
                    badge = type,
                    text = name,
                )
            }
        },
        onPick = { row -> copyToClipboard(context, row.title, zh) },
    )

@Composable
private fun LibrariesView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) =
    RzViewScaffold(tools, zh, context, "libraries", "ilj", emptyList(), onRefresh)

// ═══════════════════════════════════════════════════════════════════════════
//  逆向工程工具集（复刻 Exbin ToolsHubFragment 的 12 项）
//  本文件所有页面均为纯客户端实现：不打开工作区也能用（与「进制转换/汇编器」一致）。

// ───────────────────────── 通用小工具 ─────────────────────────

/** 宽松地把一串 hex（允许空格/逗号/0x 前缀）解析成字节数组；非法返回 null。 */
private fun hexToBytesLoose(raw: String): ByteArray? {
    val t = raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    if (t.isEmpty() || t.length % 2 != 0) return null
    return runCatching { ByteArray(t.length / 2) { i -> t.substring(i * 2, i * 2 + 2).toInt(16).toByte() } }.getOrNull()
}

/** 标准 hex dump：偏移 + 16 字节 hex（中点分隔）+ ASCII。 */
private fun hexDumpBytes(bytes: ByteArray, base: Long = 0L): String {
    if (bytes.isEmpty()) return ""
    val sb = StringBuilder()
    var i = 0
    while (i < bytes.size) {
        val n = minOf(16, bytes.size - i)
        sb.append("%08x  ".format(base + i))
        for (j in 0 until 16) {
            if (j < n) sb.append("%02x ".format(bytes[i + j].toInt() and 0xff)) else sb.append("   ")
            if (j == 7) sb.append(' ')
        }
        sb.append(' ')
        for (j in 0 until n) {
            val c = bytes[i + j].toInt() and 0xff
            sb.append(if (c in 32..126) c.toChar() else '.')
        }
        sb.append('\n')
        i += 16
    }
    return sb.toString().trimEnd('\n')
}

/** 可打印 ASCII 表示（非可打印用 '.'）。 */
private fun bytesToAscii(bytes: ByteArray): String =
    bytes.map { b -> val c = b.toInt() and 0xff; if (c in 32..126) c.toChar() else '.' }.joinToString("")

/** 工具页统一外壳：标题行 + 动作行 + 内容区。 */
@Composable
private fun ToolPageScaffold(
    title: String,
    hint: String,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall,
                fontSize = AppText.bodyStrong,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(6.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { actions() }
        Spacer(Modifier.size(8.dp))
        content()
    }
}

/** 工具页的等宽多行输入框。 */
@Composable
private fun ToolMonoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    minHeight: androidx.compose.ui.unit.Dp = 96.dp,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        label = { Text(label, fontSize = AppText.label) },
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body),
        shape = RoundedCornerShape(AppShape.sm),
        placeholder = {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                color = cs.onSurfaceVariant,
            )
        },
    )
}

/** 结果块：标题 + 等宽内容（可横向滚动）。 */
@Composable
private fun ToolResultBlock(title: String, body: String, zh: Boolean = true, onCopy: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (onCopy != null) TextButton(onClick = onCopy) { Text(if (zh) "复制" else "Copy", fontSize = AppText.label) }
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Text(
                body,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body),
                color = cs.onSurface,
                lineHeight = 16.sp,
            )
        }
    }
}

// ───────────────────────── 1. XOR 解密 ─────────────────────────

private fun xorTransform(data: ByteArray, key: ByteArray, scheme: String): ByteArray =
    ByteArray(data.size) { i ->
        val k = when (scheme) {
            "single" -> key[0].toInt() and 0xff
            "inc" -> (key[0].toInt() and 0xff) + i
            "dec" -> (key[0].toInt() and 0xff) - i
            else -> key[i % key.size].toInt() and 0xff
        }
        ((data[i].toInt() and 0xff) xor (k and 0xff)).toByte()
    }

@Composable
private fun XorDecryptView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    var input by rememberSaveable { mutableStateOf("") }
    var keyText by rememberSaveable { mutableStateOf("") }
    var keyMode by remember { mutableStateOf("hex") }
    var scheme by remember { mutableStateOf("repeat") }

    val data = remember(input) { hexToBytesLoose(input) }
    val key = remember(keyText, keyMode) {
        if (keyMode == "text") keyText.toByteArray(Charsets.UTF_8).takeIf { it.isNotEmpty() }
        else hexToBytesLoose(keyText)
    }
    val out = remember(data, key, scheme) {
        if (data == null || key == null || key.isEmpty()) null else xorTransform(data, key, scheme)
    }

    ToolPageScaffold(
        title = if (zh) "XOR 解密" else "XOR decrypt",
        hint = if (zh) "对 hex 数据用 key 做 XOR，输出 hex + ASCII" else "XOR hex data with key → hex + ASCII",
        actions = {
            SmallAction("HEX key", active = keyMode == "hex") { keyMode = "hex" }
            SmallAction("TEXT key", active = keyMode == "text") { keyMode = "text" }
            SmallAction(if (zh) "循环" else "Repeat", active = scheme == "repeat") { scheme = "repeat" }
            SmallAction(if (zh) "单字节" else "Single", active = scheme == "single") { scheme = "single" }
            SmallAction(if (zh) "递增" else "Inc", active = scheme == "inc") { scheme = "inc" }
            SmallAction(if (zh) "递减" else "Dec", active = scheme == "dec") { scheme = "dec" }
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = input.isNotBlank() || keyText.isNotBlank()) {
                input = ""; keyText = ""
            }
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(
                    value = input,
                    onValueChange = { input = it },
                    label = if (zh) "hex 数据" else "hex data",
                    placeholder = if (zh) "48 65 6c 6c 6f  或  0x48656c6c6f" else "48 65 6c 6c 6f",
                    minHeight = 110.dp,
                )
                ToolMonoField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = if (zh) "key" else "key",
                    placeholder = if (keyMode == "hex") (if (zh) "hex，如 6b6579" else "hex, e.g. 6b6579")
                        else (if (zh) "文本，如 secret" else "text, e.g. secret"),
                    minHeight = 52.dp,
                )
                when {
                    data == null -> AnalysisEmptyState(
                        title = if (zh) "XOR 解密" else "XOR decrypt",
                        hint = if (zh) "在「hex 数据」里粘贴偶数长度的十六进制字节，在「key」里给一个 hex（或切到 TEXT key 用文本），选择循环/单字节/递增/递减后即可解密。"
                            else "Paste an even-length hex blob and a key (hex, or TEXT mode), then pick repeat/single/inc/dec.",
                    )
                    key == null -> AnalysisErrorBanner(if (zh) "key 非法：hex 模式需要偶数长度的十六进制" else "invalid key: hex mode needs even-length hex")
                    else -> {
                        val o = out!!
                        ToolResultBlock(
                            if (zh) "解密结果（hex dump）" else "Result (hex dump)",
                            hexDumpBytes(o),
                            zh = zh,
                            onCopy = { copyToClipboard(context, o.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }, zh) },
                        )
                        ToolResultBlock(
                            "ASCII",
                            bytesToAscii(o).ifBlank { "—" },
                            zh = zh,
                            onCopy = { copyToClipboard(context, bytesToAscii(o), zh) },
                        )
                        KeyValueCard(zh, listOf(
                            (if (zh) "长度" else "length") to "${data.size} ${if (zh) "字节" else "bytes"}",
                            ("key") to (if (keyMode == "hex") key.joinToString(" ") { "%02x".format(it.toInt() and 0xff) } else keyText),
                            (if (zh) "模式" else "scheme") to scheme,
                        ))
                    }
                }
            }
        },
    )
}

// ───────────────────────── 2. 寄存器速查 ─────────────────────────

private data class RegRow(val name: String, val alias: String, val usage: String)

private val arm64GeneralRegs = listOf(
    RegRow("x0", "参数1 / 返回值", "第 1 个参数；函数返回时存放返回值（w0 为低 32 位）"),
    RegRow("x1–x7", "参数 2–8", "第 2 到第 8 个整型/指针参数"),
    RegRow("x8", "间接结果寄存器", "返回大对象时存放返回缓冲区指针（与 Apple ABI 相关）"),
    RegRow("x9–x15", "临时寄存器", "调用者保存（caller-saved），子函数可随意破坏"),
    RegRow("x16 (IP0)", "过程内临时 0", "链接器修补/长跳转（PLT）中间寄存器，勿作长期存储"),
    RegRow("x17 (IP1)", "过程内临时 1", "同 x16，用于长跳转"),
    RegRow("x18", "平台寄存器", "Android/Linux 保留，用户代码不应使用"),
    RegRow("x19–x28", "被调用者保存", "callee-saved：子函数若要使用必须先保存、返回前恢复"),
    RegRow("x29 (FP)", "帧指针", "指向当前栈帧，用于回溯与调试"),
    RegRow("x30 (LR)", "链接寄存器", "存放 bl/blr 的返回地址（调用返回地址）"),
    RegRow("SP", "栈指针", "指向当前栈顶（16 字节对齐）"),
    RegRow("PC", "程序计数器", "下一条指令地址（ARM64 不能直接 mov 到 PC）"),
    RegRow("XZR / WZR", "零寄存器", "读取恒为 0，写入被丢弃（常用作丢弃结果的占位）"),
    RegRow("W0–W30", "x0–x30 低 32 位", "写入 wN 会把 xN 的高 32 位清零"),
)

private val arm64SpecialRegs = listOf(
    RegRow("NZCV", "条件标志", "N 负 / Z 零 / C 进位 / V 溢出，由 cbz、cmp(b) 等设置"),
    RegRow("V0–V31", "SIMD/FP 寄存器", "128 位向量寄存器；Q=128b / D=64b / S=32b / H=16b / B=8b"),
    RegRow("FPCR / FPSR", "浮点控制/状态", "舍入模式、异常标志等"),
    RegRow("TPIDR_EL0", "线程指针", "TLS 基址（Android 上指向线程控制块）"),
    RegRow("SP_EL0 / SP_ELx", "各异常级栈指针", "EL0 用户态栈（应用层基本只见 SP_EL0）"),
)

private val arm32Regs = listOf(
    RegRow("r0", "参数1 / 返回值", "第 1 个参数；返回时存返回值；也作临时寄存器"),
    RegRow("r1–r3", "参数 2–4", "第 2–4 个参数（调用者保存）"),
    RegRow("r4–r8", "通用变量寄存器", "被调用者保存（callee-saved）"),
    RegRow("r9", "平台寄存器", "Android 上常保留（SB 静态基址），一般不使用"),
    RegRow("r10 (SL)", "栈界限", "栈限制寄存器，部分平台保留"),
    RegRow("r11 (FP)", "帧指针", "指向当前栈帧"),
    RegRow("r12 (IP)", "过程内临时", "长跳转/链接器修补中间寄存器"),
    RegRow("r13 (SP)", "栈指针", "指向当前栈顶"),
    RegRow("r14 (LR)", "链接寄存器", "存放 bl/blx 的返回地址"),
    RegRow("r15 (PC)", "程序计数器", "下一条指令地址（可读，赋值语义特殊）"),
    RegRow("CPSR", "状态寄存器", "N/Z/C/V/Q 标志 + 中断位 + 模式位（r15 之外的全局状态）"),
    RegRow("S0–S31 / D0–D15", "VFP/NEON", "浮点与 SIMD 寄存器（S=单精度 / D=双精度）"),
)

@Composable
private fun ArmRegisterView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    var arch by remember { mutableStateOf("arm64") }
    val general = if (arch == "arm64") arm64GeneralRegs else arm32Regs
    val special = if (arch == "arm64") arm64SpecialRegs else arm32Regs.drop(11)

    ToolPageScaffold(
        title = if (zh) "寄存器速查" else "Registers",
        hint = if (zh) "ARM64 / ARM32 寄存器用途与调用约定" else "ARM64 / ARM32 registers & calling convention",
        actions = {
            SmallAction("AArch64", active = arch == "arm64") { arch = "arm64" }
            SmallAction("ARM (A32)", active = arch == "arm32") { arch = "arm32" }
            SmallAction(if (zh) "复制全部" else "Copy all", icon = Icons.Filled.ContentCopy) {
                val sb = StringBuilder()
                sb.append(if (arch == "arm64") "AArch64\n" else "ARM (A32)\n")
                general.forEach { sb.append("%-12s %-18s %s\n".format(it.name, it.alias, it.usage)) }
                special.forEach { sb.append("%-12s %-18s %s\n".format(it.name, it.alias, it.usage)) }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RegSection(if (zh) "通用寄存器" else "General purpose", general)
                RegSection(if (zh) "特殊 / 状态寄存器" else "Special / status", special)
                val conv = if (arch == "arm64") listOf(
                    ("参数" to "x0–x7（超出部分走栈）"),
                    ("返回值" to "x0（大对象用 x8 指针）"),
                    ("调用者保存" to "x0–x18"),
                    ("被调用者保存" to "x19–x28, x29(FP), SP"),
                    ("栈对齐" to "16 字节"),
                ) else listOf(
                    ("参数" to "r0–r3（超出部分走栈）"),
                    ("返回值" to "r0（64 位用 r0:r1）"),
                    ("调用者保存" to "r0–r3, r12(IP)"),
                    ("被调用者保存" to "r4–r11, r13(SP)"),
                    ("栈对齐" to "8 字节（部分 ABI 16）"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        if (zh) "调用约定（AAPCS）" else "Calling convention (AAPCS)",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = AppText.label,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurfaceVariant,
                    )
                    KeyValueCard(zh, conv)
                }
            }
        },
    )
}

@Composable
private fun RegSection(title: String, rows: List<RegRow>) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurfaceVariant,
        )
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rows.forEach { r ->
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            r.name,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            fontSize = AppText.body,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary,
                        )
                        Text(
                            r.alias,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Text(
                        r.usage,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.label,
                        color = cs.onSurface,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }
}

// ───────────────────────── 3. 字符串解码（Hex / Base64 / UTF-8 / ASCII / URL） ─────────────────────────

private fun decodeHexToText(s: String): String? {
    val b = hexToBytesLoose(s) ?: return null
    if (b.isEmpty()) return null
    return runCatching { String(b, Charsets.UTF_8) }.getOrNull()
}

private fun decodeBase64ToText(s: String): String? {
    val t = s.trim().replace("\n", "").replace("\r", "").replace(" ", "")
    if (t.length < 4) return null
    return runCatching {
        val padded = t.padEnd(((t.length + 3) / 4) * 4, '=')
        String(android.util.Base64.decode(padded, android.util.Base64.DEFAULT), Charsets.UTF_8)
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

private fun decodeUrl(s: String): String? = runCatching {
    java.net.URLDecoder.decode(s, "UTF-8")
}.getOrNull()

private fun decodeUnicodeEscapes(s: String): String? {
    if (!s.contains("\\u")) return null
    val re = Regex("\\\\u([0-9a-fA-F]{4})")
    if (!re.containsMatchIn(s)) return null
    return re.replace(s) { m -> m.groupValues[1].toInt(16).toChar().toString() }
}

@Composable
private fun StringDecodeView(zh: Boolean, context: android.content.Context) {
    var input by rememberSaveable { mutableStateOf("") }

    val trimmed = input.trim()
    val hexText = remember(trimmed) { if (trimmed.isNotBlank()) decodeHexToText(trimmed) else null }
    val b64Text = remember(trimmed) { if (trimmed.isNotBlank()) decodeBase64ToText(trimmed) else null }
    val urlText = remember(trimmed) { if (trimmed.isNotBlank() && (trimmed.contains('%') || trimmed.contains('+'))) decodeUrl(trimmed) else null }
    val uniText = remember(trimmed) { if (trimmed.isNotBlank()) decodeUnicodeEscapes(trimmed) else null }
    val hexOfInput = remember(trimmed) {
        if (trimmed.isBlank()) null else trimmed.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
    }
    val b64OfInput = remember(trimmed) {
        if (trimmed.isBlank()) null else runCatching {
            android.util.Base64.encodeToString(trimmed.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        }.getOrNull()
    }
    val urlOfInput = remember(trimmed) {
        if (trimmed.isBlank()) null else runCatching { java.net.URLEncoder.encode(trimmed, "UTF-8") }.getOrNull()
    }

    ToolPageScaffold(
        title = if (zh) "字符串解码" else "String decoder",
        hint = if (zh) "Hex / Base64 / UTF-8 / ASCII / URL / Unicode 转义" else "Hex / Base64 / UTF-8 / ASCII / URL / \\u escapes",
        actions = {
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = input.isNotBlank()) { input = "" }
            SmallAction(if (zh) "复制输入" else "Copy input", enabled = trimmed.isNotBlank()) { copyToClipboard(context, trimmed, zh) }
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(
                    value = input,
                    onValueChange = { input = it },
                    label = if (zh) "输入" else "input",
                    placeholder = if (zh) "粘贴 hex / base64 / URL 编码串，或普通文本" else "hex / base64 / URL-encoded, or plain text",
                    minHeight = 100.dp,
                )
                if (trimmed.isBlank()) {
                    AnalysisEmptyState(
                        title = if (zh) "字符串解码" else "String decoder",
                        hint = if (zh) "粘贴任意字符串，自动尝试 Hex、Base64、URL、Unicode 转义解码，并给出 Hex / Base64 / URL 编码结果。"
                            else "Paste any string; it auto-tries hex, base64, URL and \\u escapes, and also shows hex/base64/URL encodings.",
                    )
                } else {
                    if (hexText != null) ToolResultBlock("HEX → Text", hexText, zh = zh, onCopy = { copyToClipboard(context, hexText, zh) })
                    if (b64Text != null) ToolResultBlock("Base64 → Text", b64Text, zh = zh, onCopy = { copyToClipboard(context, b64Text, zh) })
                    if (urlText != null && urlText != trimmed) ToolResultBlock("URL → Text", urlText, zh = zh, onCopy = { copyToClipboard(context, urlText, zh) })
                    if (uniText != null && uniText != trimmed) ToolResultBlock(if (zh) "Unicode 转义 → Text" else "\\u escape → Text", uniText, zh = zh, onCopy = { copyToClipboard(context, uniText, zh) })
                    if (hexOfInput != null) ToolResultBlock("Text → HEX", hexOfInput, zh = zh, onCopy = { copyToClipboard(context, hexOfInput, zh) })
                    if (b64OfInput != null) ToolResultBlock("Text → Base64", b64OfInput, zh = zh, onCopy = { copyToClipboard(context, b64OfInput, zh) })
                    if (urlOfInput != null) ToolResultBlock("Text → URL", urlOfInput, zh = zh, onCopy = { copyToClipboard(context, urlOfInput, zh) })
                }
            }
        },
    )
}

// ───────────────────────── 4. 字节差分对比 ─────────────────────────

@Composable
private fun ByteDiffView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    var aText by remember { mutableStateOf("") }
    var bText by remember { mutableStateOf("") }

    val a = remember(aText) { if (aText.isBlank()) null else hexToBytesLoose(aText) }
    val b = remember(bText) { if (bText.isBlank()) null else hexToBytesLoose(bText) }
    val diffs = remember(a, b) {
        if (a == null || b == null) null
        else {
            val n = maxOf(a.size, b.size)
            (0 until n).mapNotNull { i ->
                val x = if (i < a.size) a[i] else null
                val y = if (i < b.size) b[i] else null
                if (x != y) Triple(i, x, y) else null
            }
        }
    }

    ToolPageScaffold(
        title = if (zh) "字节差分对比" else "Byte diff",
        hint = if (zh) "对比两段 hex 数据，逐字节输出差异行" else "Diff two hex blobs byte by byte",
        actions = {
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = aText.isNotBlank() || bText.isNotBlank()) { aText = ""; bText = "" }
            SmallAction(if (zh) "交换 A/B" else "Swap A/B", enabled = aText.isNotBlank() || bText.isNotBlank()) {
                val t = aText; aText = bText; bText = t
            }
            SmallAction(if (zh) "复制差异" else "Copy diff", enabled = !diffs.isNullOrEmpty()) {
                val sb = StringBuilder()
                diffs?.forEach { (i, x, y) ->
                    sb.append("%08x  A:%s  B:%s\n".format(i, x?.let { "%02x".format(it.toInt() and 0xff) } ?: "--", y?.let { "%02x".format(it.toInt() and 0xff) } ?: "--"))
                }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(aText, { aText = it }, "A (hex)", if (zh) "原始数据的十六进制" else "original hex", 84.dp)
                ToolMonoField(bText, { bText = it }, "B (hex)", if (zh) "对比数据的十六进制" else "patched hex", 84.dp)
                when {
                    a == null || b == null || diffs == null -> AnalysisEmptyState(
                        title = if (zh) "字节差分对比" else "Byte diff",
                        hint = if (zh) "在 A / B 里分别粘贴两段 hex 数据（偶数长度），逐字节比较并列出所有差异偏移。"
                            else "Paste two even-length hex blobs into A / B; every differing byte is listed with its offset.",
                    )
                    diffs.isEmpty() -> KeyValueCard(zh, listOf(
                        (if (zh) "结果" else "result") to (if (zh) "两段数据完全一致" else "identical"),
                        (if (zh) "长度" else "length") to "${a.size} / ${b.size}",
                    ))
                    else -> {
                        val dl = diffs ?: emptyList()
                        KeyValueCard(zh, listOf(
                            (if (zh) "差异" else "diffs") to "${dl.size} ${if (zh) "字节" else "bytes"}",
                            (if (zh) "长度" else "length") to "${a.size} / ${b.size}",
                        ))
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(AppShape.md))
                                .background(cs.surfaceContainerHigh)
                                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(Modifier.fillMaxWidth()) {
                                listOf(("OFFSET" to 84.dp), ("A" to 0.dp), ("B" to 0.dp)).forEachIndexed { idx, (t, w) ->
                                    Text(
                                        t,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = AppText.label,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurfaceVariant,
                                        modifier = if (idx == 0) Modifier.width(w) else Modifier.weight(1f),
                                    )
                                }
                            }
                            dl.take(400).forEach { (i, x, y) ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(
                                        "%08x".format(i),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        fontSize = AppText.label,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.width(84.dp),
                                    )
                                    Text(
                                        x?.let { "%02x".format(it.toInt() and 0xff) } ?: "--",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        fontSize = AppText.body,
                                        color = cs.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        y?.let { "%02x".format(it.toInt() and 0xff) } ?: "--",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        fontSize = AppText.body,
                                        color = cs.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (dl.size > 400) {
                                Text(
                                    if (zh) "… 仅显示前 400 处差异" else "… showing first 400 diffs",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = AppText.label,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

// ───────────────────────── 5. 指令含义（ARM / ARM64 中文语义查询） ─────────────────────────

private val insnTable: Map<String, String> = mapOf(
    // AArch64 数据传送
    "mov" to "传送（寄存器 → 寄存器，或别名 movz/movn 的简写）",
    "movz" to "把 16 位立即数移入寄存器的某一段，其余位清零",
    "movk" to "把 16 位立即数移入寄存器的某一段，其余位保持不变",
    "movn" to "把 16 位立即数取反后移入寄存器",
    "mvn" to "按位取反后传送",
    "ldr" to "加载（从内存地址读 32/64 位到寄存器，或加载字面量常量）",
    "ldrb" to "加载字节（8 位，零扩展）",
    "ldrh" to "加载半字（16 位，零扩展）",
    "ldrsb" to "加载字节并符号扩展",
    "ldrsh" to "加载半字并符号扩展",
    "ldrsw" to "加载字（32 位）并符号扩展到 64 位",
    "ldur" to "加载（非对齐/未缩放偏移，偏移范围更小）",
    "str" to "存储（把寄存器的 32/64 位写入内存）",
    "strb" to "存储字节（8 位）",
    "strh" to "存储半字（16 位）",
    "stur" to "存储（未缩放偏移）",
    "ldp" to "成对加载（一次从内存读两个寄存器，常用于恢复 FP/LR）",
    "stp" to "成对存储（一次把两个寄存器压栈，常用于保存 FP/LR）",
    "ldar" to "带获取语义的原子加载（acquire）",
    "stlr" to "带释放语义的原子存储（release）",
    // AArch64 算术
    "add" to "加法（不带标志）",
    "adds" to "加法并更新标志位（NZCV）",
    "adc" to "带进位加法",
    "adcs" to "带进位加法并更新标志位",
    "sub" to "减法",
    "subs" to "减法并更新标志位（常用于比较）",
    "sbc" to "带借位减法",
    "neg" to "取负（0 − 操作数）",
    "negs" to "取负并更新标志位",
    "mul" to "乘法（低 64 位结果）",
    "madd" to "乘加（a×b + c）",
    "msub" to "乘减（c − a×b）",
    "smull" to "有符号长乘法（64 位结果）",
    "umull" to "无符号长乘法（64 位结果）",
    "sdiv" to "有符号除法",
    "udiv" to "无符号除法",
    "inc" to "自增（伪指令，等价 add #1）",
    "dec" to "自减（伪指令，等价 sub #1）",
    // AArch64 逻辑 / 移位
    "and" to "按位与",
    "ands" to "按位与并更新标志位",
    "orr" to "按位或",
    "eor" to "按位异或",
    "bic" to "按位清零（a AND NOT b）",
    "orn" to "按位或非（a OR NOT b）",
    "eon" to "按位同或非（a XOR NOT b）",
    "lsl" to "逻辑左移",
    "lsr" to "逻辑右移（补 0）",
    "asr" to "算术右移（补符号位）",
    "ror" to "循环右移",
    "tst" to "按位测试（AND 后丢弃结果，仅更新标志）",
    "cmp" to "比较（做减法只更新标志，不写回）",
    "cmn" to "比较取负（把操作数取负后相加，更新标志）",
    "cset" to "条件置位（条件成立写 1，否则 0）",
    "csel" to "条件选择（根据条件在两个寄存器间二选一）",
    "csinc" to "条件选择并自增（不成立侧 +1，用于实现 cset/cinc）",
    "csinv" to "条件选择并按位取反",
    "csneg" to "条件选择并取负",
    "ccmp" to "条件比较（满足条件才比较）",
    // AArch64 跳转 / 分支
    "b" to "无条件跳转（相对偏移 ±128MB）",
    "bl" to "带链接跳转（调用函数，返回地址写入 x30/LR）",
    "br" to "按寄存器跳转（间接跳转，如跳转表）",
    "blr" to "按寄存器调用（返回地址写入 x30/LR，用于间接调用）",
    "ret" to "函数返回（默认跳到 x30/LR）",
    "cbz" to "比较寄存器为 0 则跳转",
    "cbnz" to "比较寄存器非 0 则跳转",
    "tbz" to "测试某一位为 0 则跳转",
    "tbnz" to "测试某一位为 1 则跳转",
    "adr" to "把相对地址（±1MB）加载到寄存器",
    "adrp" to "把相对页地址加载到寄存器（4KB 页对齐，常与 ADD 配合取符号地址）",
    // AArch64 系统 / 其它
    "nop" to "空操作（不改变任何状态）",
    "hlt" to "停机/断点指令（异常）",
    "brk" to "断点（软件断点，进入调试异常）",
    "svc" to "系统调用（Supervisor Call，进入内核）",
    "hvc" to "超级调用（进入 Hypervisor）",
    "mrs" to "读系统寄存器到通用寄存器",
    "msr" to "把通用寄存器写入系统寄存器",
    "dmb" to "数据内存屏障（保证内存访问顺序）",
    "dsb" to "数据同步屏障（等待内存访问完成）",
    "isb" to "指令同步屏障（刷新流水线）",
    "crc32b" to "CRC32 校验（按字节）",
    "crc32w" to "CRC32 校验（按字）",
    "ubfx" to "无符号位域提取",
    "sbfx" to "有符号位域提取",
    "ubfiz" to "无符号位域插入",
    "sbfiz" to "有符号位域插入",
    "bfi" to "位域插入",
    "bfxil" to "位域提取并插入低位",
    "extr" to "提取寄存器位段（移位拼接）",
    // 浮点 / SIMD
    "fmov" to "浮点传送（寄存器/立即数 → 浮点寄存器）",
    "fadd" to "浮点加法",
    "fsub" to "浮点减法",
    "fmul" to "浮点乘法",
    "fdiv" to "浮点除法",
    "fmadd" to "浮点乘加（a×b + c）",
    "fmsub" to "浮点乘减",
    "fneg" to "浮点取负",
    "fabs" to "浮点绝对值",
    "fsqrt" to "浮点平方根",
    "fcmp" to "浮点比较（更新标志）",
    "fcsel" to "浮点条件选择",
    "scvtf" to "有符号整数 → 浮点",
    "ucvtf" to "无符号整数 → 浮点",
    "fcvtzs" to "浮点 → 有符号整数（向零截断）",
    "fcvtzu" to "浮点 → 无符号整数（向零截断）",
    "fcvt" to "浮点精度转换（如 double ↔ float）",
    "ld1" to "SIMD 单结构加载",
    "st1" to "SIMD 单结构存储",
    "dup" to "向量的元素广播（复制）",
    "ins" to "向量元素插入",
    "umov" to "从向量元素移动到通用寄存器",
    "addv" to "把向量所有元素相加得到一个标量",
    "cnt" to "统计向量各字节中 1 的个数",
    "movi" to "加载立即数到向量",
    // ARM32 常见
    "rsb" to "反向减法（imm − Rn）",
    "rsc" to "带借位的反向减法",
    "bx" to "按寄存器跳转（常用于返回或跳转表）",
    "blx" to "按寄存器调用（可切换 ARM/Thumb 状态）",
    "push" to "压栈（等价 STMDB sp!, {regs}）",
    "pop" to "出栈（等价 LDMIA sp!, {regs}）",
    "ldm" to "多寄存器加载（批量读内存）",
    "stm" to "多寄存器存储（批量写内存）",
    "swi" to "软件中断（老式系统调用）",
    "bkpt" to "断点指令",
    "ite" to "If-Then-Else 条件执行块（Thumb）",
    "it" to "If-Then 条件执行块（Thumb）",
    "tbb" to "跳转表字节查表分支",
    "tbh" to "跳转表半字查表分支",
    "vldr" to "VFP 加载（浮点从内存到 S/D 寄存器）",
    "vstr" to "VFP 存储（浮点到内存）",
    "vmov" to "在通用寄存器与 VFP 寄存器之间传送数据",
    "teq" to "按位异或测试（仅更新标志）",
    "rrx" to "带扩展的循环右移",
    "clz" to "统计前导零个数",
    "rbit" to "按位反转",
    "rev" to "字节序反转",
)

/** 从一行汇编里剥离地址/字节前缀（如 "0x1000  mov x0, x1" / "1000:  mov ..."），返回助记符与操作数。 */
private fun splitInsn(line: String): Pair<String, String>? {
    var s = line.trim()
    if (s.isEmpty() || s.startsWith(";") || s.startsWith("//") || s.startsWith("//")) return null
    // 去掉行首地址：0x1234: / 1234: / 0x1234 后跟若干 hex 字节
    s = s.replace(CodeRe.addrHead0x, "")
    s = s.replace(CodeRe.addrHeadBare, "")
    // 去掉行内注释
    s = s.substringBefore(";").substringBefore("//").trim()
    if (s.isEmpty()) return null
    val parts = s.split(CodeRe.ws1, limit = 2)
    val mnem = parts[0].lowercase().trimEnd(',')
    if (mnem.isEmpty()) return null
    return mnem to (parts.getOrNull(1) ?: "")
}

/** 把操作数字符串解析出「目标 / 源」的粗粒度语义。 */
private fun explainOperands(ops: String): List<Pair<String, String>> {
    if (ops.isBlank()) return emptyList()
    val out = mutableListOf<Pair<String, String>>()
    ops.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { idx, raw ->
        val role = if (idx == 0) "目标" else "源$idx"
        out += role to describeOperand(raw)
    }
    return out
}

private fun describeOperand(op: String): String {
    val o = op.trim()
    return when {
        o.startsWith("[") -> "内存 " + o.replace("[", "[").replace("]", "]")
            .replace("#", "").let { "访问 $it" }
        o.startsWith("#") -> "立即数 ${o.substring(1)}"
        CodeRe.genReg.matches(o) -> "通用寄存器 $o"
        CodeRe.zeroReg.matches(o) -> "零寄存器 $o"
        o.equals("sp", true) || o.equals("wsp", true) -> "栈指针"
        CodeRe.lrReg.matches(o) -> "链接寄存器（返回地址）"
        CodeRe.fpReg.matches(o) -> "帧指针"
        CodeRe.pcReg.matches(o) -> "程序计数器"
        CodeRe.simdReg.matches(o) -> "SIMD/浮点寄存器 $o"
        CodeRe.regList.matches(o) -> "寄存器列表 $o"
        o.startsWith("0x") || CodeRe.decImm.matches(o) -> "常量／偏移 $o"
        else -> "符号／标签 $o"
    }
}

@Composable
private fun InsnExplainView(zh: Boolean, context: android.content.Context) {
    val cs = MaterialTheme.colorScheme
    var input by remember { mutableStateOf("mov x0, x1\nldr x2, [x0, #0x8]\nbl 0x1234") }

    val lines = remember(input) { input.split("\n").map { it.trim() }.filter { it.isNotEmpty() } }
    val explained = remember(input) {
        lines.mapNotNull { raw ->
            val sp = splitInsn(raw) ?: return@mapNotNull null
            val (mnem, ops) = sp
            val desc = insnTable[mnem]
                ?: insnTable[mnem.removeSuffix("s")]?.let { "$it（带标志位变体）" }
                ?: insnTable[strBase(mnem)]?.let { it }
            Triple(raw, mnem, (desc ?: "未收录的指令（请核实拼写或查阅 ARM 手册）") to explainOperands(ops))
        }
    }

    ToolPageScaffold(
        title = if (zh) "指令含义" else "Instruction explain",
        hint = if (zh) "ARM / ARM64 汇编指令中文语义查询（逐行）" else "Explain ARM / ARM64 instructions line by line",
        actions = {
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = input.isNotBlank()) { input = "" }
            SmallAction(if (zh) "复制说明" else "Copy", enabled = explained.isNotEmpty()) {
                val sb = StringBuilder()
                explained.forEach { (raw, mnem, pair) ->
                    sb.append("$raw\n  [$mnem] ${pair.first}\n")
                    pair.second.forEach { (r, d) -> sb.append("    $r: $d\n") }
                }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
            Text(
                if (zh) "已收录 ${insnTable.size} 条" else "${insnTable.size} mnemonics",
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
            )
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(
                    value = input,
                    onValueChange = { input = it },
                    label = if (zh) "汇编指令（每行一条）" else "assembly (one per line)",
                    placeholder = "mov x0, x1\nldr x2, [x0, #0x8]",
                    minHeight = 110.dp,
                )
                if (explained.isEmpty()) {
                    AnalysisEmptyState(
                        title = if (zh) "指令含义" else "Instruction explain",
                        hint = if (zh) "逐行粘贴汇编指令（可带地址前缀或分号注释），得到每条助记符的中文语义与操作数解读。"
                            else "Paste assembly lines (address prefixes / comments allowed) to get mnemonic semantics and operand roles.",
                    )
                } else {
                    explained.forEach { (raw, mnem, pair) ->
                        val (desc, opList) = pair
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(AppShape.md))
                                .background(cs.surfaceContainerHigh)
                                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                raw,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                fontSize = AppText.body,
                                color = cs.primary,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    mnem,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    fontSize = AppText.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(cs.primary.copy(alpha = 0.14f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                                Text(
                                    desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = AppText.body,
                                    color = cs.onSurface,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (opList.isNotEmpty()) {
                                opList.forEach { (role, d) ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            role,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = AppText.label,
                                            color = cs.onSurfaceVariant,
                                            modifier = Modifier.width(38.dp),
                                        )
                                        Text(
                                            d,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = AppText.label,
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

/** 去掉常见后缀变体，尝试回到基础助记符（subs → sub、ldrb → ldr）。 */
private fun strBase(mnem: String): String {
    val cands = listOf("b", "s", "h", "w", "n", "sb", "sh", "sw", "z", "t")
    for (c in cands) {
        if (mnem.endsWith(c) && mnem.length > c.length + 1) {
            val base = mnem.dropLast(c.length)
            if (insnTable.containsKey(base)) return base
        }
    }
    return mnem
}

// ───────────────────────── 6. 汇编转伪 C ─────────────────────────

private data class AsmLine(val addr: String, val mnem: String, val ops: String, val raw: String)

private fun parseAsmLines(input: String): List<AsmLine> {
    return input.split("\n").mapNotNull { rawLine ->
        val raw = rawLine.trim()
        if (raw.isEmpty() || raw.startsWith(";") || raw.startsWith("//")) return@mapNotNull null
        var addr = ""
        var rest = raw
        val m = CodeRe.addrPrefix.find(raw)
        if (m != null) {
            addr = m.groupValues[1]
            rest = raw.substring(m.value.length).trim()
        }
        rest = rest.substringBefore(";").substringBefore("//").trim()
        if (rest.isEmpty()) return@mapNotNull null
        val parts = rest.split(CodeRe.ws1, limit = 2)
        AsmLine(addr, parts[0].lowercase().trimEnd(','), parts.getOrNull(1)?.trim() ?: "", raw)
    }
}

/** 启发式把汇编翻译成可读的伪 C。 */
private fun asmToPseudoC(lines: List<AsmLine>, zh: Boolean): String {
    if (lines.isEmpty()) return ""
    val sb = StringBuilder()
    val fnName = "sub_" + (lines.firstOrNull()?.addr?.removePrefix("0x").orEmpty().ifBlank { "unknown" })
    sb.append("// ${if (zh) "由汇编启发式翻译（仅供理解，非真实源码）" else "heuristic translation (for reading only)"}\n")
    sb.append("// ${lines.size} ${if (zh) "条指令" else "instructions"}\n\n")
    sb.append("void $fnName(void) {\n")
    var indent = "    "
    var emittedRet = false
    lines.forEach { l ->
        val m = l.mnem
        val o = l.ops
        val comment = if (l.addr.isNotEmpty()) "  // ${l.addr}" else ""
        when {
            m == "ret" -> {
                sb.append("${indent}return; /* $o */$comment\n")
                emittedRet = true
            }
            m == "bl" || m == "blr" -> {
                val target = o.ifBlank { "?" }
                sb.append("${indent}sub_${target.removePrefix("0x")}();$comment\n")
            }
            m == "b" -> {
                sb.append("${indent}goto ${o.ifBlank { "L_unknown" }};$comment\n")
            }
            m == "cbz" || m == "cbnz" -> {
                val regs = o.split(",").map { it.trim() }
                val reg = regs.getOrNull(0) ?: "?"
                val tgt = regs.getOrNull(1) ?: "?"
                val cond = if (m == "cbz") "== 0" else "!= 0"
                sb.append("${indent}if ($reg $cond) goto $tgt;$comment\n")
            }
            m == "tbz" || m == "tbnz" -> {
                sb.append("${indent}if (bit($o) ${if (m == "tbz") "== 0" else "!= 0"}) goto ?;$comment\n")
            }
            m == "cmp" || m == "cmn" || m == "tst" -> {
                sb.append("${indent}flags = ($o);$comment\n")
            }
            m == "mov" || m == "movz" || m == "movk" || m == "movn" || m == "mvn" -> {
                val regs = o.split(",").map { it.trim() }
                val dst = regs.getOrNull(0) ?: "?"
                val src = regs.getOrNull(1) ?: "?"
                sb.append("${indent}$dst = $src;$comment\n")
            }
            m == "add" || m == "adds" -> {
                val regs = o.split(",").map { it.trim() }
                sb.append("${indent}${regs.getOrNull(0) ?: "?"} = ${regs.getOrNull(1) ?: "?"} + ${regs.getOrNull(2) ?: "?"};$comment\n")
            }
            m == "sub" || m == "subs" -> {
                val regs = o.split(",").map { it.trim() }
                sb.append("${indent}${regs.getOrNull(0) ?: "?"} = ${regs.getOrNull(1) ?: "?"} - ${regs.getOrNull(2) ?: "?"};$comment\n")
            }
            m == "mul" || m == "madd" -> {
                val regs = o.split(",").map { it.trim() }
                sb.append("${indent}${regs.getOrNull(0) ?: "?"} = ${regs.getOrNull(1) ?: "?"} * ${regs.getOrNull(2) ?: "?"};$comment\n")
            }
            m == "ldr" || m == "ldrb" || m == "ldrh" || m == "ldrsw" || m == "ldur" -> {
                val regs = o.split(",").map { it.trim() }
                val dst = regs.getOrNull(0) ?: "?"
                val mem = memExpr(regs.drop(1).joinToString(","))
                sb.append("${indent}$dst = $mem;  /* load */$comment\n")
            }
            m == "str" || m == "strb" || m == "strh" || m == "stur" -> {
                val regs = o.split(",").map { it.trim() }
                val src = regs.getOrNull(0) ?: "?"
                val mem = memExpr(regs.drop(1).joinToString(","))
                sb.append("${indent}$mem = $src;  /* store */$comment\n")
            }
            m == "stp" -> {
                sb.append("${indent}push($o);$comment\n")
            }
            m == "ldp" -> {
                sb.append("${indent}pop($o);$comment\n")
            }
            m == "adr" || m == "adrp" -> {
                val regs = o.split(",").map { it.trim() }
                sb.append("${indent}${regs.getOrNull(0) ?: "?"} = &${regs.getOrNull(1) ?: "?"};$comment\n")
            }
            m == "nop" -> sb.append("${indent}/* nop */$comment\n")
            m == "br" -> sb.append("${indent}goto *$o;$comment\n")
            else -> sb.append("${indent}/* ${m} ${o} */$comment\n")
        }
    }
    if (!emittedRet) {
        sb.append("${indent}return; /* fallthrough */\n")
    }
    sb.append("}\n")
    return sb.toString()
}

private fun memExpr(s: String): String {
    val t = s.trim().removePrefix("[").removeSuffix("]").trim()
    if (t.isEmpty()) return "mem"
    val parts = t.split(",").map { it.trim().replace("#", "") }
    val base = parts.getOrNull(0) ?: return "mem"
    val off = parts.getOrNull(1)
    return if (off.isNullOrBlank()) "*(uint64_t*)$base" else "*(uint64_t*)($base + $off)"
}

@Composable
private fun AsmToPseudoCView(zh: Boolean, context: android.content.Context) {
    var input by remember {
        mutableStateOf(
            "0x1000  stp x29, x30, [sp, #-16]!\n" +
                "0x1004  mov x29, sp\n" +
                "0x1008  mov w0, #0x0\n" +
                "0x100c  ldr x1, [x0, #0x8]\n" +
                "0x1010  bl 0x2000\n" +
                "0x1014  ldp x29, x30, [sp], #16\n" +
                "0x1018  ret",
        )
    }
    val lines = remember(input) { parseAsmLines(input) }
    val pseudo = remember(input) { asmToPseudoC(lines, zh) }

    ToolPageScaffold(
        title = if (zh) "汇编转伪C" else "Asm → Pseudo-C",
        hint = if (zh) "把多条汇编指令翻译成可读的伪 C 代码" else "Translate assembly into readable pseudo-C",
        actions = {
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = input.isNotBlank()) { input = "" }
            SmallAction(if (zh) "复制伪C" else "Copy C", enabled = pseudo.isNotBlank()) { copyToClipboard(context, pseudo, zh) }
            Text(
                if (zh) "${lines.size} 条指令" else "${lines.size} insns",
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(
                    value = input,
                    onValueChange = { input = it },
                    label = if (zh) "汇编（每行一条，可带地址）" else "assembly (one per line, address optional)",
                    placeholder = "0x1000  mov x0, #1",
                    minHeight = 130.dp,
                )
                if (pseudo.isBlank()) {
                    AnalysisEmptyState(
                        title = if (zh) "汇编转伪C" else "Asm → Pseudo-C",
                        hint = if (zh) "粘贴一段汇编（可带地址前缀），启发式翻译成函数框架 + 语句级伪 C，便于快速理解逻辑。"
                            else "Paste assembly (address prefixes allowed) to heuristically translate it into a pseudo-C function body.",
                    )
                } else {
                    ToolResultBlock(if (zh) "伪 C（启发式）" else "Pseudo-C (heuristic)", pseudo)
                }
            }
        },
    )
}

// ───────────────────────── 7. 汇编转流程图 ─────────────────────────

private fun isBranch(mnem: String): Boolean =
    mnem == "b" || mnem == "bl" || mnem == "br" || mnem == "blr" || mnem == "ret" ||
        mnem == "cbz" || mnem == "cbnz" || mnem == "tbz" || mnem == "tbnz" ||
        mnem.startsWith("b.") || mnem.startsWith("beq") || mnem.startsWith("bne") ||
        mnem.startsWith("bgt") || mnem.startsWith("blt") || mnem.startsWith("bge") ||
        mnem.startsWith("ble") || mnem.startsWith("bhi") || mnem.startsWith("bls") ||
        mnem.startsWith("bcs") || mnem.startsWith("bcc") || mnem.startsWith("bmi") ||
        mnem.startsWith("bpl") || mnem.startsWith("bvs") || mnem.startsWith("bvc")

private fun isCondBranch(mnem: String): Boolean =
    mnem in setOf("cbz", "cbnz", "tbz", "tbnz") || (mnem.startsWith("b") && mnem != "b" && mnem != "bl" && mnem != "br" && mnem != "blr")

private fun asmToFlowChart(lines: List<AsmLine>, zh: Boolean): String {
    if (lines.isEmpty()) return ""
    // 按「分支指令作为块结尾」切分基本块
    data class Block(val label: String, val insns: List<AsmLine>)
    val blocks = mutableListOf<Block>()
    var cur = mutableListOf<AsmLine>()
    var idx = 0
    lines.forEach { l ->
        cur.add(l)
        if (isBranch(l.mnem)) {
            blocks.add(Block("B" + idx, cur)); idx++; cur = mutableListOf()
        }
    }
    if (cur.isNotEmpty()) { blocks.add(Block("B" + idx, cur)); idx++ }

    val sb = StringBuilder()
    sb.append("// ${if (zh) "按基本块切分的 ASCII 流程图" else "ASCII flowchart by basic block"}（${blocks.size} blocks）\n\n")
    val boxW = 52
    val top = "┌" + "─".repeat(boxW) + "┐"
    val bot = "└" + "─".repeat(boxW) + "┘"
    blocks.forEachIndexed { i, b ->
        val head = " ${b.label}  @ ${b.insns.firstOrNull()?.addr?.ifBlank { "—" } ?: "—"}"
        sb.append(top).append('\n')
        sb.append("│").append(head.take(boxW).padEnd(boxW)).append("│\n")
        sb.append("├").append("─".repeat(boxW)).append("┤\n")
        b.insns.forEach { ins ->
            val txt = " ${ins.addr.ifBlank { "" }} ${ins.mnem} ${ins.ops}".trim()
            sb.append("│").append(txt.take(boxW).padEnd(boxW)).append("│\n")
        }
        sb.append(bot).append('\n')
        val last = b.insns.lastOrNull()
        if (i < blocks.size - 1) {
            val label = when {
                last == null -> ""
                last.mnem in setOf("cbz", "cbnz", "tbz", "tbnz") -> {
                    val regs = last.ops.split(",").map { it.trim() }
                    if (zh) "条件(${regs.getOrNull(0) ?: "?"}) 成立 → ${regs.getOrNull(1) ?: "?"}"
                    else "cond(${regs.getOrNull(0) ?: "?"}) true → ${regs.getOrNull(1) ?: "?"}"
                }
                isCondBranch(last.mnem) -> (if (zh) "条件跳转 " else "branch ") + last.ops
                last.mnem == "b" -> (if (zh) "无条件跳转 " else "goto ") + last.ops
                last.mnem == "ret" -> if (zh) "返回" else "return"
                else -> (if (zh) "顺序执行" else "fallthrough")
            }
            sb.append("        │ ").append(label).append('\n')
            sb.append("        ▼\n")
        }
    }
    return sb.toString()
}

@Composable
private fun AsmToFlowChartView(zh: Boolean, context: android.content.Context) {
    var input by remember {
        mutableStateOf(
            "0x1000  mov x0, #0\n" +
                "0x1004  cmp x0, #5\n" +
                "0x1008  b.ge 0x1020\n" +
                "0x100c  add x0, x0, #1\n" +
                "0x1010  b 0x1004\n" +
                "0x1020  ret",
        )
    }
    val lines = remember(input) { parseAsmLines(input) }
    val flow = remember(input, zh) { asmToFlowChart(lines, zh) }

    ToolPageScaffold(
        title = if (zh) "汇编转流程图" else "Asm → Flowchart",
        hint = if (zh) "按基本块切分汇编，输出 ASCII 框图" else "Split asm into basic blocks → ASCII flowchart",
        actions = {
            SmallAction(if (zh) "清空" else "Clear", icon = Icons.Filled.Delete, enabled = input.isNotBlank()) { input = "" }
            SmallAction(if (zh) "复制框图" else "Copy", enabled = flow.isNotBlank()) { copyToClipboard(context, flow, zh) }
            Text(
                if (zh) "${lines.count { isBranch(it.mnem) }} 个分支" else "${lines.count { isBranch(it.mnem) }} branches",
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        content = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolMonoField(
                    value = input,
                    onValueChange = { input = it },
                    label = if (zh) "汇编（每行一条，建议带地址）" else "assembly (one per line, address recommended)",
                    placeholder = "0x1000  cmp x0, #5\n0x1004  b.eq 0x1010",
                    minHeight = 130.dp,
                )
                if (flow.isBlank()) {
                    AnalysisEmptyState(
                        title = if (zh) "汇编转流程图" else "Asm → Flowchart",
                        hint = if (zh) "粘贴一段汇编（建议带地址），按分支指令切分基本块并用 ASCII 框图呈现控制流。"
                            else "Paste assembly (address recommended); basic blocks are split on branch instructions and drawn as an ASCII flowchart.",
                    )
                } else {
                    ToolResultBlock(if (zh) "控制流框图" else "Control-flow chart", flow)
                }
            }
        },
    )
}

// ═══════════════════════════════════════════════════════════════════════════
//  深度分析页（对齐 Exbin：虚表 / 交叉引用 / 地址查看器 / 函数签名 /
//  JNI 注册还原 / 加固·反调试报告）
//  数据来源：MCP 工具（taffy_so_vtable 等）+ rizin 只读命令（rzCommand）。
// ═══════════════════════════════════════════════════════════════════════════

/** 在 IO 线程调用一个塔菲 MCP 工具；失败/无 handler 返回 null。 */
private suspend fun callMcpTool(
    context: android.content.Context,
    name: String,
    args: JSONObject,
): JSONObject? = withContext(Dispatchers.IO) {
    runCatchingCancellable {
        val h = com.soreverse.mcp.mcp.ToolCatalog.byName[name] ?: return@runCatchingCancellable null
        val tcx = com.soreverse.mcp.mcp.ToolContext(
            context,
            com.soreverse.mcp.core.SettingsStore(context),
            EngineProvider.get(context),
            null,
        )
        h.handle(tcx, args)
    }.getOrNull()
}

/** 分析页通用“需要先打开 SO”占位。 */
@Composable
private fun NeedWorkspace(zh: Boolean) {
    AnalysisEmptyState(
        title = if (zh) "尚未打开 SO" else "No SO opened",
        hint = if (zh) "请先在「函数」页或顶部选择文件打开一个 ELF/.so，本页依赖工作区里的已解析数据。"
            else "Open an ELF/.so first (Functions page or the top bar); this page reads the opened workspace.",
    )
}

/** 类型徽章（返回类型 / 类型标签）。 */
@Composable
private fun TypeBadge(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        fontSize = AppText.label,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** 等宽可复制行。 */
@Composable
private fun MonoLine(text: String, color: Color = MaterialTheme.colorScheme.onSurface, size: androidx.compose.ui.unit.TextUnit = AppText.body) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        fontSize = size,
        color = color,
        lineHeight = 16.sp,
    )
}

// ───────────────────────── 1. 虚表（C++ vtable / RTTI；完全对齐 Explorer So `VtableSearchFragment`） ─────────────────────────

/** Exbin 虚表来源标签（RTTI·重定位 / RTTI·回退 / 符号扫描 / DWARF / 启发式）。 */
private fun vtableSourceLabel(o: JSONObject, zh: Boolean): String {
    val raw = o.optString("source").ifBlank { o.optString("scanMethod") }
    return when {
        raw == "reloc" -> if (zh) "RTTI·重定位" else "RTTI reloc"
        raw == "rodata" -> if (zh) "RTTI·回退" else "RTTI rodata"
        raw == "symbol" -> if (zh) "符号扫描" else "symbol scan"
        raw == "dwarf" -> "DWARF"
        raw.isNotBlank() -> raw
        o.optString("typeinfoAddr").isNotBlank() -> "RTTI"
        o.optString("className").startsWith("_ZT") -> if (zh) "RTTI·符号" else "RTTI sym"
        o.optString("confidence").isNotBlank() -> if (zh) "启发式" else "heuristic"
        else -> if (zh) "启发式" else "heuristic"
    }
}

/** 来源标签配色（对齐 Exbin：DWARF → primary，重定位 → tertiary，其它 → onSurfaceVariant）。 */
private fun vtableSourceColor(label: String, cs: androidx.compose.material3.ColorScheme): Color = when {
    label.contains("DWARF") -> cs.primary
    label.contains("RTTI") -> cs.tertiary
    else -> cs.onSurfaceVariant
}

@Composable
private fun VtableView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val tick = tools.reloadTick
    var data by remember(ws, tick) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var lastQuery by remember { mutableStateOf("") }
    var dialogOpen by remember { mutableStateOf(false) }
    var formQuery by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var generatedHeader by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""
        val r = callMcpTool(context, "taffy_so_vtable",
            JSONObject().put("workspaceId", ws).put("action", "detail").put("limit", 300))
        loading = false
        data = r
        if (r == null) error = if (zh) "引擎未就绪（native 库未加载）" else "engine not ready"
        else if (!r.optBoolean("ok", true)) error = r.optString("error").ifBlank { r.optString("note") }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    val all = remember(data) {
        val a = data?.optJSONArray("vtables") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    val shown = remember(all, lastQuery) {
        if (lastQuery.isBlank()) all
        else all.filter {
            it.optString("className").contains(lastQuery, true) || it.optString("vtableAddr").contains(lastQuery, true)
        }
    }
    // 扫描方式行（对齐 Exbin「扫描方式: RTTI·重定位(N) 符号扫描(M) …」；无条目时「未发现虚表」）
    val scanLine = remember(all, zh) {
        if (all.isEmpty()) (if (zh) "扫描方式: 未发现虚表" else "scan: no vtables found")
        else {
            val grouped = all.map { vtableSourceLabel(it, zh) }.groupingBy { it }.eachCount()
            (if (zh) "扫描方式: " else "scan: ") + grouped.entries.joinToString(" ") { (k, v) -> "$k($v)" }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            if (zh) "虚表搜索" else "Vtable search",
            fontSize = AppText.bodyStrong,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        )
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            ExbinFunctionButton(if (zh) "发起新搜索" else "New search", primary = true, enabled = all.isNotEmpty()) {
                formQuery = lastQuery
                dialogOpen = true
            }
            ExbinFunctionButton(if (zh) "显示全部虚表" else "Show all vtables", enabled = lastQuery.isNotBlank()) {
                lastQuery = ""
                expanded = emptySet()
            }
            ExbinFunctionButton(if (zh) "清除搜索" else "Clear search", enabled = lastQuery.isNotBlank() || expanded.isNotEmpty()) {
                lastQuery = ""
                expanded = emptySet()
                generatedHeader = ""
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                scanLine,
                fontSize = AppText.label,
                color = cs.tertiary,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // 塔菲自有：生成头文件 / 复制全部（Exbin 无此按钮，收成小字动作，不占功能条）
            if (all.isNotEmpty()) {
                Text(
                    if (exporting) (if (zh) "生成中…" else "generating…") else (if (zh) "生成头文件" else "Header"),
                    fontSize = AppText.label,
                    color = cs.primary,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !exporting) {
                            scope.safeLaunch {
                                exporting = true
                                val r = callMcpTool(context, "taffy_so_vtable",
                                    JSONObject().put("workspaceId", ws).put("action", "export")
                                        .put("className", lastQuery).put("limit", 100))
                                exporting = false
                                generatedHeader = r?.optString("header").orEmpty()
                                if (generatedHeader.isBlank()) {
                                    generatedHeader = if (zh) "// 未生成内容（无虚表或引擎无输出）" else "// nothing generated"
                                }
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text(
                    if (zh) "复制全部" else "Copy all",
                    fontSize = AppText.label,
                    color = cs.primary,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val sb = StringBuilder()
                            all.forEach { v ->
                                sb.append(v.optString("className")).append("  @ ").append(v.optString("vtableAddr"))
                                    .append("  slots=").append(v.optInt("slotCount")).append('\n')
                                v.optJSONArray("slots")?.let { sl ->
                                    for (i in 0 until sl.length()) {
                                        val o = sl.optJSONObject(i) ?: continue
                                        sb.append("    #").append(o.optInt("index")).append(' ').append(o.optString("name"))
                                            .append("  ").append(o.optString("addr")).append('\n')
                                    }
                                }
                            }
                            copyToClipboard(context, sb.toString().trimEnd(), zh)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (lastQuery.isNotBlank()) {
            Text(
                if (zh) "搜索结果 (\"$lastQuery\") — ${shown.size} 个" else "search results (\"$lastQuery\") — ${shown.size}",
                fontSize = AppText.body,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && data == null -> AnalysisLoading()
                error.isNotBlank() -> AnalysisErrorBanner(error)
                all.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "未发现虚表" else "No vtables",
                    hint = if (zh) "该 SO 可能未使用 C++ 虚函数，或 RTTI 已被 strip / 编译时关闭（-fno-rtti）。底层为 rizin avj + 重定位启发式。"
                        else "No C++ vtables/RTTI found — the SO may be plain C, stripped, or built with -fno-rtti.",
                )
                shown.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无匹配虚表" else "No match",
                    hint = if (zh) "换个类名 / 地址，或点「显示全部虚表」" else "try another class/address, or Show all",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (generatedHeader.isNotBlank()) {
                        item {
                            ToolResultBlock(
                                if (zh) "生成的 vtable 头文件" else "Generated vtable header",
                                generatedHeader, zh = zh,
                                onCopy = { copyToClipboard(context, generatedHeader, zh) },
                            )
                        }
                    }
                    items(shown, key = { it.optString("vtableAddr").ifBlank { it.optString("className") } }) { v ->
                        val cls = v.optString("className").ifBlank { if (zh) "(未命名类)" else "(unnamed class)" }
                        val vAddr = v.optString("vtableAddr")
                        val slots = v.optJSONArray("slots") ?: JSONArray()
                        val srcLabel = vtableSourceLabel(v, zh)
                        val key = vAddr.ifBlank { cls }
                        val isOpen = key in expanded
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(cs.surfaceContainer)
                                .clickable { expanded = if (isOpen) expanded - key else expanded + key }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                cls,
                                fontSize = AppText.body,
                                fontFamily = FontFamily.Monospace,
                                color = cs.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                (if (vAddr.isBlank()) "—" else vAddr) + "  ·  " + srcLabel + "  ·  " +
                                    (if (zh) "${slots.length()} 个虚函数" else "${slots.length()} virtuals"),
                                fontSize = AppText.label,
                                color = vtableSourceColor(srcLabel, cs),
                                modifier = Modifier.padding(top = 2.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (v.optString("typeinfoAddr").isNotBlank() || v.optString("confidence").isNotBlank()) {
                                Text(
                                    listOf(
                                        if (v.optString("typeinfoAddr").isNotBlank()) "rtti " + v.optString("typeinfoAddr") else "",
                                        if (v.optString("confidence").isNotBlank()) "conf " + v.optString("confidence") else "",
                                    ).filter { it.isNotBlank() }.joinToString("  ·  "),
                                    fontSize = AppText.label,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (slots.length() > 0) {
                                Text(
                                    if (isOpen) (if (zh) "收起虚函数" else "collapse")
                                    else (if (zh) "展开 ${slots.length()} 个虚函数" else "expand ${slots.length()} virtuals"),
                                    fontSize = AppText.label,
                                    color = cs.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            if (isOpen) {
                                Spacer(Modifier.size(4.dp))
                                GroupDivider()
                                for (i in 0 until slots.length()) {
                                    val o = slots.optJSONObject(i) ?: continue
                                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "#" + o.optInt("index"),
                                            fontSize = AppText.label, fontFamily = FontFamily.Monospace, color = cs.onSurfaceVariant,
                                        )
                                        Text(
                                            o.optString("name").ifBlank { o.optString("addr") },
                                            fontSize = AppText.label, fontFamily = FontFamily.Monospace, color = cs.onSurface,
                                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            o.optString("addr"),
                                            fontSize = AppText.label, fontFamily = FontFamily.Monospace, color = cs.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (dialogOpen) {
        AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = { Text(if (zh) "搜索虚表" else "Search vtables", fontSize = AppText.title) },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = formQuery,
                        onValueChange = { formQuery = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(AppShape.sm),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                        label = { Text(if (zh) "类名 / 地址" else "class / address", fontSize = AppText.label) },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { dialogOpen = false; lastQuery = formQuery.trim(); expanded = emptySet() }) {
                    Text(if (zh) "确定" else "OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogOpen = false }) { Text(if (zh) "取消" else "Cancel") }
            },
        )
    }
}

// ───────────────────────── 2. 交叉引用（含方向） ─────────────────────────

@Composable
private fun CallGraphView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val tick = tools.reloadTick
    val cs = MaterialTheme.colorScheme
    var nodes by remember(ws, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var edges by remember(ws, tick) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var note by remember(ws, tick) { mutableStateOf("") }
    var fnSizes by remember(ws, tick) { mutableStateOf<Map<String, Long>>(emptyMap()) }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""; note = ""
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = EngineProvider.get(context)
                var raw = ""
                var g: Pair<List<JSONObject>, List<Pair<String, String>>> = emptyList<JSONObject>() to emptyList()
                // rizin 0.9.x：图命令 agC/agf 是「格式参数」型（须 `agC json`），j 后缀模式会失败。
                for (c in listOf("aa; aac; agC json", "aac; agC json", "agC json", "agc json", "agCj")) {
                    raw = rzText(eng.rzCommand(ws, "", c))
                    g = parseRizinGraph(raw)
                    if (g.first.isNotEmpty()) break
                }
                if (g.first.isEmpty()) {
                    val legacy = rzArrayText(raw)
                    if (legacy.isNotEmpty()) g = parseCallGraph(legacy)
                }
                if (g.first.isNotEmpty()) Triple(g.first, g.second, "")
                else {
                    val fns = rzArray(eng.rzCommand(ws, "", "aflj"))
                    Triple(fns, emptyList(), if (fns.isEmpty())
                        (if (zh) "rizin 未返回调用图，也无法列出函数" else "no call graph / functions")
                        else (if (zh) "未取得全局调用图，已降级为函数清单" else "no global call graph; fell back to function list"))
                }
            }.getOrNull()
        }
        loading = false
        if (res == null) { error = if (zh) "引擎未就绪或命令失败" else "engine/command failed"; return@LaunchedEffect }
        val (n, e, nt) = res
        nodes = n; edges = e; note = nt
        // 函数大小（供调用图节点卡：addr · size bytes · 调用/被调，对齐 Exbin GlobalCfgView）
        fnSizes = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val fns = rzArray(EngineProvider.get(context).rzCommand(ws, "", "aflj"))
                val m = HashMap<String, Long>()
                fns.forEach { o -> val nm = o.optString("name"); if (nm.isNotBlank()) m[nm] = o.optLong("size", -1L) }
                m
            }.getOrDefault(emptyMap())
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)


    Column(Modifier.fillMaxSize()) {
        if (note.isNotBlank()) { MonoLine(note, cs.onSurfaceVariant, AppText.label); Spacer(Modifier.size(4.dp)) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && nodes.isEmpty() -> AnalysisLoading()
                error.isNotBlank() -> AnalysisErrorBanner(error)
                nodes.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无调用图数据" else "No call graph",
                    hint = if (zh) "rizin 未返回全局调用图。可先跑一次全量分析（aaaa）。" else "rizin returned no call graph. Run full analysis first.",
                    primaryLabel = if (zh) "重新分析" else "Re-analyze", onPrimary = onRefresh,
                )
                else -> CallGraphGraphPane(
                    nodes = nodes, edges = edges, findQ = "", zh = zh, ui = tools.cfgUi,
                    fnSizes = fnSizes, ws = ws, context = context,
                    onOpenFunction = { nm, va ->
                        tools.selectedFunctionName = nm
                        tools.selectedFunctionVa = va
                        tools.decompileTarget = nm
                        tools.disasmAddr = va.ifBlank { nm }
                        tools.analysisView = "funcdetail"
                    },
                )
            }
        }
    }
}

/** axtj/axfj 的 JSON 数组解析（rzCommand 返回体里取 stdout）。 */
private fun parseRzArray(res: JSONObject?): List<JSONObject>? {
    if (res == null) return null
    val out = res.optString("stdout").ifBlank { res.optString("text") }.trim()
    if (out.isBlank()) return emptyList()
    return runCatching {
        val a = JSONArray(out)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }.getOrNull()
}

@Composable
private fun RefBlock(
    title: String,
    refs: List<JSONObject>,
    peerKey: String,
    color: Color,
    zh: Boolean,
    context: android.content.Context,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (refs.isEmpty()) MonoLine(if (zh) "（无）" else "(none)", cs.onSurfaceVariant, AppText.label)
            refs.take(300).forEach { r ->
                Column(Modifier.fillMaxWidth().clickable {
                    val p = r.optString(peerKey)
                    if (p.isNotBlank()) copyToClipboard(context, p, zh)
                }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MonoLine(r.optString(peerKey), color, AppText.label)
                        val ty = r.optString("type")
                        if (ty.isNotBlank()) TypeBadge(ty, cs.onSurfaceVariant)
                    }
                    val op = r.optString("opcode")
                    if (op.isNotBlank()) MonoLine(op, cs.onSurfaceVariant, AppText.label)
                }
            }
            if (refs.size > 300) MonoLine(if (zh) "… 仅显示前 300 条" else "… showing first 300", cs.onSurfaceVariant, AppText.label)
        }
    }
}

// ───────────────────────── 3. 地址查看器（代码 / 数据 双模式） ─────────────────────────

@Composable
private fun AddrViewerView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    var addr by rememberSaveable { mutableStateOf("") }
    var mode by remember { mutableStateOf("code") }
    var lines by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(ws) {
        if (addr.isBlank()) addr = tools.selectedFunctionVa.ifBlank { tools.disasmAddr }
    }

    fun load() {
        val a = addr.trim()
        if (a.isBlank() || ws.isBlank()) return
        scope.safeLaunch {
            loading = true; error = ""; info = ""
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    // 地址容错：用户常漏写 0x 前缀（此时 rizin 按十进制解释 → 落到未映射区 → 读取为空）。
                    val cands = if (a.startsWith("0x", true)) listOf(a) else listOf(a, "0x$a")
                    fun tryArr(cmds: List<String>): List<JSONObject>? {
                        for (cand in cands) for (c in cmds) {
                            val r = parseRzArray(eng.rzCommand(ws, "", "s $cand; $c"))
                            if (r != null && r.isNotEmpty()) return r
                        }
                        return null
                    }
                    fun tryPx(cmds: List<String>): List<JSONObject>? {
                        for (cand in cands) for (c in cmds) {
                            val bytes = parsePxBytes(eng.rzCommand(ws, "", "s $cand; $c"))
                            if (!bytes.isNullOrEmpty()) return hexRows(addrOf(cand), bytes)
                        }
                        return null
                    }
                    // rizin 的 pxj 输出的是「字节数值数组」([127,69,76,70,...])，不是对象数组，
                    // 旧代码用 parseRzArray 解析恒为空 -> 误报“地址无法解析”。改为按字节数组解析后自绘行。
                    val l = if (mode == "code") tryArr(listOf("pdj 64", "pdj"))
                            else tryPx(listOf("pxj 256", "pxj 128", "pxj"))
                    val sec = eng.rzCommand(ws, "", "iSj")
                    l to sectionOf(sec, a)
                }.getOrElse { (null as List<JSONObject>?) to "" }
            }
            loading = false
            val (l, s) = res
            if (l == null) error = if (zh) "读取失败：该地址无可读内容（请确认是 0x 开头的虚拟地址，且落在文件映射区内）" else "read failed: no bytes at this address"
            lines = l ?: emptyList()
            info = s
        }
    }

    fun readPointer() {
        val a = addr.trim()
        if (a.isBlank() || ws.isBlank()) return
        scope.safeLaunch {
            val txt = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    val cands = if (a.startsWith("0x", true)) listOf(a) else listOf(a, "0x$a")
                    var v = -1L
                    for (cand in cands) {
                        val bytes = parsePxBytes(eng.rzCommand(ws, "", "s $cand; pxj 8"))
                        if (!bytes.isNullOrEmpty()) {
                            var acc = 0L
                            for (i in 0 until minOf(bytes.size, 8)) acc = acc or ((bytes[i].toLong() and 0xffL) shl (8 * i))
                            v = acc
                            break
                        }
                    }
                    if (v <= 0L) "" else {
                        val hv = "0x" + java.lang.Long.toHexString(v)
                        val sec = sectionOf(eng.rzCommand(ws, "", "iSj"), hv)
                        // 指针 → 符号映射：在符号表里找覆盖该地址的符号（精确 vaddr 或 [vaddr, vaddr+size)）
                        val sym = runCatching {
                            val txt = eng.rzCommand(ws, "", "isj").let { it.optString("stdout").ifBlank { it.optString("text") } }
                            val arr = JSONArray(txt)
                            var hit = ""
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                val vaS = o.optString("vaddr")
                                val va = if (vaS.isBlank()) -1L else addrOf(vaS)
                                val sz = o.optLong("size", 0L)
                                if (va == v || (sz > 0L && v >= va && v < va + sz)) { hit = o.optString("name"); break }
                            }
                            hit
                        }.getOrDefault("")
                        val tail = listOf(sym, sec).filter { it.isNotBlank() }.joinToString(" · ")
                        if (zh) "指针 → $hv" + (if (tail.isNotBlank()) "（$tail）" else "")
                        else "ptr → $hv" + (if (tail.isNotBlank()) " ($tail)" else "")
                    }
                }.getOrDefault("")
            }
            info = txt.ifBlank { if (zh) "该地址未读到有效指针" else "no valid pointer" }
        }
    }

    fun step(d: Int) {
        val cur = addrOf(addr.trim())
        val page = if (mode == "code") 0x200L else 0x100L
        val nx = cur + d * page
        if (nx >= 0) { addr = "0x" + java.lang.Long.toHexString(nx); load() }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        // 地址输入（对齐 Explorer So AddressViewer 的 [←|地址输入|前往|→] 条）
        OutlinedTextField(
            value = addr,
            onValueChange = { addr = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.body),
            leadingIcon = { Icon(Icons.Filled.MyLocation, null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
            placeholder = {
                Text(
                    if (zh) "输入虚拟地址，如 0x1234" else "enter VA, e.g. 0x1234",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.body),
                    color = cs.onSurfaceVariant,
                )
            },
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "前往" else "Go", icon = Icons.AutoMirrored.Filled.ArrowForward, enabled = addr.isNotBlank()) { load() }
            SmallAction("←") { step(-1) }
            SmallAction("→") { step(1) }
            SmallAction(if (zh) "代码模式" else "Code", active = mode == "code") { mode = "code"; load() }
            SmallAction(if (zh) "数据模式" else "Data", active = mode == "data") { mode = "data"; load() }
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionVa.isNotBlank()) { addr = tools.selectedFunctionVa; load() }
            SmallAction(if (zh) "指针解读" else "Pointer", enabled = addr.isNotBlank()) { readPointer() }
            SmallAction(if (zh) "复制" else "Copy", icon = Icons.Filled.ContentCopy, enabled = lines.isNotEmpty()) {
                val sb = StringBuilder()
                lines.forEach { o -> sb.append(if (mode == "code") "${o.optString("offset")}  ${o.optString("bytes")}  ${o.optString("disasm")}" else "${o.optString("offset")}  ${o.optString("bytes")}  ${o.optString("ascii")}").append('\n') }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        if (info.isNotBlank()) {
            Spacer(Modifier.size(6.dp))
            MonoLine(info, cs.primary, AppText.label)
        }
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> AnalysisLoading()
                error.isNotBlank() -> AnalysisErrorBanner(error)
                lines.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "地址查看器" else "Address viewer",
                    hint = if (zh) "输入虚拟地址，用「代码模式」看反汇编、用「数据模式」看 hex+ASCII；上方显示所在节区与地址范围。"
                        else "Enter a VA: Code mode disassembles, Data mode shows hex+ASCII; the section is shown above.",
                    primaryLabel = if (zh) "取当前函数" else "Current fn", onPrimary = { addr = tools.selectedFunctionVa; load() },
                )
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lines.forEach { o ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            MonoLine(o.optString("offset"), cs.primary, AppText.label)
                            if (mode == "code") {
                                MonoLine(o.optString("bytes"), cs.onSurfaceVariant, AppText.label)
                                Text(o.optString("disasm"), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    fontSize = AppText.body, color = cs.onSurface, modifier = Modifier.weight(1f), lineHeight = 16.sp)
                            } else {
                                Text(o.optString("bytes"), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    fontSize = AppText.body, color = cs.onSurface, modifier = Modifier.weight(1f), lineHeight = 16.sp)
                                MonoLine(o.optString("ascii"), cs.onSurfaceVariant, AppText.body)
                            }
                        }
                    }
                }
            }
        }
        // 底部地址栏（对齐 Explorer So 地址查看器：← 地址 前往 →）
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction("←") { step(-1) }
            OutlinedTextField(
                value = addr, onValueChange = { addr = it }, singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                placeholder = { Text(if (zh) "前往地址（0x… 虚地址）" else "go to address", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
            )
            SmallAction(if (zh) "前往" else "Go", icon = Icons.AutoMirrored.Filled.ArrowForward, loading = loading, enabled = addr.isNotBlank()) { load() }
            SmallAction("→") { step(1) }
        }
    }
}

/** 从 iSj 输出里找出包含给定地址的节区，返回 "addr 节区(范围)"。 */
private fun sectionOf(res: JSONObject?, addr: String): String {
    if (res == null) return ""
    val out = res.optString("stdout").ifBlank { res.optString("text") }.trim()
    if (out.isBlank()) return ""
    val want = parseHex64(addr) ?: return ""
    val arr = runCatching { JSONArray(out) }.getOrNull() ?: return ""
    for (i in 0 until arr.length()) {
        val s = arr.optJSONObject(i) ?: continue
        val vaddr = s.opt("vaddr")?.let { hexOrLong(it) } ?: continue
        val vsize = s.opt("vsize")?.let { hexOrLong(it) } ?: 0L
        if (want >= vaddr && want < vaddr + vsize) {
            val name = s.optString("name")
            val range = "0x" + java.lang.Long.toHexString(vaddr) + "–0x" + java.lang.Long.toHexString(vaddr + vsize)
            return "$name  $range"
        }
    }
    return ""
}

/** rizin `pxj` 输出字节数值数组（[127,69,76,70]）；归一化为字节序列，失败返回 null。 */
private fun parsePxBytes(res: JSONObject?): List<Int>? {
    if (res == null) return null
    val out = res.optString("stdout").ifBlank { res.optString("text") }.trim()
    if (out.isBlank()) return null
    val arr = runCatching { JSONArray(out) }.getOrNull() ?: return null
    if (arr.length() == 0) return null
    val bytes = ArrayList<Int>(arr.length())
    for (i in 0 until arr.length()) {
        val v = arr.optInt(i, -1)
        if (v < 0) return null
        bytes.add(v and 0xff)
    }
    return bytes
}

/** 字节序列 -> 16 字节/行 hexdump 行（offset / bytes / ascii）。 */
private fun hexRows(base: Long, bytes: List<Int>): List<JSONObject> {
    val rows = ArrayList<JSONObject>()
    var i = 0
    while (i < bytes.size) {
        val n = minOf(16, bytes.size - i)
        val hex = StringBuilder()
        val ascii = StringBuilder()
        for (j in 0 until n) {
            val b = bytes[i + j]
            hex.append("%02x".format(b))
            if (j < n - 1) hex.append(' ')
            ascii.append(if (b in 32..126) b.toChar() else '.')
        }
        rows.add(
            JSONObject()
                .put("offset", "0x" + java.lang.Long.toHexString(base + i))
                .put("bytes", hex.toString())
                .put("ascii", ascii.toString()),
        )
        i += 16
    }
    return rows
}

/** 按 rizin 的数值解释把输入解析为地址（0x 前缀=十六进制，否则十进制，回退十六进制）。 */
private fun addrOf(s: String): Long {
    val t = s.trim()
    if (t.startsWith("0x", true)) return parseHex64(t) ?: 0L
    return t.toLongOrNull() ?: (parseHex64(t) ?: 0L)
}

private fun parseHex64(s: String): Long? {
    val t = s.trim().removePrefix("0x").removePrefix("0X")
    return runCatching { java.lang.Long.parseLong(t, 16) }.getOrNull()
}

private fun hexOrLong(v: Any?): Long? = when (v) {
    is Number -> v.toLong()
    is String -> parseHex64(v)
    else -> null
}

// ───────────────────────── 4. 函数签名还原 ─────────────────────────

@Composable
private fun FuncSigView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    var locator by rememberSaveable { mutableStateOf("") }
    var count by remember { mutableStateOf("12") }
    var sigs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var ran by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(ws) {
        if (locator.isBlank()) locator = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    }

    fun go() {
        if (ws.isBlank()) return
        scope.safeLaunch {
            loading = true; error = ""; ran = true
            val r = callMcpTool(context, "taffy_so_func_sig",
                JSONObject().put("workspaceId", ws).put("locator", locator.trim())
                    .put("count", count.toIntOrNull()?.coerceIn(1, 50) ?: 12))
            loading = false
            if (r == null) { error = if (zh) "引擎未就绪" else "engine not ready" }
            else if (!r.optBoolean("ok", true)) error = r.optString("error").ifBlank { r.optString("note") }
            else {
                val a = r.optJSONArray("signatures") ?: JSONArray()
                sigs = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                if (sigs.isEmpty()) error = r.optString("note").ifBlank { if (zh) "未还原出签名" else "no signatures" }
            }
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "还原" else "Recover", loading = loading, onClick = { go() })
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionVa.isNotBlank() || tools.selectedFunctionName.isNotBlank()) {
                locator = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
            }
            SmallAction(if (zh) "复制全部" else "Copy all", icon = Icons.Filled.ContentCopy, enabled = sigs.isNotEmpty()) {
                val sb = StringBuilder()
                sigs.forEach { s -> sb.append(sigLine(s, zh)).append('\n') }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        Spacer(Modifier.size(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = locator, onValueChange = { locator = it }, singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "函数（留空=批量）" else "fn (blank=batch)", fontSize = AppText.label) },
            )
            OutlinedTextField(
                value = count, onValueChange = { count = it }, singleLine = true,
                modifier = Modifier.width(84.dp).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "个数" else "count", fontSize = AppText.label) },
            )
        }
        Spacer(Modifier.size(8.dp))
        when {
            loading -> AnalysisLoading()
            error.isNotBlank() && sigs.isEmpty() -> AnalysisErrorBanner(error)
            sigs.isEmpty() -> AnalysisEmptyState(
                title = if (zh) "函数签名还原" else "Signature recovery",
                hint = if (zh) "优先走 Exbin FunctionSignatureAnalyzer（JNI 特判 + 寄存器 read-before-write 反汇编，输出返回类型/参数类型/参数寄存器/局部变量/置信度），不可用时降级为 rizin afvj 启发式。留空函数名可批量还原前 N 个函数。"
                    else "Uses Exbin FunctionSignatureAnalyzer first (JNI special-casing + register read-before-write disassembly, reporting return type / param types / param registers / locals / confidence), falling back to rizin afvj heuristics. Leave the name blank to batch the first N functions.",
                primaryLabel = if (zh) "批量还原" else "Batch", onPrimary = { locator = ""; go() },
            )
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sigs.forEach { s -> SigCard(s, zh, context, cs) }
            }
        }
    }
}

/** returnType 是否是真实类型（非 unknown/? 占位）。 */
private fun retIsReal(rt: String): Boolean =
    rt.isNotBlank() && !rt.equals("unknown", true) && rt != "?" && rt != "void"

private fun sigLine(s: JSONObject, zh: Boolean): String {
    val sig = s.optString("signature")
    if (sig.isNotBlank()) return sig
    val args = s.optJSONArray("args") ?: JSONArray()
    val params = (0 until args.length()).joinToString(", ") { i ->
        val a = args.optJSONObject(i) ?: return@joinToString ""
        (a.optString("type").ifBlank { "?" }) + " " + (a.optString("name").ifBlank { a.optString("reg") })
    }
    return "${s.optString("addr")}  ${s.optString("returnType", "unknown")} ${s.optString("function")}($params)   [${s.optString("confidence")}]"
}

@Composable
private fun SigCard(s: JSONObject, zh: Boolean, context: android.content.Context, cs: androidx.compose.material3.ColorScheme) {
    val args = s.optJSONArray("args") ?: JSONArray()
    val locals = s.optJSONArray("locals") ?: JSONArray()
    val conf = s.optString("confidence")
    val confColor = when (conf) { "medium" -> cs.primary; "low" -> cs.onSurfaceVariant; else -> cs.outline }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surfaceContainerHigh)
            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(s.optString("function"), style = MaterialTheme.typography.bodySmall, fontSize = AppText.bodyStrong,
                fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoLine(s.optString("addr"), cs.primary, AppText.label)
            TypeBadge(conf.ifBlank { "?" }, confColor)
        }
        MonoLine(sigLine(s, zh), cs.onSurface, AppText.label)
        if (args.length() > 0) {
            GroupDivider()
            Text(if (zh) "参数" else "args", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
            for (i in 0 until args.length()) {
                val a = args.optJSONObject(i) ?: continue
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonoLine("#${i + 1}", cs.onSurfaceVariant, AppText.label)
                    MonoLine(a.optString("reg"), cs.primary, AppText.label)
                    MonoLine(a.optString("type"), cs.onSurfaceVariant, AppText.label)
                    Text(a.optString("name").ifBlank { a.optString("reg") }, style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.label, color = cs.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (locals.length() > 0) {
            GroupDivider()
            Text(if (zh) "局部变量" else "locals", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
            for (i in 0 until locals.length()) {
                val lv = locals.optJSONObject(i) ?: continue
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MonoLine("sp" + (if (lv.optInt("spOffset") < 0) "" else "+") + lv.optInt("spOffset"), cs.primary, AppText.label)
                    MonoLine("\u00d7" + lv.optInt("accessCount"), cs.onSurfaceVariant, AppText.label)
                    MonoLine(lv.optInt("size").toString() + "B", cs.onSurfaceVariant, AppText.label)
                    Text("", modifier = Modifier.weight(1f))
                }
            }
        }
        val minA = s.optInt("minArgs", -1)
        val maxA = s.optInt("maxArgs", -1)
        val engineTag = s.optString("engine")
        if (minA >= 0 && maxA >= 0) {
            MonoLine(
                (if (zh) "参数区间 " else "args ") + "[$minA, $maxA]" + (if (engineTag.isNotBlank()) "  \u00b7  " + engineTag else ""),
                cs.onSurfaceVariant,
                AppText.label,
            )
        }
        val notes = s.optString("notes")
        if (notes.isNotBlank()) {
            MonoLine(notes.replace('\n', ' '), cs.onSurfaceVariant.copy(alpha = 0.8f), AppText.label)
        }
        val note = s.optString("typeConfidenceNote")
        if (note.isNotBlank()) MonoLine(note, cs.onSurfaceVariant.copy(alpha = 0.8f), AppText.label)
    }
}

// ───────────────────────── 5. JNI RegisterNatives 还原 ─────────────────────────

@Composable
private fun JniRegView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val tick = tools.reloadTick
    var data by remember(ws, tick) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""
        val r = callMcpTool(context, "taffy_so_jni_reg", JSONObject().put("workspaceId", ws).put("limit", 800))
        loading = false
        data = r
        if (r == null) error = if (zh) "引擎未就绪" else "engine not ready"
        else if (!r.optBoolean("ok", true)) error = r.optString("error").ifBlank { r.optString("note") }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    val pairs = remember(data) {
        val a = data?.optJSONArray("pairs") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    val shown = remember(pairs, query) {
        if (query.isBlank()) pairs else pairs.filter {
            it.optString("javaName").contains(query, true) || it.optString("signature").contains(query, true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, loading = loading, onClick = onRefresh)
            SmallAction(if (zh) "复制全部" else "Copy all", icon = Icons.Filled.ContentCopy, enabled = pairs.isNotEmpty()) {
                val sb = StringBuilder()
                pairs.forEach { p -> sb.append(p.optString("javaName")).append(' ').append(p.optString("signature")).append("  @").append(p.optString("sigAddr")).append('\n') }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
            if (data != null) {
                val onLoad = data!!.optBoolean("hasJniOnLoad", false)
                val reg = data!!.optBoolean("hasRegisterNatives", false)
                TypeBadge(if (onLoad) "JNI_OnLoad ✓" else "JNI_OnLoad ✗", if (onLoad) cs.primary else cs.outline)
                TypeBadge(if (reg) "RegisterNatives ✓" else "RegisterNatives ✗", if (reg) cs.primary else cs.outline)
            }
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant) },
            placeholder = { Text(if (zh) "搜索 JNI 方法（按名称 / 签名）" else "search JNI methods (name / sig)", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
        )
        Spacer(Modifier.size(8.dp))
        when {
            loading && data == null -> AnalysisLoading()
            error.isNotBlank() -> AnalysisErrorBanner(error)
            pairs.isEmpty() -> AnalysisEmptyState(
                title = if (zh) "未发现 JNI 方法表" else "No JNI table",
                hint = if (zh) "未在字符串中扫到 JNI 方法描述符（形如 (Landroid/…;)V）。可能是静态注册（Java_xxx 符号）或已加密。"
                    else "No JNI descriptors found in strings — may be statically registered or encrypted.",
            )
            else -> Column(Modifier.fillMaxSize()) {
                MonoLine(if (zh) "${shown.size} / ${pairs.size} 条配对" else "${shown.size} / ${pairs.size} pairs", cs.onSurfaceVariant, AppText.label)
                Spacer(Modifier.size(6.dp))
                AnalysisCardList(
                    rows = remember(shown) {
                        shown.take(600).map { p ->
                            AnalysisRow(
                                key = p.optString("javaName") + "|" + p.optString("sigAddr"),
                                title = p.optString("javaName").ifBlank { "(未命名)" },
                                meta = p.optString("signature"),
                                va = p.optString("sigAddr"),
                                text = p.optString("javaName") + " " + p.optString("signature"),
                            )
                        }
                    },
                    icon = Icons.Filled.DataObject,
                    onPick = { row -> copyToClipboard(context, row.text, zh) },
                )
            }
        }
    }
}

// ───────────────────────── 6. 加固 / 反调试 报告 ─────────────────────────

@Composable
private fun HardeningView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val tick = tools.reloadTick
    val cs = MaterialTheme.colorScheme
    var findings by remember(ws, tick) { mutableStateOf<List<HardFinding>>(emptyList()) }
    var entropy by remember(ws, tick) { mutableStateOf(-1.0) }
    var textCount by remember(ws, tick) { mutableStateOf(0) }
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var ran by remember(ws, tick) { mutableStateOf(false) }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""; ran = true
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = EngineProvider.get(context)
                // 1) 字符串清单（quiet，逐行；限流避免大 SO 内存爆）
                val strRes = eng.rzCommand(ws, "", "izq")
                val txt = strRes.optString("stdout").ifBlank { strRes.optString("text") }
                val strs = txt.split('\n').map { it.trim() }.filter { it.length in 3..300 }.take(50000)
                // 2) .text 头部 4KB 熵
                val hexRes = eng.rzCommand(ws, "", "p8 4096 @ .text")
                val hx = hexRes.optString("stdout").ifBlank { hexRes.optString("text") }.trim()
                val bytes = runCatching {
                    val t = hx.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                    ByteArray(t.length / 2) { i -> t.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                }.getOrNull() ?: ByteArray(0)
                Triple(strs, shannonEntropy(bytes), bytes.size)
            }.getOrNull()
        }
        loading = false
        if (res == null) { error = if (zh) "扫描失败（工作区或引擎异常）" else "scan failed" ; return@LaunchedEffect }
        val (strs, ent, n) = res
        textCount = strs.size
        entropy = if (n > 0) ent else -1.0
        findings = hardMatch(strs)
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "重新扫描" else "Rescan", loading = loading, onClick = onRefresh)
            SmallAction(if (zh) "复制报告" else "Copy report", enabled = ran) {
                copyToClipboard(context, hardReport(findings, entropy, textCount, zh), zh)
            }
            if (entropy >= 0) {
                val hi = entropy >= 7.0
                TypeBadge(".text 熵 %.2f".format(entropy), if (hi) cs.error else cs.primary)
            }
        }
        Spacer(Modifier.size(8.dp))
        when {
            loading -> AnalysisLoading()
            error.isNotBlank() -> AnalysisErrorBanner(error)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val packed = findings.any { it.severity == "high" } || entropy >= 7.0
                val vendor = findings.firstOrNull { it.category == "加固壳" }?.title
                KeyValueCard(zh, listOf(
                    (if (zh) "结论" else "verdict") to hardVerdict(findings, entropy, zh),
                    (if (zh) "结构完整性" else "integrity") to "${hardIntegrity(findings, entropy)}/100",
                    (if (zh) "字符串数" else "strings") to "$textCount",
                    (if (zh) "命中项" else "findings") to "${findings.size}",
                    (if (zh) "需内存 Dump" else "needs dump") to (if (packed) (if (zh) "是" else "yes") else (if (zh) "否" else "no")),
                    ("\u200b.text 熵") to if (entropy < 0) "—" else "%.3f / 8.0".format(entropy),
                ) + (if (vendor != null) listOf((if (zh) "命中厂商" else "vendor") to vendor) else emptyList()))
                StructuralEvidenceSection(ws, zh, context)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(AppShape.md))
                        .background(cs.surfaceContainerHigh)
                        .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(if (zh) "推荐处理流程" else "Recommended steps", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
                    hardSteps(packed, zh).forEach { MonoLine(it, cs.onSurface, AppText.label) }
                }
                if (entropy >= 7.0) {
                    AnalysisErrorBanner(if (zh) "代码段熵值异常偏高（%.2f，接近 8.0），高度疑似加密或压缩——磁盘静态数据可能不是真实指令，通常需要内存 Dump。" else "Very high .text entropy — likely encrypted/compressed; memory dump may be required.")
                }
                if (findings.isEmpty()) {
                    AnalysisEmptyState(
                        title = if (zh) "未检出常见加固特征" else "No hardening found",
                        hint = if (zh) "未命中已知壳厂商 / 反调试 / 混淆标记。若确为加固目标，可结合 taffy_apk_shell_check（APK 级）与动态分析确认。"
                            else "No known packer/anti-debug/obfuscation fingerprints. Cross-check with taffy_apk_shell_check for APKs.",
                    )
                } else {
                    val byCat = findings.groupBy { it.category }
                    byCat.forEach { (cat, list) ->
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("$cat · ${list.size}", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
                            list.forEach { f ->
                                val col = when (f.severity) { "high" -> cs.error; "medium" -> cs.tertiary; else -> cs.onSurfaceVariant }
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(AppShape.md))
                                        .background(cs.surfaceContainerHigh)
                                        .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(f.title, style = MaterialTheme.typography.bodySmall, fontSize = AppText.bodyStrong, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
                                        TypeBadge(f.severity, col)
                                    }
                                    MonoLine(f.detail, cs.onSurfaceVariant, AppText.label)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun hardReport(findings: List<HardFinding>, entropy: Double, strings: Int, zh: Boolean): String {
    val sb = StringBuilder()
    sb.append("=== ${if (zh) "加固 / 混淆分析报告" else "Hardening report"} ===\n")
    sb.append("${if (zh) "字符串数" else "strings"}: $strings\n")
    sb.append(".text entropy: ").append(if (entropy < 0) "n/a" else "%.3f".format(entropy)).append("\n")
    sb.append("${if (zh) "命中" else "findings"}: ${findings.size}\n\n")
    findings.forEach { sb.append("- [").append(it.severity).append("] ").append(it.category).append(" / ").append(it.title).append('\n').append("    ").append(it.detail).append('\n') }
    if (findings.isEmpty()) sb.append(if (zh) "（未检出常见特征）\n" else "(none)\n")
    return sb.toString()
}

// ═══════════════════════════════════════════════════════════════════════════
//  全局调用图 + 导出中心
//  对齐 Exbin §2.3 GlobalCfgView（全局调用图）与 §5.3 导出能力。
// ═══════════════════════════════════════════════════════════════════════════

/** rzCommand 的 stdout/text 取正文。 */
private fun rzText(res: JSONObject?): String =
    if (res == null) "" else res.optString("stdout").ifBlank { res.optString("text") }.trim()

/** 取 JSON 数组（来自 rzCommand 文本）。 */
private fun rzArray(res: JSONObject?): List<JSONObject> = rzArrayText(rzText(res))

/** 把已取到的文本按 JSON 数组解析为对象列表（非数组返回空）。 */
private fun rzArrayText(t: String): List<JSONObject> {
    if (t.isBlank()) return emptyList()
    val a = runCatching { JSONArray(t) }.getOrNull() ?: return emptyList()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}

/**
 * 解析 rizin 0.9.x `agCj` 的全局调用图 JSON（**对象**，不是数组）：
 *   {"nodes":[{"id":0,"title":"main","offset":...,"out_nodes":[1,2]}]}
 * 节点名在 "title"（没有 "name"），出边 "out_nodes" 存的是**节点 id**。
 * 旧实现按「数组 + name/imports」解析，导致全局调用图恒为空 → 被降级成函数清单（表现为“不可用”）。
 */
private fun parseRizinGraph(text: String): Pair<List<JSONObject>, List<Pair<String, String>>> {
    if (text.isBlank()) return emptyList<JSONObject>() to emptyList()
    val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList<JSONObject>() to emptyList()
    val arr = root.optJSONArray("nodes") ?: return emptyList<JSONObject>() to emptyList()
    val idToName = HashMap<String, String>()
    val nodes = ArrayList<JSONObject>(arr.length())
    for (i in 0 until arr.length()) {
        val n = arr.optJSONObject(i) ?: continue
        val id = n.opt("id")?.toString() ?: i.toString()
        val title = n.optString("title").ifBlank { n.optString("name") }
        val off = n.opt("offset")
        val name = title.ifBlank { hexAddr(off) }.ifBlank { "node$id" }
        idToName[id] = name
        nodes.add(JSONObject().put("id", id).put("name", name).apply { if (off != null) put("offset", off) })
    }
    val edges = ArrayList<Pair<String, String>>()
    for (i in 0 until arr.length()) {
        val n = arr.optJSONObject(i) ?: continue
        val from = idToName[n.opt("id")?.toString() ?: i.toString()] ?: continue
        val outs = n.optJSONArray("out_nodes") ?: continue
        for (k in 0 until outs.length()) {
            val to = idToName[outs.opt(k)?.toString() ?: continue] ?: continue
            edges.add(from to to)
        }
    }
    return nodes to edges
}

/** 数字（hex 字符串或 int）→ Long。 */
private fun numOf(v: Any?): Long = when (v) {
    is Number -> v.toLong()
    is String -> runCatching {
        if (v.startsWith("0x", true)) v.substring(2).toLong(16) else v.toLong()
    }.getOrNull() ?: 0L
    else -> 0L
}

private fun hexAddr(v: Any?): String {
    val n = numOf(v)
    return if (n <= 0) "" else "0x" + java.lang.Long.toHexString(n)
}

// ───────────────────────── 全局调用图 ─────────────────────────

/**
 * 全局交叉引用页（完全对齐 Explorer So GlobalXRefFragment）：
 * 四页签（入口概览 / 根下钻 / SCC 鸟瞰 / 导出）+ 搜索行（重置）+ 一行状态文案 +
 * 单一内容区（入口概览/搜索 = 根列表，根下钻/SCC = 分层画布 XRefDagView）。
 */
@Composable
private fun GlobalXRefView(
    tools: ToolPagesState,
    zh: Boolean,
    context: android.content.Context,
    onRefresh: () -> Unit,
) {
    val ws = tools.sharedWorkspaceId
    val tick = tools.reloadTick
    val cs = MaterialTheme.colorScheme
    val dens = LocalDensity.current
    val df = dens.density
    var nodes by remember(ws, tick) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var edges by remember(ws, tick) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember(ws, tick) { mutableStateOf(false) }
    var error by remember(ws, tick) { mutableStateOf("") }
    var note by remember(ws, tick) { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var xTab by remember { mutableStateOf("overview") }
    var drillRoot by remember { mutableStateOf("") }
    var exportSheet by remember { mutableStateOf(false) }
    var sccMembers by remember { mutableStateOf<List<String>?>(null) }
    var savedMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var deepLoading by remember(ws, tick) { mutableStateOf(false) }

    LaunchedEffect(ws, tick) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""; note = ""
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = EngineProvider.get(context)
                var raw = ""
                var g: Pair<List<JSONObject>, List<Pair<String, String>>> = emptyList<JSONObject>() to emptyList()
                // rizin 0.9.x：图命令 agC/agf 是「格式参数」型（须 `agC json` / `agC j`），
                // 不是 j 后缀模式型 —— `agCj` 会被当非法格式而失败（全局调用图恒空→降级函数清单）。
                // rzCommand 已预跑全量分析，故直接 agC json；再退回 aac 前置 / 小写 agc / 旧写法。
                for (c in listOf("aa; aac; agC json", "aac; agC json", "agC json", "agc json", "agCj")) {
                    raw = rzText(eng.rzCommand(ws, "", c))
                    g = parseRizinGraph(raw)
                    if (g.first.isNotEmpty()) break
                }
                if (g.first.isEmpty()) {
                    val legacy = rzArrayText(raw)
                    if (legacy.isNotEmpty()) g = parseCallGraph(legacy)
                }
                if (g.first.isNotEmpty()) Triple(g.first, g.second, "")
                else {
                    val fns = rzArray(eng.rzCommand(ws, "", "aflj"))
                    Triple(fns, emptyList(), if (fns.isEmpty())
                        (if (zh) "rizin 未返回调用图，也无法列出函数" else "no call graph / functions")
                    else (if (zh) "未取得全局调用图，已降级为函数清单" else "no global call graph; fell back to function list"))
                }
            }.getOrNull()
        }
        loading = false
        if (res == null) { error = if (zh) "引擎未就绪或命令失败" else "engine/command failed"; return@LaunchedEffect }
        // parseRizinGraph 已同时产出 nodes 与 edges；不能再用「已剥离 out_nodes 的 nodes」重新解析
        // （那样 edges 恒为空 → 根下钻无出边、SCC 鸟瞰无连线）。
        val (n, e, nt) = res
        nodes = n; edges = e; note = nt
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    val names = remember(nodes) {
        nodes.map { it.optString("name").ifBlank { hexAddr(it.opt("offset") ?: it.opt("id")) } }
            .filter { it.isNotBlank() }
    }
    val addrOf = remember(nodes) {
        val m = HashMap<String, String>()
        nodes.forEach { o ->
            val nm = o.optString("name").ifBlank { hexAddr(o.opt("offset") ?: o.opt("id")) }
            if (nm.isNotBlank()) m[nm] = hexAddr(o.opt("offset") ?: o.opt("id"))
        }
        m
    }
    val outCnt = remember(edges) { edges.groupingBy { it.first }.eachCount() }
    val inCnt = remember(edges) { edges.groupingBy { it.second }.eachCount() }
    // 入口候选（对齐 Explorer So computeRoots：入口点 → JNI_OnLoad → 入度 0）
    val roots = remember(names, edges) { xrefRoots(names, edges) }
    val effRoot = drillRoot.ifBlank { roots.firstOrNull().orEmpty() }
    val drillDag = remember(names, edges, effRoot, cs.primary, df) {
        if (effRoot.isBlank()) null
        // 默认展开**全部可达节点**（以前固定 depth=5，调用链一深就只剩一大个根节点，
        // 用户看到「根下钻只有一个节点」）。仍受 cap=1500 与 omitted 计数保护。
        else buildDrillDag(names, edges, effRoot, Int.MAX_VALUE, 1500, 12, cs.primary, df, 240f * df)
    }
    // 完整分析：对「全部函数 + 全部调用边」做一次 Tarjan，DAG 与统计共用同一份结果
    val sccs = remember(names, edges) { if (names.isEmpty()) emptyList() else tarjanScc(names, edges) }
    val sccStats = remember(sccs) {
        Triple(sccs.size, sccs.count { it.size > 1 }, sccs.maxOfOrNull { it.size } ?: 0)
    }
    // SCC 鸟瞰模式切换（「完整数据 / 仅循环」）——对齐用户要求，Exbin 状态行口径为「完整数据」
    var sccOnlyCycles by remember { mutableStateOf(false) }
    val sccsShown = remember(sccs, sccOnlyCycles) { if (sccOnlyCycles) sccs.filter { it.size > 1 } else sccs }
    val sccDag = remember(sccsShown, edges, cs.tertiary, cs.primary, df) {
        buildSccDag(sccsShown, edges, cs.tertiary, cs.primary, df, 240f * df)
    }
    val hits = remember(nodes, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else nodes.mapNotNull { o ->
            val nm = o.optString("name").ifBlank { hexAddr(o.opt("offset") ?: o.opt("id")) }
            val hex = hexAddr(o.opt("offset") ?: o.opt("id")).lowercase()
            if (nm.lowercase().contains(q) || hex.contains(q)) nm else null
        }.take(200)
    }
    val listRows: List<String> = if (query.isBlank()) roots else hits
    val showList = query.isNotBlank() || xTab == "overview"
    val omitted = drillDag?.omitted ?: 0
    // 调用关系为空（函数却有多个）说明分析没跑到调用关系 —— 明确提示并指向「完整分析」
    val partialHint = if (edges.isEmpty() && names.size > 1)
        (if (zh) " · 调用关系为空，点「完整分析」重跑 aaaa" else " · no call edges; tap Full analysis (aaaa)")
    else ""
    val status = when {
        xTab == "scc" ->
            (if (zh) "全局交叉引用 · 完整数据 ${edges.size} 条 · 全部函数 ${names.size} · SCC ${sccStats.first} 个（非平凡环 ${sccStats.second} 个 · 最大 ${sccStats.third} 个函数）· 枢纽高亮（入度 Top5）"
            else "Global xref · ${edges.size} edges · ${names.size} fns · ${sccStats.first} SCCs (${sccStats.second} nontrivial, max ${sccStats.third}) · hubs (in-degree Top5)") + partialHint
        xTab == "drill" ->
            (if (zh) "全局交叉引用 · 完整数据 ${edges.size} 条 · 当前显示 ${drillDag?.nodes?.size ?: 0} 节点 · 根下钻 $effRoot"
            else "Global xref · ${edges.size} edges · ${drillDag?.nodes?.size ?: 0} nodes · drill $effRoot") +
                (if (omitted > 0) (if (zh) " · 省略 $omitted 条" else " · omitted $omitted") else "")
        else ->
            (if (zh) "全局交叉引用 · 完整数据 ${edges.size} 条 · 入口 ${roots.size} 个 · 全部函数 ${names.size}"
            else "Global xref · ${edges.size} edges · ${roots.size} entries · ${names.size} fns") + partialHint
    }

    /**
     * 完整分析。
     *
     * 分两段：native 侧每次 rzCommand 都会新建 RzCore 并跑一遍全量分析，
     * 所以直接发 `aaaa` 等于在同一份结果上再算一遍 —— 大 SO 上要几分钟，界面像卡死。
     * 第一次只清缓存重取（秒级）；仍为空时再点一次才真的跑 `aaaa`。
     */
    var deepTried by remember { mutableStateOf(false) }
    fun runFullAnalysis() {
        if (ws.isBlank() || deepLoading) return
        if (!deepTried) {
            deepTried = true
            tools.clearViewCaches()
            tools.reloadTick = tools.reloadTick + 1
            savedMsg = if (zh) "已重新读取调用关系；若仍为空，再点一次做深度分析（较慢）"
            else "reloaded call relations; tap again for deep analysis (slow)"
            return
        }
        scope.safeLaunch {
            deepLoading = true
            savedMsg = if (zh) "深度分析中（aaaa，大 SO 可能需要几分钟）…" else "deep analysis (aaaa, may take minutes)…"
            withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val eng = EngineProvider.get(context)
                    rzText(eng.rzCommand(ws, "", "aaaa"))
                }
            }
            deepLoading = false
            savedMsg = if (zh) "完整分析完成，正在重建调用图" else "full analysis done, rebuilding graph"
            tools.clearViewCaches()
            tools.reloadTick = tools.reloadTick + 1
        }
    }

    /** 打开函数详情（对齐 Exbin openFuncDetail）；import 类节点只复制名字。 */
    fun openDetail(name: String) {
        if (name.isBlank()) return
        if (name.startsWith("sym.imp.") || name.startsWith("imp.")) {
            copyToClipboard(context, name, zh)
            return
        }
        tools.selectedFunctionName = name
        tools.selectedFunctionVa = ""
        tools.decompileTarget = name
        tools.disasmAddr = name
        tools.analysisView = "funcdetail"
    }

    Column(Modifier.fillMaxSize()) {
        // ── 页签（对齐 Explorer So GlobalXRefFragment 的 TabLayout scrollable）──
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "overview" to (if (zh) "入口概览" else "Overview"),
                "drill" to (if (zh) "根下钻" else "Root drill"),
                "scc" to (if (zh) "SCC 鸟瞰" else "SCC"),
            ).forEach { (k, l) ->
                TabChip(l, selected = xTab == k && query.isBlank()) { xTab = k; query = "" }
            }
            TabChip(
                if (deepLoading) (if (zh) "分析中…" else "analyzing…")
                else (if (zh) "完整分析" else "Full analysis"),
                selected = false,
            ) { runFullAnalysis() }
            TabChip(if (zh) "导出" else "Export", selected = false) { exportSheet = true }
        }
        // ── 搜索行（EditText + 重置，对齐 Exbin searchRow padding 8/4/8/4）──
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = RoundedCornerShape(AppShape.sm),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = cs.surfaceContainer,
                    focusedContainerColor = cs.surfaceContainer,
                ),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
                placeholder = {
                    Text(
                        if (zh) "搜索函数名 / 地址…" else "search fn / addr",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.bodyStrong,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Text(
                if (zh) "重置" else "Reset",
                style = MaterialTheme.typography.bodySmall,
                fontSize = AppText.bodyStrong,
                fontWeight = FontWeight.Bold,
                color = cs.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(AppShape.sm))
                    .clickable { query = ""; drillRoot = ""; xTab = "overview"; savedMsg = "" }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        // ── 状态行（Exbin status：12sp onSurfaceVariant padding 8/5）──
        Text(
            status,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            style = MaterialTheme.typography.bodySmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (note.isNotBlank()) {
            Text(
                note,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
            )
        }
        // ── 内容区（Exbin content FrameLayout weight=1：画布恒占满，列表覆盖其上）──
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && nodes.isEmpty() -> AnalysisLoading()
                error.isNotBlank() -> AnalysisErrorBanner(error)
                nodes.isEmpty() -> AnalysisEmptyState(
                    title = if (zh) "无调用图数据" else "No call graph",
                    hint = if (zh) "rizin 未返回全局调用图。可先跑一次全量分析（aaaa）。" else "rizin returned no call graph. Run full analysis (aaaa) first.",
                    primaryLabel = if (zh) "重新分析" else "Re-analyze", onPrimary = onRefresh,
                )
                showList -> if (listRows.isEmpty()) {
                    AnalysisEmptyState(
                        title = if (zh) "无匹配项" else "No match",
                        hint = if (zh) "换个关键字再试" else "Try another keyword",
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 10.dp)) {
                        items(listRows, key = { it }) { nm ->
                            XrefListRow(
                                name = nm,
                                addr = addrOf[nm] ?: "",
                                out = outCnt[nm] ?: 0,
                                indeg = inCnt[nm] ?: 0,
                                zh = zh,
                            ) {
                                drillRoot = nm
                                xTab = "drill"
                                query = ""
                            }
                        }
                    }
                }
                xTab == "drill" -> {
                    val lay = drillDag
                    if (lay == null || lay.nodes.isEmpty()) {
                        AnalysisEmptyState(
                            title = if (zh) "暂无分层数据" else "No layered data",
                            hint = if (zh) "该根节点没有可展开的调用关系" else "this root has no outgoing calls",
                        )
                    } else {
                        XRefDagCanvas(
                            nodes = lay.nodes, edges = lay.edges, back = lay.back, zh = zh,
                            modifier = Modifier.fillMaxSize(),
                            onTap = { i ->
                                val n = lay.nodes.getOrNull(i)
                                if (n != null) { drillRoot = n.label; savedMsg = "" }
                            },
                            onLongPress = { i -> lay.nodes.getOrNull(i)?.let { openDetail(it.label) } },
                        )
                    }
                }
                else -> {
                    val lay = sccDag
                    Column(Modifier.fillMaxSize()) {
                        // SCC 鸟瞰模式切换：完整数据 / 仅循环
                        Row(
                            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SegButton(if (zh) "完整数据" else "Full", !sccOnlyCycles) { sccOnlyCycles = false }
                            SegButton(if (zh) "仅循环" else "Cycles", sccOnlyCycles) { sccOnlyCycles = true }
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (zh) "SCC ${sccsShown.size} 个" else "SCCs ${sccsShown.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = AppText.label,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        XRefDagCanvas(
                            nodes = lay?.nodes ?: emptyList(),
                            edges = lay?.edges ?: emptyList(),
                            back = emptySet(),
                            zh = zh,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onTap = { i ->
                                val n = lay?.nodes?.getOrNull(i)
                                if (n != null) {
                                    val mem = n.members
                                    if (mem != null && mem.size > 1) sccMembers = mem
                                    else { drillRoot = n.label; xTab = "drill" }
                                }
                            },
                            onLongPress = { i ->
                                lay?.nodes?.getOrNull(i)?.let { n ->
                                    val target = n.members?.firstOrNull() ?: n.label
                                    openDetail(target)
                                }
                            },
                        )
                    }
                }
            }
        }
        if (savedMsg.isNotBlank()) {
            Text(
                savedMsg,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontSize = AppText.label,
                color = cs.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    // ── 导出（对齐 Exbin showExportMenu 的三项 BottomSheet）──
    if (exportSheet) {
        ChoiceDialog(
            title = if (zh) "导出" else "Export",
            options = listOf(
                if (zh) "导出 PNG（当前画布）" else "PNG (canvas)",
                if (zh) "导出 JSON（完整数据）" else "JSON (all)",
                if (zh) "导出 CSV（完整数据）" else "CSV (all)",
            ),
            onPick = { idx ->
                savedMsg = when (idx) {
                    0 -> {
                        val lay = if (xTab == "scc") sccDag else drillDag
                        if (lay == null || lay.nodes.isEmpty()) {
                            if (zh) "请先切到「根下钻」或「SCC 鸟瞰」模式" else "switch to drill / SCC first"
                        } else {
                            val path = exportDrawToPng(
                                context = context,
                                fileName = "xref_${System.currentTimeMillis()}.png",
                                widthPx = (lay.width + 160f).toInt(),
                                heightPx = (lay.height + 160f).toInt(),
                                density = dens,
                            ) { drawDagScene(lay, cs, df, 1f, Offset.Zero, this.size, -1) }
                            if (path != null) (if (zh) "已导出：$path" else "saved: $path")
                            else (if (zh) "导出失败" else "export failed")
                        }
                    }
                    1 -> {
                        val o = JSONObject()
                        o.put("nodes", JSONArray(nodes.map { it.toString() }))
                        o.put("edges", JSONArray(edges.map { JSONObject().put("from", it.first).put("to", it.second) }))
                        val f = java.io.File(exportsDir(context), "xref_${System.currentTimeMillis()}.json")
                        val r = runCatching { f.writeText(o.toString(2)) }
                        if (r.isSuccess) (if (zh) "已导出：${f.absolutePath}" else "saved: ${f.absolutePath}")
                        else (if (zh) "导出失败" else "export failed")
                    }
                    else -> {
                        fun esc(v: String) = "\"" + v.replace("\"", "\"\"") + "\""
                        val sb = StringBuilder("from,to\n")
                        edges.forEach { sb.append(esc(it.first)).append(',').append(esc(it.second)).append('\n') }
                        val f = java.io.File(exportsDir(context), "xref_${System.currentTimeMillis()}.csv")
                        val r = runCatching { f.writeText(sb.toString()) }
                        if (r.isSuccess) (if (zh) "已导出：${f.absolutePath}" else "saved: ${f.absolutePath}")
                        else (if (zh) "导出失败" else "export failed")
                    }
                }
            },
            onDismiss = { exportSheet = false },
        )
    }

    // ── SCC 成员表（对齐 Exbin showSccMembers：点头部可跳到该成员的根下钻）──
    sccMembers?.let { mem ->
        SccMembersDialog(
            members = mem,
            zh = zh,
            onPick = { name -> drillRoot = name; xTab = "drill"; query = ""; sccMembers = null },
            onDismiss = { sccMembers = null },
        )
    }
}

/** 入口候选（对齐 Explorer So GlobalXRefFragment.computeRoots）。 */
private fun xrefRoots(names: List<String>, edges: List<Pair<String, String>>): List<String> {
    if (names.isEmpty()) return emptyList()
    val order = names.withIndex().associate { (i, n) -> n to i }
    val indeg = HashMap<String, Int>()
    names.forEach { indeg[it] = 0 }
    edges.forEach { (f, t) ->
        if (f != t && indeg.containsKey(f) && indeg.containsKey(t)) indeg[t] = (indeg[t] ?: 0) + 1
    }
    val out = ArrayList<String>()
    names.filter { it == "entry0" || it.startsWith("entry") }.forEach { out.add(it) }
    names.filter { it.contains("JNI_OnLoad") }.forEach { if (it !in out) out.add(it) }
    names.filter { (indeg[it] ?: 0) == 0 && it !in out }
        .sortedBy { order[it] ?: Int.MAX_VALUE }
        .forEach { out.add(it) }
    return out
}

/**
 * 交叉引用列表行（完全对齐 Explorer So XRefListAdapter.getView）：
 * 卡片 surfaceContainer + 圆角 16dp + 内边距 14/10；首行 名称（14sp 粗体，中段省略）+ 地址（11sp 等宽）；
 * 次行「调用 N · 被调 M」（12sp）。
 */
@Composable
private fun XrefListRow(
    name: String,
    addr: String,
    out: Int,
    indeg: Int,
    zh: Boolean,
    onPick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainer)
            .clickable { onPick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (addr.isNotBlank()) {
                Text(
                    addr,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Text(
            if (zh) "调用 $out · 被调 $indeg" else "$out out · $indeg in",
            style = MaterialTheme.typography.bodySmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
        )
    }
}

/** SCC 成员表（对齐 Exbin showSccMembers 的 BottomSheet）。 */
@Composable
private fun SccMembersDialog(
    members: List<String>,
    zh: Boolean,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (zh) "SCC 组件 ${members.size} 个函数（互相递归）：" else "SCC component (${members.size} functions)",
                style = MaterialTheme.typography.bodyMedium,
                fontSize = AppText.bodyStrong,
            )
        },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                members.forEach { m ->
                    Text(
                        m,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        fontSize = AppText.body,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(AppShape.xs))
                            .clickable { onPick(m) }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(if (zh) "关闭" else "Close") }
        },
    )
}

private fun parseCallGraph(items: List<JSONObject>): Pair<List<JSONObject>, List<Pair<String, String>>> {
    if (items.isEmpty()) return emptyList<JSONObject>() to emptyList<Pair<String, String>>()
    // 形式一：单个对象含 nodes/edges
    val first = items.firstOrNull()
    if (items.size == 1 && first != null && (first.has("nodes") || first.has("edges"))) {
        val ns = mutableListOf<JSONObject>()
        first.optJSONArray("nodes")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { ns.add(it) } }
        val es = mutableListOf<Pair<String, String>>()
        first.optJSONArray("edges")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val f = e.optString("from").ifBlank { e.optString("src") }
                val t = e.optString("to").ifBlank { e.optString("dst") }
                if (f.isNotBlank() && t.isNotBlank()) es.add(f to t)
            }
        }
        return ns to es
    }
    // 形式二：数组，每项是一个函数节点（可能含 imports/out 列表）
    val nodes = items
    val edges = mutableListOf<Pair<String, String>>()
    items.forEach { o ->
        val nm = o.optString("name").ifBlank { hexAddr(o.opt("offset")) }
        listOf("imports", "out", "calls", "children").forEach { key ->
            o.optJSONArray(key)?.let { a ->
                for (i in 0 until a.length()) {
                    val t = when (val v = a.opt(i)) {
                        is String -> v
                        is JSONObject -> v.optString("name").ifBlank { hexAddr(v.opt("offset")) }
                        else -> ""
                    }
                    if (nm.isNotBlank() && t.isNotBlank()) edges.add(nm to t)
                }
            }
        }
    }
    return nodes to edges
}

// ───────────────────────── 导出中心 ─────────────────────────

private data class ExportKind(val key: String, val zh: String, val en: String, val cmd: String, val fields: List<Triple<String, String, String>>)

/** fields: (jsonKey, 中文列名, 英文列名) */
private val exportKinds = listOf(
    ExportKind("functions", "函数列表", "Functions", "aflj", listOf(
        Triple("offset", "地址", "ADDR"), Triple("size", "大小", "SIZE"),
        Triple("nbbs", "基本块", "BBS"), Triple("name", "名字", "NAME"))),
    ExportKind("strings", "字符串", "Strings", "izj", listOf(
        Triple("vaddr", "地址", "VADDR"), Triple("type", "类型", "TYPE"),
        Triple("length", "长度", "LEN"), Triple("string", "内容", "VALUE"))),
    ExportKind("symbols", "符号", "Symbols", "isj", listOf(
        Triple("vaddr", "地址", "VADDR"), Triple("type", "类型", "TYPE"),
        Triple("bind", "绑定", "BIND"), Triple("name", "名字", "NAME"))),
    ExportKind("imports", "导入", "Imports", "iij", listOf(
        Triple("plt", "PLT", "PLT"), Triple("type", "类型", "TYPE"), Triple("name", "名字", "NAME"))),
    ExportKind("sections", "节区", "Sections", "iSj", listOf(
        Triple("vaddr", "虚地址", "VADDR"), Triple("paddr", "文件偏移", "OFF"),
        Triple("size", "大小", "SIZE"), Triple("name", "名称", "NAME"))),
    ExportKind("segments", "程序段", "Segments", "iSSj", listOf(
        Triple("vaddr", "虚地址", "VADDR"), Triple("paddr", "文件偏移", "OFF"),
        Triple("vsize", "内存大小", "VMSIZE"), Triple("type", "类型", "TYPE"))),
    ExportKind("relocs", "重定位", "Relocations", "irj", listOf(
        Triple("vaddr", "地址", "VADDR"), Triple("type", "类型", "TYPE"), Triple("name", "名字", "NAME"))),
    ExportKind("entries", "入口点", "Entrypoints", "iej", listOf(
        Triple("vaddr", "虚地址", "VADDR"), Triple("type", "类型", "TYPE"), Triple("name", "名称", "NAME"))),
)


@Composable
private fun ExportView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("functions") }
    var tabSep by remember { mutableStateOf(true) }
    var limit by remember { mutableStateOf("2000") }
    var text by remember { mutableStateOf("") }
    var count by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
    fun refreshFiles() {
        files = (exportsDir(context).listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }.take(30).toList()
    }
    LaunchedEffect(Unit) { refreshFiles() }

    val spec = exportKinds.firstOrNull { it.key == kind } ?: exportKinds.first()

    fun generate() {
        if (ws.isBlank()) return
        val lim = limit.toIntOrNull()?.coerceIn(1, 100000) ?: 2000
        scope.safeLaunch {
            loading = true; error = ""; text = ""; count = 0; saved = ""
            val res = withContext(Dispatchers.IO) {
                runCatchingCancellable { rzArray(EngineProvider.get(context).rzCommand(ws, "", spec.cmd)) }.getOrNull()
            }
            loading = false
            if (res == null) { error = if (zh) "命令失败（${spec.cmd}）" else "command failed (${spec.cmd})"; return@safeLaunch }
            val rows = res.take(lim)
            count = rows.size
            val sep = if (tabSep) "\t" else ","
            val sb = StringBuilder()
            if (spec.key == "functions") sb.append("# TaffyNiHe 函数列表导出\t# SO 函数列表导出\n")
            else sb.append("# TaffyNiHe ${if (zh) spec.zh else spec.en} ${if (zh) "导出" else "export"}\n")
            sb.append("# ").append(spec.fields.joinToString(sep) { if (zh) it.second else it.third }).append('\n')
            rows.forEach { o ->
                sb.append(spec.fields.joinToString(sep) { f ->
                    val v = o.opt(f.first)
                    when (v) {
                        null, JSONObject.NULL -> ""
                        is String -> v
                        else -> v.toString()
                    }
                }).append('\n')
            }
            text = sb.toString()
        }
    }

    fun saveToWorkspace() {
        if (text.isBlank()) return
        scope.safeLaunch {
            saved = ""
            val name = "taffy_${spec.key}_${System.currentTimeMillis()}.${if (tabSep) "tsv" else "csv"}"
            // 写到外部私有目录（无需额外权限），路径稳定可被文件管理/分享访问
            val out = java.io.File(exportsDir(context), name)
            val okW = withContext(Dispatchers.IO) { com.soreverse.mcp.core.AtomicWrite.text(out, text) }
            saved = if (okW) (if (zh) "已保存：${out.absolutePath}" else "saved: ${out.absolutePath}")
                else (if (zh) "保存失败" else "save failed")
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            exportKinds.forEach { k ->
                SmallAction(if (zh) k.zh else k.en, active = k.key == kind) { kind = k.key; text = ""; count = 0 }
            }
        }
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "生成" else "Generate", icon = Icons.Filled.PlayArrow, loading = loading, onClick = { generate() })
            SmallAction("TSV", active = tabSep) { tabSep = true }
            SmallAction("CSV", active = !tabSep) { tabSep = false }
            SmallAction(if (zh) "复制" else "Copy", icon = Icons.Filled.ContentCopy, enabled = text.isNotBlank()) { copyToClipboard(context, text, zh) }
            SmallAction(if (zh) "保存到文件" else "Save file", enabled = text.isNotBlank()) { saveToWorkspace() }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
            if (count > 0) Text(if (zh) "$count 行" else "$count rows", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = limit, onValueChange = { limit = it }, singleLine = true,
            modifier = Modifier.width(120.dp).heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            label = { Text(if (zh) "行数上限" else "limit", fontSize = AppText.label) },
        )
        if (saved.isNotBlank()) { Spacer(Modifier.size(6.dp)); MonoLine(saved, cs.primary, AppText.label) }
        Spacer(Modifier.size(8.dp))
        when {
            loading -> AnalysisLoading()
            error.isNotBlank() -> AnalysisErrorBanner(error)
            text.isBlank() -> AnalysisEmptyState(
                title = if (zh) "导出中心" else "Export center",
                hint = if (zh) "选择数据类型（函数/字符串/符号/导入/节区/程序段/重定位/入口点）后点「生成」，得到 TSV/CSV；可复制或保存到文件。"
                    else "Pick a data type, then Generate to get TSV/CSV; copy it or save to a file.",
                primaryLabel = if (zh) "生成" else "Generate", onPrimary = { generate() },
            )
            else -> ToolResultBlock(
                if (zh) "${spec.zh} · ${if (tabSep) "TSV" else "CSV"} 预览" else "${spec.en} · ${if (tabSep) "TSV" else "CSV"} preview",
                text.take(6000), zh = zh, onCopy = { copyToClipboard(context, text, zh) },
            )
        }
        GroupDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (zh) "导出文件 · ${files.size}" else "Exports · ${files.size}",
                style = MaterialTheme.typography.labelSmall, fontSize = AppText.label,
                fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh) { refreshFiles() }
            SmallAction(if (zh) "复制目录" else "Copy dir") { copyToClipboard(context, exportsDir(context).absolutePath, zh) }
        }
        files.forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    f.name,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    fontSize = AppText.label, color = cs.onSurface, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("%d KB".format(f.length() / 1024), style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
                SmallAction(if (zh) "打开" else "Open", icon = Icons.Filled.FolderOpen) { openExportFile(context, f, zh) }
                SmallAction(if (zh) "分享" else "Share") { shareExportFile(context, f, zh) }
                SmallAction(if (zh) "删除" else "Del") { f.delete(); refreshFiles() }
            }
        }
        if (files.isEmpty()) {
            MonoLine(if (zh) "还没有导出文件。生成的 CSV/TSV/PNG 会出现在这里。" else "No exports yet.", cs.onSurfaceVariant, AppText.label)
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
//  脱壳工作台（对齐 Exbin §6.7 DumpStrategy：Frida 内存 Dump 脚本 + ELF 修复清单）
//  纯模板/本地实现；检测部分复用 rizin 字符串特征 + .text 熵。
// ═══════════════════════════════════════════════════════════════════════════

/** 生成 Frida 内存 dump 脚本（按模块名参数化）。 */
private fun buildDumpScript(moduleName: String, outPath: String, dumpAll: Boolean): String {
    val mod = moduleName.ifBlank { "libtarget.so" }
    val out = outPath.ifBlank { "/data/local/tmp" }
    val sb = StringBuilder()
    sb.append("// ── 塔菲逆核 · Frida 内存 Dump 脚本（脱壳用） ──\n")
    sb.append("// 用法: frida -U -f <包名> -l dump.js --no-pause\n")
    sb.append("// 说明: 壳在运行时解密 .text 后才会有真实指令, 静态打开看到的是密文;\n")
    sb.append("//       本脚本把解密后的内存镜像 dump 到文件, 再用 SoFixer/修复工具重建 ELF 结构。\n\n")
    if (dumpAll) {
        sb.append("// 模式: dump 全部已加载模块\n")
        sb.append("var OUT = '").append(out).append("';\n\n")
        sb.append("function sanitize(name) { return name.replace(/[^A-Za-z0-9_.-]/g, '_'); }\n\n")
        sb.append("Process.enumerateModulesSync().forEach(function (m) {\n")
        sb.append("    try {\n")
        sb.append("        var base = m.base;\n")
        sb.append("        if (base.isNull()) return;\n")
        sb.append("        var bytes = base.readByteArray(m.size);\n")
        sb.append("        var path = OUT + '/' + sanitize(m.name) + '.dump';\n")
        sb.append("        var f = new File(path, 'wb');\n")
        sb.append("        f.write(bytes); f.flush(); f.close();\n")
        sb.append("        console.log('[dump] ' + m.name + '  size=' + m.size + '  -> ' + path);\n")
        sb.append("    } catch (e) { console.log('[skip] ' + m.name + ' : ' + e); }\n")
        sb.append("});\n\n")
        sb.append("console.log('[done] all modules dumped to ' + OUT);\n")
    } else {
        sb.append("var MODULE_NAME = '").append(mod).append("';\n")
        sb.append("var OUT = '").append(out).append("';\n\n")
        sb.append("var base = Module.findBaseAddress(MODULE_NAME);\n")
        sb.append("if (!base) { console.log('[!] module not loaded: ' + MODULE_NAME); }\n")
        sb.append("else {\n")
        sb.append("    Process.enumerateModulesSync().forEach(function (m) {\n")
        sb.append("        if (m.name !== MODULE_NAME) return;\n")
        sb.append("        var bytes = m.base.readByteArray(m.size);\n")
        sb.append("        var path = OUT + '/' + MODULE_NAME + '.dump';\n")
        sb.append("        var f = new File(path, 'wb');\n")
        sb.append("        f.write(bytes); f.flush(); f.close();\n")
        sb.append("        console.log('[dump] ' + MODULE_NAME + '  base=' + m.base + '  size=' + m.size);\n")
        sb.append("        console.log('[dump] saved to ' + path);\n")
        sb.append("    });\n")
        sb.append("}\n")
    }
    sb.append("\n// ── 进阶: 若目标模块在 dump 时尚未解密完毕, 可挂到 JNI_OnLoad 之后再 dump ──\n")
    sb.append("// var onLoad = Module.findExportByName('").append(mod).append("', 'JNI_OnLoad');\n")
    sb.append("// if (onLoad) Interceptor.attach(onLoad, { onLeave: function () { /* 在此 dump */ } });\n")
    return sb.toString()
}

/** ELF 修复流程（对齐 Exbin FIX_STEPS）。 */
private val fixSteps: List<Pair<String, String>> = listOf(
    "1. 内存 Dump" to "root 后用 Frida 脚本枚举模块并把解密后的内存镜像写到 /data/local/tmp（本页可生成脚本）。",
    "2. 修复 ELF 头" to "校正 e_shoff / e_shnum / e_shstrndx，恢复被抹除的节区头表（工具：taffy_edit_fix_sections）。",
    "3. 重建 Section Headers" to "依据动态表重建 .dynsym / .dynstr / .rela.dyn / .rela.plt / .init_array（工具：taffy_edit_fix_sections）。",
    "4. 反混淆" to "对高跳转密度函数做控制流平坦化还原（不透明谓词识别 + 调度器状态机重建）。",
    "5. 动态辅助与校验" to "Unidbg / Frida Stalker 记录执行路径；最后用 readelf -a / IDA 重新加载比对。",
)

@Composable
private fun UnpackView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var module by rememberSaveable { mutableStateOf("") }
    var outPath by remember { mutableStateOf("/data/local/tmp") }
    var dumpAll by remember { mutableStateOf(false) }
    var script by remember { mutableStateOf("") }
    var pkg by rememberSaveable { mutableStateOf("") }
    var findings by remember(ws) { mutableStateOf<List<HardFinding>>(emptyList()) }
    var entropy by remember(ws) { mutableStateOf(-1.0) }
    var scanning by remember(ws) { mutableStateOf(false) }
    var scanned by remember(ws) { mutableStateOf(false) }

    // 默认模块名取当前 SO
    LaunchedEffect(ws) {
        if (module.isBlank()) module = tools.sharedSoName.ifBlank { "libtarget.so" }
    }
    // 自动扫一次加固特征（判断是否需要脱壳）
    LaunchedEffect(ws) {
        if (ws.isBlank() || scanned) return@LaunchedEffect
        scanning = true
        val res = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val eng = EngineProvider.get(context)
                val txt = eng.rzCommand(ws, "", "izq").let { r -> r.optString("stdout").ifBlank { r.optString("text") } }
                val strs = txt.split('\n').map { it.trim() }.filter { it.length in 3..300 }.take(50000)
                val hx = eng.rzCommand(ws, "", "p8 4096 @ .text").let { r -> r.optString("stdout").ifBlank { r.optString("text") } }.trim()
                val bytes = runCatching {
                    val t = hx.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                    ByteArray(t.length / 2) { i -> t.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                }.getOrNull() ?: ByteArray(0)
                hardMatch(strs) to (if (bytes.isNotEmpty()) shannonEntropy(bytes) else -1.0)
            }.getOrNull()
        }
        scanning = false; scanned = true
        if (res != null) { findings = res.first; entropy = res.second }
    }

    fun gen() {
        script = buildDumpScript(module.trim(), outPath.trim(), dumpAll)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (zh) "脱壳工作台" else "Unpack workbench", style = MaterialTheme.typography.bodySmall, fontSize = AppText.bodyStrong, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            MonoLine(if (zh) "Frida 内存 Dump + ELF 修复流程" else "Frida memory dump + ELF repair", cs.onSurfaceVariant, AppText.label)
            if (scanning) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
        }

        // ── 是否需要脱壳的判定 ──
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(if (zh) "① 脱壳判定" else "① Need unpack?", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            when {
                ws.isBlank() -> MonoLine(if (zh) "未打开 SO" else "no SO opened", cs.onSurfaceVariant, AppText.label)
                scanning -> MonoLine(if (zh) "正在扫描特征…" else "scanning…", cs.onSurfaceVariant, AppText.label)
                else -> {
                    val need = findings.isNotEmpty() || entropy >= 7.0
                    MonoLine(
                        if (need) (if (zh) "⚠ 检出加固/混淆特征，建议先脱壳再静态分析" else "⚠ hardening detected — unpack first")
                        else (if (zh) "✓ 未检出常见加固特征，通常可直接分析" else "✓ no common hardening — analyze directly"),
                        if (need) cs.error else cs.primary, AppText.label,
                    )
                    if (entropy >= 0) MonoLine(".text entropy: %.3f / 8.0".format(entropy) + (if (entropy >= 7.0) (if (zh) "  （偏高，疑似加密）" else "  (likely encrypted)") else ""), cs.onSurfaceVariant, AppText.label)
                    findings.take(6).forEach { f -> MonoLine("· [${f.severity}] ${f.title}", cs.onSurfaceVariant, AppText.label) }
                    if (findings.size > 6) MonoLine(if (zh) "… 共 ${findings.size} 项（见「加固」页）" else "… ${findings.size} total (see Hardening)", cs.onSurfaceVariant, AppText.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallAction(if (zh) "重新扫描" else "Rescan", onClick = onRefresh)
                        SmallAction(if (zh) "查看加固报告" else "Hardening") { tools.analysisView = "hardening" }
                    }
                }
            }
        }

        // ── 脚本生成 ──
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(if (zh) "② Frida 内存 Dump 脚本" else "② Frida dump script", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = module, onValueChange = { module = it }, singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(AppShape.sm),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                    label = { Text(if (zh) "目标模块名" else "module", fontSize = AppText.label) },
                    placeholder = { Text("libtarget.so", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
                )
                OutlinedTextField(
                    value = outPath, onValueChange = { outPath = it }, singleLine = true,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                    shape = RoundedCornerShape(AppShape.sm),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                    label = { Text(if (zh) "输出目录" else "out dir", fontSize = AppText.label) },
                )
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (zh) "单模块" else "Single", active = !dumpAll) { dumpAll = false; script = "" }
                SmallAction(if (zh) "全部模块" else "All modules", active = dumpAll) { dumpAll = true; script = "" }
                SmallAction(if (zh) "生成脚本" else "Generate", onClick = { gen() })
                SmallAction(if (zh) "复制脚本" else "Copy", enabled = script.isNotBlank()) { copyToClipboard(context, script, zh) }
            }
            OutlinedTextField(
                value = pkg, onValueChange = { pkg = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "目标包名（生成运行命令）" else "package", fontSize = AppText.label) },
                placeholder = { Text("com.example.app", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
            )
            if (script.isNotBlank()) {
                MonoLine(
                    "frida -U -f ${pkg.ifBlank { "<包名>" }} -l dump.js --no-pause",
                    cs.primary, AppText.label,
                )
                ToolResultBlock(if (zh) "生成结果" else "Generated", script, zh = zh, onCopy = { copyToClipboard(context, script, zh) })
            } else {
                SmallAction(if (zh) "生成脚本" else "Generate", onClick = { gen() })
            }
        }

        // ── 修复流程 ──
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(if (zh) "③ Dump 后修复流程" else "③ Post-dump repair", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            fixSteps.forEach { (title, detail) ->
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(title, style = MaterialTheme.typography.bodySmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.primary)
                    Text(detail, style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurface, lineHeight = 15.sp)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (zh) "复制流程" else "Copy steps") {
                    copyToClipboard(context, fixSteps.joinToString("\n") { "${it.first}\n  ${it.second}" }, zh)
                }
                SmallAction(if (zh) "复制脚本+流程" else "Copy all") {
                    val all = buildDumpScript(module.trim(), outPath.trim(), dumpAll) + "\n\n" +
                        fixSteps.joinToString("\n") { "${it.first}\n  ${it.second}" }
                    copyToClipboard(context, all, zh)
                }
            }
        }
    }
}

// ───────────────────────── 数据段（常量 / 全局变量） ─────────────────────────

@Composable
private fun DataView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val tick = tools.reloadTick
    val cs = MaterialTheme.colorScheme
    var action by remember { mutableStateOf("constants") }
    var data by remember(ws, tick, action) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(ws, tick, action) { mutableStateOf(false) }
    var error by remember(ws, tick, action) { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(ws, tick, action) {
        if (ws.isBlank()) return@LaunchedEffect
        loading = true; error = ""
        val r = callMcpTool(context, "taffy_so_data",
            JSONObject().put("workspaceId", ws).put("action", action).put("limit", 600))
        loading = false
        data = r
        if (r == null) error = if (zh) "引擎未就绪（native 库未加载）" else "engine not ready"
        else if (!r.optBoolean("ok", true)) error = r.optString("error").ifBlank { r.optString("note") }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    val entries = remember(data) {
        val a = data?.optJSONArray("entries") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    val shown = remember(entries, filter) {
        if (filter.isBlank()) entries else entries.filter {
            it.optString("type").contains(filter, true) || it.optString("value").contains(filter, true) ||
                it.optString("addr").contains(filter, true) || it.optString("target").contains(filter, true)
        }
    }
    val byType = remember(data) {
        val o = data?.optJSONObject("byType")
        if (o == null) emptyList() else o.keys().asSequence().map { it to o.optInt(it) }.sortedByDescending { it.second }.toList()
    }

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = listOf("constants", "globals").indexOf(action).coerceAtLeast(0),
            edgePadding = 8.dp,
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = {},
            modifier = Modifier.fillMaxWidth(),
        ) {
            listOf(
                "constants" to (if (zh) "常量" else "Constants"),
                "globals" to (if (zh) "全局变量" else "Globals"),
            ).forEach { (k, l) ->
                Tab(
                    selected = action == k,
                    onClick = { action = k },
                    text = { Text(l, fontSize = AppText.bodyStrong, color = if (action == k) cs.primary else cs.onSurfaceVariant, maxLines = 1) },
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, loading = loading, onClick = onRefresh)
            SmallAction(if (zh) "复制" else "Copy", icon = Icons.Filled.ContentCopy, enabled = shown.isNotEmpty()) {
                val sb = StringBuilder("addr\toffset\tsize\ttype\tvalue\ttarget\n")
                shown.forEach { e -> sb.append(e.optString("addr")).append('\t').append(e.optString("offset")).append('\t')
                    .append(e.optString("size")).append('\t').append(e.optString("type")).append('\t')
                    .append(e.optString("value")).append('\t').append(e.optString("target")).append('\n') }
                copyToClipboard(context, sb.toString().trimEnd(), zh)
            }
            Text(if (zh) "${shown.size} / ${entries.size} 项" else "${shown.size} / ${entries.size}", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
            byType.take(4).forEach { (t, c) -> TypeBadge("$t $c", cs.primary) }
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant) },
            placeholder = { Text(if (zh) "搜索数据项（按类型 / 值 / 地址 / 目标）" else "search data (type / value / addr / target)", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                if (filter.isNotBlank()) {
                    IconButton(onClick = { filter = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
        )
        Spacer(Modifier.size(8.dp))
        when {
            loading && data == null -> AnalysisLoading()
            error.isNotBlank() -> AnalysisErrorBanner(error)
            entries.isEmpty() -> AnalysisEmptyState(
                title = if (zh) "无数据段条目" else "No data entries",
                hint = if (zh) "未在 .rodata/.data/.got 等节区里识别出常量或全局变量。可换 action 或确认 SO 未被 strip/加密。"
                    else "No constants/globals recognized in .rodata/.data/.got. Try another action, or the SO may be stripped/encrypted.",
                primaryLabel = if (zh) "重新扫描" else "Rescan", onPrimary = onRefresh,
            )
            else -> AnalysisCardList(
                rows = remember(shown) {
                    shown.map { e ->
                        AnalysisRow(
                            key = e.optString("addr") + "|" + e.optString("value"),
                            title = e.optString("value").ifBlank { "--" },
                            meta = listOf(
                                e.optString("type"),
                                e.optString("size").takeIf { it.isNotBlank() }?.let { "size=$it" } ?: "",
                                e.optString("target").takeIf { it.isNotBlank() }?.let { "-> $it" } ?: "",
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            va = e.optString("addr"),
                            text = e.optString("value"),
                        )
                    }
                },
                icon = Icons.Filled.Inventory2,
                onPick = { row -> copyToClipboard(context, row.text, zh) },
            )
        }
    }
}

// ───────────────────────── 函数详情（对齐 Exbin FuncDetailActivity / FuncSignatureDialog） ─────────────────────────

// ══════════ 全局交叉引用 · 分层画布（对齐 Explorer So XRefDagView / XRefDagModel / XRefScc） ══════════

/**
 * 分层节点：圆角 8dp + surfaceContainer 底 + 类型色描边/文字（13sp），高 32dp，
 * 宽 clamp(72dp, 屏宽 60%, 文本+18dp)（对齐 Explorer So XRefDagView.drawNode）。
 * members != null 表示 SCC 超级节点（点按弹出成员表）。
 */
private class DagNode(
    val label: String,
    val depth: Int,
    val color: Color,
    val highlight: Boolean,
    val members: List<String>? = null,
) {
    var x = 0f
    var y = 0f
    var w = 0f
    val h = 32f
    val left get() = x - w / 2f
    val right get() = x + w / 2f
    val top get() = y - h / 2f
    val bottom get() = y + h / 2f
}

/** 已布局的分层数据：edges 为节点下标对，back 为回边下标集合。 */
private class DagLayout(
    val nodes: List<DagNode>,
    val edges: List<Pair<Int, Int>>,
    val back: Set<Int>,
    val width: Float,
    val height: Float,
    /** 因超出上限被省略的边数（对齐 XRefDagModel.omitted，显示在状态行）。 */
    val omitted: Int = 0,
)

/** middleEllipsis（对齐 XRefEgoModel.middleEllipsis，18 字）。 */
private fun dagMiddleEllipsis(s: String, max: Int): String =
    if (s.length <= max) s else s.take(max / 2) + "…" + s.takeLast(max - max / 2 - 1)

/** layered：横轴 = depth 列（gapX 150dp），纵轴 = 层内名称序（gapY 72dp），整体居中，确定性输出。 */
private fun layoutDagGraph(
    nodes: List<DagNode>,
    edges: List<Pair<Int, Int>>,
    back: Set<Int>,
    density: Float,
    maxNodeW: Float,
): DagLayout {
    if (nodes.isEmpty()) return DagLayout(nodes, edges, back, 0f, 0f, 0)
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textSize = 13f * density
    }
    val gapX = 150f * density
    val gapY = 72f * density
    val maxW = maxNodeW
    nodes.forEach { n ->
        n.w = maxOf(72f * density, minOf(maxW, paint.measureText(dagMiddleEllipsis(n.label, 18)) + 18f * density))
    }
    val byDepth = LinkedHashMap<Int, MutableList<Int>>()
    nodes.forEachIndexed { i, n -> byDepth.getOrPut(n.depth) { ArrayList() }.add(i) }
    var maxX = 0f
    var maxY = 0f
    // 组件很多（大图）时改用紧凑网格：按 depth 排序后列优先填充，列数由 sqrt 决定，
    // 使整体宽高比接近 4:3；否则单个 depth 列塞上千个节点会拉出十几万 dp 的高度，
    // 缩小到 0.5 也只看得到一角 —— 这正是「SCC 鸟瞰看起来分析不完整」的根因。
    val useGrid = nodes.size > 240
    if (!useGrid) {
        byDepth.keys.sorted().forEach { d ->
            val col = byDepth[d]!!.sortedBy { nodes[it].label }
            col.forEachIndexed { row, i ->
                val n = nodes[i]
                n.x = d * gapX
                n.y = row * gapY
                if (n.x > maxX) maxX = n.x
                if (n.y > maxY) maxY = n.y
            }
        }
    } else {
        val rows = max(1, kotlin.math.ceil(kotlin.math.sqrt(nodes.size * 1.35f)).toInt())
        val ordered = byDepth.keys.sorted().flatMap { d -> byDepth[d]!!.sortedBy { nodes[it].label } }
        ordered.forEachIndexed { rank, i ->
            val n = nodes[i]
            n.x = (rank / rows) * gapX
            n.y = (rank % rows) * gapY
            if (n.x > maxX) maxX = n.x
            if (n.y > maxY) maxY = n.y
        }
    }
    val cx = maxX / 2f
    val cy = maxY / 2f
    nodes.forEach { it.x -= cx; it.y -= cy }
    return DagLayout(nodes, edges, back, maxX, maxY, 0)
}

/** 边端点裁剪到节点矩形边界（对齐 XRefDagView.edgePoint）。 */
private fun dagEdgePoint(cx: Float, cy: Float, tx: Float, ty: Float, w: Float, h: Float): Offset {
    val dx = tx - cx
    val dy = ty - cy
    if (kotlin.math.abs(dx) < 0.001f && kotlin.math.abs(dy) < 0.001f) return Offset(cx, cy)
    val sx = if (kotlin.math.abs(dx) > 0.001f) (w / 2f) / kotlin.math.abs(dx) else Float.MAX_VALUE
    val sy = if (kotlin.math.abs(dy) > 0.001f) (h / 2f) / kotlin.math.abs(dy) else Float.MAX_VALUE
    val k = minOf(sx, sy)
    return Offset(cx + dx * k, cy + dy * k)
}

private fun DrawScope.drawDagScene(
    layout: DagLayout,
    colors: androidx.compose.material3.ColorScheme,
    density: Float,
    sc: Float,
    pan: Offset,
    viewportSize: Size,
    selected: Int,
) {
    val originX = viewportSize.width / 2f + pan.x
    val originY = viewportSize.height / 2f + pan.y
    fun px(v: Float) = v * sc + originX
    fun py(v: Float) = v * sc + originY
    val dash = PathEffect.dashPathEffect(floatArrayOf(7f * density, 5f * density), 0f)
    layout.edges.forEachIndexed { ei, (u, v) ->
        val a = layout.nodes.getOrNull(u) ?: return@forEachIndexed
        val b = layout.nodes.getOrNull(v) ?: return@forEachIndexed
        val ax = px(a.x); val ay = py(a.y); val bx = px(b.x); val by = py(b.y)
        if (ei in layout.back) {
            // 回边：primary 2.2dp 虚线 + 中点垂直偏移 36dp 的二次曲线（对齐 XRefDagView.drawEdges）
            val mx = (ax + bx) / 2f
            val my = (ay + by) / 2f
            var ox = -(by - ay)
            var oy = bx - ax
            val ol = kotlin.math.sqrt(ox * ox + oy * oy)
            if (ol < 1f) { ox = 0f; oy = -60f * density }
            val cxx = mx + ox / ol * 36f * density
            val cyy = my + oy / ol * 36f * density
            val p = Path().apply { moveTo(ax, ay); quadraticBezierTo(cxx, cyy, bx, by) }
            drawPath(p, colors.primary, style = Stroke(2.2f * density, pathEffect = dash, cap = StrokeCap.Round))
            cgArrowHead(Offset(bx, by), Offset(cxx, cyy), colors.primary, 8f * density)
        } else {
            val p0 = dagEdgePoint(ax, ay, bx, by, a.w * sc, a.h * sc)
            val p1 = dagEdgePoint(bx, by, ax, ay, b.w * sc, b.h * sc)
            val c = b.color.copy(alpha = 0.7f)
            drawLine(c, p0, p1, strokeWidth = 1.5f * density, cap = StrokeCap.Round)
            cgArrowHead(p1, p0, c, 8f * density)
        }
    }
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        textSize = (13f * density * sc).coerceIn(6f, 30f)
    }
    val dot = sc < 0.42f
    layout.nodes.forEachIndexed { i, n ->
        val cx = px(n.x)
        val cy = py(n.y)
        val active = n.highlight || i == selected
        if (dot) {
            drawCircle(n.color, if (active) 9f * density else 6f * density, Offset(cx, cy))
            return@forEachIndexed
        }
        val w = n.w * sc
        val h = n.h * sc
        val tl = Offset(cx - w / 2f, cy - h / 2f)
        val sz = Size(w, h)
        val r = CornerRadius(8f * density * sc)
        if (active) {
            drawRoundRect(
                colors.primary.copy(alpha = 0.27f),
                Offset(tl.x - 3f * density, tl.y - 3f * density),
                Size(w + 6f * density, h + 6f * density),
                CornerRadius(11f * density * sc),
                style = Stroke(4f * density),
            )
        }
        drawRoundRect(colors.surfaceContainer, tl, sz, r)
        drawRoundRect(
            if (active) colors.primary else n.color,
            tl, sz, r,
            style = Stroke(if (active) 3f * density else 1.5f * density),
        )
        paint.color = (if (active) colors.primary else n.color).toArgb()
        val label = dagMiddleEllipsis(n.label, 18)
        drawIntoCanvas { c ->
            c.nativeCanvas.drawText(label, tl.x + 8f * density, cy + paint.textSize * 0.34f, paint)
        }
    }
}

/**
 * 分层画布（根下钻 / SCC 鸟瞰 共用，完全对齐 Explorer So XRefDagView）：
 * 节点圆角 8dp / surfaceContainer 底 / 类型色描边与文字，回边 primary 虚线曲线，
 * 缩放 0.02–8（双击适配；下探到 0.02 保证几千个组件的整幅图也能一次完整显示），
 * scale<0.42 自动降级为圆点（半径 9/6dp，屏幕空间固定，缩小后仍可见），空态「暂无分层数据」。
 */
@Composable
private fun XRefDagCanvas(
    nodes: List<DagNode>,
    edges: List<Pair<Int, Int>>,
    back: Set<Int>,
    zh: Boolean,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit = {},
    onLongPress: (Int) -> Unit = {},
) {
    val density = LocalDensity.current.density
    val cs = MaterialTheme.colorScheme
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val layout = remember(nodes, edges, back, density, viewport) {
        layoutDagGraph(
            nodes, edges, back, density,
            if (viewport.width > 0) viewport.width * 0.6f else 240f * density,
        )
    }
    var scale by remember(layout) { mutableStateOf(1f) }
    var pan by remember(layout) { mutableStateOf(Offset.Zero) }
    var selected by remember(layout) { mutableStateOf(-1) }
    var fitted by remember(layout) { mutableStateOf(false) }
    // 手势回调里要读到最新 pan/scale（rememberUpdatedState 必须用 .value 访问）
    val panNow = rememberUpdatedState(pan)
    val scaleNow = rememberUpdatedState(scale)

    fun fit() {
        if (viewport.width <= 0 || viewport.height <= 0 || layout.nodes.isEmpty()) return
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        layout.nodes.forEach { n ->
            minX = minOf(minX, n.left); minY = minOf(minY, n.top)
            maxX = maxOf(maxX, n.right); maxY = maxOf(maxY, n.bottom)
        }
        val w = maxOf(1f, maxX - minX)
        val h = maxOf(1f, maxY - minY)
        scale = minOf(
            (viewport.width - 32f * density) / w,
            (viewport.height - 32f * density) / h,
        ).coerceIn(0.02f, 3f)
        // drawDagScene / hitAt 的变换是 screen = world*scale + 视口中心 + pan（originX/originY），
        // 因此「整图居中」只要 pan = -图中心*scale。此处原先多减了半个视口（按绝对偏移算的），
        // 结果每次切换数据后整图都被推到右下角，必须手动拖回来。
        pan = Offset(
            -(minX + maxX) / 2f * scale,
            -(minY + maxY) / 2f * scale,
        )
    }

    fun hitAt(pos: Offset): Int {
        val sc = scaleNow.value
        if (sc <= 0f) return -1
        val wx = (pos.x - viewport.width / 2f - panNow.value.x) / sc
        val wy = (pos.y - viewport.height / 2f - panNow.value.y) / sc
        return layout.nodes.indexOfFirst {
            kotlin.math.abs(wx - it.x) <= it.w / 2f && kotlin.math.abs(wy - it.y) <= it.h / 2f
        }
    }

    LaunchedEffect(layout, viewport) {
        if (!fitted && viewport.width > 0 && layout.nodes.isNotEmpty()) { fit(); fitted = true }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(AppShape.md))
            .background(cs.surface)
            .onSizeChanged { viewport = it }
            .pointerInput(layout) {
                detectTapGestures(
                    onDoubleTap = { fit() },
                    onLongPress = { pos ->
                        val hit = hitAt(pos)
                        if (hit >= 0) { selected = hit; onLongPress(hit) }
                    },
                ) { pos ->
                    val hit = hitAt(pos)
                    selected = hit
                    if (hit >= 0) onTap(hit)
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, p, z, _ ->
                    scale = (scale * z).coerceIn(0.02f, 8f)
                    pan += p
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawDagScene(layout, cs, density, scale, pan, size, selected)
        }
        if (layout.nodes.isEmpty()) {
            Text(
                if (zh) "暂无分层数据" else "No layered data",
                modifier = Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        } else if (selected in layout.nodes.indices) {
            Surface(
                shape = RoundedCornerShape(AppShape.xs),
                color = cs.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) {
                Text(
                    layout.nodes[selected].label,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 根下钻：从根出发 OUTGOING BFS，每层每节点 TopN 个被调、总数上限，
 * 指向已访问节点的边计回边（对齐 Explorer So XRefDagModel.buildTree → XRefEgoModel）。
 */
private fun buildDrillDag(
    names: List<String>,
    edges: List<Pair<String, String>>,
    rootQ: String,
    depth: Int,
    cap: Int,
    topN: Int,
    color: Color,
    density: Float,
    maxNodeW: Float,
): DagLayout? {
    if (names.isEmpty()) return null
    val start = names.firstOrNull { it == rootQ }
        ?: names.firstOrNull { it.contains(rootQ, true) }
        ?: names.firstOrNull()
        ?: return null
    val out = HashMap<String, MutableList<String>>()
    edges.forEach { (f, t) -> if (f != t) out.getOrPut(f) { ArrayList() }.add(t) }
    val nodes = ArrayList<DagNode>()
    val indexOf = HashMap<String, Int>()
    fun intern(label: String, d: Int, highlight: Boolean): Int =
        indexOf.getOrPut(label) { nodes += DagNode(label, d, color, highlight); nodes.size - 1 }
    intern(start, 0, true)
    val edgeList = ArrayList<Pair<Int, Int>>()
    val seen = HashSet<String>()
    val backSet = HashSet<Int>()
    var omitted = 0
    var frontier = listOf(start)
    var d = 0
    while (frontier.isNotEmpty() && d < depth && nodes.size < cap) {
        val next = ArrayList<String>()
        frontier.forEach { u ->
            val ui = indexOf[u] ?: return@forEach
            val outs = out[u].orEmpty().filter { it != u }.sorted()
            omitted += maxOf(0, outs.size - topN)
            outs.take(topN).forEach { v ->
                val vi = indexOf[v]
                if (vi != null) {
                    if (seen.add("$ui|$vi")) { backSet += edgeList.size; edgeList += ui to vi }
                } else if (nodes.size < cap) {
                    val ni = intern(v, d + 1, false)
                    if (seen.add("$ui|$ni")) edgeList += ui to ni
                    next += v
                } else {
                    omitted++
                }
            }
        }
        frontier = next.distinct()
        d++
    }
    val lay = layoutDagGraph(nodes, edgeList, backSet, density, maxNodeW)
    return DagLayout(lay.nodes, lay.edges, lay.back, lay.width, lay.height, omitted)
}

/**
 * SCC 鸟瞰：Kosaraju 折叠强连通为超级节点（title = 首名 + " (N 个函数)"，tertiary 色），
 * DAG 去重边 → Kahn 最长路分层，入度 Top5（且 >0）为枢纽高亮（对齐 XRefScc + buildScc）。
 * 无环时每个函数各成单成员组件，照样出节点（Exbin 不会隐藏画布）。
 */
private fun buildSccDag(
    sccs: List<List<String>>,
    edges: List<Pair<String, String>>,
    tertiaryColor: Color,
    primaryColor: Color,
    density: Float,
    maxNodeW: Float,
): DagLayout? {
    if (sccs.isEmpty()) return null
    val compOf = HashMap<String, Int>()
    sccs.forEachIndexed { i, c -> c.forEach { compOf[it] = i } }
    val n = sccs.size
    val dagEdges = linkedSetOf<Pair<Int, Int>>()
    edges.forEach { (f, t) ->
        val a = compOf[f]
        val b = compOf[t]
        if (a != null && b != null && a != b) dagEdges += a to b
    }
    val indeg = IntArray(n)
    val adj = Array(n) { ArrayList<Int>() }
    val deg = IntArray(n)
    dagEdges.forEach { (a, b) -> adj[a] += b; deg[b]++; indeg[b]++ }
    val depthArr = IntArray(n)
    val q = ArrayDeque<Int>()
    (0 until n).filter { deg[it] == 0 }.forEach { q.add(it) }
    while (q.isNotEmpty()) {
        val u = q.removeFirst()
        adj[u].forEach { v ->
            if (depthArr[v] < depthArr[u] + 1) depthArr[v] = depthArr[u] + 1
            deg[v]--
            if (deg[v] == 0) q.add(v)
        }
    }
    val hubs = sccs.indices.filter { indeg[it] > 0 }.sortedByDescending { indeg[it] }.take(5).toSet()
    val nodes = sccs.mapIndexed { i, c ->
        val head = c.firstOrNull().orEmpty().ifBlank { "0x0" }
        val label = if (c.size > 1) "$head (" + c.size + " 个函数)" else head
        DagNode(
            label, depthArr[i], if (c.size > 1) tertiaryColor else primaryColor, i in hubs,
            if (c.size > 1) c.sorted() else null,
        )
    }
    return layoutDagGraph(nodes, dagEdges.toList(), emptySet(), density, maxNodeW)
}

/** 调用图 → CFG 画布 JSON（GlobalCfgView extends CfgCanvasView：复用 CFG 画布渲染）。 */
/** 调用图 → CFG JSON 的 LRU 缓存（按 模式/根/深度/上限/规模 作键；UI 线程拼接大 JSON 很贵）。 */
private const val CALLGRAPH_JSON_CACHE_MAX = 6
private val callGraphJsonCache = object : LinkedHashMap<String, String>(4, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
        size > CALLGRAPH_JSON_CACHE_MAX
}

private fun callGraphJsonCacheGet(key: String): String? = synchronized(callGraphJsonCache) { callGraphJsonCache[key] }

private fun callGraphJsonCachePut(key: String, v: String) {
    synchronized(callGraphJsonCache) { callGraphJsonCache[key] = v }
}

private fun callGraphCfgJson(
    sub: List<Pair<String, String>>,
    subEdges: List<Pair<Int, Int>>,
    zh: Boolean,
    sizes: Map<String, Long> = emptyMap(),
): String {
    val outDeg = IntArray(sub.size)
    val inDeg = IntArray(sub.size)
    subEdges.forEach { (a, b) ->
        if (a in sub.indices && b in sub.indices) { outDeg[a]++; inDeg[b]++ }
    }
    val keys = ArrayList<String>(sub.size)
    val used = HashSet<String>()
    val arr = JSONArray()
    sub.forEachIndexed { i, p ->
        var key = p.first.ifBlank { "sub_${i + 1}" }
        if (!used.add(key)) { key = "$key #${i + 1}"; used.add(key) }
        keys += key
        arr.put(
            JSONObject()
                .put("addr", key)
                .put("summary", buildString {
                    // Exbin GlobalCfgView 节点卡：addr · size bytes · 调用 N · 被调 M
                    val addrText = p.second
                    if (addrText.isNotBlank()) append(addrText).append("  ·  ")
                    val sz = sizes[p.first] ?: sizes[key] ?: -1L
                    if (sz > 0) append(sz).append(if (zh) " 字节  ·  " else "B  ·  ")
                    append(if (zh) "调用 " else "out ").append(outDeg[i]).append(" · ").append(if (zh) "被调 " else "in ").append(inDeg[i])
                }),
        )
    }
    val earr = JSONArray()
    subEdges.forEach { (a, b) ->
        if (a in sub.indices && b in sub.indices) {
            earr.put(JSONObject().put("from", keys[a]).put("to", keys[b]))
        }
    }
    return JSONObject().put("basicBlocks", arr).put("edges", earr).toString()
}

/** 全局图强连通分量（Tarjan，迭代版）：返回按簇大小排序的函数名簇。 */
private fun tarjanScc(nodes: List<String>, edges: List<Pair<String, String>>): List<List<String>> {
    val adj = HashMap<String, MutableList<String>>()
    nodes.forEach { adj[it] = mutableListOf() }
    edges.forEach { (f, t) -> if (adj.containsKey(f) && adj.containsKey(t)) adj[f]!!.add(t) }
    val index = HashMap<String, Int>()
    val low = HashMap<String, Int>()
    val onStack = HashSet<String>()
    val stack = ArrayDeque<String>()
    var counter = 0
    val out = mutableListOf<List<String>>()
    // 迭代式 Tarjan（避免深递归栈溢出）
    nodes.forEach { start ->
        if (index.containsKey(start)) return@forEach
        val work = ArrayDeque<Pair<String, Int>>()
        work.addLast(start to 0)
        while (work.isNotEmpty()) {
            val (v, pi) = work.removeLast()
            if (pi == 0) {
                index[v] = counter; low[v] = counter; counter++
                stack.addLast(v); onStack.add(v)
            }
            var recursed = false
            val neighbors = adj[v] ?: emptyList()
            var i = pi
            while (i < neighbors.size) {
                val w = neighbors[i]
                if (!index.containsKey(w)) {
                    work.addLast(v to (i + 1))
                    work.addLast(w to 0)
                    recursed = true
                    break
                } else if (onStack.contains(w)) {
                    low[v] = minOf(low[v] ?: 0, index[w] ?: 0)
                }
                i++
            }
            if (recursed) continue
            if ((low[v] ?: 0) == (index[v] ?: 0)) {
                val comp = mutableListOf<String>()
                while (true) {
                    val w = stack.removeLastOrNull() ?: break
                    onStack.remove(w)
                    comp.add(w)
                    if (w == v) break
                }
                out.add(comp)
            }
            // 回填父节点 low
            work.lastOrNull()?.let { (pv, _) ->
                if (low.containsKey(pv) && low.containsKey(v)) low[pv] = minOf(low[pv] ?: 0, low[v] ?: 0)
            }
        }
    }
    return out
}

@Composable
private fun FuncInfoView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    var locator by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var ran by remember { mutableStateOf(false) }
    var sig by remember { mutableStateOf<JSONObject?>(null) }
    var callers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var callees by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(ws) {
        if (locator.isBlank()) locator = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }
    }

    fun load() {
        val loc = locator.trim().ifBlank { tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName } }
        if (loc.isBlank() || ws.isBlank()) return
        scope.safeLaunch {
            loading = true; error = ""; ran = true
            val r = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val sigR = callMcpTool(context, "taffy_so_func_sig",
                        JSONObject().put("workspaceId", ws).put("locator", loc).put("count", 1))
                    val s = sigR?.optJSONArray("signatures")?.optJSONObject(0)
                    val eng = EngineProvider.get(context)
                    val inR = eng.rzCommand(ws, "", "s $loc; axtj")
                    val outR = eng.rzCommand(ws, "", "s $loc; axfj")
                    Triple(s, parseRzArray(inR) ?: emptyList(), parseRzArray(outR) ?: emptyList())
                }.getOrNull()
            }
            loading = false
            if (r == null) { error = if (zh) "取数失败（定位失败或引擎异常）" else "failed" ; return@safeLaunch }
            sig = r.first; callers = r.second; callees = r.third
            if (sig == null && callers.isEmpty() && callees.isEmpty()) error = if (zh) "无数据：请检查函数名/地址" else "no data"
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "加载" else "Load", loading = loading, onClick = { load() })
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionVa.isNotBlank() || tools.selectedFunctionName.isNotBlank()) {
                locator = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }; load()
            }
            SmallAction(if (zh) "复制摘要" else "Copy", enabled = sig != null || callers.isNotEmpty() || callees.isNotEmpty()) {
                val s = sig
                val sb = StringBuilder()
                sb.append(if (s != null) sigLine(s, zh) else locator).append('\n')
                sb.append(if (zh) "调用者" else "callers").append(" (${callers.size}): ").append(callers.joinToString(", ") { it.optString("from") }).append('\n')
                sb.append(if (zh) "被调用" else "callees").append(" (${callees.size}): ").append(callees.joinToString(", ") { it.optString("to") })
                copyToClipboard(context, sb.toString(), zh)
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = locator, onValueChange = { locator = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            label = { Text(if (zh) "函数名 / 地址" else "symbol / addr", fontSize = AppText.label) },
            placeholder = { Text("JNI_OnLoad 或 0x1234", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
        )
        Spacer(Modifier.size(6.dp))
        // 函数详情页签（对齐 Explorer So FuncDetailActivity：汇编 / 控制流 / 伪C / 交叉引用）
        ScrollableTabRow(
            selectedTabIndex = 0,
            edgePadding = 8.dp,
            containerColor = cs.surface,
            contentColor = cs.primary,
            divider = {},
            modifier = Modifier.fillMaxWidth(),
        ) {
            listOf(
                "disasm" to (if (zh) "汇编" else "Asm"),
                "cfg" to (if (zh) "控制流" else "CFG"),
                "pseudo" to (if (zh) "伪 C" else "PseudoC"),
                "xrefs" to (if (zh) "交叉引用" else "XRef"),
            ).forEach { (k, l) ->
                Tab(
                    selected = false,
                    onClick = { tools.analysisView = k },
                    text = { Text(l, fontSize = AppText.bodyStrong, color = cs.onSurfaceVariant, maxLines = 1) },
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        when {
            loading -> AnalysisLoading()
            error.isNotBlank() && sig == null && callers.isEmpty() && callees.isEmpty() -> AnalysisErrorBanner(error)
            !ran -> AnalysisEmptyState(
                title = if (zh) "函数详情" else "Function detail",
                hint = if (zh) "输入函数名或地址，查看还原签名 / 参数列表 / 调用者 / 被调用者，并可直接跳到汇编、伪 C、CFG。"
                    else "Enter a symbol or address to see signature, params, callers/callees, with jump to disasm/pseudo-C/CFG.",
                primaryLabel = if (zh) "取当前函数" else "Current fn",
                onPrimary = { locator = tools.selectedFunctionVa.ifBlank { tools.selectedFunctionName }; load() },
            )
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val s = sig
                if (s != null) {
                    SigCard(s, zh, context, cs)
                } else {
                    KeyValueCard(zh, listOf((if (zh) "函数" else "fn") to locator.ifBlank { tools.selectedFunctionName }))
                }
                RefBlock(if (zh) "调用者（谁调用它）" else "Callers", callers, "from", cs.primary, zh, context)
                RefBlock(if (zh) "被调用（它调用谁）" else "Callees", callees, "to", cs.tertiary, zh, context)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction(if (zh) "查看汇编" else "Disasm") {
                        tools.selectedFunctionVa = if (locator.startsWith("0x")) locator else tools.selectedFunctionVa
                        tools.selectedFunctionName = if (!locator.startsWith("0x")) locator else tools.selectedFunctionName
                        tools.disasmAddr = locator
                        tools.analysisView = "disasm"
                    }
                    SmallAction(if (zh) "查看伪C" else "Pseudo-C") {
                        tools.decompileTarget = locator
                        tools.analysisView = "pseudo"
                    }
                    SmallAction("CFG") {
                        tools.cfgTarget = locator
                        tools.analysisView = "cfg"
                    }
                    SmallAction(if (zh) "看引用" else "XRefs") {
                        tools.analysisView = "xrefs"
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
//  注释存储 + 分析档位（快速/全量）+ 交叉引用根下钻
//  对齐 Exbin：CommentStore（§5.1 注释）、showAnalysisModeDialog（§3.2 双档分析）、
//  GlobalXRefFragment 的「根下钻」（§6.5）。
// ═══════════════════════════════════════════════════════════════════════════

/** 函数/地址注释的本地存储（SharedPreferences，仅落本地注释库，不写 SO）。 */
private object AnalysisComments {
    private const val PREF = "taffy_analysis_comments"
    private const val KEY = "items"

    data class Entry(val key: String, val text: String)

    fun load(context: android.content.Context): List<Entry> {
        val sp = context.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
        val raw = sp.getString(KEY, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val k = o.optString("key")
            if (k.isBlank()) null else Entry(k, o.optString("text"))
        }
    }

    fun save(context: android.content.Context, list: List<Entry>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("key", it.key).put("text", it.text)) }
        context.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun put(context: android.content.Context, key: String, text: String): List<Entry> {
        val list = load(context).filter { it.key != key }.toMutableList()
        if (text.isNotBlank()) list.add(0, Entry(key, text))
        save(context, list)
        return list
    }

    fun remove(context: android.content.Context, key: String): List<Entry> {
        val list = load(context).filter { it.key != key }
        save(context, list)
        return list
    }
}

@Composable
private fun CommentsView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var items by remember { mutableStateOf(AnalysisComments.load(context)) }
    var target by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(tools.reloadTick) { items = AnalysisComments.load(context) }
    LaunchedEffect(tools.sharedWorkspaceId) {
        if (target.isBlank()) target = tools.selectedFunctionName.ifBlank { tools.selectedFunctionVa }
    }

    val shown = remember(items, filter) {
        if (filter.isBlank()) items else items.filter { it.key.contains(filter, true) || it.text.contains(filter, true) }
    }

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionName.isNotBlank() || tools.selectedFunctionVa.isNotBlank()) {
                target = tools.selectedFunctionName.ifBlank { tools.selectedFunctionVa }
            }
            SmallAction(if (zh) "复制全部" else "Copy all", icon = Icons.Filled.ContentCopy, enabled = items.isNotEmpty()) {
                copyToClipboard(context, items.joinToString("\n") { "${it.key}\t${it.text}" }, zh)
            }
            SmallAction(if (zh) "清空全部" else "Clear all", icon = Icons.Filled.Delete, enabled = items.isNotEmpty()) {
                AnalysisComments.save(context, emptyList()); items = emptyList()
            }
            Text(if (zh) "${items.size} 条注释" else "${items.size} comments",
                style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = target, onValueChange = { target = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            label = { Text(if (zh) "目标（函数名 / 地址）" else "target (fn / addr)", fontSize = AppText.label) },
            placeholder = { Text("sub_1234 或 0x1234", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
        )
        Spacer(Modifier.size(6.dp))
        ToolMonoField(
            value = body, onValueChange = { body = it },
            label = if (zh) "注释内容" else "comment",
            placeholder = if (zh) "记录你的分析结论（只落本地，不写入 SO）" else "your note (local only)",
            minHeight = 64.dp,
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "保存注释" else "Save", icon = Icons.Filled.Save, enabled = target.isNotBlank() && body.isNotBlank()) {
                items = AnalysisComments.put(context, target.trim(), body.trim())
                body = ""
            }
            SmallAction(if (zh) "删除该条" else "Delete", enabled = target.isNotBlank()) {
                items = AnalysisComments.remove(context, target.trim())
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.bodyStrong),
            leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant) },
            placeholder = { Text(if (zh) "搜索注释（按目标 / 内容）" else "search comments (target / text)", style = MaterialTheme.typography.bodySmall.copy(fontSize = AppText.label), color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                if (filter.isNotBlank()) {
                    IconButton(onClick = { filter = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                    }
                }
            },
        )
        Spacer(Modifier.size(8.dp))
        when {
            shown.isEmpty() -> AnalysisEmptyState(
                title = if (zh) "暂无注释" else "No comments",
                hint = if (zh) "给函数或地址写一条注释（例如「这里是签名校验」），只保存在本地注释库，不会修改 SO 文件。"
                    else "Write a note for a function/address; stored locally only, the SO is never modified.",
            )
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEach { e ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(AppShape.md))
                            .background(cs.surfaceContainerHigh)
                            .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MonoLine(e.key, cs.primary, AppText.label)
                            Spacer(Modifier.weight(1f))
                            SmallAction(if (zh) "编辑" else "Edit") { target = e.key; body = e.text }
                            SmallAction(if (zh) "删除" else "Del") { items = AnalysisComments.remove(context, e.key) }
                        }
                        Text(e.text, style = MaterialTheme.typography.bodySmall, fontSize = AppText.body, color = cs.onSurface, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

// ───────────────────────── 分析档位（快速 / 全量） ─────────────────────────

@Composable
private fun AnalyzeModeView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf("") }
    var stats by remember(ws) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var log by remember(ws) { mutableStateOf("") }

    fun collectStats() {
        if (ws.isBlank()) return
        scope.safeLaunch {
            val s = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    // 一次调用跑完 4 条统计：native 每条命令都要重建 RzCore + 全量分析
                    val c = splitJsonChunks(
                        rzText(EngineProvider.get(context).rzCommand(ws, "", "aflj; izj; isj; axtj @ entry0")),
                    )
                    listOf(
                        (if (zh) "函数" else "functions") to "${rzArrayText(c.getOrElse(0) { "[]" }).size}",
                        (if (zh) "字符串" else "strings") to "${rzArrayText(c.getOrElse(1) { "[]" }).size}",
                        (if (zh) "符号" else "symbols") to "${rzArrayText(c.getOrElse(2) { "[]" }).size}",
                        ("entry0 xrefs") to "${rzArrayText(c.getOrElse(3) { "[]" }).size}",
                    )
                }.getOrNull() ?: emptyList()
            }
            stats = s
        }
    }

    fun run(mode: String) {
        if (ws.isBlank()) return
        scope.safeLaunch {
            running = mode
            log = ""
            val cmd = if (mode == "full") "aaaa" else "aa"
            val r = withContext(Dispatchers.IO) {
                runCatchingCancellable { EngineProvider.get(context).rzCommand(ws, "", cmd) }.getOrNull()
            }
            running = ""
            log = if (r == null) (if (zh) "分析命令失败" else "analysis failed")
                else (if (zh) "已执行 $cmd（${if (mode == "full") "全量" else "快速"}分析）" else "ran $cmd")
            collectStats()
        }
    }

    LaunchedEffect(ws) { if (ws.isNotBlank()) collectStats() }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolPageHeader(
            if (zh) "分析档位" else "Analysis depth",
            if (zh) "快速 aa / 全量 aaaa" else "quick aa / full aaaa",
        )
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(if (zh) "分析模式" else "Analysis mode", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            MonoLine(
                if (zh) "快速分析：只做 ELF 结构 / 函数 / 符号（aa），大文件内存紧张时用。"
                else "Quick: ELF structure / functions / symbols only (aa).",
                cs.onSurface, AppText.label,
            )
            MonoLine(
                if (zh) "全量分析：额外做字符串 / 匿名函数 / 交叉引用 / 签名（aaaa），更慢更全。"
                else "Full: also strings / anonymous functions / xrefs / signatures (aaaa).",
                cs.onSurface, AppText.label,
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (zh) "快速分析" else "Quick (aa)", loading = running == "quick", onClick = { run("quick") })
                SmallAction(if (zh) "全量分析" else "Full (aaaa)", loading = running == "full", onClick = { run("full") })
                SmallAction(if (zh) "刷新统计" else "Refresh", onClick = { collectStats(); onRefresh() })
            }
            if (log.isNotBlank()) MonoLine(log, cs.primary, AppText.label)
        }
        if (stats.isNotEmpty()) {
            KeyValueCard(zh, stats)
        }
        AnalysisEmptyState(
            title = if (zh) "分析档位" else "Analysis depth",
            hint = if (zh) "打开 SO 后默认已做基础分析；数据不全时可在此补跑全量分析，再回到各页刷新。"
                else "Basic analysis runs on open; run full analysis here when data looks incomplete.",
        )
    }
}

@Composable
private fun EditCenterView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    // 这些输入必须 rememberSaveable：EditCenterView 挂在 when(view) 分支里，
    // 侧栏切一下视图、或切到别的 tab 就会销毁重组 —— 用户抄好的地址/hex 全丢。
    var tab by rememberSaveable { mutableStateOf("symbol") }

    // 函数改名
    var symLocator by rememberSaveable { mutableStateOf("") }
    var symNew by rememberSaveable { mutableStateOf("") }
    var symOut by remember { mutableStateOf("") }

    // 字符串
    var strAddr by rememberSaveable { mutableStateOf("") }
    var strNew by rememberSaveable { mutableStateOf("") }
    var strOld by rememberSaveable { mutableStateOf("") }
    var strPad by rememberSaveable { mutableStateOf("null_pad") }
    var strOut by remember { mutableStateOf("") }

    // 指令
    var insAddr by rememberSaveable { mutableStateOf("") }
    var insAsm by rememberSaveable { mutableStateOf("") }
    var insOld by rememberSaveable { mutableStateOf("") }
    var insThumb by rememberSaveable { mutableStateOf(false) }
    var insOut by remember { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(ws) {
        if (symLocator.isBlank()) symLocator = tools.selectedFunctionName.ifBlank { tools.selectedFunctionVa }
        if (insAddr.isBlank()) insAddr = tools.selectedFunctionVa.ifBlank { tools.disasmAddr }
    }

    fun run(block: suspend () -> JSONObject?, set: (String) -> Unit) {
        scope.safeLaunch {
            busy = true
            val r = block()
            busy = false
            set(r?.toString(2) ?: (if (zh) "调用失败" else "call failed"))
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        ToolPageHeader(
            if (zh) "编辑中心" else "Edit center",
            if (zh) "函数改名 / 字符串改写 / 指令改写（写回编辑会话）" else "rename / string / insn (write to edit session)",
        )
        Spacer(Modifier.size(6.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TabChip(if (zh) "函数改名" else "Rename", selected = tab == "symbol") { tab = "symbol" }
            TabChip(if (zh) "字符串" else "String", selected = tab == "string") { tab = "string" }
            TabChip(if (zh) "指令" else "Insn", selected = tab == "insn") { tab = "insn" }
            SmallAction(if (zh) "取当前函数" else "Current fn", enabled = tools.selectedFunctionVa.isNotBlank() || tools.selectedFunctionName.isNotBlank()) {
                symLocator = tools.selectedFunctionName.ifBlank { tools.selectedFunctionVa }
                insAddr = tools.selectedFunctionVa.ifBlank { tools.disasmAddr }
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
            if (busy) CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp)
        }
        Spacer(Modifier.size(8.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalysisErrorBanner(if (zh) "写入会修改工作区副本；请先「dryRun 预览」确认，再执行实际写入。破坏性操作会弹二次确认。" else "Writes modify the workspace copy. Preview with dryRun first; destructive ops ask for confirmation.")

            when (tab) {
                "symbol" -> {
                    ToolMonoField(symLocator, { symLocator = it }, if (zh) "符号 / 函数名" else "symbol", "sub_1234", 46.dp)
                    ToolMonoField(symNew, { symNew = it }, if (zh) "新名称" else "new name", "check_license", 46.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallAction("Dry run", enabled = symLocator.isNotBlank() && symNew.isNotBlank(), loading = busy) {
                            run({
                                callMcpTool(context, "taffy_edit_symbol", JSONObject()
                                    .put("workspaceId", ws).put("op", "rename").put("locator", symLocator.trim())
                                    .put("name", symNew.trim()).put("dryRun", true))
                            }) { symOut = it }
                        }
                        SmallAction(if (zh) "执行改名" else "Apply", enabled = symLocator.isNotBlank() && symNew.isNotBlank()) {
                            pending = {
                                run({
                                    callMcpTool(context, "taffy_edit_symbol", JSONObject()
                                        .put("workspaceId", ws).put("op", "rename").put("locator", symLocator.trim())
                                        .put("name", symNew.trim()).put("dryRun", false))
                                }) { symOut = it }
                            }
                        }
                    }
                    if (symOut.isNotBlank()) ToolResultBlock(if (zh) "结果" else "Result", symOut, zh = zh, onCopy = { copyToClipboard(context, symOut, zh) })
                }
                "string" -> {
                    ToolMonoField(strAddr, { strAddr = it }, if (zh) "字符串地址 (0x…)" else "string addr", "0x1234", 46.dp)
                    ToolMonoField(strOld, { strOld = it }, if (zh) "当前字符串（CAS 校验，可空）" else "expected (CAS)", "旧内容", 46.dp)
                    ToolMonoField(strNew, { strNew = it }, if (zh) "新字符串" else "new text", "新内容", 46.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("null_pad" to (if (zh) "NUL 填充" else "NUL pad"), "space_pad" to (if (zh) "空格填充" else "space pad"), "none" to (if (zh) "不填充" else "none")).forEach { (k, l) ->
                            SmallAction(l, active = strPad == k) { strPad = k }
                        }
                    }
                    SmallAction(if (zh) "写入字符串" else "Apply", enabled = strAddr.isNotBlank() && strNew.isNotBlank()) {
                        pending = {
                            run({
                                callMcpTool(context, "taffy_native_patch_string", JSONObject()
                                    .put("workspaceId", ws).put("address", strAddr.trim()).put("newText", strNew)
                                    .put("expectedText", strOld).put("padMode", strPad))
                            }) { strOut = it }
                        }
                    }
                    if (strOut.isNotBlank()) ToolResultBlock(if (zh) "结果" else "Result", strOut, zh = zh, onCopy = { copyToClipboard(context, strOut, zh) })
                }
                else -> {
                    ToolMonoField(insAddr, { insAddr = it }, if (zh) "指令地址 (0x…)" else "insn addr", "0x1234", 46.dp)
                    ToolMonoField(insOld, { insOld = it }, if (zh) "当前字节 hex（CAS，强烈建议填）" else "expected hex (CAS)", "D2800540", 46.dp)
                    ToolMonoField(insAsm, { insAsm = it }, if (zh) "新汇编（; 分隔多条）" else "new asm", "mov x0, #0; ret", 64.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SmallAction("Thumb", active = insThumb) { insThumb = !insThumb }
                        SmallAction(if (zh) "NOP 填充" else "NOP fill", enabled = insAddr.isNotBlank()) {
                            pending = {
                                run({
                                    callMcpTool(context, "taffy_native_patch_instructions", JSONObject()
                                        .put("workspaceId", ws).put("address", insAddr.trim()).put("asm", "nop")
                                        .put("expectedHex", insOld).put("thumb", insThumb))
                                }) { insOut = it }
                            }
                        }
                        SmallAction(if (zh) "汇编并写入" else "Apply", enabled = insAddr.isNotBlank() && insAsm.isNotBlank()) {
                            pending = {
                                run({
                                    callMcpTool(context, "taffy_native_patch_instructions", JSONObject()
                                        .put("workspaceId", ws).put("address", insAddr.trim()).put("asm", insAsm)
                                        .put("expectedHex", insOld).put("thumb", insThumb))
                                }) { insOut = it }
                            }
                        }
                    }
                    if (insOut.isNotBlank()) ToolResultBlock(if (zh) "结果" else "Result", insOut, zh = zh, onCopy = { copyToClipboard(context, insOut, zh) })
                }
            }

            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(AppShape.md))
                    .background(cs.surfaceContainerHigh)
                    .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(if (zh) "写入约束" else "Write constraints", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
                MonoLine(if (zh) "· 改名：优先复用字符串表内同名/等长覆盖/尾部空闲区追加，布局不允许时返回 UNSUPPORTED_LAYOUT。" else "· rename: reuse/shorten/in-place append; UNSUPPORTED_LAYOUT otherwise.", cs.onSurface, AppText.label)
                MonoLine(if (zh) "· 字符串：新内容更长会覆盖后续数据，请先确认空间（参照 Exbin 提示）。" else "· string: longer text overwrites following data — verify space first.", cs.onSurface, AppText.label)
                MonoLine(if (zh) "· 指令：重汇编后按 CAS 校验原字节，不匹配则拒绝写入，避免破坏后续指令。" else "· insn: CAS-checked; mismatched bytes are refused.", cs.onSurface, AppText.label)
            }
        }
    }

    val p = pending
    if (p != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (zh) "确认写入？" else "Confirm write?") },
            text = { Text(if (zh) "该操作会修改工作区中的 SO 副本，可能不可逆。确认继续？" else "This modifies the workspace SO copy and may be irreversible. Continue?") },
            confirmButton = { TextButton(onClick = { p(); pending = null }) { Text(if (zh) "写入" else "Write", color = cs.error) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(if (zh) "取消" else "Cancel") } },
        )
    }
}

// ───────────────────────── 全局伪 C（批量反编译） ─────────────────────────

@Composable
private fun GlobalPseudoCView(tools: ToolPagesState, zh: Boolean, context: android.content.Context, onRefresh: () -> Unit) {
    val ws = tools.sharedWorkspaceId
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf("5") }
    var startIndex by remember { mutableStateOf("0") }
    var filter by rememberSaveable { mutableStateOf("") }
    var outFile by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var okCount by remember { mutableStateOf(0) }
    var failCount by remember { mutableStateOf(0) }
    var failReasons by remember { mutableStateOf("") }

    fun gen() {
        if (ws.isBlank()) return
        scope.safeLaunch {
            loading = true; error = ""; text = ""
            val r = callMcpTool(context, "taffy_so_pseudoc_batch", JSONObject()
                .put("workspaceId", ws)
                .put("count", count.toIntOrNull()?.coerceIn(1, 30) ?: 5)
                .put("startIndex", startIndex.toIntOrNull()?.coerceIn(0, 100000) ?: 0)
                .put("filter", filter.trim())
                .put("outFile", outFile.trim()))
            loading = false
            if (r == null) { error = if (zh) "引擎未就绪" else "engine not ready"; return@safeLaunch }
            if (!r.optBoolean("ok", true)) { error = r.optString("error").ifBlank { r.optString("note") }; return@safeLaunch }
            okCount = r.optInt("generated", r.optInt("succeeded", r.optInt("okCount", 0)))
            failCount = r.optInt("failed", r.optInt("failCount", 0))
            val fns = r.optJSONArray("functions")
            val reasons = StringBuilder()
            if (fns != null) {
                for (i in 0 until fns.length()) {
                    val f = fns.optJSONObject(i) ?: continue
                    if (!f.optBoolean("ok", true)) {
                        reasons.append("• ").append(f.optString("function").ifBlank { f.optString("addr") })
                        f.optString("error").ifBlank { null }?.let { reasons.append(" — ").append(it) }
                        reasons.append('\n')
                    }
                }
            }
            failReasons = reasons.toString().trimEnd()
            text = r.optString("combined").cleanNull().ifBlank { r.optString("text").cleanNull() }.ifBlank {
                r.optString("outPath").cleanNull().let { if (it.isNotBlank()) (if (zh) "已写入文件：$it" else "written to $it") else "" }
            }
            if (text.isBlank()) error = if (zh) {
                if (failCount > 0) "未生成内容：$failCount 个函数反编译失败（导入桩 sym.imp.* 无函数体，已默认跳过）"
                else "未生成内容"
            } else "nothing generated"
        }
    }

    if (ws.isBlank()) return NeedWorkspace(zh)

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction(if (zh) "生成伪C" else "Generate", icon = Icons.Filled.PlayArrow, loading = loading, onClick = { gen() })
            SmallAction(if (zh) "复制" else "Copy", icon = Icons.Filled.ContentCopy, enabled = text.isNotBlank()) { copyToClipboard(context, text, zh) }
            if (okCount > 0 || failCount > 0) {
                TypeBadge(if (zh) "成功 $okCount" else "ok $okCount", cs.primary)
                if (failCount > 0) TypeBadge(if (zh) "失败 $failCount" else "fail $failCount", cs.error)
            }
            SmallAction(if (zh) "刷新" else "Refresh", icon = Icons.Filled.Refresh, onClick = onRefresh)
        }
        Spacer(Modifier.size(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = count, onValueChange = { count = it }, singleLine = true,
                modifier = Modifier.width(84.dp).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "个数" else "count", fontSize = AppText.label) },
            )
            OutlinedTextField(
                value = startIndex, onValueChange = { startIndex = it }, singleLine = true,
                modifier = Modifier.width(84.dp).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "起始" else "start", fontSize = AppText.label) },
            )
            OutlinedTextField(
                value = filter, onValueChange = { filter = it }, singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                shape = RoundedCornerShape(AppShape.sm),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
                label = { Text(if (zh) "函数名过滤" else "filter", fontSize = AppText.label) },
                placeholder = { Text("JNI_", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
            )
        }
        Spacer(Modifier.size(6.dp))
        OutlinedTextField(
            value = outFile, onValueChange = { outFile = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            shape = RoundedCornerShape(AppShape.sm),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.bodyStrong),
            label = { Text(if (zh) "输出文件名（可选，写入 pseudoc-out/）" else "out file (optional)", fontSize = AppText.label) },
            placeholder = { Text("all_functions.c", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label), color = cs.onSurfaceVariant) },
        )
        Spacer(Modifier.size(8.dp))
        when {
            loading -> AnalysisLoading()
            error.isNotBlank() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AnalysisErrorBanner(error)
                if (failReasons.isNotBlank()) {
                    Text(if (zh) "失败明细" else "Failures", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.error)
                    MonoLine(failReasons, cs.onSurfaceVariant, AppText.label)
                }
            }
            text.isBlank() -> AnalysisEmptyState(
                title = if (zh) "全局伪 C" else "Global pseudo-C",
                hint = if (zh) "批量把多个函数反编译为伪 C（默认前 5 个，上限 30），用于快速通读 SO 主要逻辑；可用函数名子串过滤，或指定文件名把结果合并落盘。"
                    else "Batch-decompile functions to pseudo-C (default 5, max 30) to read a SO quickly; filter by name or write merged output to a file.",
                primaryLabel = if (zh) "生成前 5 个" else "First 5", onPrimary = { gen() },
            )
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolResultBlock(if (zh) "合并伪 C" else "Merged pseudo-C", text, zh = zh, onCopy = { copyToClipboard(context, text, zh) })
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(AppShape.md))
                        .background(cs.surfaceContainerHigh)
                        .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MonoLine(if (zh) "· 单个函数失败不会中断整体（结果里会标注失败项）。" else "· A failing function does not abort the batch.", cs.onSurface, AppText.label)
                    MonoLine(if (zh) "· 需要 rizin-ghidra 后端支持 pdg；不可用时个别函数会失败。" else "· Requires the rizin-ghidra (pdg) backend.", cs.onSurface, AppText.label)
                }
            }
        }
    }
}

// ───────────────────────── 字符串详情弹窗（对齐 Exbin §4.6 dialog_string_detail） ─────────────────────────

@Composable
private fun StringDetailDialog(
    row: AnalysisRow,
    ws: String,
    zh: Boolean,
    context: android.content.Context,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var refs by remember(row) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loadingRefs by remember(row) { mutableStateOf(false) }

    LaunchedEffect(row, ws) {
        if (ws.isBlank() || row.va.isBlank()) return@LaunchedEffect
        loadingRefs = true
        refs = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                parseRzArray(EngineProvider.get(context).rzCommand(ws, "", "s ${row.va}; axtj")) ?: emptyList()
            }.getOrDefault(emptyList())
        }
        loadingRefs = false
    }

    val fullText = row.text
    val hexBytes = remember(row) {
        fullText.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHigh)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.DataObject, null, tint = cs.primary, modifier = Modifier.size(15.dp))
                Text(if (zh) "字符串详情" else "String detail", style = MaterialTheme.typography.bodySmall, fontSize = AppText.bodyStrong, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(if (zh) "关闭" else "Close", fontSize = AppText.label) }
            }
            MonoLine(row.va.ifBlank { "--" } + (row.meta.takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: ""), cs.onSurfaceVariant, AppText.label)

            DetailBlock(if (zh) "完整字符串" else "Full string", fullText.ifBlank { "—" })
            DetailBlock(if (zh) "原始字节 (hex)" else "Raw bytes (hex)", hexBytes.ifBlank { "—" })

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (loadingRefs) (if (zh) "被引用位置（加载中…）" else "References (loading…)")
                    else (if (zh) "被引用位置 (${refs.size})" else "References (${refs.size})"),
                    style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant,
                )
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(AppShape.md))
                        .background(cs.surfaceContainerHighest)
                        .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (refs.isEmpty()) MonoLine(if (zh) "（无引用 / 未分析）" else "(none)", cs.onSurfaceVariant, AppText.label)
                    refs.take(10).forEach { r ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonoLine(r.optString("from"), cs.primary, AppText.label)
                            val ty = r.optString("type")
                            if (ty.isNotBlank()) TypeBadge(ty, cs.onSurfaceVariant)
                            val op = r.optString("opcode")
                            if (op.isNotBlank()) Text(op, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), fontSize = AppText.label, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (zh) "复制字符串" else "Copy string", onClick = { copyToClipboard(context, fullText, zh) })
                SmallAction(if (zh) "复制 hex" else "Copy hex", onClick = { copyToClipboard(context, hexBytes, zh) })
                SmallAction(if (zh) "复制地址" else "Copy addr", enabled = row.va.isNotBlank(), onClick = { copyToClipboard(context, row.va, zh) })
            }
        }
    }
}

@Composable
private fun DetailBlock(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppShape.md))
                .background(cs.surfaceContainerHighest)
                .border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(AppShape.md))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .heightIn(max = 160.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(body, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), fontSize = AppText.label, color = cs.onSurface, lineHeight = 15.sp)
        }
    }
}


// ═══════════════════════════════════════════════════════════════════════════
//  SCC 图形画布（自绘，对齐 Exbin §6.5 GlobalXRefFragment 的「SCC 鸟瞰」）
//  缩点 → 分层布局 → DrawScope 绘制（Composable 与 PNG 导出共用同一套绘制）
// ═══════════════════════════════════════════════════════════════════════════

/** 统一的导出目录（外部私有 exports/，同时被 FileProvider 暴露以便分享）。 */
internal fun exportsDir(context: android.content.Context): java.io.File =
    java.io.File(context.getExternalFilesDir(null), "exports").apply { mkdirs() }

/** 分享一个导出文件（FileProvider + ACTION_SEND）。 */
private fun shareExportFile(context: android.content.Context, f: java.io.File, zh: Boolean) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        val mime = when {
            f.name.endsWith(".png", true) -> "image/png"
            f.name.endsWith(".csv", true) -> "text/csv"
            else -> "text/plain"
        }
        val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = mime
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(i, if (zh) "分享导出文件" else "Share export"))
    }.onFailure {
        android.widget.Toast.makeText(context, if (zh) "分享失败：${it.message}" else "share failed", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** 打开一个导出文件。 */
private fun openExportFile(context: android.content.Context, f: java.io.File, zh: Boolean) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        val mime = when {
            f.name.endsWith(".png", true) -> "image/png"
            f.name.endsWith(".csv", true) -> "text/csv"
            else -> "text/plain"
        }
        val i = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(i)
    }.onFailure {
        android.widget.Toast.makeText(context, if (zh) "无法打开：${it.message}" else "cannot open", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** 把一段 DrawScope 绘制渲染成 PNG 并写入 exports/，返回文件绝对路径。 */
internal fun exportDrawToPng(
    context: android.content.Context,
    fileName: String,
    widthPx: Int,
    heightPx: Int,
    density: androidx.compose.ui.unit.Density,
    draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
): String? = runCatching {
    val w = widthPx.coerceIn(64, 8192)
    val h = heightPx.coerceIn(64, 8192)
    val bmp = androidx.compose.ui.graphics.ImageBitmap(w, h)
    val canvas = androidx.compose.ui.graphics.Canvas(bmp)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        density,
        androidx.compose.ui.unit.LayoutDirection.Ltr,
        canvas,
        androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat()),
    ) { draw() }
    val f = java.io.File(exportsDir(context), fileName)
    f.outputStream().use { out -> bmp.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out) }
    f.absolutePath
}.getOrNull()

// ══════════════════ 全局调用图 · 图形画布（对标 Exbin GlobalCfgView） ══════════════════

private class CgNode(
    val name: String,
    val addr: String,
    var level: Int,
    var x: Float,
    var y: Float,
    val w: Float,
    val h: Float,
) {
    val left: Float get() = x - w / 2f
    val right: Float get() = x + w / 2f
    val top: Float get() = y - h / 2f
    val bottom: Float get() = y + h / 2f
    fun contains(px: Float, py: Float): Boolean = px in left..right && py in top..bottom
}

private class CgLayout(
    val nodes: List<CgNode>,
    val edges: List<Pair<Int, Int>>,
    val width: Float,
    val height: Float,
)

/** 邻域（Ego）：以 root 为中心，双向（调用者 + 被调用者）BFS 展开 depth 层。 */
private fun buildEgoSubgraph(
    nodes: List<JSONObject>,
    edges: List<Pair<String, String>>,
    root: String,
    depth: Int,
    maxNodes: Int,
    dir: String,
): Pair<List<Pair<String, String>>, List<Pair<Int, Int>>> {
    if (nodes.isEmpty()) return emptyList<Pair<String, String>>() to emptyList<Pair<Int, Int>>()
    val addrOf = HashMap<String, String>()
    val all = ArrayList<String>(nodes.size)
    nodes.forEach { o ->
        val nm = o.optString("name").ifBlank { hexAddr(o.opt("offset") ?: o.opt("id")) }
        if (nm.isBlank()) return@forEach
        all.add(nm)
        addrOf[nm] = hexAddr(o.opt("offset") ?: o.opt("id"))
    }
    val valid = all.toHashSet()
    val outAdj = HashMap<String, MutableList<String>>()
    val inAdj = HashMap<String, MutableList<String>>()
    edges.forEach { (f, t) ->
        if (f == t || f !in valid || t !in valid) return@forEach
        outAdj.getOrPut(f) { ArrayList() }.add(t)
        inAdj.getOrPut(t) { ArrayList() }.add(f)
    }
    // root 可能是 hex 地址（形如 "0x16c8"），而图节点名是函数名（如 sym.JNI_OnLoad）——
    // 旧实现只按名字比对，导致「图形化/邻域」恒空。这里补一层地址匹配（节点 offset == root 的数值）。
    val rootVa = parseCfgAddr(root).takeIf { it > 0L }
    val byVa = if (rootVa != null) {
        nodes.firstOrNull { it.optLong("offset", -1L) == rootVa }?.let { nd ->
            nd.optString("name").ifBlank { hexAddr(nd.opt("offset")) }
        }
    } else null
    val center = all.firstOrNull { it == root }
        ?: (byVa ?: "").takeIf { it.isNotBlank() }
        ?: all.firstOrNull { it.contains(root, true) }
        ?: (if (root.isBlank()) all.firstOrNull { (inAdj[it]?.size ?: 0) == 0 } ?: all.firstOrNull() else null)
    if (center.isNullOrBlank()) return emptyList<Pair<String, String>>() to emptyList<Pair<Int, Int>>()
    val seen = LinkedHashSet<String>()
    seen.add(center)
    var frontier = listOf(center)
    val cap = maxNodes.coerceIn(10, 400)
    repeat(depth.coerceIn(1, 6)) {
        val next = ArrayList<String>()
        frontier.forEach { u ->
            if (dir != "callers") (outAdj[u] ?: emptyList()).forEach { v -> if (seen.size < cap && seen.add(v)) next.add(v) }
            if (dir != "callees") (inAdj[u] ?: emptyList()).forEach { v -> if (seen.size < cap && seen.add(v)) next.add(v) }
        }
        if (next.isEmpty()) return@repeat
        frontier = next
    }
    val sel = seen.toList()
    val idx = HashMap<String, Int>(sel.size * 2)
    sel.forEachIndexed { i, n -> idx[n] = i }
    val sub = sel.map { it to (addrOf[it] ?: "") }
    val subEdges = ArrayList<Pair<Int, Int>>()
    edges.forEach { (f, t) ->
        val a = idx[f]
        val b = idx[t]
        if (a != null && b != null && a != b) subEdges.add(a to b)
    }
    return sub to subEdges
}

/** 用迭代 DFS 把边分成「树边」与「交叉边」（对齐 Explorer So 的三种边路由风格）。 */
private fun classifyCallEdges(n: Int, edges: List<Pair<Int, Int>>): Pair<HashSet<Int>, HashSet<Int>> {
    val adj = Array(n) { ArrayList<Int>() }
    edges.forEachIndexed { i, e -> if (e.first in 0 until n && e.second in 0 until n && e.first != e.second) adj[e.first].add(i) }
    val color = IntArray(n)
    val tree = HashSet<Int>()
    for (s in 0 until n) {
        if (color[s] != 0) continue
        color[s] = 1
        val stack = ArrayDeque<Int>()
        stack.addLast(s)
        while (stack.isNotEmpty()) {
            val u = stack.last()
            var advanced = false
            for (ei in adj[u]) {
                val v = edges[ei].second
                if (color[v] == 0) {
                    color[v] = 1
                    tree.add(ei)
                    stack.addLast(v)
                    advanced = true
                    break
                }
            }
            if (!advanced) {
                color[u] = 2
                stack.removeLast()
            }
        }
    }
    val cross = HashSet<Int>()
    for (i in edges.indices) if (i !in tree) cross.add(i)
    return tree to cross
}

/** 按模式（hot / root / full）过滤出子图；节点索引化。 */
private fun buildCallSubgraph(
    nodes: List<JSONObject>,
    edges: List<Pair<String, String>>,
    mode: String,
    root: String,
    depth: Int,
    maxNodes: Int,
): Pair<List<Pair<String, String>>, List<Pair<Int, Int>>> {
    if (nodes.isEmpty()) return emptyList<Pair<String, String>>() to emptyList<Pair<Int, Int>>()
    val addrOf = HashMap<String, String>()
    val all = ArrayList<String>(nodes.size)
    nodes.forEach { o ->
        val nm = o.optString("name").ifBlank { hexAddr(o.opt("offset") ?: o.opt("id")) }
        if (nm.isBlank()) return@forEach
        all.add(nm)
        addrOf[nm] = hexAddr(o.opt("offset") ?: o.opt("id"))
    }
    val outAdj = HashMap<String, MutableList<String>>()
    val inDeg = HashMap<String, Int>()
    all.forEach { inDeg[it] = 0 }
    edges.forEach { (f, t) ->
        if (f == t || !inDeg.containsKey(f) || !inDeg.containsKey(t)) return@forEach
        outAdj.getOrPut(f) { ArrayList() }.add(t)
        inDeg[t] = (inDeg[t] ?: 0) + 1
    }
    fun deg(n: String): Int = (outAdj[n]?.size ?: 0) + (inDeg[n] ?: 0)
    // 完整模式：语义上是「全量」，但 Compose 画布的每帧绘制成本随节点/边数线性增长
    //（几千节点 + 上万条边 ≈ 每帧几十毫秒 → 手势完全失灵，即用户报告的「切完整模式后图控制不了」），
    // 因此交互画布的上限收到 1500（Exbin 用的是自绘 View + dotMode，能扛 50000）；被截断时统计行的
    //「显示 N/总数」会如实标出。用户显式填了更大的值则按其值（最多 5000）。
    val cap = if (mode == "full") {
        (if (maxNodes <= 120) 400 else maxNodes).coerceIn(100, 5000)
    } else {
        maxNodes.coerceIn(10, 2000)
    }
    val picked: List<String> = when (mode) {
        "full" -> all.take(cap)
        "root" -> {
            val r = root.ifBlank { all.firstOrNull { (inDeg[it] ?: 0) == 0 } ?: all.firstOrNull() }.orEmpty()
            if (r.isBlank()) all.take(cap) else {
                val seen = LinkedHashSet<String>()
                seen.add(r)
                var frontier = listOf(r)
                repeat(depth.coerceIn(1, 8)) {
                    val next = ArrayList<String>()
                    frontier.forEach { u -> outAdj[u]?.forEach { v -> if (seen.add(v)) next.add(v) } }
                    frontier = next
                }
                seen.toList()
            }
        }
        else -> pickHotNodes(edges, inDeg, cap, ::deg).ifEmpty { all.sortedByDescending { deg(it) }.take(cap) }
    }
    val selected: List<String> = if (picked.size > cap) picked.take(cap) else picked
    val idx = HashMap<String, Int>(selected.size * 2)
    selected.forEachIndexed { i, n -> idx[n] = i }
    val sub = selected.map { it to (addrOf[it] ?: "") }
    val subEdges = ArrayList<Pair<Int, Int>>()
    edges.forEach { (f, t) ->
        val a = idx[f]
        val b = idx[t]
        if (a != null && b != null && a != b) subEdges.add(a to b)
    }
    return sub to subEdges
}

/** 分层布局：level 由调用关系松弛求得；TB 层沿 y、LR 层沿 x。 */
private fun layoutCallGraph(
    sub: List<Pair<String, String>>,
    edges: List<Pair<Int, Int>>,
    dir: String,
    density: Float,
): CgLayout {
    val n = sub.size
    if (n == 0) return CgLayout(emptyList(), emptyList(), 0f, 0f)
    val paint = Paint().apply { isAntiAlias = true; typeface = Typeface.MONOSPACE; textSize = 10f * density }
    val padX = 8f * density
    val minW = 70f * density
    val maxW = 230f * density
    val nodeH = 30f * density
    val gapLane = 16f * density
    val gapLayer = 60f * density
    val tb = dir != "LR"
    val w = FloatArray(n) { max(minW, min(paint.measureText(sub[it].first) + padX * 2f, maxW)) }
    val sizeCross = FloatArray(n) { if (tb) w[it] else nodeH }
    val sizeMain = FloatArray(n) { if (tb) nodeH else w[it] }
    val level = IntArray(n) { 0 }
    repeat(n.coerceAtMost(120)) {
        var changed = false
        edges.forEach { (u, v) ->
            if (u in 0 until n && v in 0 until n && level[v] < level[u] + 1) { level[v] = level[u] + 1; changed = true }
        }
        if (!changed) return@repeat
    }
    val maxL = level.maxOrNull() ?: 0
    val layers = ArrayList<MutableList<Int>>(maxL + 1)
    for (l in 0..maxL) layers.add(ArrayList())
    for (i in 0 until n) layers[level[i]].add(i)
    layers.forEach { l -> l.sortBy { sub[it].first } }
    val layerW = FloatArray(layers.size)
    layers.forEachIndexed { li, l ->
        var acc = 0f
        l.forEach { i -> acc += sizeCross[i] + gapLane }
        layerW[li] = if (l.isEmpty()) 0f else acc - gapLane
    }
    val maxLayerW = layerW.maxOrNull() ?: 0f
    val cross = FloatArray(n)
    val main = FloatArray(n)
    var pos = 0f
    layers.forEachIndexed { li, l ->
        val maxMain = l.maxOfOrNull { sizeMain[it] } ?: 0f
        var cursor = (maxLayerW - layerW[li]) / 2f
        l.forEach { i ->
            cross[i] = cursor + sizeCross[i] / 2f
            cursor += sizeCross[i] + gapLane
            main[i] = pos + maxMain / 2f
        }
        pos += maxMain + gapLayer
    }
    val nodes = ArrayList<CgNode>(n)
    for (i in 0 until n) {
        val nm = sub[i].first
        val addr = sub[i].second
        if (tb) nodes.add(CgNode(nm, addr, level[i], cross[i], main[i], w[i], nodeH))
        else nodes.add(CgNode(nm, addr, level[i], main[i], cross[i], w[i], nodeH))
    }
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    nodes.forEach { nd ->
        minX = min(minX, nd.left)
        maxX = max(maxX, nd.right)
        minY = min(minY, nd.top)
        maxY = max(maxY, nd.bottom)
    }
    if (minX > maxX) return CgLayout(nodes, edges, 0f, 0f)
    val cx = (minX + maxX) / 2f
    val cy = (minY + maxY) / 2f
    nodes.forEach { it.x -= cx; it.y -= cy }
    return CgLayout(nodes, edges, maxX - minX, maxY - minY)
}

private fun cgFitText(paint: Paint, text: String, maxWidth: Float): String {
    if (text.isEmpty() || maxWidth <= 0f) return ""
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1) {
        val c = text.take(end) + "…"
        if (paint.measureText(c) <= maxWidth) return c
        end--
    }
    return ""
}

private fun DrawScope.cgArrowHead(tip: Offset, from: Offset, color: Color, sizePx: Float) {
    var dx = tip.x - from.x
    var dy = tip.y - from.y
    var len = kotlin.math.sqrt(dx * dx + dy * dy)
    if (len < 0.001f) {
        dx = 0f
        dy = 1f
        len = 1f
    }
    val ux = dx / len
    val uy = dy / len
    val px = -uy
    val py = ux
    val bx = tip.x - ux * sizePx
    val by = tip.y - uy * sizePx
    val path = Path()
    path.moveTo(tip.x, tip.y)
    path.lineTo(bx + px * sizePx * 0.5f, by + py * sizePx * 0.5f)
    path.lineTo(bx - px * sizePx * 0.5f, by - py * sizePx * 0.5f)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawCgScene(
    layout: CgLayout,
    colors: androidx.compose.material3.ColorScheme,
    density: Float,
    scale: Float,
    pan: Offset,
    viewportSize: Size,
    selected: Int,
    findQ: String,
    dir: String,
    route: String,
) {
    val sc = scale
    val originX = viewportSize.width / 2f + pan.x
    val originY = viewportSize.height / 2f + pan.y
    fun px(v: Float) = v * sc + originX
    fun py(v: Float) = v * sc + originY
    val edgeColor = colors.outlineVariant
    val selColor = colors.primary
    val hitColor = AppPalette.orange
    val scl = sc.coerceIn(0.5f, 2f)
    val strokeW = max(1f, 1.1f * density * scl)
    layout.edges.forEach { (u, v) ->
        val a = layout.nodes.getOrNull(u) ?: return@forEach
        val b = layout.nodes.getOrNull(v) ?: return@forEach
        val dx = b.x - a.x
        val dy = b.y - a.y
        val horiz = kotlin.math.abs(dx) >= kotlin.math.abs(dy)
        val p0 = if (horiz) Offset(if (dx >= 0) a.right else a.left, a.y) else Offset(a.x, if (dy >= 0) a.bottom else a.top)
        val p1 = if (horiz) Offset(if (dx >= 0) b.left else b.right, b.y) else Offset(b.x, if (dy >= 0) b.top else b.bottom)
        val path = Path()
        path.moveTo(px(p0.x), py(p0.y))
        when (route) {
            "straight" -> path.lineTo(px(p1.x), py(p1.y))
            "ortho" -> {
                if (dir != "LR") {
                    val my = (p0.y + p1.y) / 2f
                    path.lineTo(px(p0.x), py(my)); path.lineTo(px(p1.x), py(my)); path.lineTo(px(p1.x), py(p1.y))
                } else {
                    val mx = (p0.x + p1.x) / 2f
                    path.lineTo(px(mx), py(p0.y)); path.lineTo(px(mx), py(p1.y)); path.lineTo(px(p1.x), py(p1.y))
                }
            }
            else -> {
                if (dir != "LR") {
                    val my = (p0.y + p1.y) / 2f
                    path.cubicTo(px(p0.x), py(my), px(p1.x), py(my), px(p1.x), py(p1.y))
                } else {
                    val mx = (p0.x + p1.x) / 2f
                    path.cubicTo(px(mx), py(p0.y), px(mx), py(p1.y), px(p1.x), py(p1.y))
                }
            }
        }
        drawPath(path, edgeColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
        cgArrowHead(Offset(px(p1.x), py(p1.y)), Offset(px(p0.x), py(p0.y)), edgeColor, max(4f, 6f * density * scl))
    }
    val paint = Paint().apply {
        isAntiAlias = true
        typeface = Typeface.MONOSPACE
        textSize = (9.5f * density * sc).coerceIn(7f, 26f)
    }
    val showText = sc >= 0.42f
    layout.nodes.forEachIndexed { i, nd ->
        val isSel = i == selected
        val hit = findQ.isNotBlank() && nd.name.contains(findQ, true)
        val stroke = when {
            isSel -> selColor
            hit -> hitColor
            else -> colors.outlineVariant
        }
        val tl = Offset(px(nd.left), py(nd.top))
        val sz = Size(nd.w * sc, nd.h * sc)
        val cr = CornerRadius(7f * density * sc)
        drawRoundRect(colors.surfaceContainerHigh, tl, sz, cr)
        drawRoundRect(stroke, tl, sz, cr, style = Stroke(width = if (isSel || hit) strokeW * 1.8f else strokeW))
        if (showText) {
            val avail = nd.w * sc - 10f * density
            if (avail > 12f) {
                paint.color = (if (isSel) selColor else colors.onSurface).toArgb()
                val label = cgFitText(paint, nd.name, avail)
                drawIntoCanvas { c ->
                    c.nativeCanvas.drawText(label, px(nd.x) - paint.measureText(label) / 2f, py(nd.y) + paint.textSize * 0.34f, paint)
                }
            }
        }
    }
}

@Composable
private fun CallGraphCanvas(
    sub: List<Pair<String, String>>,
    edges: List<Pair<Int, Int>>,
    dir: String,
    findQ: String,
    zh: Boolean,
    route: String = "curve",
    modifier: Modifier = Modifier,
    focusToken: Int = 0,
    focusIndex: Int = -1,
) {
    val density = LocalDensity.current.density
    val cs = MaterialTheme.colorScheme
    val layout = remember(sub, edges, dir, density) { layoutCallGraph(sub, edges, dir, density) }
    var scale by remember(layout) { mutableStateOf(1f) }
    var pan by remember(layout) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember(layout) { mutableStateOf(-1) }
    var fitted by remember(layout) { mutableStateOf(false) }

    fun applyFit() {
        if (viewport.width <= 0 || viewport.height <= 0 || layout.nodes.isEmpty()) return
        val w = layout.width + 60f
        val h = layout.height + 60f
        // LR 方向下图整体很高，缩放下限过大会让内容远超视口、只剩空白；放宽到 0.02。
        scale = min(viewport.width / w, viewport.height / h).coerceIn(0.02f, 2.5f)
        pan = Offset.Zero
    }
    LaunchedEffect(layout, viewport) {
        if (!fitted && viewport.width > 0 && layout.nodes.isNotEmpty()) {
            applyFit()
            fitted = true
        }
    }

    LaunchedEffect(focusToken) {
        if (focusToken > 0 && focusIndex in layout.nodes.indices) {
            selected = focusIndex
            val nd = layout.nodes[focusIndex]
            pan = Offset(-nd.x * scale, -nd.y * scale)
        }
    }


    val shape = RoundedCornerShape(AppShape.md)
    Box(
        modifier
            .clip(shape)
            .background(cs.surfaceContainerLow)
            .border(BorderStroke(1.dp, cs.outlineVariant), shape)
            .onSizeChanged { viewport = it }
            .pointerInput(layout) {
                detectTapGestures(onDoubleTap = { applyFit() }) { pos ->
                    val ox = viewport.width / 2f + pan.x
                    val oy = viewport.height / 2f + pan.y
                    val wx = (pos.x - ox) / scale
                    val wy = (pos.y - oy) / scale
                    selected = layout.nodes.indexOfLast { it.contains(wx, wy) }
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoom, _ ->
                    scale = (scale * zoom).coerceIn(0.02f, 6f)
                    pan += panChange
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCgScene(layout, cs, density, scale, pan, size, selected, findQ, dir, route)
        }
        Surface(
            shape = RoundedCornerShape(AppShape.xs),
            color = cs.surfaceVariant.copy(alpha = 0.60f),
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
        ) {
            Text(
                "${layout.nodes.size} ${if (zh) "节点" else "nodes"} · ${layout.edges.size} ${if (zh) "边" else "edges"} · ${(scale * 100).toInt()}%",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
        FlowRow(
            Modifier.align(Alignment.TopEnd).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SmallAction(if (zh) "适应" else "Fit") { applyFit() }
        }
        if (selected in layout.nodes.indices) {
            Surface(
                shape = RoundedCornerShape(AppShape.xs),
                color = cs.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) {
                val nd = layout.nodes[selected]
                Text(
                    (if (nd.addr.isNotBlank()) nd.addr + "  " else "") + nd.name,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Explorer So 按钮（MaterialButton.TonalButton：12sp），用于伪 C 顶部 meta 行。 */
@Composable
private fun TonalMiniButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(AppShape.sm),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = modifier.heightIn(min = 32.dp),
    ) {
        Text(label, fontSize = AppText.body, maxLines = 1)
    }
}

/** Explorer So 搜索行 chevron 按钮（btnPrev/btnNext：44x48，M3 OutlinedButton，iconPadding 0）。 */
@Composable
private fun ChevronButton(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(AppShape.sm),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = cs.onSurfaceVariant,
            disabledContentColor = cs.onSurfaceVariant.copy(alpha = 0.38f),
        ),
        border = BorderStroke(1.dp, if (enabled) cs.outlineVariant else cs.outlineVariant.copy(alpha = 0.38f)),
        modifier = modifier.width(44.dp).height(48.dp),
    ) {
        Icon(icon, contentDescription = desc, modifier = Modifier.size(18.dp))
    }
}

/** Explorer So 调用图分段按钮（MaterialButtonToggleGroup：minHeight 36dp / paddingH 16dp / 12sp）。 */
@Composable
private fun SegButton(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = AppText.body, maxLines = 1) },
    )
}

/** Explorer So 统计 chip（ChipGroup 中的 chip）。 */
@Composable
private fun StatChip(text: String, accentIndex: Int = -1) {
    val cs = MaterialTheme.colorScheme
    // accentIndex >= 0 时取强调色派生的图表色（主/互补/三角/邻近…）：
    // 一排统计里每个指标一种色，比全灰更好认，而且换强调色会整套跟着变
    val pal = LocalAccentPalette.current
    val tint = if (accentIndex >= 0) pal.chart[accentIndex % pal.chart.size] else cs.onSurfaceVariant
    val dark = cs.background.luminance() < 0.5f
    Surface(
        shape = RoundedCornerShape(AppShape.sm),
        color = if (accentIndex >= 0) tint.copy(alpha = if (dark) 0.18f else 0.10f) else cs.surfaceVariant,
        border = BorderStroke(1.dp, if (accentIndex >= 0) tint.copy(alpha = 0.45f) else cs.outlineVariant),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontSize = AppText.label,
            color = if (accentIndex >= 0) tint else cs.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * 调用图（逐项对齐 Explorer So `fragment_global_cfg.xml`）：
 * 头部卡（marginH 10 / marginTop 6，corner 16，stroke 1 outlineVariant，bg surfaceContainer，内 padding H12 T10 B8）
 * 内含搜索行（圆角 12dp / 13.5sp）、匹配计数（11sp）、模式分段（36dp / paddingH 16 / 12sp）+ 选项折叠
 * 统计行（marginH 12 / T6 / B4，chip 间距 6dp，来源 10.5sp marginStart 10）
 * 画布卡（weight 1 / marginH 10 / marginBottom 10，corner 16，bg surfaceContainerHigh）+ 右上角布局方向按钮 44x44（fragment_global_cfg.xml `btnRankDir`）。
 */
@Composable
private fun CallGraphGraphPane(
    nodes: List<JSONObject>,
    edges: List<Pair<String, String>>,
    findQ: String,
    zh: Boolean,
    ui: CfgDisplayState,
    fnSizes: Map<String, Long> = emptyMap(),
    ws: String,
    context: android.content.Context,
    onOpenFunction: ((String, String) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    // 模式单选互斥（对齐 Exbin GlobalCfgFragment 的 MaterialButtonToggleGroup singleSelection=true）
    var graphMode by remember { mutableStateOf("hot") }
    var depthText by remember { mutableStateOf("2") }
    var maxText by remember { mutableStateOf("120") }
    var root by rememberSaveable { mutableStateOf("") }
    var rebuild by remember { mutableStateOf(0) }
    var optionsOpen by remember { mutableStateOf(false) }
    var query by remember(ws) { mutableStateOf(findQ) }
    // 节点点击 → 该函数的基本块级 CFG 弹窗（对齐 Exbin GlobalCfgFragment.showCfgPopup）
    // 换工作区必须丢掉上一个 SO 的节点弹窗（否则会拿新 ws + 旧 VA 去请求，结果恒为空）。
    var cfgPopup by remember(ws) { mutableStateOf<Pair<String, String>?>(null) }
    var cfgPopupJson by remember(ws) { mutableStateOf("") }
    var popupLoading by remember(ws) { mutableStateOf(false) }

    val depth = depthText.toIntOrNull()?.coerceIn(1, 8) ?: 2
    val maxN = maxText.toIntOrNull()?.coerceIn(10, 50000) ?: 120
    val rootCandidates = remember(nodes, edges) {
        val indeg = HashMap<String, Int>()
        edges.forEach { (_, t) -> indeg[t] = (indeg[t] ?: 0) + 1 }
        nodes.map { it.optString("name").ifBlank { hexAddr(it.opt("offset") ?: it.opt("id")) } }
            .filter { it.isNotBlank() && (indeg[it] ?: 0) == 0 }
            .take(40)
    }
    val subPair = remember(nodes, edges, graphMode, root, depth, maxN, rebuild) {
        buildCallSubgraph(nodes, edges, graphMode, root, depth, maxN)
    }
    // 调用图 → CFG 画布 JSON：必须缓存（大图下每次重组都重新拼字符串会让手势直接卡死）。
    // 再叠一层 LRU：热点 ↔ 完整来回切时同一模式会反复出现，命中即不再重拼（1442 行级的 JSON 拼接在 UI 线程）。
    val cfgJsonKey = "$graphMode|$root|$depth|$maxN|$rebuild|${subPair.first.size}|${subPair.second.size}|${fnSizes.size}"
    val cfgJson = remember(cfgJsonKey) {
        callGraphJsonCacheGet(cfgJsonKey) ?: run {
            val txt = callGraphCfgJson(subPair.first, subPair.second, zh, fnSizes)
            callGraphJsonCachePut(cfgJsonKey, txt)
            txt
        }
    }
    var focusToken by remember { mutableStateOf(0) }
    var focusIndex by remember { mutableStateOf(-1) }
    var matchCursor by remember { mutableStateOf(-1) }

    // 匹配定位（Explorer So runSearch/stepMatch：按名称 / 地址匹配，‹ › 循环跳转并聚焦节点）
    val matchIndices = remember(subPair, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList<Int>() else {
            val bare = q.removePrefix("0x")
            subPair.first.mapIndexedNotNull { i, p ->
                val nm = p.first.lowercase()
                val hex = p.second.lowercase().removePrefix("0x")
                if (nm.contains(q) || (bare.isNotEmpty() && hex.contains(bare))) i else null
            }
        }
    }
    LaunchedEffect(matchIndices) {
        if (matchIndices.isEmpty()) { matchCursor = -1; focusIndex = -1 }
        else { matchCursor = 0; focusIndex = matchIndices[0]; focusToken++ }
    }
    fun stepMatch(delta: Int) {
        if (matchIndices.isEmpty()) return
        val size = matchIndices.size
        matchCursor = ((matchCursor + delta) % size + size) % size
        focusIndex = matchIndices[matchCursor]
        focusToken++
    }
    // 搜索命中的节点名集合 + 当前焦点名（传给 CfgCanvas：setSearchMatches + focusNode）
    val matchNames = remember(matchIndices, subPair) {
        matchIndices.mapNotNull { subPair.first.getOrNull(it)?.first }.toSet()
    }
    val focusName = if (matchCursor >= 0 && matchIndices.isNotEmpty()) {
        subPair.first.getOrNull(matchIndices[matchCursor])?.first.orEmpty()
    } else ""

    val entryCount = remember(nodes, edges) {
        val indeg = HashMap<String, Int>()
        edges.forEach { (_, t) -> indeg[t] = (indeg[t] ?: 0) + 1 }
        nodes.map { it.optString("name").ifBlank { hexAddr(it.opt("offset") ?: it.opt("id")) } }
            .count { it.isNotBlank() && (indeg[it] ?: 0) == 0 }
    }

    // 点击节点后按需拉取该函数的基本块级 CFG（懒加载，对齐 Exbin showCfgPopup）
    LaunchedEffect(cfgPopup) {
        val p = cfgPopup ?: return@LaunchedEffect
        val va = p.second
        if (va.isBlank() || ws.isBlank()) { cfgPopupJson = ""; return@LaunchedEffect }
        popupLoading = true; cfgPopupJson = ""
        cfgPopupJson = withContext(Dispatchers.IO) {
            runCatchingCancellable { EngineProvider.get(context).rzCfg(ws, "", va).toString() }.getOrDefault("")
        }
        popupLoading = false
    }

    Column(Modifier.fillMaxSize().background(cs.surface)) {
        // ══ 头部卡 ══
        Surface(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp),
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
                // 搜索行（searchBox 圆角 12dp / 13.5sp；btnPrev/btnNext：44x48 上一个/下一个匹配）
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        leadingIcon = { Icon(Icons.Filled.Search, null, modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant) },
                        placeholder = {
                            Text(
                                if (zh) "搜索" else "search",
                                fontSize = AppText.bodyStrong,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = {
                            if (query.isNotBlank()) {
                                IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Filled.Close, null, modifier = Modifier.size(15.dp), tint = cs.onSurfaceVariant)
                                }
                            }
                        },
                    )
                    ChevronButton(Icons.Filled.ChevronLeft, if (zh) "上一个匹配" else "prev match", matchIndices.isNotEmpty(), Modifier.padding(start = 6.dp)) { stepMatch(-1) }
                    ChevronButton(Icons.Filled.ChevronRight, if (zh) "下一个匹配" else "next match", matchIndices.isNotEmpty(), Modifier.padding(start = 4.dp)) { stepMatch(1) }
                }
                // 匹配计数（tvMatch：marginHorizontal 6 / marginTop 4，11sp；无匹配 error 色，有匹配 tertiary 色）
                if (query.isNotBlank()) {
                    Text(
                        if (matchIndices.isEmpty()) (if (zh) "无匹配节点" else "no match")
                        else if (zh) "第 ${matchCursor + 1} / ${matchIndices.size} 个匹配"
                        else "match ${matchCursor + 1} / ${matchIndices.size}",
                        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp),
                        fontSize = AppText.label,
                        color = if (matchIndices.isEmpty()) cs.error else cs.tertiary,
                    )
                }
                // 模式行（marginTop 10dp）：分段 + 选项
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SegButton(if (zh) "热点模式" else "Hotspot", graphMode == "hot") { graphMode = "hot" }
                    Spacer(Modifier.size(4.dp))
                    SegButton(if (zh) "根展开" else "Rooted", graphMode == "root") { graphMode = "root" }
                    Spacer(Modifier.size(4.dp))
                    SegButton(if (zh) "完整模式" else "Full", graphMode == "full") { graphMode = "full" }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = { optionsOpen = !optionsOpen },
                        shape = RoundedCornerShape(AppShape.sm),
                        color = Color.Transparent,
                        contentColor = cs.primary,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.heightIn(min = 36.dp),
                    ) {
                        Row(
                            Modifier.padding(start = 14.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(if (zh) "选项" else "Options", fontSize = AppText.body, maxLines = 1)
                            Icon(
                                if (optionsOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                // 选项面板（默认折叠）根函数 / 深度 / 上限 / 重新构建
                if (optionsOpen) {
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        // 对齐 Exbin updateModeUi()：只有「根展开」模式显示根函数框
                        if (graphMode == "root") {
                        OutlinedTextField(
                            value = root,
                            onValueChange = { root = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            shape = RoundedCornerShape(AppShape.sm),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            label = { Text(if (zh) "根函数" else "Root", fontSize = AppText.label) },
                            placeholder = {
                                Text(
                                    if (zh) "函数名 或 0x 地址（留空取首个入口）" else "name or 0x addr",
                                    fontSize = AppText.bodyStrong,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                        }
                        // 对齐 Exbin：完整模式隐藏「深度 / 上限」（它默认全量展示）
                        if (graphMode != "full") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = depthText,
                                onValueChange = { depthText = it.filter { c -> c.isDigit() }.take(1) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = RoundedCornerShape(AppShape.sm),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                label = { Text(if (zh) "深度" else "Depth", fontSize = AppText.label) },
                            )
                            OutlinedTextField(
                                value = maxText,
                                onValueChange = { maxText = it.filter { c -> c.isDigit() }.take(5) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = RoundedCornerShape(AppShape.sm),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                label = { Text(if (zh) "上限" else "Max", fontSize = AppText.label) },
                            )
                        }
                        }
                        Button(
                            onClick = { rebuild++ },
                            shape = RoundedCornerShape(AppShape.sm),
                            colors = ButtonDefaults.buttonColors(containerColor = cs.primary),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 44.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (zh) "重新构建" else "Rebuild", fontSize = AppText.bodyStrong)
                        }
                    }
                }
                if (graphMode == "root" && rootCandidates.isNotEmpty()) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(if (zh) "候选根函数" else "Roots", style = MaterialTheme.typography.labelSmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
                        rootCandidates.take(12).forEach { r -> TabChip(r.take(22), selected = root == r) { root = r } }
                    }
                }
            }
        }
        // ══ 统计行 ══
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatChip(if (zh) "函数 ${nodes.size}" else "fns ${nodes.size}", 0)
                StatChip(if (zh) "调用边 ${edges.size}" else "edges ${edges.size}", 1)
                StatChip(if (zh) "入口 $entryCount" else "entries $entryCount", 2)
                StatChip(if (zh) "显示 ${subPair.first.size}/${nodes.size}" else "shown ${subPair.first.size}/${nodes.size}", 4)
            }
            Text(
                if (zh) "来源：rizin 调用图" else "source: rizin call graph",
                modifier = Modifier.padding(start = 10.dp),
                fontSize = AppText.label,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // ══ 画布卡 ══
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant),
        ) {
            Box(Modifier.fillMaxSize()) {
                // GlobalCfgView extends CfgCanvasView：全局调用图复用 CFG 画布（节点/边/迷你图/布局引擎）
                // showRankDir → 画布内右上角的 TB/LR 按钮（Exbin btnRankDir），与右下角工具条做精确避让。
                CfgCanvas(
                    json = cfgJson,
                    zh = zh,
                    modifier = Modifier.fillMaxSize(),
                    ui = ui,
                    fnLabel = if (zh) "全局调用图" else "Call graph",
                    highlightTexts = matchNames,
                    focusText = focusName,
                    focusToken = focusToken,
                    onNodeClick = { _, name ->
                        val va = subPair.first.firstOrNull { it.first == name }?.second.orEmpty()
                        cfgPopup = name to va
                    },
                    showRankDir = true,
                    // 节点上千时分层布局会把图拉成一条极长的链（fit 后 scale 只有 0.0x，
                    // 整张图看起来「被压成一条线」且拖动无感）。这种规模改用紧凑网格布局。
                    layoutOverride = if (subPair.first.size > 220) "grid" else null,
                )
            }
        }
        // ── 节点点击弹层：该函数的基本块级 CFG（对齐 Exbin GlobalCfgFragment.showCfgPopup）──
        cfgPopup?.let { popupFn ->
            val pname = popupFn.first
            val pva = popupFn.second
            Dialog(onDismissRequest = { cfgPopup = null }) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(
                            (pname.ifBlank { pva }) + "  ·  " + (if (zh) "基本块级 CFG" else "basic-block CFG"),
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            color = cs.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (pva.isNotBlank()) MonoLine(pname + "  @  " + pva, cs.onSurfaceVariant, AppText.label)
                        Spacer(Modifier.size(8.dp))
                        Box(Modifier.fillMaxWidth().height(420.dp)) {
                            when {
                                popupLoading -> AnalysisLoading()
                                cfgPopupJson.isBlank() -> AnalysisEmptyState(
                                    title = if (zh) "无控制流数据" else "No CFG",
                                    hint = if (zh) "该函数可能尚未反汇编，可先跑完整分析再试" else "not disassembled yet; run full analysis",
                                    primaryLabel = if (zh) "关闭" else "Close",
                                    onPrimary = { cfgPopup = null },
                                )
                                else -> CfgCanvas(
                                    json = cfgPopupJson,
                                    zh = zh,
                                    modifier = Modifier.fillMaxSize(),
                                    ui = remember { CfgDisplayState() },
                                    fnLabel = pname,
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { cfgPopup = null }) { Text(if (zh) "关闭" else "Close") }
                            if (onOpenFunction != null && pname.isNotBlank()) {
                                TextButton(onClick = { cfgPopup = null; onOpenFunction.invoke(pname, pva) }) {
                                    Text(if (zh) "打开详情" else "Open detail")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

