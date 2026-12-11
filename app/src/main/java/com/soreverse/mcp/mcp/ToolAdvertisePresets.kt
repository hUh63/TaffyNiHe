package com.soreverse.mcp.mcp

/**
 * 工具广告范围的快捷档位。
 *
 * 为什么要有它：`toolAdvertiseCategories` 是逗号分隔的分类串，手动勾七八个分类很容易漏，
 * 而「我只要 SO 相关工具」是最常见的诉求。档位只是**把分类串一次写进去**，不会额外存状态，
 * 所以不存在「档位与实际分类不一致」的问题（UI 用 [match] 反查当前值属于哪一档）。
 *
 * 语义与分类收窄完全一致：只影响 tools/list 广告，不影响调用与 `taffy_tool_find` 检索；
 * META 类（工具检索等）永远保留。
 */
object ToolAdvertisePresets {

    data class Preset(
        val key: String,
        val zh: String,
        val en: String,
        val categories: List<String>,
    )

    val all: List<Preset> = listOf(
        Preset("all", "全部", "All", emptyList()),
        Preset(
            "re", "逆向精简", "RE lean",
            listOf(
                "workspace", "analyze", "read", "edit", "search",
                "decompile", "lowlevel", "build", "emulate", "dynamic", "diff",
            ),
        ),
        Preset(
            "so", "仅 SO", "SO only",
            listOf(
                "workspace", "analyze", "read", "edit",
                "decompile", "lowlevel", "emulate", "dynamic", "diff",
            ),
        ),
        Preset(
            "apk", "仅 APK", "APK only",
            // decompile 是 jadx（APK/DEX 侧）；build 覆盖 smali 汇编/签名/重打包
            listOf("apk", "build", "file", "archive", "edit", "decompile"),
        ),
        Preset("min", "最小", "Minimal", listOf("workspace", "analyze", "read")),
    )

    fun byKey(key: String): Preset? = all.firstOrNull { it.key == key }

    /** 分类串 → 档位 key；不是任何档位时返回 null（表示「自定义」）。 */
    fun match(categories: String): String? {
        val set = categories.split(',').map(String::trim).filter(String::isNotBlank).toSet()
        return all.firstOrNull { it.categories.toSet() == set }?.key
    }

    fun toCategories(key: String): String = byKey(key)?.categories?.joinToString(",") ?: ""
}
