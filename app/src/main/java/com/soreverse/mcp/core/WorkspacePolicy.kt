package com.soreverse.mcp.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 统一 MCP 工具工作区策略。
 *
 * 规则：
 *  - 未开启任何隧道（Cloudflare / Bore 均未运行）：MCP 工具的本地文件路径访问
 *    被限制在「设置页服务配置下的工作目录」([SettingsStore.defaultWorkDirPath]，
 *    优先取 SAF treeUri 解析出的真实路径) + 应用私有目录 + 系统临时目录。
 *  - 只要开启任一隧道：额外放行 /sdcard 与 /storage/emulated/0（全盘共享存储）。
 *
 * 本策略在 [mcp.McpHttpServer.callToolPayload] 统一预检所有工具的路径类参数，
 * 拦截落在允许根之外的路径，返回 PATH_OUTSIDE_WORKSPACE 工具错误。
 */
object WorkspacePolicy {

    /**
     * MCP 工具参数中会被当作「本地文件系统路径」校验的键。
     * 与各工具 schema 中路径参数的命名保持一致（path / filePath / soPath / workDir 等）。
     * 注意：url（http(s) 下载源）、content/hex/base64（内容体）、name/symbolName（标识符）
     * 等非路径键不在其中，不会被误判。
     */
    val PATH_KEYS: Set<String> = setOf(
        "path", "filePath", "soPath", "inputPath", "outputPath", "outPath",
        "workDir", "workDirPath", "dir", "dirPath", "sourcePath", "destPath",
        "targetPath", "archivePath", "extractDir", "outputDir", "inputFile",
        "source", "target", "srcPath", "dstPath",
        "outputFile", "sourceFile", "destFile", "smaliDir", "localPath",
        "srcPath", "dstPath", "inFile", "outFile",
        // APK/DEX 类工具的路径参数此前不在白名单里，等于整体绕过工作区策略。
        "inputApk", "outputApk", "apkPath", "apkFile", "dexPath", "dexFile", "outDex",
        // SO 对比这类"两输入"工具的两个路径参数，缺了就整体绕过工作区策略。
        "pathA", "pathB",
        // 2026-11 补齐：这三个同样是真·文件系统路径，漏登记就是整条工具绕过工作区策略
        // —— mappingPath 能读任意文件，saveDir / logFile 能往任意目录写。
        "mappingPath", "saveDir", "logFile",
        // 2026-11 第二轮：按「工具 schema 声明的键 vs PATH_KEYS」对账扫出来的漏网。
        // 下面这些键在各自工具里都是真·文件系统路径（含旧名兼容回退用的短名），
        // 漏一个就等于那个工具整体绕过工作区策略：
        //   apk / file / so     —— GadgetOneShot 的旧别名、sign_kill 的单文件、apk_edit 的 so
        //   output / outDir     —— 编译产物、解密/脱壳输出目录
        //   path2 / signOutput  —— apk_diff 的第二个输入、smali 批量重打包后的签名产物
        "apk", "file", "so", "output", "outDir", "path2", "signOutput",
        // 2026-12 第三轮：数组型路径参数与目录对比/打包的基础目录。漏登记 + 数组元素不校验
        // 曾让 taffy_dir_diff(leftDir/rightDir) 能遍历任意目录、taffy_archive(files=[...])
        // 能把任意可读文件打包带走。
        "leftDir", "rightDir", "baseDir", "files",
    )

    /** 参数递归预检的最大深度，防止超深嵌套造成的栈/CPU 放大。 */
    private const val MAX_VALIDATE_DEPTH = 6

    /** 是否已有任一隧道在运行（Cloudflare 隧道 或 Bore 隧道）。 */
    fun isTunnelActive(context: Context): Boolean {
        val cf = CloudflareTunnelManager.activeInstance
        if (cf != null && cf.status().state == CloudflareTunnelManager.State.RUNNING) return true
        return runCatching { BoreTunnelService.isRunning(context.applicationContext) }.getOrDefault(false)
    }

