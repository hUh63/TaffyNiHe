package com.soreverse.mcp.mcp

/**
 * 工具广告范围的快捷档位。
 *
 * 两种粒度，对应两种真实诉求：
 *  - **分类档位**（re / so / apk / min）：一行分类，随工具目录增删自动跟随，不需要维护名单；
 *  - **名字档位**（core）：精确点名十几个工具，用于客户端有「工具数硬上限」的场景
 *    （某些客户端只接受 10~20 个工具，分类粒度最细也只能切到 40+）。
 *
 * 档位只是**把设置一次写进去**，不额外存状态，所以不存在「档位与实际不一致」
 * （UI 用 [match] 反查当前值属于哪一档）。语义与手动收窄完全一致：
 * 只影响 tools/list 广告，不影响调用与 `taffy_tool_find` 检索；META 类永远保留。
 */
object ToolAdvertisePresets {

    data class Preset(
        val key: String,
        val zh: String,
        val en: String,
        val categories: List<String>,
        /** 非空表示按名字白名单收窄（优先级高于 [categories]）。 */
        val names: List<String> = emptyList(),
    )

    /**
     * 「核心工具」：从打开文件到读指令/读 hex/伪C/交叉引用/改字节的完整闭环，
     * 外加工具检索本身。故意不含批量/打包/设备类，保证多数客户端一次塞得下。
     */
    private val CORE_NAMES = listOf(
        "taffy_tool_find",
        "taffy_so_open",
        "taffy_so_close",
        "taffy_analyze_elf",
        "taffy_read_disasm",
        "taffy_read_hexdump",
        "taffy_analyze_cfg",
        "taffy_analyze_xrefs",
        "taffy_so_decompile",
        "taffy_search_bytes",
        "taffy_edit_hex",
        // 文件读写/列目录已合并成 taffy_file 网关（action=read/list/write），没有独立的 *_file_read
        "taffy_file",
    )

    /** 「最小工具」：客户端只肯给 5~10 个工具时，保留打开/读/关这条最短链路。 */
    private val MIN_NAMES = listOf(
        "taffy_tool_find",
        "taffy_so_open",
        "taffy_so_close",
        "taffy_read_disasm",
        "taffy_read_hexdump",
        "taffy_file",
    )

    // 顺序即 UI chip 顺序：先粗后细（全部 → 两档分类 → 两档名单）
    val all: List<Preset> = listOf(
        Preset("all", "全部", "All", emptyList()),
        Preset(
            "re", "逆向通用", "RE general",
            // 只写「目录里真有工具」的分类：read/lowlevel/session/archive 这些目前只挂在网关的
            // 子处理器上，写进档位是空转（ToolAdvertiseTest 会在它们上线后提醒补回来）。
            // file / runtime / dotnet 都是逆向日常用到的：少了 file 连 spilled 结果都读不回来，
            // 少了 dotnet 则 .NET 目标完全不可见。
            listOf(
                "workspace", "analyze", "edit", "search", "decompile",
                "build", "emulate", "dynamic", "file", "dotnet", "runtime",
            ),
        ),
        Preset(
            "so", "仅 SO", "SO only",
            listOf(
                "workspace", "analyze", "edit", "search", "decompile",
                "emulate", "dynamic", "file",
            ),
        ),
        Preset(
            "apk", "仅 APK", "APK only",
            // decompile 是 jadx（APK/DEX 侧）；build 覆盖 smali 汇编/签名/重打包
            listOf("apk", "build", "file", "edit", "decompile"),
        ),
        // 标签里不写死数量：chip 会自己带实测条数，名单增减时标签不会说谎
        Preset("core", "核心工具", "Core set", emptyList(), CORE_NAMES),
        Preset("min", "最小工具", "Minimal set", emptyList(), MIN_NAMES),
    )

    fun byKey(key: String): Preset? = all.firstOrNull { it.key == key }

    /** 当前设置 → 档位 key；不是任何档位时返回 null（表示「自定义」）。 */
    fun match(categories: String, names: String = ""): String? {
        val nameSet = names.split(',').map(String::trim).filter(String::isNotBlank).toSet()
        val catSet = categories.split(',').map(String::trim).filter(String::isNotBlank).toSet()
        return all.firstOrNull { p -> p.names.toSet() == nameSet && p.categories.toSet() == catSet }?.key
    }

    fun toCategories(key: String): String = byKey(key)?.categories?.joinToString(",") ?: ""

    fun toNames(key: String): String = byKey(key)?.names?.joinToString(",") ?: ""
}
