package com.soreverse.mcp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soreverse.mcp.core.DeepAnalysisEvent
import com.soreverse.mcp.core.RikkaPart
import kotlinx.coroutines.Job
import org.json.JSONObject

internal enum class MainTab { Home, Chat, Tools, Tasks, Editor, Settings }
internal enum class SetupTarget { Directory, ApkMcp, KeepAlive }
internal enum class SettingsDest {
    Root, ServiceConfig, Appearance, KeepAlive, Limits, Export, Audit, Blutter, Tunnel, ApkBridge, AiDeep, Updates, Probe, ToolStats, TunnelStats, Credits, Disclaimer, About, BackupRestore,
    ApkSign, TempWorkspace, Workspace, Permissions, LogcatViewer, Edbg, Rizin, Capture,
    Linux, Terminal, Sandbox, Python, Git, Extensions, DexExplorer, ApkEdit, Snapshots, Workflow, Help, NativeExec,
    Search, DevEnv, SelfCheck, Reverse, DexScan, McpClient, Surface,
}

/** 页面间轻量桥：扩展页 → 编辑器（打开指定插件文件）。 */
internal object EditorBridge {
    /**
     * 待打开的文件路径。必须用 Compose 状态而不是普通 var：
     * 编辑器页是常驻挂载的（MainActivity 用 offset 移出屏幕保活、不销毁），它的
     * LaunchedEffect(Unit) 只跑一次 —— 普通 var 改了既不触发重组、也没有第二次消费机会，
     * 表现为「从扩展页点『编辑』，第一次能跳，之后每次都没反应」。
     */
    val pendingPath = androidx.compose.runtime.mutableStateOf<String?>(null)
}

/**
 * 页面间轻量桥：会员入口 / 字符串引用 → DEX 浏览器（打开指定类，并尽量定位到方法）。
 *
 * 与 [EditorBridge] 同理必须用 Compose 状态：DEX 浏览器不在返回栈里常驻，
 * 普通 var 改了不触发重组。带 member 是为了「点调用者直达那个方法」，
 * 而不是只把类打开让人自己翻。
 */
/**
 * 跨组合常驻的「浏览上下文」。
 *
 * 为什么不用 rememberSaveable：它只在 Activity 重建 / 进程恢复时收集值，而设置页之间是
 * `when(dest)` 直接切换——旧子树离开组合时状态就没了（没有 SaveableStateHolder 包裹）。
 * 所以「从 DEX 浏览器切走再回来」看到的是一片空白，只能重新选文件。这里用进程内 object
 * 持有真正的浏览上下文（文件路径 / 选中类 / 搜索词），切回来直接接着看。
 */
internal object BrowseMemory {
    val apkEditPath = androidx.compose.runtime.mutableStateOf("")
    val gitRepoPath = androidx.compose.runtime.mutableStateOf("")
    val dexPath = androidx.compose.runtime.mutableStateOf("")
    val dexDisplayName = androidx.compose.runtime.mutableStateOf("")
    val dexQuery = androidx.compose.runtime.mutableStateOf("")
    val dexSelected = androidx.compose.runtime.mutableStateOf<String?>(null)
    val vipPath = androidx.compose.runtime.mutableStateOf("")
    val vipPkg = androidx.compose.runtime.mutableStateOf("")
    val dexScanPath = androidx.compose.runtime.mutableStateOf("")
    val vipHookPath = androidx.compose.runtime.mutableStateOf("")
    val vipReportPath = androidx.compose.runtime.mutableStateOf("")

    /**
     * 统一清理入口。
     *
     * 为什么不把上面这些收成一个 data class：页面里已经写着 `var path by BrowseMemory.dexPath`，
     * 收成 data class 要把每个引用都改成 `st.path`（改动面大、还容易漏）。这里用「一个 clear
     * 函数管一组字段」达到同样目的——新增字段时只改这里，页面不会再出现「清了路径忘了清选中类」。
     */
    fun clearDexBrowse() {
        dexPath.value = ""
        dexDisplayName.value = ""
        dexQuery.value = ""
        dexSelected.value = null
    }

