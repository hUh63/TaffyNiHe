package com.soreverse.mcp.core

import android.content.Context
import android.net.Uri
import java.security.SecureRandom

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("so_reverse_mcp", Context.MODE_PRIVATE)

    init {
        // 迁移与默认值只在进程内做一次：SettingsStore 在全仓被 new 了近百处，
        // 每次都进 init 重复读两项「已迁移？」标记纯属浪费（日志/工具调用路径尤其明显）。
        if (!migrationsDone) {
            migrationsDone = true
            runCatching { migrateDefaults() }
        }
    }

    private fun migrateDefaults() {
        if (!prefs.getBoolean("apkAutoProbeDefaultMigrated", false)) {
            prefs.edit()
                .putBoolean("apkMcpAutoProbe", false)
                .putBoolean("apkAutoProbeDefaultMigrated", true)
                .apply()
        }
        // Pre-populate default bridge URLs (MT Manager :8787, NP Manager :8788)
        // when no bridge configs exist at all. This lets users see the built-in
        // bridges immediately without having to manually add common URLs.
        if (!prefs.getBoolean("apkDefaultBridgesAdded", false)) {
            val raw = prefs.getString("apkMcpConfigs", "") ?: ""
            val legacyUrl = prefs.getString("apkMcpUrl", "") ?: ""
            if (raw.isBlank() && legacyUrl.isBlank()) {
                val arr = org.json.JSONArray()
                arr.put(org.json.JSONObject().put("url", "http://127.0.0.1:8787/mcp").put("token", ""))
                arr.put(org.json.JSONObject().put("url", "http://127.0.0.1:8788/mcp").put("token", ""))
                prefs.edit().putString("apkMcpConfigs", arr.toString()).apply()
            }
            prefs.edit().putBoolean("apkDefaultBridgesAdded", true).apply()
        }
    }

    var treeUri: Uri?
        get() = prefs.getString("treeUri", null)?.let(Uri::parse)
        set(value) = prefs.edit().putString("treeUri", value?.toString()).apply()

    /** True when the user explicitly accepted the "start service without a work directory"
     *  option from the no-work-directory prompt. When true the MCP server is allowed to start
     *  even though [treeUri] is null. The server, tunnel, and most meta/system tools keep working;
     *  only SO scanning or open-by-path operations will return `SO_NOT_FOUND / WORK_DIRECTORY_NOT_SELECTED`
     *  until the user actually picks a directory with the SAF tree picker. (The engine is fully SAF-based,
     *  so `/storage/emulated/0/MT2/mcp` is shown only as a human-readable suggestion — [defaultWorkDirPath]
     *  cannot be used as a real filesystem fallback without `MANAGE_EXTERNAL_STORAGE`.) Cleared whenever a
     *  real SAF tree is picked or the service is stopped. */
    var useDefaultWorkDir: Boolean
        get() = prefs.getBoolean("useDefaultWorkDir", false)
        set(value) = prefs.edit().putBoolean("useDefaultWorkDir", value).apply()

    /** Human-readable hint path shown when no SAF tree has been picked. Use as the suggested
     *  default workspace location so the app always has a sensible default even before the user
     *  opens the directory picker. The actual read still goes through SAF after the user grants it. */
    var defaultWorkDirPath: String
        get() = prefs.getString("defaultWorkDirPath", "/storage/emulated/0/MT2/mcp") ?: "/storage/emulated/0/MT2/mcp"
        set(value) = prefs.edit().putString("defaultWorkDirPath", value).apply()

    /** 服务配置「全部文件访问」开关：请求 MANAGE_EXTERNAL_STORAGE（所有文件访问权限）。
     *  勾选后需用户在系统授权页授予权限；实际授权状态以 [StoragePermissionHelper.hasAllFilesAccess] 为准。 */
    var fullStorageAccess: Boolean
        get() = prefs.getBoolean("fullStorageAccess", false)
        set(value) = prefs.edit().putBoolean("fullStorageAccess", value).apply()

    // ── MCP 工具设置 · APK 签名 ──

    /** 签名密钥来源：default（内置自签名密钥） | custom（导入的密钥）。 */
    var apkSignKeySource: String
        get() = prefs.getString("apkSignKeySource", "default") ?: "default"
        set(value) = prefs.edit().putString("apkSignKeySource", if (value == "custom") "custom" else "default").apply()

    /** 自定义密钥文件名（位于 filesDir/keystores/ 下，由 [SigningKeyStore] 管理）。 */
    var apkSignKeystoreName: String
        get() = prefs.getString("apkSignKeystoreName", "") ?: ""
        set(value) = prefs.edit().putString("apkSignKeystoreName", value).apply()

    var apkSignKeystoreAlias: String
        get() = prefs.getString("apkSignKeystoreAlias", "") ?: ""
        set(value) = prefs.edit().putString("apkSignKeystoreAlias", value).apply()

    var apkSignKeystorePass: String
        // 口令必须加密存：SharedPreferences 明文可被 root / 同 uid 插件 / 取证镜像读到，
        // 等于把自定义签名密钥的使用权外泄（accessToken 早已迁到 SecretStore）
        get() {
            val legacy = prefs.getString("apkSignKeystorePass", "").orEmpty()
            if (legacy.isNotBlank()) {
                // 一次性迁移旧明文
                SecretStore.put(appContext, "apkSignKeystorePass", legacy)
                prefs.edit().remove("apkSignKeystorePass").apply()
                return legacy
            }
            return SecretStore.get(appContext, "apkSignKeystorePass") ?: ""
        }
        set(value) {
            SecretStore.put(appContext, "apkSignKeystorePass", value)
            prefs.edit().remove("apkSignKeystorePass").apply()
        }

    /** 签名方案：v1v2v3 | v1v2 | v1v3 | v1 | v2v3 | v2 | v3。 */
    var apkSignScheme: String
        get() = prefs.getString("apkSignScheme", "v1v2v3") ?: "v1v2v3"
        set(value) = prefs.edit().putString(
            "apkSignScheme",
            if (value in setOf("v1v2v3", "v1v2", "v1v3", "v1", "v2v3", "v2", "v3")) value else "v1v2v3",
        ).apply()

    /** 自定义 V1 签名数据文件名开关：开启后使用 [apkV1SignerName] 作为 V1 签名文件名；关闭或留空时自动从签名密钥派生。 */
    var apkV1SignerEnabled: Boolean
        get() = prefs.getBoolean("apkV1SignerEnabled", false)
        set(value) = prefs.edit().putBoolean("apkV1SignerEnabled", value).apply()

    /** 自定义 V1 签名数据文件名（META-INF 下，不含扩展名；留空则自动从签名密钥派生）。 */
    var apkV1SignerName: String
        get() = prefs.getString("apkV1SignerName", "") ?: ""
        set(value) = prefs.edit().putString("apkV1SignerName", value.trim()).apply()

    /** 修改 APK 后自动签名（MCP 工具 rebuild/build 完成后按签名策略自动签名）。默认开启。 */
    var apkAutoSign: Boolean
        get() = prefs.getBoolean("apkAutoSign", true)
        set(value) = prefs.edit().putBoolean("apkAutoSign", value).apply()

    /** 不签名时保留原 APK 的 V2/V3 签名数据（供重建流程读取）。 */
    var apkKeepV2V3WhenNoSign: Boolean
        get() = prefs.getBoolean("apkKeepV2V3WhenNoSign", false)
        set(value) = prefs.edit().putBoolean("apkKeepV2V3WhenNoSign", value).apply()

    // ── MCP 工具设置 · 临时工作区 ──

    /** MCP 工具临时工作区数量上限（超过时自动裁剪最旧的临时工作区）。 */
    var tempWorkspaceLimit: Int
        get() = prefs.getInt("tempWorkspaceLimit", 10).coerceIn(1, 100)
        set(value) = prefs.edit().putInt("tempWorkspaceLimit", value.coerceIn(1, 100)).apply()

    var port: Int
        get() = prefs.getInt("port", 8000)
        set(value) = prefs.edit().putInt("port", value.coerceIn(1024, 65535)).apply()

    var bindHost: String
        get() = prefs.getString("bindHost", "0.0.0.0") ?: "0.0.0.0"
        set(value) = prefs.edit().putString("bindHost", if (value == "0.0.0.0") "0.0.0.0" else "127.0.0.1").apply()

    var authEnabled: Boolean
        // 默认关闭：MCP 客户端大多不支持带 token 的 URL，默认开启会让首次连接直接 401。
        // 代价是服务绑定 0.0.0.0 时同网段任何人都能无凭证调用工具——UI 会在这种组合下
        // 常驻一条警示（见 SettingsServiceConfigPage），把风险显式告诉用户而不是静默处理。
        get() = prefs.getBoolean("authEnabled", false)
        set(value) {
            val wasEnabled = prefs.getBoolean("authEnabled", false)
            prefs.edit().putBoolean("authEnabled", value).apply()
            // 上游 1.0.22 (#130) 借鉴: 开启认证时轮换 accessToken，作废认证关闭期间
            // 可能已经泄露出去的旧 token（例如旧版 app_config 读取路径）。
            if (value && !wasEnabled) resetAccessToken()
        }

    var accessToken: String
        get() {
            // 不再明文落 shared_prefs：同 uid 的插件进程或取证镜像可直接读，token 泄漏等于整个服务失守。
            SecretStore.get(appContext, "accessToken")?.takeIf { it.isNotBlank() }?.let { return it }
            // 旧版明文 token 一次性迁移后抹掉
            val legacy = sanitizeCredential(prefs.getString("accessToken", "").orEmpty())
            if (legacy.isNotBlank()) {
                SecretStore.put(appContext, "accessToken", legacy)
                prefs.edit().remove("accessToken").apply()
                return legacy
            }
            return resetAccessToken()
        }
        set(value) {
            SecretStore.put(appContext, "accessToken", sanitizeCredential(value))
            prefs.edit().remove("accessToken").apply()
        }

    var floatingEnabled: Boolean
        get() = prefs.getBoolean("floatingEnabled", false)
        set(value) = prefs.edit().putBoolean("floatingEnabled", value).apply()

    var floatingOpacity: Int
        get() = prefs.getInt("floatingOpacity", 80)
        set(value) = prefs.edit().putInt("floatingOpacity", value.coerceIn(10, 100)).apply()

    var floatingAutoEdge: Boolean
        get() = prefs.getBoolean("floatingAutoEdge", true)
        set(value) = prefs.edit().putBoolean("floatingAutoEdge", value).apply()

    var wakeLockEnabled: Boolean
        get() = prefs.getBoolean("wakeLockEnabled", true)
        set(value) = prefs.edit().putBoolean("wakeLockEnabled", value).apply()

    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(value) = prefs.edit().putString("language", value).apply()

    /** MCP 工具调用级超时（秒）——超时后调用方收到 TOOL_TIMEOUT，底层线程被中断标记（IO 可能仍收尾）。 */
    var toolCallTimeoutSec: Int
        get() = prefs.getString("toolCallTimeoutSec", "600")?.toIntOrNull() ?: 600
        set(value) = prefs.edit().putString("toolCallTimeoutSec", value.coerceIn(30, 7200).toString()).apply()

    var themeMode: String
        get() = prefs.getString("themeMode", "system") ?: "system"
        set(value) = prefs.edit().putString("themeMode", if (value in setOf("system", "light", "dark")) value else "system").apply()

    /**
     * 编辑器配色：auto（跟随 App 主题）| dark | light。
     * 有人喜欢在浅色 App 里也保持深色代码区（像 VS Code 深色主题），单独给个开关。
     */
    var editorTheme: String
        get() = prefs.getString("editorTheme", "auto") ?: "auto"
        set(value) = prefs.edit()
            .putString("editorTheme", if (value in setOf("auto", "dark", "light")) value else "auto")
            .apply()

    /** Accent color preset for the whole UI. */
    var accentColor: String
        get() = prefs.getString("accentColor", "pink") ?: "pink"
        set(value) = prefs.edit().putString(
            "accentColor",
            if (value in setOf("blue", "teal", "indigo", "purple", "green", "orange", "red", "yellow", "pink", "mono")) value else "pink",
        ).apply()

    /** true = pure black OLED dark background; false = elevated dark gray. */
    var pureBlackDark: Boolean
        get() = prefs.getBoolean("pureBlackDark", true)
        set(value) = prefs.edit().putBoolean("pureBlackDark", value).apply()

    /** true = Material You 动态取色（Android 12+，跟随系统壁纸）。 */
    var dynamicColor: Boolean
        get() = prefs.getBoolean("dynamicColor", false)
        set(value) = prefs.edit().putBoolean("dynamicColor", value).apply()

    /** compact | comfortable | spacious */
    var uiDensity: String
        get() = prefs.getString("uiDensity", "comfortable") ?: "comfortable"
        set(value) = prefs.edit().putString(
            "uiDensity",
            if (value in setOf("compact", "comfortable", "spacious")) value else "comfortable",
        ).apply()

    /** small | medium | large | xlarge for corner radii */
    var cornerStyle: String
        get() = prefs.getString("cornerStyle", "medium") ?: "medium"
        set(value) = prefs.edit().putString(
            "cornerStyle",
            if (value in setOf("small", "medium", "large", "xlarge")) value else "medium",
        ).apply()

    /** system | reduced | full — full keeps standard UI motion; reduced softens; system follows OS. */
    var motionMode: String
        get() = prefs.getString("motionMode", "system") ?: "system"
        set(value) = prefs.edit().putString(
            "motionMode",
            if (value in setOf("system", "reduced", "full")) value else "system",
        ).apply()

    /** Show advanced client-config / tool-catalog blocks on the home tab. */
    var showAdvancedHome: Boolean
        get() = prefs.getBoolean("showAdvancedHome", false)
        set(value) = prefs.edit().putBoolean("showAdvancedHome", value).apply()

    /** Use high-contrast labels and stronger separators. */
    var highContrast: Boolean
        get() = prefs.getBoolean("highContrast", false)
        set(value) = prefs.edit().putBoolean("highContrast", value).apply()

    /** Optional type scale multiplier: xsmall | small | normal | large | xlarge */
    var textScale: String
        get() = prefs.getString("textScale", "normal") ?: "normal"
        set(value) = prefs.edit().putString(
            "textScale",
            if (value in setOf("xsmall", "small", "normal", "large", "xlarge")) value else "normal",
        ).apply()

    var predictiveBackEnabled: Boolean
        get() = prefs.getBoolean("predictiveBackEnabled", true)
        set(value) = prefs.edit().putBoolean("predictiveBackEnabled", value).apply()

    var autoStartGuideAcknowledged: Boolean
        get() = prefs.getBoolean("autoStartGuideAcknowledged", false)
        set(value) = prefs.edit().putBoolean("autoStartGuideAcknowledged", value).apply()

    var externalProbeUrl: String
        get() = prefs.getString("externalProbeUrl", "") ?: ""
        set(value) = prefs.edit().putString("externalProbeUrl", value).apply()

    var disclaimerAccepted: Boolean
        get() = prefs.getBoolean("disclaimerAccepted", false)
        set(value) = prefs.edit().putBoolean("disclaimerAccepted", value).apply()

    var indexCacheEnabled: Boolean
        get() = prefs.getBoolean("indexCacheEnabled", true)
        set(value) = prefs.edit().putBoolean("indexCacheEnabled", value).apply()

    var parseMetadataInList: Boolean
        get() = prefs.getBoolean("parseMetadataInList", true)
        set(value) = prefs.edit().putBoolean("parseMetadataInList", value).apply()

    var defaultLimit: Int
        get() = prefs.getInt("defaultLimit", 80)
        set(value) = prefs.edit().putInt("defaultLimit", value.coerceIn(10, 500)).apply()

    var stringLimit: Int
        get() = prefs.getInt("stringLimit", 120)
        set(value) = prefs.edit().putInt("stringLimit", value.coerceIn(10, 1000)).apply()

    var disasmLimit: Int
        get() = prefs.getInt("disasmLimit", 240)
        set(value) = prefs.edit().putInt("disasmLimit", value.coerceIn(20, 5000)).apply()

    var disasmMaxBytes: Int
        get() = prefs.getInt("disasmMaxBytes", 4096)
        set(value) = prefs.edit().putInt("disasmMaxBytes", value.coerceIn(256, 65536)).apply()

    /** Active native disassembly/assembly backend.
     *  - "rizin": Rizin librz_* backend, statically linked into librz_native.so (sole backend).
     *  Capstone/Keystone have been fully removed; Rizin is the only disassembly/assembly engine.
     *  The selection is applied through NativeEngine.select() at server start. */
    var nativeBackend: String
        get() = prefs.getString("nativeBackend", "rizin") ?: "rizin"
        set(value) = prefs.edit().putString("nativeBackend", "rizin").apply()

    /** Emulation readiness flag for the Unidbg integration. When true, the taffy_emulate_call
     *  tool can load and execute exported functions of the SO under Unidbg to verify
     *  patch semantics. UnidbgEmulator.available() is checked at runtime so the flag
     *  is safe to leave on even if the device cannot emulate. */
    var emulationEnabled: Boolean
        get() = prefs.getBoolean("emulationEnabled", true)
        set(value) = prefs.edit().putBoolean("emulationEnabled", value).apply()

    /** Hard cap on the textual size of a single tool result (characters). 0 disables it.
     *  When set, McpHttpServer truncates the JSON payload text past this limit and appends
     *  a "[truncated]" marker — bounding the LLM context cost of chatty tools
     *  (taffy_read_disasm, list, search) without losing the ability to page via cursors. */
    var toolResultMaxChars: Int
        get() = prefs.getInt("toolResultMaxChars", 0)
        set(value) = prefs.edit().putInt("toolResultMaxChars", value.coerceIn(0, 1_000_000)).apply()

    /** When true, a failed disassembly falls back to .byte pseudo-instructions so the
     *  disasm window always returns something readable. When false, an engine failure
     *  yields an empty text window (useful for detecting backend regressions). */
    var disasmPseudoFallback: Boolean
        get() = prefs.getBoolean("disasmPseudoFallback", true)
        set(value) = prefs.edit().putBoolean("disasmPseudoFallback", value).apply()

    var hexdumpMaxBytes: Int
        get() = prefs.getInt("hexdumpMaxBytes", 512)
        set(value) = prefs.edit().putInt("hexdumpMaxBytes", value.coerceIn(16, 4096)).apply()

    var maxRequestKb: Int
        get() = prefs.getInt("maxRequestKb", 1024)
        set(value) = prefs.edit().putInt("maxRequestKb", value.coerceIn(64, 16384)).apply()

    var outputConflictStrategy: String
        get() = prefs.getString("outputConflictStrategy", "rename") ?: "rename"
        set(value) = prefs.edit().putString("outputConflictStrategy", if (value == "overwrite") "overwrite" else "rename").apply()

    var writePatchReport: Boolean
        get() = prefs.getBoolean("writePatchReport", true)
        set(value) = prefs.edit().putBoolean("writePatchReport", value).apply()

    var editStrictValidation: Boolean
        get() = prefs.getBoolean("editStrictValidation", true)
        set(value) = prefs.edit().putBoolean("editStrictValidation", value).apply()

    var editCheckDeep: Boolean
        get() = prefs.getBoolean("editCheckDeep", true)
        set(value) = prefs.edit().putBoolean("editCheckDeep", value).apply()

    var buildCopyToWorkDir: Boolean
        get() = prefs.getBoolean("buildCopyToWorkDir", false)
        set(value) = prefs.edit().putBoolean("buildCopyToWorkDir", value).apply()

    var maxPatchBytes: Int
        get() = prefs.getInt("maxPatchBytes", 4096)
        set(value) = prefs.edit().putInt("maxPatchBytes", value.coerceIn(1, 65536)).apply()

    var maxBuildOutputs: Int
        get() = prefs.getInt("maxBuildOutputs", 200)
        set(value) = prefs.edit().putInt("maxBuildOutputs", value.coerceIn(10, 2000)).apply()

    var maxSnapshots: Int
        get() = prefs.getInt("maxSnapshots", 20)
        set(value) = prefs.edit().putInt("maxSnapshots", value.coerceIn(1, 100)).apply()

    var auditLogEnabled: Boolean
        get() = prefs.getBoolean("auditLogEnabled", true)
        set(value) = prefs.edit().putBoolean("auditLogEnabled", value).apply()

    var autoSnapshotBeforeEdit: Boolean
        get() = prefs.getBoolean("autoSnapshotBeforeEdit", false)
        set(value) = prefs.edit().putBoolean("autoSnapshotBeforeEdit", value).apply()

    var auditPersist: Boolean
        get() = prefs.getBoolean("auditPersist", true)
        set(value) = prefs.edit().putBoolean("auditPersist", value).apply()

    var maxCompareRanges: Int
        get() = prefs.getInt("maxCompareRanges", 500)
        set(value) = prefs.edit().putInt("maxCompareRanges", value.coerceIn(10, 5000)).apply()

    var defaultBuildVariants: Int
        get() = prefs.getInt("defaultBuildVariants", 8)
        set(value) = prefs.edit().putInt("defaultBuildVariants", value.coerceIn(1, 64)).apply()

    var maxAudits: Int
        get() = prefs.getInt("maxAudits", 100)
        set(value) = prefs.edit().putInt("maxAudits", value.coerceIn(10, 1000)).apply()

    var editAutoPersist: Boolean
        get() = prefs.getBoolean("editAutoPersist", false)
        set(value) = prefs.edit().putBoolean("editAutoPersist", value).apply()

    var defaultDisasmBytes: Int
        get() = prefs.getInt("defaultDisasmBytes", 256)
        set(value) = prefs.edit().putInt("defaultDisasmBytes", value.coerceIn(16, 16384)).apply()

    var includeCategoryInSchema: Boolean
        get() = prefs.getBoolean("includeCategoryInSchema", true)
        set(value) = prefs.edit().putBoolean("includeCategoryInSchema", value).apply()

    /** Lean tool exposure: when true, tools/list only advertises a compact core set plus the
     *  meta/discovery tools instead of the full 25-tool surface. The full per-tool schema is
     *  still available via taffy_meta_info (action=describe), dramatically reducing LLM
     *  context usage while keeping every capability reachable. */
    var leanTools: Boolean
        get() = prefs.getBoolean("leanTools", true)
        set(value) = prefs.edit().putBoolean("leanTools", value).apply()

    /**
     * 只向客户端广告这些分类的工具（逗号分隔，空 = 全部）。
     *
     * 隐藏 ≠ 禁用：被隐藏的工具仍可按名调用（callToolPayload 走 byName 全量目录），
     * 也能用 taffy_tool_find 检索到。用于把 tools/list 从 ~120 个收窄到几类，
     * 省客户端上下文。
     */
    var toolAdvertiseCategories: String
        get() = prefs.getString("toolAdvertiseCategories", "") ?: ""
        set(value) = prefs.edit().putString("toolAdvertiseCategories", value.trim()).apply()

    /**
     * 工具广告的名字白名单（逗号分隔；非空时**优先于** [toolAdvertiseCategories]）。
     *
     * 分类粒度最细也切不到「十几个工具」，客户端有工具数硬上限时只能精确点名。
     * 与分类收窄同语义：只影响 tools/list，不影响调用与检索。
     */
    var toolAdvertiseNames: String
        get() = prefs.getString("toolAdvertiseNames", "") ?: ""
        set(value) = prefs.edit().putString("toolAdvertiseNames", value.trim()).apply()

    var logMaxLines: Int
        get() = prefs.getInt("logMaxLines", 180)
        set(value) = prefs.edit().putInt("logMaxLines", value.coerceIn(50, 2000)).apply()

    var collectToolStats: Boolean
        get() = prefs.getBoolean("collectToolStats", true)
        set(value) = prefs.edit().putBoolean("collectToolStats", value).apply()

    var toolStatsPersist: Boolean
        get() = prefs.getBoolean("toolStatsPersist", true)
        set(value) = prefs.edit().putBoolean("toolStatsPersist", value).apply()

    var adaptiveLeanTools: Boolean
        get() = prefs.getBoolean("adaptiveLeanTools", true)
        set(value) = prefs.edit().putBoolean("adaptiveLeanTools", value).apply()

    var maxConcurrentTools: Int
        get() = prefs.getInt("maxConcurrentTools", 1)
        set(value) = prefs.edit().putInt("maxConcurrentTools", value.coerceIn(1, 16)).apply()

    var requestTimeoutMs: Int
        get() = prefs.getInt("requestTimeoutMs", 30000)
        set(value) = prefs.edit().putInt("requestTimeoutMs", value.coerceIn(5000, 300000)).apply()

    /**
     * Per-tool rate limit expressed as max calls per minute. 0 disables
     * the limiter. When set, a sliding 60s window is enforced per tool
     * name in McpHttpServer.callTool; over-the-limit calls are rejected
     * with code RATE_LIMITED before any heavy work runs.
     */
    var toolCallRateLimitPerMin: Int
        get() = prefs.getInt("toolCallRateLimitPerMin", 0)
        set(value) = prefs.edit().putInt("toolCallRateLimitPerMin", value.coerceIn(0, 60000)).apply()

    /**
     * Comma-separated list of tool names refused with code TOOL_DISABLED
     * regardless of presence in the catalog. Lets an operator disable a
     * destructive tool (taffy_edit_asm, taffy_edit_hex, ...) without
     * rebuilding the binary. Whitespace is tolerated.
     */
    var disabledTools: String
        get() = prefs.getString("disabledTools", "") ?: ""
        set(value) = prefs.edit().putString("disabledTools", value).apply()

    /**
     * 虚拟屏（隐藏 display）功能总开关。默认开启。
     * 关闭后：taffy_vdisplay 从 tools/list 消失（调用返回 VDISPLAY_DISABLED，清理类动作仍可用）、
     * 后台日志监听线程停转、设置页只保留开关本身。
     */
    var virtualDisplayEnabled: Boolean
        get() = prefs.getBoolean("virtualDisplayEnabled", true)
        set(value) = prefs.edit().putBoolean("virtualDisplayEnabled", value).apply()

    /** 破坏性工具拦截（借鉴 fler 的 destructive-tools）。默认关闭，不改变原工作流；
     *  开启后 McpHttpServer 拒绝 ToolSafety.isDestructive(name) 的调用（写/删/签名等）。 */
    var blockDestructiveTools: Boolean
        get() = prefs.getBoolean("blockDestructiveTools", false)
        set(value) = prefs.edit().putBoolean("blockDestructiveTools", value).apply()

    var scanApks: Boolean
        get() = prefs.getBoolean("scanApks", true)
        set(value) = prefs.edit().putBoolean("scanApks", value).apply()

    var scanSubdirectories: Boolean
        get() = prefs.getBoolean("scanSubdirectories", true)
        set(value) = prefs.edit().putBoolean("scanSubdirectories", value).apply()

    var maxScanDepth: Int
        get() = prefs.getInt("maxScanDepth", 8)
        set(value) = prefs.edit().putInt("maxScanDepth", value.coerceIn(0, 32)).apply()

    var skipFilesLargerThanMb: Int
        get() = prefs.getInt("skipFilesLargerThanMb", 512)
        set(value) = prefs.edit().putInt("skipFilesLargerThanMb", value.coerceIn(16, 4096)).apply()

    var logLevel: String
        get() = prefs.getString("logLevel", "I") ?: "I"
        set(value) {
            prefs.edit().putString("logLevel", if (value in setOf("I", "W", "E")) value else "I").apply()
            // 日志级别被改：立刻让 AppLog 的级别缓存失效，否则新级别要等下次冷启动才生效
            AppLog.invalidateLevelCache()
        }

    var autoCheckUpdates: Boolean
        get() = prefs.getBoolean("autoCheckUpdates", true)
        set(value) = prefs.edit().putBoolean("autoCheckUpdates", value).apply()

    /** 更新频道：stable（正式版）/ beta（测试版，prerelease）。上游 1.0.21 借鉴。 */
    var updateChannel: String
        get() = prefs.getString("updateChannel", "stable") ?: "stable"
        set(value) = prefs.edit().putString("updateChannel", if (value == "beta") "beta" else "stable").apply()

    // ---- Cloudflare Tunnel ----
    var tunnelMode: String
        get() = prefs.getString("tunnelMode", "off") ?: "off"
        set(value) = prefs.edit().putString("tunnelMode", if (value in setOf("off", "quick", "named")) value else "off").apply()

    var tunnelAutoStart: Boolean
        get() = prefs.getBoolean("tunnelAutoStart", false)
        set(value) = prefs.edit().putBoolean("tunnelAutoStart", value).apply()

    /**
     * Independent gate for [com.soreverse.mcp.service.BootReceiver]: when true the foreground
     * service is started after `BOOT_COMPLETED`. Until this existed, [BootReceiver] borrowed
     * [tunnelAutoStart] as its only gate, which conflated two unrelated concepts — flipping
     * "auto-start the tunnel with the service" on would also pull the entire MCP server up at
     * every phone reboot, which surprised users who only meant to switch the tunnel on. This
     * flag deliberately defaults to `false`.
     */
    var bootAutoStart: Boolean
        get() = prefs.getBoolean("bootAutoStart", false)
        set(value) = prefs.edit().putBoolean("bootAutoStart", value).apply()

    var tunnelTargetPort: Int
        get() = prefs.getInt("tunnelTargetPort", 8000)
        set(value) = prefs.edit().putInt("tunnelTargetPort", value.coerceIn(1, 65535)).apply()

    var tunnelNamedToken: String
        get() = prefs.getString("tunnelNamedToken", "") ?: ""
        set(value) = prefs.edit().putString("tunnelNamedToken", value.trim()).apply()

    var tunnelNamedPublicUrl: String
        get() = prefs.getString("tunnelNamedPublicUrl", "") ?: ""
        set(value) = prefs.edit().putString("tunnelNamedPublicUrl", value.trim()).apply()

    var tunnelHistoryUrls: String
        get() = prefs.getString("tunnelHistoryUrls", "") ?: ""
        set(value) = prefs.edit().putString("tunnelHistoryUrls", value).apply()

    var tunnelHistoryEnabled: Boolean
        get() = prefs.getBoolean("tunnelHistoryEnabled", true)
        set(value) = prefs.edit().putBoolean("tunnelHistoryEnabled", value).apply()

    // ---- Bore Tunnel ----
    var tunnelType: String
        get() = prefs.getString("tunnelType", "cloudflare") ?: "cloudflare"
        set(value) = prefs.edit().putString("tunnelType", if (value in setOf("cloudflare", "bore")) value else "cloudflare").apply()

    var boreHost: String
        get() = prefs.getString("boreHost", "bore.pub") ?: "bore.pub"
        set(value) = prefs.edit().putString("boreHost", value.trim()).apply()

    var borePort: Int
        get() = prefs.getInt("borePort", 7835)
        set(value) = prefs.edit().putInt("borePort", value.coerceIn(1, 65535)).apply()

    var boreSecret: String
        get() = prefs.getString("boreSecret", "") ?: ""
        set(value) = prefs.edit().putString("boreSecret", value.trim()).apply()

    var boreMode: String
        get() = prefs.getString("boreMode", "off") ?: "off"
        set(value) = prefs.edit().putString("boreMode", if (value in setOf("off", "quick", "named")) value else "off").apply()

    var tunnelProtocol: String
        get() = prefs.getString("tunnelProtocol", "http2") ?: "http2"
        set(value) = prefs.edit().putString("tunnelProtocol", if (value in setOf("http2", "quic", "auto")) value else "http2").apply()

    var tunnelEdgeIpVersion: String
        get() = prefs.getString("tunnelEdgeIpVersion", "4") ?: "4"
        set(value) = prefs.edit().putString("tunnelEdgeIpVersion", if (value in setOf("4", "6", "auto")) value else "4").apply()

    var tunnelReconnect: Boolean
        get() = prefs.getBoolean("tunnelReconnect", true)
        set(value) = prefs.edit().putBoolean("tunnelReconnect", value).apply()

    /** Periodic liveness ping to keep the cloudflared process from being considered idle by the OS. */
    var tunnelKeepAlive: Boolean
        get() = prefs.getBoolean("tunnelKeepAlive", true)
        set(value) = prefs.edit().putBoolean("tunnelKeepAlive", value).apply()

    /**
     * Seconds between cloudflared process liveness probes when [tunnelKeepAlive]
     * is enabled. The earlier hard-coded value of 8s was too eager on devices
     * with congested radio and false-triggered the restart path; defaulting
     * to 15s gives the local socket probe more breathing room before a single
     * flaky connect flips the tunnel into restart churn.
     */
    var tunnelKeepaliveIntervalSec: Int
        get() = prefs.getInt("tunnelKeepaliveIntervalSec", 15)
        set(value) = prefs.edit().putInt("tunnelKeepaliveIntervalSec", value.coerceIn(5, 300)).apply()

    /**
     * Seconds to wait after a tunnel FAILED broadcast before attempting an
     * auto reconnect. The previous hard-coded 3s was too short for the user
     * toggling the MCP master switch off — the reconnect thread would start
     * cloudflared again before onDestroy's tunnel.stop() had finished joining
     * the watch thread, leading to the reported crash. Default 5s;
     * increasing this gives the Service teardown a clear window.
     */
    var tunnelReconnectBackoffSec: Int
        get() = prefs.getInt("tunnelReconnectBackoffSec", 5)
        set(value) = prefs.edit().putInt("tunnelReconnectBackoffSec", value.coerceIn(1, 60)).apply()

    var tunnelLogLevel: String
        get() = prefs.getString("tunnelLogLevel", "info") ?: "info"
        set(value) = prefs.edit().putString("tunnelLogLevel", if (value in setOf("debug", "info", "warn", "error", "fatal")) value else "info").apply()

    // ---- APK MCP bridge ----
    /** Single bridge URL (legacy, maps to first entry in [apkMcpConfigs]). */
    var apkMcpUrl: String
        get() {
            val configs = apkMcpConfigs
            return configs.firstOrNull()?.url ?: ""
        }
        set(value) {
            val configs = apkMcpConfigs.toMutableList()
            if (configs.isEmpty()) {
                configs.add(BridgeConfig(name = "桥接 1", url = value.trim(), token = apkMcpToken))
            } else {
                configs[0] = configs[0].copy(url = value.trim())
            }
            apkMcpConfigs = configs
        }

    /** Single bridge token (legacy, maps to first entry in [apkMcpConfigs]). */
    var apkMcpToken: String
        get() {
            val configs = apkMcpConfigs
            return configs.firstOrNull()?.token ?: ""
        }
        set(value) {
            val configs = apkMcpConfigs.toMutableList()
            if (configs.isEmpty()) {
                configs.add(BridgeConfig(name = "桥接 1", url = apkMcpUrl, token = sanitizeCredential(value)))
            } else {
                configs[0] = configs[0].copy(token = sanitizeCredential(value))
            }
            apkMcpConfigs = configs
        }

    /**
     * 桥接配置：name 为人类可读名字（UI 显示），url 为 MCP 端点，token 为可选 Bearer，
     * prefix 为工具名前缀（留空自动检测；非空则以此前缀暴露工具，如 "MCP1_read_file"）。
     * 唯一约束：name 在列表内不重复（自动去重后缀）。
     */
    data class BridgeConfig(
        val name: String,
        val url: String,
        val token: String = "",
        val prefix: String = "",
    )

    /** Multiple bridge configurations as a JSON array of {name,url,token,prefix} objects. */
    var apkMcpConfigs: List<BridgeConfig>
        get() {
            val raw = prefs.getString("apkMcpConfigs", "") ?: ""
            if (raw.isBlank()) {
                val legacyUrl = prefs.getString("apkMcpUrl", "") ?: ""
                return if (legacyUrl.isNotBlank()) {
                    val legacyToken = sanitizeCredential(prefs.getString("apkMcpToken", "").orEmpty())
                    listOf(BridgeConfig(name = "桥接 1", url = legacyUrl, token = legacyToken))
                } else emptyList()
            }
            return try {
                val arr = org.json.JSONArray(raw)
                val out = mutableListOf<BridgeConfig>()
                val used = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val url = obj.optString("url", "")
                    if (url.isBlank()) continue
                    val rawName = obj.optString("name", "")
                    val name = if (rawName.isBlank()) "桥接 ${out.size + 1}"
                    else if (rawName in used) "${rawName}_${out.size + 1}"
                    else rawName
                    used.add(name)
                    out.add(BridgeConfig(
                        name = name,
                        url = url,
                        token = sanitizeCredential(obj.optString("token", "")),
                        prefix = obj.optString("prefix", ""),
                    ))
                }
                out
            } catch (_: Exception) { emptyList() }
        }
        set(value) {
            val arr = org.json.JSONArray()
            val used = mutableSetOf<String>()
            value.forEach { config ->
                val baseName = config.name.ifBlank { "桥接 ${used.size + 1}" }
                val name = if (baseName in used) "${baseName}_${used.size + 1}" else baseName
                used.add(name)
                arr.put(org.json.JSONObject()
                    .put("name", name)
                    .put("url", config.url.trim())
                    .put("token", config.token)
                    .put("prefix", config.prefix.trim()))
            }
            prefs.edit().putString("apkMcpConfigs", arr.toString()).apply()
            val first = value.firstOrNull()
            prefs.edit()
                .putString("apkMcpUrl", first?.url?.trim() ?: "")
                .putString("apkMcpToken", first?.token?.let { sanitizeCredential(it) } ?: "")
                .apply()
        }

    var apkMcpAutoProbe: Boolean
        get() = prefs.getBoolean("apkMcpAutoProbe", false)
        set(value) = prefs.edit().putBoolean("apkMcpAutoProbe", value).apply()

    var apkMcpMergeTools: Boolean
        get() = prefs.getBoolean("apkMcpMergeTools", true)
        set(value) = prefs.edit().putBoolean("apkMcpMergeTools", value).apply()

    /** 统一工具模式：tools/list 只暴露 taffy_unified 一个工具，所有工具经它分发。
     *  用于客户端工具数量受限（如仅支持少量工具）时绕过限制。默认关闭。 */
    var unifiedToolMode: Boolean
        get() = prefs.getBoolean("unifiedToolMode", false)
        set(value) = prefs.edit().putBoolean("unifiedToolMode", value).apply()

    /** MCP 桥接工具禁用映射（key = "bridgeName::toolName"），JSON 字符串。 */
    var toolDisableMapRaw: String
        get() = prefs.getString("toolDisableMap", "{}") ?: "{}"
        set(value) = prefs.edit().putString("toolDisableMap", value).apply()

    var apkMcpProbeTimeoutMs: Int
        get() = prefs.getInt("apkMcpProbeTimeoutMs", 8000)
        set(value) = prefs.edit().putInt("apkMcpProbeTimeoutMs", value.coerceIn(2000, 30000)).apply()

    // ---- UX / combo ----
    // ---- AI deep analysis ----
    /**
     * AI 通道级属性（provider/endpoint/key/model/temperature/自定义头体）现在都存在
     * [AiChannelStore] 的「激活通道」里，这里是转发。
     *
     * 老版本把这几项直接摊在 prefs 上；第一次读通道列表时会自动把老配置无损迁成 `default` 通道，
     * 所以升级后不需要用户重新填一遍。
     */
    var aiProvider: String
        get() = AiChannelStore.active(appContext, prefs).provider
        set(value) = AiChannelStore.updateActive(appContext, prefs) {
            it.copy(provider = if (value in setOf("openai", "anthropic", "gemini")) value else "openai")
        }

    var aiEndpoint: String
        get() = AiChannelStore.active(appContext, prefs).endpoint
        set(value) = AiChannelStore.updateActive(appContext, prefs) {
            it.copy(endpoint = value.trim().trimEnd('/'))
        }

    var aiApiKey: String
        get() {
            val ch = AiChannelStore.active(appContext, prefs)
            return AiChannelStore.apiKey(appContext, ch.id)
        }
        set(value) {
            val ch = AiChannelStore.active(appContext, prefs)
            AiChannelStore.setApiKey(appContext, ch.id, sanitizeCredential(value))
        }

    var aiModel: String
        get() = AiChannelStore.active(appContext, prefs).model
        set(value) = AiChannelStore.updateActive(appContext, prefs) { it.copy(model = value.trim()) }

    var aiTemperature: Float
        get() = AiChannelStore.active(appContext, prefs).temperature
        set(value) = AiChannelStore.updateActive(appContext, prefs) {
            it.copy(temperature = value.coerceIn(0f, 2f))
        }

    /**
     * AI 通道故障转移开关（默认开）：发请求前探一下当前通道，挂了按顺序切到能用的那条。
     * 关掉后行为回到「只用激活通道」，不产生任何额外请求。
     */
    var aiFailoverEnabled: Boolean
        get() = prefs.getBoolean("aiFailoverEnabled", true)
        set(value) = prefs.edit().putBoolean("aiFailoverEnabled", value).apply()

    /**
     * 确保 AI 配置指向一条当前可用的通道。[force] 忽略 5 分钟成功缓存。
     *
     * 返回 true 表示「有一条可用」或「没开故障转移 / 没配通道」（此时调用方沿用当前配置）；
     * 返回 false 表示探测过且全挂 —— 也不抛异常，调用方照旧发请求，把真实错误暴露给用户。
     */
    suspend fun ensureUsableAiChannel(force: Boolean = false): Boolean {
        if (!aiFailoverEnabled) return true
        // 用 Cancellable 版：探测期间页面被关掉时不能把 CancellationException 吞成 true
        return runCatchingCancellable {
            val channels = AiChannelStore.channels(appContext, prefs)
            if (channels.isEmpty()) return@runCatchingCancellable true
            AiFailover.resolveUsableChannel(appContext, prefs, force) != null
        }.getOrDefault(true)
    }

    /**
     * AI 工具调用模式（对齐 AstrBot 的 `tool_schema_mode`）：
     *
     *  - `full`：走 provider 原生 function calling，tools schema 每轮随请求重发；
     *  - `skills_like`：不发原生 tools，把工具文档写进 system prompt，模型用
     *    `<tool_call>` 文本发起调用。适合中转/小模型不支持 function calling 的情况。
     *
     * 读写都做归一：任何未知值一律落回 `full`，避免设置里留个拼错的字符串让引擎走错分支。
     */
    var aiToolSchemaMode: String
        get() = if (prefs.getString("aiToolSchemaMode", "full").orEmpty().trim().lowercase() == "skills_like") {
            "skills_like"
        } else {
            "full"
        }
        set(value) = prefs.edit()
            .putString("aiToolSchemaMode", if (value.trim().lowercase() == "skills_like") "skills_like" else "full")
            .apply()

    var aiMaxIterations: Int
        get() = prefs.getInt("aiMaxIterations", 28)
        set(value) = prefs.edit().putInt("aiMaxIterations", value.coerceIn(4, 80)).apply()

    var aiHistorySoftLimit: Int
        get() = prefs.getInt("aiHistorySoftLimit", 24)
        set(value) = prefs.edit().putInt("aiHistorySoftLimit", value.coerceIn(8, 120)).apply()

    var aiCustomHeadersJson: String
        get() = AiChannelStore.active(appContext, prefs).headersJson
        set(value) = AiChannelStore.updateActive(appContext, prefs) {
            it.copy(headersJson = value.ifBlank { "{}" })
        }

    var aiCustomBodyJson: String
        get() = AiChannelStore.active(appContext, prefs).bodyJson
        set(value) = AiChannelStore.updateActive(appContext, prefs) {
            it.copy(bodyJson = value.ifBlank { "{}" })
        }

    /** 通道管理入口：UI 需要列通道/切换/增删，但不能直接拿到私有 prefs。 */
    internal fun aiChannels(): List<AiChannel> = AiChannelStore.channels(appContext, prefs)

    internal fun aiActiveChannelId(): String = AiChannelStore.activeId(appContext, prefs)

    internal fun aiSetActiveChannel(id: String) = AiChannelStore.setActive(appContext, prefs, id)

    internal fun aiCreateChannel(name: String): AiChannel = AiChannelStore.create(appContext, prefs, name)

    internal fun aiRenameChannel(id: String, name: String) {
        val ch = AiChannelStore.channels(appContext, prefs).firstOrNull { it.id == id } ?: return
        AiChannelStore.upsert(appContext, prefs, ch.copy(name = name.trim().ifBlank { ch.name }))
    }

    internal fun aiRemoveChannel(id: String): Boolean = AiChannelStore.remove(appContext, prefs, id)

    /**
     * 本地 AI 网关端口：0 = 关闭。
     *
     * 网关把这里配好的 OpenAI 兼容渠道暴露成 `/v1/chat/completions`，只监听 127.0.0.1，
     * 所以端口是否对外开放由隧道/端口转发决定，而不是由这里决定。
     */
    var aiGatewayPort: Int
        get() = prefs.getInt("aiGatewayPort", 0)
        set(value) = prefs.edit().putInt("aiGatewayPort", if (value in 0..65535) value else 0).apply()

    /** 网关访问 token（可空 = 不校验）。与 aiApiKey 一样进 SecretStore，不落明文 prefs。 */
    var aiGatewayToken: String
        get() {
            SecretStore.get(appContext, "aiGatewayToken")?.let { return it }
            val legacy = prefs.getString("aiGatewayToken", "").orEmpty()
            if (legacy.isNotBlank()) {
                SecretStore.put(appContext, "aiGatewayToken", legacy)
                prefs.edit().remove("aiGatewayToken").apply()
                return legacy
            }
            return ""
        }
        set(value) {
            SecretStore.put(appContext, "aiGatewayToken", value.trim())
            prefs.edit().remove("aiGatewayToken").apply()
        }

    var aiSystemPrompt: String
        get() = prefs.getString("aiSystemPrompt", DEFAULT_AI_SYSTEM_PROMPT) ?: DEFAULT_AI_SYSTEM_PROMPT
        set(value) = prefs.edit().putString(
            "aiSystemPrompt",
            value.ifBlank { DEFAULT_AI_SYSTEM_PROMPT },
        ).apply()

    fun resetAccessToken(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        SecretStore.put(appContext, "accessToken", token)
        prefs.edit().remove("accessToken").apply()
        return token
    }

    fun snapshot(maskSecrets: Boolean = true): org.json.JSONObject {
        fun mask(value: String): String {
            if (!maskSecrets || value.isBlank()) return value
            if (value.length <= 8) return "****"
            return value.take(4) + "…" + value.takeLast(4)
        }
        return org.json.JSONObject()
            .put("appearance", org.json.JSONObject()
                .put("language", language)
                .put("themeMode", themeMode)
                .put("editorTheme", editorTheme)
                .put("accentColor", accentColor)
                .put("pureBlackDark", pureBlackDark)
                .put("dynamicColor", dynamicColor)
                .put("uiDensity", uiDensity)
                .put("cornerStyle", cornerStyle)
                .put("motionMode", motionMode)
                .put("showAdvancedHome", showAdvancedHome)
                .put("highContrast", highContrast)
                .put("textScale", textScale)
                .put("predictiveBackEnabled", predictiveBackEnabled))
            .put("service", org.json.JSONObject()
                .put("port", port)
                .put("bindHost", bindHost)
                .put("authEnabled", authEnabled)
                .put("accessToken", mask(accessToken))
                .put("defaultWorkDirPath", defaultWorkDirPath)
                .put("useDefaultWorkDir", useDefaultWorkDir)
                .put("hasTreeUri", treeUri != null)
                .put("fullStorageAccess", fullStorageAccess)
                .put("floatingEnabled", floatingEnabled)
                .put("wakeLockEnabled", wakeLockEnabled)
                .put("bootAutoStart", bootAutoStart))
            .put("mcpTools", org.json.JSONObject()
                .put("apkSignKeySource", apkSignKeySource)
                .put("apkSignKeystoreName", apkSignKeystoreName)
                .put("apkSignKeystoreAlias", apkSignKeystoreAlias)
                .put("apkSignKeystorePass", mask(apkSignKeystorePass))
                .put("apkSignScheme", apkSignScheme)
                .put("apkV1SignerEnabled", apkV1SignerEnabled)
                .put("apkV1SignerName", apkV1SignerName)
                .put("apkAutoSign", apkAutoSign)
                .put("apkKeepV2V3WhenNoSign", apkKeepV2V3WhenNoSign)
                .put("tempWorkspaceLimit", tempWorkspaceLimit)
                .put("tempWorkspaceCount", TempWorkspaceManager.count(appContext)))
            .put("engine", org.json.JSONObject()
                .put("indexCacheEnabled", indexCacheEnabled)
                .put("parseMetadataInList", parseMetadataInList)
                .put("defaultLimit", defaultLimit)
                .put("stringLimit", stringLimit)
                .put("disasmLimit", disasmLimit)
                .put("disasmMaxBytes", disasmMaxBytes)
                .put("nativeBackend", nativeBackend)
                .put("emulationEnabled", emulationEnabled)
                .put("toolResultMaxChars", toolResultMaxChars)
                .put("disasmPseudoFallback", disasmPseudoFallback)
                .put("hexdumpMaxBytes", hexdumpMaxBytes)
                .put("maxRequestKb", maxRequestKb)
                .put("outputConflictStrategy", outputConflictStrategy)
                .put("writePatchReport", writePatchReport)
                .put("editStrictValidation", editStrictValidation)
                .put("editCheckDeep", editCheckDeep)
                .put("buildCopyToWorkDir", buildCopyToWorkDir)
                .put("maxPatchBytes", maxPatchBytes)
                .put("maxBuildOutputs", maxBuildOutputs)
                .put("maxSnapshots", maxSnapshots)
                .put("auditLogEnabled", auditLogEnabled)
                .put("autoSnapshotBeforeEdit", autoSnapshotBeforeEdit)
                .put("auditPersist", auditPersist)
                .put("maxCompareRanges", maxCompareRanges)
                .put("defaultBuildVariants", defaultBuildVariants)
                .put("maxAudits", maxAudits)
                .put("editAutoPersist", editAutoPersist)
                .put("defaultDisasmBytes", defaultDisasmBytes)
                .put("includeCategoryInSchema", includeCategoryInSchema)
                .put("leanTools", leanTools)
                .put("toolAdvertiseCategories", toolAdvertiseCategories)
                .put("toolAdvertiseNames", toolAdvertiseNames)
                .put("logMaxLines", logMaxLines)
                .put("collectToolStats", collectToolStats)
                .put("toolStatsPersist", toolStatsPersist)
                .put("adaptiveLeanTools", adaptiveLeanTools)
                .put("maxConcurrentTools", maxConcurrentTools)
                .put("requestTimeoutMs", requestTimeoutMs)
                .put("toolCallRateLimitPerMin", toolCallRateLimitPerMin)
                .put("disabledTools", disabledTools)
                .put("virtualDisplayEnabled", virtualDisplayEnabled)
                .put("scanApks", scanApks)
                .put("scanSubdirectories", scanSubdirectories)
                .put("maxScanDepth", maxScanDepth)
                .put("skipFilesLargerThanMb", skipFilesLargerThanMb)
                .put("logLevel", logLevel)
                .put("externalProbeUrl", externalProbeUrl))
            .put("tunnel", org.json.JSONObject()
                .put("tunnelMode", tunnelMode)
                .put("tunnelAutoStart", tunnelAutoStart)
                .put("tunnelTargetPort", tunnelTargetPort)
                .put("tunnelNamedToken", mask(tunnelNamedToken))
                .put("tunnelProtocol", tunnelProtocol)
                .put("tunnelEdgeIpVersion", tunnelEdgeIpVersion)
                .put("tunnelReconnect", tunnelReconnect)
                .put("tunnelKeepAlive", tunnelKeepAlive)
                .put("tunnelKeepaliveIntervalSec", tunnelKeepaliveIntervalSec)
                .put("tunnelReconnectBackoffSec", tunnelReconnectBackoffSec)
                .put("tunnelLogLevel", tunnelLogLevel))
            .put("apkBridge", org.json.JSONObject()
                .put("apkMcpUrl", apkMcpUrl)
                .put("apkMcpToken", mask(apkMcpToken))
                .put("apkMcpConfigs", org.json.JSONArray().apply {
                    apkMcpConfigs.forEach { c ->
                        put(org.json.JSONObject().put("url", c.url).put("token", mask(c.token)))
                    }
                })
                .put("apkMcpAutoProbe", apkMcpAutoProbe)
                .put("apkMcpMergeTools", apkMcpMergeTools)
                .put("apkMcpProbeTimeoutMs", apkMcpProbeTimeoutMs))
            .put("ai", org.json.JSONObject()
                .put("provider", aiProvider)
                .put("endpoint", aiEndpoint)
                .put("apiKey", mask(aiApiKey))
                .put("model", aiModel)
                .put("temperature", aiTemperature.toDouble())
                .put("toolSchemaMode", aiToolSchemaMode)
                .put("maxIterations", aiMaxIterations)
                .put("historySoftLimit", aiHistorySoftLimit)
                .put("customHeadersJson", aiCustomHeadersJson)
                .put("customBodyJson", aiCustomBodyJson)
                .put("systemPromptChars", aiSystemPrompt.length))
    }

    fun applyPatch(patch: org.json.JSONObject, allowSecrets: Boolean = true, allowSecurityFields: Boolean = false): org.json.JSONObject {
        val changed = org.json.JSONArray()
        fun touch(key: String) { changed.put(key) }
        fun obj(name: String): org.json.JSONObject? = patch.optJSONObject(name)
        fun applyBool(source: org.json.JSONObject?, key: String, apply: (Boolean) -> Unit) {
            if (source != null && source.has(key) && !source.isNull(key)) {
                apply(source.optBoolean(key))
                touch(key)
            }
        }
        fun applyInt(source: org.json.JSONObject?, key: String, apply: (Int) -> Unit) {
            if (source != null && source.has(key) && !source.isNull(key)) {
                apply(source.optInt(key))
                touch(key)
            }
        }
        fun applyStr(source: org.json.JSONObject?, key: String, apply: (String) -> Unit) {
            if (source != null && source.has(key) && !source.isNull(key)) {
                apply(source.optString(key))
                touch(key)
            }
        }
        val appearance = obj("appearance") ?: patch
        applyStr(appearance, "language") { language = it }
        applyStr(appearance, "themeMode") { themeMode = it }
        applyStr(appearance, "editorTheme") { editorTheme = it }
        applyStr(appearance, "accentColor") { accentColor = it }
        applyBool(appearance, "pureBlackDark") { pureBlackDark = it }
        applyBool(appearance, "dynamicColor") { dynamicColor = it }
        applyStr(appearance, "uiDensity") { uiDensity = it }
        applyStr(appearance, "cornerStyle") { cornerStyle = it }
        applyStr(appearance, "motionMode") { motionMode = it }
        applyBool(appearance, "showAdvancedHome") { showAdvancedHome = it }
        applyBool(appearance, "highContrast") { highContrast = it }
        applyStr(appearance, "textScale") { textScale = it }
        applyBool(appearance, "predictiveBackEnabled") { predictiveBackEnabled = it }

        val service = obj("service") ?: patch
        applyInt(service, "port") { port = it }
        if (allowSecurityFields) applyStr(service, "bindHost") { bindHost = it }
        if (allowSecurityFields) applyBool(service, "authEnabled") { authEnabled = it }
        if (allowSecrets && allowSecurityFields) applyStr(service, "accessToken") { accessToken = it }
        applyStr(service, "defaultWorkDirPath") { defaultWorkDirPath = it }
        applyBool(service, "useDefaultWorkDir") { useDefaultWorkDir = it }
        applyBool(service, "fullStorageAccess") { fullStorageAccess = it }
        applyBool(service, "floatingEnabled") { floatingEnabled = it }
        applyBool(service, "wakeLockEnabled") { wakeLockEnabled = it }
        applyBool(service, "bootAutoStart") { bootAutoStart = it }

        val mcpTools = obj("mcpTools") ?: patch
        applyStr(mcpTools, "apkSignKeySource") { apkSignKeySource = it }
        applyStr(mcpTools, "apkSignKeystoreName") { apkSignKeystoreName = it }
        applyStr(mcpTools, "apkSignKeystoreAlias") { apkSignKeystoreAlias = it }
        if (allowSecrets) applyStr(mcpTools, "apkSignKeystorePass") { apkSignKeystorePass = it }
        applyStr(mcpTools, "apkSignScheme") { apkSignScheme = it }
        applyBool(mcpTools, "apkV1SignerEnabled") { apkV1SignerEnabled = it }
        applyStr(mcpTools, "apkV1SignerName") { apkV1SignerName = it }
        applyBool(mcpTools, "apkAutoSign") { apkAutoSign = it }
        applyBool(mcpTools, "apkKeepV2V3WhenNoSign") { apkKeepV2V3WhenNoSign = it }
        applyInt(mcpTools, "tempWorkspaceLimit") { tempWorkspaceLimit = it }

        val engine = obj("engine") ?: patch
        applyBool(engine, "indexCacheEnabled") { indexCacheEnabled = it }
        applyBool(engine, "parseMetadataInList") { parseMetadataInList = it }
        applyInt(engine, "defaultLimit") { defaultLimit = it }
        applyInt(engine, "stringLimit") { stringLimit = it }
        applyInt(engine, "disasmLimit") { disasmLimit = it }
        applyInt(engine, "disasmMaxBytes") { disasmMaxBytes = it }
        applyStr(engine, "nativeBackend") { nativeBackend = it }
        applyBool(engine, "emulationEnabled") { emulationEnabled = it }
        applyInt(engine, "toolResultMaxChars") { toolResultMaxChars = it }
        applyBool(engine, "disasmPseudoFallback") { disasmPseudoFallback = it }
        applyInt(engine, "hexdumpMaxBytes") { hexdumpMaxBytes = it }
        applyInt(engine, "maxRequestKb") { maxRequestKb = it }
        applyStr(engine, "outputConflictStrategy") { outputConflictStrategy = it }
        applyBool(engine, "writePatchReport") { writePatchReport = it }
        applyBool(engine, "editStrictValidation") { editStrictValidation = it }
        applyBool(engine, "editCheckDeep") { editCheckDeep = it }
        applyBool(engine, "buildCopyToWorkDir") { buildCopyToWorkDir = it }
        applyInt(engine, "maxPatchBytes") { maxPatchBytes = it }
        applyInt(engine, "maxBuildOutputs") { maxBuildOutputs = it }
        applyInt(engine, "maxSnapshots") { maxSnapshots = it }
        applyBool(engine, "auditLogEnabled") { auditLogEnabled = it }
        applyBool(engine, "autoSnapshotBeforeEdit") { autoSnapshotBeforeEdit = it }
        applyBool(engine, "auditPersist") { auditPersist = it }
        applyInt(engine, "maxCompareRanges") { maxCompareRanges = it }
        applyInt(engine, "defaultBuildVariants") { defaultBuildVariants = it }
        applyInt(engine, "maxAudits") { maxAudits = it }
        applyBool(engine, "editAutoPersist") { editAutoPersist = it }
        applyInt(engine, "defaultDisasmBytes") { defaultDisasmBytes = it }
        applyBool(engine, "includeCategoryInSchema") { includeCategoryInSchema = it }
        applyBool(engine, "leanTools") { leanTools = it }
        applyStr(engine, "toolAdvertiseCategories") { toolAdvertiseCategories = it }
        applyStr(engine, "toolAdvertiseNames") { toolAdvertiseNames = it }
        applyInt(engine, "logMaxLines") { logMaxLines = it }
        applyBool(engine, "collectToolStats") { collectToolStats = it }
        applyBool(engine, "toolStatsPersist") { toolStatsPersist = it }
        applyBool(engine, "adaptiveLeanTools") { adaptiveLeanTools = it }
        applyInt(engine, "maxConcurrentTools") { maxConcurrentTools = it }
        applyInt(engine, "requestTimeoutMs") { requestTimeoutMs = it }
        applyInt(engine, "toolCallRateLimitPerMin") { toolCallRateLimitPerMin = it }
        applyStr(engine, "disabledTools") { disabledTools = it }
        applyBool(engine, "virtualDisplayEnabled") { virtualDisplayEnabled = it }
        applyBool(engine, "scanApks") { scanApks = it }
        applyBool(engine, "scanSubdirectories") { scanSubdirectories = it }
        applyInt(engine, "maxScanDepth") { maxScanDepth = it }
        applyInt(engine, "skipFilesLargerThanMb") { skipFilesLargerThanMb = it }
        applyStr(engine, "logLevel") { logLevel = it }
        applyStr(engine, "externalProbeUrl") { externalProbeUrl = it }

        val tunnel = obj("tunnel") ?: patch
        applyStr(tunnel, "tunnelMode") { tunnelMode = it }
        applyBool(tunnel, "tunnelAutoStart") { tunnelAutoStart = it }
        applyInt(tunnel, "tunnelTargetPort") { tunnelTargetPort = it }
        if (allowSecrets) applyStr(tunnel, "tunnelNamedToken") { tunnelNamedToken = it }
        applyStr(tunnel, "tunnelProtocol") { tunnelProtocol = it }
        applyStr(tunnel, "tunnelEdgeIpVersion") { tunnelEdgeIpVersion = it }
        applyBool(tunnel, "tunnelReconnect") { tunnelReconnect = it }
        applyBool(tunnel, "tunnelKeepAlive") { tunnelKeepAlive = it }
        applyInt(tunnel, "tunnelKeepaliveIntervalSec") { tunnelKeepaliveIntervalSec = it }
        applyInt(tunnel, "tunnelReconnectBackoffSec") { tunnelReconnectBackoffSec = it }
        applyStr(tunnel, "tunnelLogLevel") { tunnelLogLevel = it }

        val apk = obj("apkBridge") ?: patch
        applyStr(apk, "apkMcpUrl") { apkMcpUrl = it }
        if (allowSecrets) applyStr(apk, "apkMcpToken") { apkMcpToken = it }
        // Support setting multiple bridge configs via JSON array
        if (apk.has("apkMcpConfigs") && !apk.isNull("apkMcpConfigs")) {
            try {
                val arr = apk.optJSONArray("apkMcpConfigs")
                if (arr != null && arr.length() > 0) {
                    val configs = mutableListOf<BridgeConfig>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val url = obj.optString("url", "").trim()
                        if (url.isNotBlank()) {
                            val token = if (allowSecrets) obj.optString("token", "") else ""
                            configs.add(BridgeConfig(url, token))
                        }
                    }
                    if (configs.isNotEmpty()) apkMcpConfigs = configs
                }
            } catch (e: Exception) { com.soreverse.mcp.core.AppLog.w("silent-catch: ${e.message}") }
        }
        applyBool(apk, "apkMcpAutoProbe") { apkMcpAutoProbe = it }
        applyBool(apk, "apkMcpMergeTools") { apkMcpMergeTools = it }
        applyInt(apk, "apkMcpProbeTimeoutMs") { apkMcpProbeTimeoutMs = it }

        // Flat key support for AI convenience: taffy_app_config set key=value
        val flatKeys = listOf(
            "language", "themeMode", "editorTheme", "accentColor", "pureBlackDark", "dynamicColor", "uiDensity", "cornerStyle",
            "motionMode", "showAdvancedHome", "highContrast", "textScale", "predictiveBackEnabled",
            "port", "bindHost", "authEnabled", "accessToken", "floatingEnabled",
            "wakeLockEnabled", "bootAutoStart", "defaultLimit", "stringLimit", "disasmLimit",
            "disasmMaxBytes", "emulationEnabled", "leanTools", "adaptiveLeanTools", "toolAdvertiseCategories", "toolAdvertiseNames", "logLevel",
            "tunnelMode", "tunnelAutoStart", "tunnelTargetPort", "tunnelNamedToken", "tunnelProtocol",
            "apkMcpUrl", "apkMcpToken", "apkMcpAutoProbe", "apkMcpMergeTools", "disabledTools", "virtualDisplayEnabled",
            "maxConcurrentTools", "requestTimeoutMs", "toolResultMaxChars", "toolCallRateLimitPerMin",
        )
        for (key in flatKeys) {
            if (!patch.has(key) || patch.isNull(key)) continue
            if (patch.opt(key) is org.json.JSONObject) continue
            when (key) {
                "language" -> { language = patch.optString(key); touch(key) }
                "themeMode" -> { themeMode = patch.optString(key); touch(key) }
                "editorTheme" -> { editorTheme = patch.optString(key); touch(key) }
                "accentColor" -> { accentColor = patch.optString(key); touch(key) }
                "pureBlackDark" -> { pureBlackDark = patch.optBoolean(key); touch(key) }
                "dynamicColor" -> { dynamicColor = patch.optBoolean(key); touch(key) }
                "uiDensity" -> { uiDensity = patch.optString(key); touch(key) }
                "cornerStyle" -> { cornerStyle = patch.optString(key); touch(key) }
                "motionMode" -> { motionMode = patch.optString(key); touch(key) }
                "showAdvancedHome" -> { showAdvancedHome = patch.optBoolean(key); touch(key) }
                "highContrast" -> { highContrast = patch.optBoolean(key); touch(key) }
                "textScale" -> { textScale = patch.optString(key); touch(key) }
                "predictiveBackEnabled" -> { predictiveBackEnabled = patch.optBoolean(key); touch(key) }
                "port" -> { port = patch.optInt(key); touch(key) }
                "bindHost" -> if (allowSecurityFields) { bindHost = patch.optString(key); touch(key) }
                "authEnabled" -> if (allowSecurityFields) { authEnabled = patch.optBoolean(key); touch(key) }
                "accessToken" -> if (allowSecrets && allowSecurityFields) { accessToken = patch.optString(key); touch(key) }
                "floatingEnabled" -> { floatingEnabled = patch.optBoolean(key); touch(key) }
                "wakeLockEnabled" -> { wakeLockEnabled = patch.optBoolean(key); touch(key) }
                "bootAutoStart" -> { bootAutoStart = patch.optBoolean(key); touch(key) }
                "defaultLimit" -> { defaultLimit = patch.optInt(key); touch(key) }
                "stringLimit" -> { stringLimit = patch.optInt(key); touch(key) }
                "disasmLimit" -> { disasmLimit = patch.optInt(key); touch(key) }
                "disasmMaxBytes" -> { disasmMaxBytes = patch.optInt(key); touch(key) }
                "emulationEnabled" -> { emulationEnabled = patch.optBoolean(key); touch(key) }
                "leanTools" -> { leanTools = patch.optBoolean(key); touch(key) }
                "toolAdvertiseCategories" -> { toolAdvertiseCategories = patch.optString(key); touch(key) }
                "toolAdvertiseNames" -> { toolAdvertiseNames = patch.optString(key); touch(key) }
                "adaptiveLeanTools" -> { adaptiveLeanTools = patch.optBoolean(key); touch(key) }
                "logLevel" -> { logLevel = patch.optString(key); touch(key) }
                "tunnelMode" -> { tunnelMode = patch.optString(key); touch(key) }
                "tunnelAutoStart" -> { tunnelAutoStart = patch.optBoolean(key); touch(key) }
                "tunnelTargetPort" -> { tunnelTargetPort = patch.optInt(key); touch(key) }
                "tunnelNamedToken" -> if (allowSecrets && allowSecurityFields) { tunnelNamedToken = patch.optString(key); touch(key) }
                "tunnelProtocol" -> { tunnelProtocol = patch.optString(key); touch(key) }
                "apkMcpUrl" -> { apkMcpUrl = patch.optString(key); touch(key) }
                "apkMcpToken" -> if (allowSecrets) { apkMcpToken = patch.optString(key); touch(key) }
                "apkMcpAutoProbe" -> { apkMcpAutoProbe = patch.optBoolean(key); touch(key) }
                "apkMcpMergeTools" -> { apkMcpMergeTools = patch.optBoolean(key); touch(key) }
                "disabledTools" -> { disabledTools = patch.optString(key); touch(key) }
                "virtualDisplayEnabled" -> { virtualDisplayEnabled = patch.optBoolean(key); touch(key) }
                "maxConcurrentTools" -> { maxConcurrentTools = patch.optInt(key); touch(key) }
                "requestTimeoutMs" -> { requestTimeoutMs = patch.optInt(key); touch(key) }
                "toolResultMaxChars" -> { toolResultMaxChars = patch.optInt(key); touch(key) }
                "toolCallRateLimitPerMin" -> { toolCallRateLimitPerMin = patch.optInt(key); touch(key) }
            }
        }
        return org.json.JSONObject()
            .put("ok", true)
            .put("changed", changed)
            .put("changedCount", changed.length())
            .put("config", snapshot(maskSecrets = true))
    }

    fun schema(): org.json.JSONObject {
        fun enums(vararg values: String) = org.json.JSONArray(values.toList())
        return org.json.JSONObject()
            .put("appearance", org.json.JSONObject()
                .put("themeMode", enums("system", "light", "dark"))
                .put("accentColor", enums("blue", "teal", "indigo", "purple", "green", "orange", "red", "yellow", "pink", "mono"))
                .put("uiDensity", enums("compact", "comfortable", "spacious"))
                .put("cornerStyle", enums("small", "medium", "large", "xlarge"))
                .put("motionMode", enums("system", "reduced", "full"))
                .put("textScale", enums("xsmall", "small", "normal", "large", "xlarge"))
                .put("language", enums("system", "zh", "en")))
            .put("notes", "Use taffy_app_config action=get|set|schema|reset_token. Nested groups or flat keys both work. Secret fields are masked on get.")
    }

    /** Export all settings as a formatted JSON string. */
    fun toJsonString(maskSecrets: Boolean = true): String = snapshot(maskSecrets).toString(2)

    // ── 备份历史（最近成功导出的记录，最新在前，最多 20 条）──

    /** 读取备份历史记录。 */
    fun backupHistory(): List<BackupHistoryEntry> {
        val raw = prefs.getString("backupHistory", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(BackupHistoryEntry(timestamp = obj.optLong("t", 0L), sizeBytes = obj.optLong("s", 0L)))
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 记录一次成功备份（导出或导入），保留最近 20 条。 */
    fun recordBackup(timestamp: Long, sizeBytes: Long) {
        val next = buildList {
            add(BackupHistoryEntry(timestamp, sizeBytes))
            addAll(backupHistory().take(MAX_BACKUP_HISTORY - 1))
        }
        val arr = org.json.JSONArray()
        next.forEach { arr.put(org.json.JSONObject().put("t", it.timestamp).put("s", it.sizeBytes)) }
        prefs.edit().putString("backupHistory", arr.toString()).apply()
    }

    /** Import settings from a JSON string. Returns the applyPatch result. */
    fun fromJsonString(json: String, allowSecrets: Boolean = false): org.json.JSONObject {
        return applyPatch(org.json.JSONObject(json), allowSecrets = allowSecrets, allowSecurityFields = allowSecrets)
    }

    companion object {
        /** 进程级标记：迁移只在第一次构造时执行。 */
        @Volatile
        private var migrationsDone = false

        private const val MAX_BACKUP_HISTORY = 20
        const val DEFAULT_AI_SYSTEM_PROMPT =
            """You are SOMCP Deep Reverse Agent for Android native .so analysis.
Always call MCP tools to gather evidence before concluding. Prefer this workflow:
1) taffy_so_open (or reuse workspace if already open)
2) taffy_analyze_functions / taffy_analyze_cfg / taffy_analyze_xrefs / taffy_analyze_crypto as needed
3) taffy_analysis_report for structured findings
4) targeted disasm/hex/string/search only when necessary

Rules:
- Never invent symbols, addresses, or conclusions without tool evidence.
- Prefer real symbol names; if stripped, locate by address (fcn.xxxx / so_function:...@0x...).
- Keep intermediate tool results concise; final answer must be a structured reverse-engineering report with sections:
  Overview, Security, Key Functions, Crypto/Network, Attack Surface, Feasibility, Next Steps.
- Use Chinese if the user message is Chinese, otherwise English.
- If a tool fails, explain the failure and continue with alternative tools when possible."""
    }
}


/** 一次成功备份的记录（导出或导入）。 */
data class BackupHistoryEntry(val timestamp: Long, val sizeBytes: Long)

