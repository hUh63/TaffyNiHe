package com.soreverse.mcp.mcp

/**
 * 「一个工具此刻会不会出现在 tools/list 里」的唯一判定处。
 *
 * 为什么单独抽出来：这条规则原先在四处各写一遍（服务端 `tools()`、统一模式里的清单、
 * 工具检索的 `advertised` 标注、设置页的「客户端可见 N」），任何一处漏同步，用户就会
 * 看到「界面说 30 个、客户端只收到 28 个」这种对不上的情况。现在只有这里一份。
 *
 * 收窄的两级：
 *  - [cats] 分类收窄（粗粒度，一行分类）；
 *  - [names] 名字白名单（细粒度，只为少数客户端在工具数硬上限下工作）。
 *  两者以**名字白名单优先**：非空时只广告这些名字。名单里写了不存在的工具不会静默
 *  失效，[unknownNames] 会把它们挑出来给设置页提示。
 *
 * 收窄只影响**广告**：被收窄掉的工具仍可按名字调用，[ToolFindTool] 也仍能检索到
 * （并标注 `advertised=false`），所以「收窄」永远不会等于「功能消失」。
 */
object ToolAdvertise {

    fun catSet(raw: String): Set<String> = splitSet(raw)

    fun nameSet(raw: String): Set<String> = splitSet(raw)

    fun disabledSet(raw: String): Set<String> = splitSet(raw)

    private fun splitSet(raw: String): Set<String> =
        if (raw.isBlank()) emptySet()
        else raw.split(',').map(String::trim).filter(String::isNotBlank).toSet()

    /**
     * 分类收窄时是否允许桥接的 APK 工具一起广告。
     * 名字白名单模式下一律不广告桥接工具（用户已经在精确点名）。
     */
    fun bridgeAllowed(cats: Set<String>, names: Set<String>): Boolean =
        names.isEmpty() && (cats.isEmpty() || "apk" in cats || "apk-bridge" in cats)

    /**
     * 判定单个工具是否广告。
     *
     * 顺序有意为之：禁用 > lean > META 恒保留 > 名字白名单 > 分类收窄。
     * META 必须在收窄之前返回 true —— 收窄到连 `taffy_tool_find` 都没有时，
     * 被隐藏的工具就再也找不到入口了。
     */
    fun isAdvertised(
        handler: ToolHandler,
        cats: Set<String>,
        names: Set<String>,
        lean: Boolean,
        disabled: Set<String>,
    ): Boolean {
        val m = handler.meta
        if (m.name in disabled) return false
        if (m.cls == ToolClass.META) return true
        // 白名单是「用户精确点名」：比 lean 的粗筛更具体，必须压过 generic 折叠。
        // 否则点名了 taffy_text_convert 却仍被 lean 藏起来，看起来像没生效。
        if (names.isNotEmpty()) return m.name in names
        if (lean && m.generic) return false
        if (cats.isNotEmpty() && m.category !in cats) return false
        return true
    }

    /** 内置目录里当前会被广告的条数（不含桥接工具，与服务端 `tools()` 的内置部分同口径）。 */
    fun count(cats: Set<String>, names: Set<String>, lean: Boolean, disabled: Set<String>): Int =
        ToolCatalog.ALL.count { isAdvertised(it, cats, names, lean, disabled) }

    fun countOfPreset(preset: ToolAdvertisePresets.Preset, lean: Boolean, disabled: Set<String>): Int =
        count(preset.categories.toSet(), preset.names.toSet(), lean, disabled)

    /**
     * 叠加「功能级开关」后的有效禁用集合（目前只有虚拟屏总开关）：
     * 关闭虚拟屏时 taffy_vdisplay 不广告 —— 与服务端的 disabledTools 同等对待，
     * 但**不写进** settings.disabledTools（避免和用户手动禁用混淆，重新打开开关即恢复）。
     */
    fun effectiveDisabled(base: Set<String>, virtualDisplayEnabled: Boolean): Set<String> =
        if (virtualDisplayEnabled || "taffy_vdisplay" in base) base else base + "taffy_vdisplay"

    /** 白名单里在目录中不存在的名字（工具改名或写错时，设置页据此提示，而不是静默少工具）。 */
    fun unknownNames(names: Set<String>): List<String> {
        if (names.isEmpty()) return emptyList()
        val known = ToolCatalog.ALL.mapTo(HashSet()) { it.meta.name }
        return names.filter { it !in known }.sorted()
    }
}