    fun clearApkEdit() {
        apkEditPath.value = ""
    }

    fun clearVip() {
        vipPath.value = ""
        vipPkg.value = ""
        vipHookPath.value = ""
        vipReportPath.value = ""
    }

    fun clearDexScan() {
        dexScanPath.value = ""
    }

    /**
     * 取回上次的文件路径，但**文件已不存在时清空**。
     *
     * cacheDir 会被系统回收、用户也会移动/删除文件，常驻路径因此很容易失效；页面如果照旧显示，
     * 用户点下去只会拿到「文件不存在」。进入页面时校验一次，失效就退回空态（各页有空态提示）。
     */
    fun takeExistingPath(state: androidx.compose.runtime.MutableState<String>): String {
        val p = state.value
        if (p.isBlank()) return p
        // 只校验本地绝对路径：content:// / file:// 之类交给各工具自己报「不支持」，
        // 在这里悄悄清掉会把用户手输的东西弄没
        if (!p.startsWith("/")) return p
        if (!runCatching { java.io.File(p).isFile }.getOrDefault(false)) state.value = ""
        return state.value
    }

    /** 同上，但要求是目录（Git 仓库路径）。 */
    fun takeExistingDir(state: androidx.compose.runtime.MutableState<String>): String {
        val p = state.value
        if (p.isBlank()) return p
        if (!p.startsWith("/")) return p
        if (!runCatching { java.io.File(p).isDirectory }.getOrDefault(false)) state.value = ""
        return state.value
    }
}

internal object DexJumpBridge {
    data class Target(
        val path: String,
        val classType: String,
        val member: String = "",
        /** 来源页：跳到 DEX 浏览器之后要能一键回去，否则用户的扫描结果会在切页后丢失。 */
        val origin: SettingsDest? = null,
    )
    val pending = androidx.compose.runtime.mutableStateOf<Target?>(null)
}

internal data class WorkspaceUi(
    val id: String,
    val name: String,
    val path: String,
    val abi: String,
    val architecture: String,
    val bits: Int,
    val temporary: Boolean,
    val hasLocalAiReport: Boolean,
    val isApk: Boolean = false,
    val apkSummary: String = "",
)

internal data class SoSourceUi(
    val name: String,
    val path: String,
    val source: String,
    val abi: String,
    val architecture: String,
    val bits: Int,
    val size: Long,
    val stripped: Boolean,
)

internal data class SoDetailUi(
    val workspaceId: String,
    val name: String,
    val path: String,
    val architecture: String,
    val bits: Int,
    val entryPoint: String,
    val stripped: Boolean,
    val hasDebugInfo: Boolean,
    val hasJniOnLoad: Boolean,
    val sectionCount: Int,
    val symbolCount: Int,
    val dynsymCount: Int,
    val stringCount: Int,
    val overview: JSONObject = JSONObject(),
)

internal enum class DeepChatRole { USER, ASSISTANT }

internal data class DeepChatMessage(
    val id: Long,
    val role: DeepChatRole,
    val text: String,
    val events: List<DeepAnalysisEvent> = emptyList(),
    val parts: List<RikkaPart> = emptyList(),
    val streaming: Boolean = false,
    val error: String = "",
)