    /** 反射获取应用级 Context（供无 Context 参数的旧式调用方使用），失败返回 null。 */
    fun appContext(): Context? = runCatching {
        Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication").invoke(null) as? Context
    }.getOrNull()

    /**
     * 设置页服务配置下的工作目录路径。
     *  - 已通过 SAF 选择目录（treeUri）：解析其真实路径；
     *  - 未选择目录：仅当用户显式启用默认提示目录（[SettingsStore.useDefaultWorkDir]）时才返回
     *    [SettingsStore.defaultWorkDirPath]（仅提示性路径），否则返回 null —— 未选择工作目录即无工作区。
     */
    fun workDirPath(context: Context): String? {
        val settings = SettingsStore(context.applicationContext)
        val fromTree = runCatching { EngineProvider.resolveWorkDirPath(context, settings.treeUri) }.getOrNull()
        if (!fromTree.isNullOrBlank()) return fromTree
        return if (settings.useDefaultWorkDir) settings.defaultWorkDirPath.takeIf { it.isNotBlank() } else null
    }

    /**
     * 当前允许的根目录列表。
     *  - 始终允许：应用私有目录（dataDir/cacheDir/filesDir）、/data/local/tmp、系统临时目录；
     *  - 工作目录：无隧道时唯一的文件工作区根；
     *  - 隧道开启时：追加 /storage/emulated/0、/sdcard。
     */
    // 文件系统调用缓存。canonicalPath 要解析符号链接（/data/data/<pkg> → /data/user/0/<pkg>），
    // 在部分设备上单次就要几毫秒；而工具调用里每个路径类参数都会走一次
    // validatePath → allowedRoots（原来一次校验要算 8 次 canonicalPath + 一次反射）。
    // 工具调用通常是突发的一串，用短 TTL 缓存把这块开销降到接近 0。
    private const val ROOTS_TTL_MS = 1000L
    private const val CANON_TTL_MS = 10_000L

    @Volatile private var rootsCache: List<String>? = null
    @Volatile private var rootsCacheAt = 0L
    private val canonicalCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    /** 带 TTL 的 canonicalPath；解析失败返回 null（与原实现一致）。 */
    private fun canonicalOf(path: String): String? {
        val now = System.currentTimeMillis()
        canonicalCache[path]?.let { (c, at) -> if (now - at < CANON_TTL_MS) return c }
        val c = runCatching { File(path).canonicalPath }.getOrNull() ?: return null
        if (canonicalCache.size > 512) canonicalCache.clear()
        canonicalCache[path] = c to now
        return c
    }

    fun allowedRoots(context: Context): List<String> {
        val now = System.currentTimeMillis()
        rootsCache?.let { if (now - rootsCacheAt < ROOTS_TTL_MS) return it }
        val roots = mutableListOf<String>()
        runCatching {
            val app = Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication").invoke(null) as? Context
            if (app != null) {
                // 入表前统一 canonicalPath：/data/data/<pkg> 常是 /data/user/0/<pkg> 的符号链接，
                // 不规范化会让应用私有目录内的合法路径被判成 PATH_OUTSIDE_WORKSPACE
                listOf(
                    app.dataDir.absolutePath,
                    app.cacheDir.absolutePath,
                    app.filesDir.absolutePath,
                    "/data/user/0/${app.packageName}",
                    "/data/data/${app.packageName}",
                ).forEach { p -> roots += (canonicalOf(p) ?: p) }
            }
        }
        // 共享暂存目录是全局可写的投放点：只在开了隧道（需要投放文件）或有 root 时放行，
        // 否则无隧道会话也能在这里读写任意文件
        if (isTunnelActive(context) || runCatching { RootShell.isRootAvailable() }.getOrDefault(false)) {
            roots += "/data/local/tmp"
        }
        System.getProperty("java.io.tmpdir", "/tmp")?.let { roots += it }
        workDirPath(context)?.let {
            canonicalOf(it)?.let { c -> roots += c }
        }
        if (isTunnelActive(context)) {
            roots += "/storage/emulated/0"
            roots += "/sdcard"
        }
        rootsCache = roots
        rootsCacheAt = now
        return roots
    }