internal class AnalyzeUiState {
    var workspaces by mutableStateOf<List<WorkspaceUi>>(emptyList())
    var soSources by mutableStateOf<List<SoSourceUi>>(emptyList())
    var perSoDetail by mutableStateOf<Map<String, SoDetailUi>>(emptyMap())
    var expandedSoPath by mutableStateOf<String?>(null)
    var message by mutableStateOf("")
    var scanning by mutableStateOf(false)
    var analyzingSoPath by mutableStateOf<String?>(null)
    var scannedTreeUri by mutableStateOf<String?>(null)
    var deepAnalyzingPath by mutableStateOf<String?>(null)
    var deepEvents by mutableStateOf<List<DeepAnalysisEvent>>(emptyList())
    var deepReport by mutableStateOf("")
    var deepEvidencePreview by mutableStateOf("")
    var showDeepReport by mutableStateOf(false)
    var deepError by mutableStateOf("")
    var showDeepPanel by mutableStateOf(false)
    var deepTargetPath by mutableStateOf("")
    var deepInput by mutableStateOf("")
    var deepMessages by mutableStateOf<List<DeepChatMessage>>(emptyList())
    var restoreDeepReportOnAnalyzeEntry by mutableStateOf(false)
    var deepJob: Job? = null
    /** 手动打开的 APK 分析结果，以 path 为 key。与 ELF 工作区不同，APK 不走引擎工作区流程。 */
    var apkResults by mutableStateOf<Map<String, JSONObject>>(emptyMap())
    /** 从 APK 中提取的 SO 缓存路径映射：key = "apkPath!entryName", value = 缓存文件路径。 */
    var extractedSoPaths by mutableStateOf<Map<String, String>>(emptyMap())
    /** 详情面板中显示的消息（分析进度、错误等），独立于主列表的 message。 */
    var detailMessage by mutableStateOf("")
    /** 反编译入口状态（方案 A）：ELF 详情面板"反编译"按钮相关。 */
    var showDecompileDialog by mutableStateOf(false)
    var decompileSoPath by mutableStateOf("")
    var decompileLocator by mutableStateOf("")
    var decompileRunning by mutableStateOf(false)
    var decompileResult by mutableStateOf<String?>(null)
    var decompileError by mutableStateOf("")
    var decompileBackend by mutableStateOf("")
    /** 反编译入口状态：用户是否已进入反编译对话 */
    var decompileEntered by mutableStateOf(false)
    /** 分析引擎模式: Native(rizin) 或 Standalone(纯Java) */
    var engineMode by mutableStateOf(EngineMode.NATIVE)
    /** Native 引擎可用性状态: null=未检测, true=可用, false=不可用 */
    var nativeEngineAvailable by mutableStateOf<Boolean?>(null)
    /** 扫描时是否跳过 APK SO 分析（提升首次扫描速度） */
    var skipApkScan by mutableStateOf(false)
}

internal enum class EngineMode { NATIVE, STANDALONE }

internal data class UiText(
    val zh: Boolean,
    val appTitle: String,
    val subtitle: String,
    val state: String,
    val running: String,
    val stopped: String,
    val power: String,
    val directory: String,
    val chooseDirectory: String,
    val noDirectory: String,
    val port: String,
    val links: String,
    val logs: String,
    val tools: String,
    val settings: String,
    val language: String,
    val theme: String,
    val keepAlive: String,
    val floating: String,
    val wakeLock: String,
    val predictiveBack: String,
    val battery: String,
    val permissions: String,
    val test: String,
    val copied: String,
    val externalProbe: String,
    val probeServiceUrl: String,
    val reachabilityHelp: String,
    val instructions: String,
    val instructionsBody: String,
    val disclaimer: String,
    val disclaimerBody: String,
    val about: String,
    val aboutBody: String,
    val joinQqGroup: String,
    val accept: String,
    val decline: String,
    val firstRunDisclaimerTitle: String,
    val externalProbeExample: String,
    val backupRestore: String,
    val backupRestoreSubtitle: String,
    val backupLocal: String,
    val backupExport: String,
    val backupImport: String,
    val backupIncludeSecrets: String,
    val backupIncludeSecretsSubtitle: String,
    val backupEncryptToggleSubtitle: String,
    val backupHistory: String,
    val backupHistoryEmpty: String,
    val backupRestoreAction: String,
    val backupExportSuccess: String,
    val backupImportSuccess: String,
    val backupImportError: String,
    val backupSecretsMasked: String,
    val backupEncryptToggle: String,
    val backupEncryptPassword: String,
    val backupEncryptConfirm: String,
    val backupEncryptPasswordHint: String,
    val backupDecryptPassword: String,
    val backupDecryptPasswordHint: String,
    val backupPasswordMismatch: String,
    val backupPasswordRequired: String,
    val backupDecryptFailed: String,
    val backupEncryptWarning: String,
    val backupEncryptWarningTitle: String,
)