    /**
     * 校验单个路径是否落在允许的工作区内。
     * @param path 工具传入的路径（可为绝对路径，或相对于工作目录的路径）
     * @param baseDir 用于解析相对路径的基准目录（工作目录）
     * @return null 表示允许；否则返回错误消息
     */
    fun validatePath(context: Context, path: String, baseDir: String? = null): String? {
        if (path.isBlank()) return "Path is blank"
        if (path.contains("../") || path.contains("..\\") || path.contains("/..")) {
            return "Path contains directory traversal sequence (../): $path"
        }
        val resolved = if (path.startsWith("/")) path
        else {
            val base = baseDir ?: workDirPath(context)
            if (base.isNullOrBlank()) return "Path is relative but no work directory is configured: $path"
            File(base, path).path
        }
        val canonical = canonicalOf(resolved) ?: return "Cannot resolve path: $path"
        val roots = allowedRoots(context)
        val inside = roots.any { root ->
            canonical == root || canonical.startsWith("$root/")
        }
        if (!inside) {
            return "Path is outside the allowed workspace: $path (resolved: $canonical). " +
                "Without an active tunnel the workspace is restricted to the work directory configured in Settings > Service. " +
                "Start a tunnel to allow access to /sdcard and /storage/emulated/0."
        }
        return null
    }

    /**
     * 对工具参数中所有路径类键做统一预检。
     * @return null 表示全部通过；否则返回可直接返回给调用方的 err JSONObject
     */
    fun validateArgs(context: Context, args: JSONObject, baseDir: String? = null): JSONObject? =
        validateContainer(context, args, baseDir, 0)

    /**
     * 递归预检工具参数中的路径类键。
     *
     * 历史实现只遍历顶层 [PATH_KEYS]，路径若被放进嵌套对象/数组即可绕过工作区策略；
     * 这里递归下探对象与数组，命中同一套键名的字符串同样校验。放行规则与判断逻辑保持
     * 与顶层完全一致（allowedRoots 不变），因此不改动工具本身需要的参数；仅对键名命中
     * [PATH_KEYS] 的字符串值校验，其余字段（内容体、标识符、URL、`content://`/`file://` URI）
     * 与整体结构原样透传。[depth] 设上限，避免恶意超深嵌套造成的栈/CPU 放大。
     */
    private fun validateContainer(context: Context, value: Any?, baseDir: String?, depth: Int): JSONObject? {
        if (depth > MAX_VALIDATE_DEPTH) return null
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = value.opt(key)
                    if (key in PATH_KEYS && child is String) {
                        if (child.isBlank()) continue
                        // URI 形式（content:// / file://）由 SAF/FileProvider 授权控制，不属于文件系统工作区策略范围
                        if (child.startsWith("content://") || child.startsWith("file://")) continue
                        val error = validatePath(context, child, baseDir)
                        if (error != null) return err("PATH_OUTSIDE_WORKSPACE", error, key, child)
                    } else if (key in PATH_KEYS && child is JSONArray) {
                        // 路径键的数组值（如 taffy_archive 的 files=["/a","/b"]）：只递归对象/数组、
                        // 不校验字符串元素的旧实现等于放行任意可读文件。
                        for (i in 0 until child.length()) {
                            val item = child.opt(i)
                            if (item is String) {
                                if (item.isBlank()) continue
                                if (item.startsWith("content://") || item.startsWith("file://")) continue
                                val error = validatePath(context, item, baseDir)
                                if (error != null) return err("PATH_OUTSIDE_WORKSPACE", error, key, item)
                            } else if (item is JSONObject || item is JSONArray) {
                                validateContainer(context, item, baseDir, depth + 1)?.let { return it }
                            }
                        }
                    } else if (child is JSONObject || child is JSONArray) {
                        validateContainer(context, child, baseDir, depth + 1)?.let { return it }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val child = value.opt(i)
                    if (child is JSONObject || child is JSONArray) {
                        validateContainer(context, child, baseDir, depth + 1)?.let { return it }
                    }
                }
            }
        }
        return null
    }
}
