package com.soreverse.mcp

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontFamily
import org.json.JSONObject
import com.soreverse.mcp.mcp.SchemaBuilder
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.mcp.ToolAdvertise
import com.soreverse.mcp.mcp.ToolNameSuggestion
import com.soreverse.mcp.mcp.ToolCatalog
import com.soreverse.mcp.mcp.ToolClass
import com.soreverse.mcp.mcp.ToolHandler

// ============================================================
// 共享元数据：分类映射 / 分类标签 / 分类图标与配色
// 这些成员同时被 AnalysisWorkspace 的工具弹层复用（同包 internal）。
// ============================================================

/** 卫星分类 → MCP 工具分类的映射 */
internal val categoryMap = mapOf(
    "decompile" to setOf("decompile", "analyze", "read"),
    "unpack" to setOf("apk", "dynamic", "workspace", "search"),
    "soanalyze" to setOf("soanalyze", "analyze", "read", "workspace"),
    "emulate" to setOf("emulate"),
    "frida" to setOf("dynamic", "device"),
    "rebuild" to setOf("build", "edit", "session", "apk"),
    "logs" to null, // 全部
)

/** 分类中文名 */
internal val categoryLabelZh = mapOf(
    "pinned" to "常用",
    "workspace" to "工作区", "analyze" to "分析", "read" to "读取",
    "edit" to "编辑", "emulate" to "模拟", "search" to "搜索",
    "build" to "构建", "session" to "会话", "apk" to "APK",
    "system" to "系统", "meta" to "元信息", "lowlevel" to "底层",
    "diff" to "对比", "dynamic" to "动态", "mcp" to "通用",
    "file" to "文件", "archive" to "压缩包", "soanalyze" to "SO分析",
    "decompile" to "反编译", "dotnet" to "DotNET", "device" to "设备",
    "utility" to "工具",
)

/** 分类英文名 */
internal val categoryLabelEn = mapOf(
    "pinned" to "Pinned",
    "workspace" to "Workspace", "analyze" to "Analyze", "read" to "Read",
    "edit" to "Edit", "emulate" to "Emulate", "search" to "Search",
    "build" to "Build", "session" to "Session", "apk" to "APK",
    "system" to "System", "meta" to "Meta", "lowlevel" to "Low-level",
    "diff" to "Diff", "dynamic" to "Dynamic", "mcp" to "General",
    "file" to "File", "archive" to "Archive", "soanalyze" to "SO Analyze",
    "decompile" to "Decompile", "dotnet" to "DotNET", "device" to "Device",
    "utility" to "Utility",
)

internal fun categoryLabel(cat: String, zh: Boolean): String =
    (if (zh) categoryLabelZh[cat] else categoryLabelEn[cat]) ?: cat

/** 分类 → 图标（全部使用仓库既有 material-icons-extended 图标）。 */
internal fun mcpCategoryIcon(cat: String): ImageVector = when (cat) {
    "workspace" -> Icons.Filled.FolderOpen
    "analyze", "decompile", "soanalyze" -> Icons.Filled.Code
    "read", "file" -> Icons.Filled.Description
    "archive" -> Icons.Filled.FolderZip
    "edit" -> Icons.Filled.Edit
    "emulate", "lowlevel", "device", "dynamic" -> Icons.Filled.Memory
    "search" -> Icons.Filled.Search
    "build" -> Icons.Filled.Build
    "session" -> Icons.Filled.Link
    "apk" -> Icons.Filled.Inventory2
    "system" -> Icons.Filled.Settings
    "meta", "mcp" -> Icons.Filled.Info
    "pinned" -> Icons.Filled.Star
    "diff" -> Icons.Filled.CompareArrows
    "dotnet" -> Icons.Filled.DataObject
    "utility" -> Icons.Filled.Terminal
    else -> Icons.Filled.Build
}

/** 分类 → 主题强调色（跟随深浅色主题）。 */
@Composable
internal fun mcpCategoryTint(cat: String): Color {
    val dark = isSystemInDarkTheme()
    val name = when (cat) {
        "analyze", "read", "decompile" -> "teal"
        "workspace", "build" -> "indigo"
        "search" -> "blue"
        "apk", "archive" -> "orange"
        "dynamic", "device", "emulate", "lowlevel" -> "purple"
        "edit", "diff" -> "yellow"
        "soanalyze", "file" -> "green"
        "pinned" -> "yellow"
        "system", "meta", "mcp", "utility", "session" -> "mono"
        else -> "blue"
    }
    return AppPalette.accent(name, dark)
}

// ============================================================
// 共享列表模型与渲染（MCP 工具页 + 工作台工具弹层共用）
// ============================================================

/**
 * 统一的工具列表项模型。
 *
 * [iconKey] 为空时按 [category] 取图标与配色；以 `tool:` 开头时使用工作台 console
 * 工具的专属图标（用前缀避免与同名分类冲突）。
 */
internal data class ToolListEntry(
    val id: String,
    val category: String,
    val title: String,
    val subtitle: String? = null,
    val meta: String? = null,
    val iconKey: String = "",
    val keywords: String = "",
    val trailingIcon: ImageVector? = null,
) {
    val searchBlob: String
        get() = (id + " " + title + " " + (subtitle ?: "") + " " + (meta ?: "") + " " + category + " " + keywords).lowercase()
}

private val consoleIconAliases: Map<String, ImageVector> = mapOf(
    "tool:decompile" to Icons.Filled.Code,
    "tool:unpack" to Icons.Filled.LockOpen,
    "tool:soanalyze" to Icons.Filled.Memory,
    "tool:emulate" to Icons.Filled.FlashOn,
    "tool:frida" to Icons.Filled.MyLocation,
    "tool:rebuild" to Icons.Filled.Inventory2,
    "tool:editor" to Icons.Filled.Edit,
)

private fun entryIcon(e: ToolListEntry): ImageVector =
    consoleIconAliases[e.iconKey] ?: mcpCategoryIcon(e.category)

/** 按关键词过滤（匹配工具名、中英说明、分类、别名）；关键词为空时原样返回。 */
internal fun filterToolEntries(all: List<ToolListEntry>, query: String): List<ToolListEntry> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return all
    return all.filter { it.searchBlob.contains(q) }
}

/** 顶部搜索框（圆角 16dp，占位「搜索工具 / Search tools」）。 */
@Composable
internal fun ToolSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(AppShape.md),
        placeholder = {
            Text(
                "搜索工具 / Search tools",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingIcon = {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "清除 / clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        },
        textStyle = MaterialTheme.typography.bodySmall,
    )
}

/** 「常用」区：新手最先会用的工具。名字在目录里不存在时自动跳过（改名不会崩）。 */
private val PINNED_TOOL_IDS = listOf(
    "taffy_so_open",
    "taffy_analyze_elf",
    "taffy_so_decompile",
    "taffy_search_strings",
    "taffy_analyze_xrefs",
    "taffy_dex_unpack_chain",
    "taffy_apk_sign",
    "taffy_logcat",
)

/**
 * 常用工具横滑行。
 *
 * 一百多个工具按分类铺开时，新用户第一屏看到的是 alphabet/分类顺序，而不是「我该先点哪个」。
 * 这里把最高频的 8 个做成一行 chip（横滑，不占纵向空间），点击直接打开工具详情。
 */
@Composable
private fun PinnedToolRow(items: List<ToolListEntry>, onPick: ((ToolListEntry) -> Unit)?) {
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id }) { e ->
            Surface(
                onClick = { onPick?.invoke(e) },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        entryIcon(e),
                        contentDescription = null,
                        tint = mcpCategoryTint(e.category),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        e.title.removePrefix("taffy_"),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 分组小标题：图标 + 分类名 + 数量，下接 GroupDivider。 */
@Composable
private fun CategoryHeader(cat: String, count: Int, zh: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                mcpCategoryIcon(cat),
                contentDescription = null,
                tint = mcpCategoryTint(cat),
                modifier = Modifier.size(14.dp),
            )
            Text(
                categoryLabel(cat, zh),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "· $count",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun EntryTrailingIcon(icon: ImageVector?) {
    if (icon != null) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(15.dp),
        )
    }
}

/** 列表项：36dp 圆角图标 + 标题 + 中英说明 + meta，整行可点。 */
@Composable
private fun ToolRowCard(
    e: ToolListEntry,
    zh: Boolean,
    onPick: ((ToolListEntry) -> Unit)?,
    /** 禁用态由列表统一算好传下来：逐行 new SettingsStore 会在首屏产生上百次 prefs 读。 */
    disabled: Boolean = false,
) {
    val pick = onPick
    var rowClick: (() -> Unit)? = null
    if (pick != null) rowClick = { pick(e) }
    // 禁用状态直接标在行上：否则用户以为工具还在用，排查「为什么客户端调不到」会绕远路。
    val metaText = when {
        !disabled -> e.meta
        e.meta.isNullOrBlank() -> if (zh) "已禁用" else "disabled"
        else -> (if (zh) "已禁用 · " else "disabled · ") + e.meta
    }
    CardRow(
        title = e.title,
        subtitle = e.subtitle,
        meta = metaText,
        icon = entryIcon(e),
        iconTint = mcpCategoryTint(e.category),
        trailing = { EntryTrailingIcon(e.trailingIcon) },
        onClick = rowClick,
    )
}

/**
 * 分组列表：无关键词时按分类分组（组标题行 + GroupDivider，隐藏空分组）；
 * 有关键词时平铺过滤结果。
 */
@Composable
internal fun ToolEntryList(
    entries: List<ToolListEntry>,
    query: String,
    zh: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    pinned: List<ToolListEntry> = emptyList(),
    onPick: ((ToolListEntry) -> Unit)? = null,
    disabledIds: Set<String>? = null,
) {
    // 外部没给就自己读一次设置（分析页复用的弹层走这条路径）——整列表只构造一个 SettingsStore
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val fallbackSettings = remember(ctx) { com.soreverse.mcp.core.SettingsStore(ctx) }
    val offSet = disabledIds ?: remember(fallbackSettings.disabledTools) {
        fallbackSettings.disabledTools.split(',').map(String::trim).filter(String::isNotBlank).toSet()
    }
    if (entries.isEmpty()) {
        // 零命中多半是名字打错：直接把候选名说出来，省得用户在 140 个工具里翻
        val guesses = remember(query) {
            if (query.isBlank()) emptyList() else ToolNameSuggestion.suggest(query, ToolCatalog.names).take(3)
        }
        EmptyState(
            title = if (zh) "没有匹配的工具" else "No matching tools",
            hint = when {
                guesses.isEmpty() -> if (zh) "换个关键词，或清空上方搜索框" else "Try another keyword, or clear the search"
                zh -> "是不是要找：" + guesses.joinToString(" · ")
                else -> "Did you mean: " + guesses.joinToString(" · ")
            },
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    val searching = query.isNotBlank()
    LazyColumn(modifier = modifier.fillMaxWidth(), contentPadding = contentPadding) {
        if (searching) {
            items(entries, key = { it.id }) { e -> ToolRowCard(e, zh, onPick, e.id in offSet) }
            item(key = "search-tail") { Spacer(Modifier.height(12.dp)) }
        } else {
            if (pinned.isNotEmpty()) {
                item(key = "hdr-pinned") { CategoryHeader("pinned", pinned.size, zh) }
                item(key = "pinned-row") { PinnedToolRow(pinned, onPick) }
            }
            entries.groupBy { it.category }.toSortedMap().forEach { (cat, list) ->
                if (list.isNotEmpty()) {
                    item(key = "hdr-$cat") { CategoryHeader(cat, list.size, zh) }
                    items(list, key = { it.id }) { e ->
                        ToolRowCard(e, zh, onPick, e.id in offSet)
                        GroupDivider()
                    }
                }
            }
            item(key = "grouped-tail") { Spacer(Modifier.height(12.dp)) }
        }
    }
}

/** ToolHandler → 列表项。 */
internal fun toolEntryOf(handler: ToolHandler, zh: Boolean): ToolListEntry {
    val meta = handler.meta
    val clsLabel = when (meta.cls) {
        ToolClass.CORE -> if (zh) "核心" else "CORE"
        ToolClass.EXTRA -> if (zh) "扩展" else "EXTRA"
        ToolClass.META -> if (zh) "元信息" else "META"
    }
    val metaLine = buildString {
        append(categoryLabel(meta.category, zh))
        append(" · ")
        append(clsLabel)
        if (meta.heavy) {
            append(" · ")
            append(if (zh) "重型" else "heavy")
        }
    }
    val desc = listOf(meta.zh, meta.en).filter { it.isNotBlank() }.joinToString("  ·  ")
    return ToolListEntry(
        id = meta.name,
        category = meta.category,
        title = meta.name,
        subtitle = desc.ifBlank { null },
        meta = metaLine,
        keywords = "${meta.zh} ${meta.en} ${meta.name}",
        trailingIcon = Icons.Filled.ContentCopy,
    )
}

// ============================================================
// 分类筛选 / 参数表 / 工具详情
// ============================================================

/** 分类筛选 chips（含「全部」），单选。 */
@Composable
private fun CategoryFilterRow(
    selected: String?,
    zh: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "all") {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(if (zh) "全部" else "All", fontSize = AppText.label) },
            )
        }
        items(categoryMap.keys.toList(), key = { it }) { key ->
            FilterChip(
                selected = selected == key,
                onClick = { onSelect(if (selected == key) null else key) },
                label = { Text(categoryLabel(key, zh), fontSize = AppText.label) },
            )
        }
    }
}

/** 把工具 schema 的 properties 渲染成参数表。 */
@Composable
private fun ParamTable(schema: JSONObject, zh: Boolean) {
    val cs = MaterialTheme.colorScheme
    val props = schema.optJSONObject("properties") ?: JSONObject()
    val required: Set<String> = schema.optJSONArray("required")?.let { arr ->
        (0 until arr.length()).map { arr.optString(it) }.toSet()
    } ?: emptySet()

    if (props.length() == 0) {
        Text(
            if (zh) "无参数" else "No parameters",
            style = MaterialTheme.typography.bodySmall,
            fontSize = AppText.label,
            color = cs.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        props.keys().forEach { key ->
            val p = props.optJSONObject(key) ?: return@forEach
            val type = p.optString("type").ifBlank { if (p.has("oneOf")) "oneOf" else "any" }
            val desc = p.optString("description").ifBlank { p.optString("desc") }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        key,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontSize = AppText.label,
                        color = cs.primary,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        type,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                    )
                    if (key in required) {
                        Spacer(Modifier.size(6.dp))
                        Text(
                            if (zh) "必填" else "required",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = AppText.label,
                            color = cs.error,
                        )
                    }
                }
                if (desc.isNotBlank()) {
                    Text(
                        desc,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = AppText.label,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 工具详情弹层：完整描述 + 参数表 + 复制工具名。 */
@Composable
private fun ToolDetailDialog(
    handler: ToolHandler,
    zh: Boolean,
    disabled: Boolean,
    /** 当前收窄设置下这个工具是否在客户端列表里（false 时说明「可按名调用但看不到」）。 */
    advertised: Boolean = true,
    onToggleDisabled: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val meta = handler.meta
    val schema = remember(handler) {
        runCatching { meta.schemaBuilder(SchemaBuilder) }.getOrNull() ?: JSONObject()
    }
    val clsLabel = when (meta.cls) {
        ToolClass.CORE -> if (zh) "核心" else "CORE"
        ToolClass.EXTRA -> if (zh) "扩展" else "EXTRA"
        ToolClass.META -> if (zh) "元信息" else "META"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                meta.name,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontSize = AppText.title,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "${categoryLabel(meta.category, zh)} · $clsLabel" + if (meta.heavy) (if (zh) " · 重型" else " · heavy") else "",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = AppText.label,
                    color = cs.onSurfaceVariant,
                )
                if (meta.zh.isNotBlank()) {
                    Text(meta.zh, style = MaterialTheme.typography.bodySmall, fontSize = AppText.label)
                }
                if (meta.en.isNotBlank()) {
                    Text(meta.en, style = MaterialTheme.typography.bodySmall, fontSize = AppText.label, color = cs.onSurfaceVariant)
                }
                // 状态 + 影响说明：禁用后工具不会出现在客户端工具列表里，这一句解释能省掉一轮排查
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(AppShape.pill),
                        color = if (disabled) cs.errorContainer else cs.primaryContainer,
                    ) {
                        Text(
                            if (disabled) (if (zh) "已禁用" else "disabled") else (if (zh) "可用" else "enabled"),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            fontSize = AppText.label,
                            color = if (disabled) cs.onErrorContainer else cs.onPrimaryContainer,
                        )
                    }
                    if (disabled) {
                        Text(
                            if (zh) "客户端工具列表中不可见" else "hidden from clients",
                            fontSize = AppText.label,
                            color = cs.onSurfaceVariant,
                        )
                    } else if (!advertised) {
                        // 被收窄掉 ≠ 不能用：不写清楚会让人以为工具坏了/被禁用了
                        Text(
                            if (zh) "当前收窄设置下不在客户端列表（仍可按名调用）" else "not in client list under current narrowing (still callable by name)",
                            fontSize = AppText.label,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                // 调用骨架：把「复制 → 粘给模型/终端」的距离缩到 0，比只给参数表更省事
                val example = remember(handler) { com.soreverse.mcp.mcp.ToolExample.of(handler) }
                Surface(shape = RoundedCornerShape(AppShape.sm), color = cs.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (zh) "调用骨架" else "Call shape",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = AppText.label,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        cm.setPrimaryClip(android.content.ClipData.newPlainText("taffy-example", example))
                                        Toast.makeText(context, if (zh) "已复制调用骨架" else "Call shape copied", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            ) { Text(if (zh) "复制" else "Copy", fontSize = AppText.label) }
                        }
                        Text(
                            example,
                            fontFamily = FontFamily.Monospace,
                            fontSize = AppText.label,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        )
                    }
                }
                GroupDivider()
                Text(
                    if (zh) "参数" else "Parameters",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = AppText.label,
                )
                ParamTable(schema, zh)
                // 一键拿走完整 schema：接第三方客户端/写脚本时最常用，省去手抄参数
                TextButton(
                    onClick = {
                        runCatching {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("taffy-schema", schema.toString(2)))
                            Toast.makeText(context, if (zh) "已复制 schema" else "Schema copied", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(if (zh) "复制 JSON Schema" else "Copy schema", fontSize = AppText.label) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("taffy-tool", meta.name))
                    Toast.makeText(context, if (zh) "已复制：${meta.name}" else "Copied: ${meta.name}", Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            }) { Text(if (zh) "复制工具名" else "Copy name") }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleDisabled) {
                    Text(
                        if (disabled) (if (zh) "启用" else "Enable") else (if (zh) "禁用" else "Disable"),
                        color = if (disabled) cs.primary else cs.error,
                    )
                }
                TextButton(onClick = onDismiss) { Text(if (zh) "关闭" else "Close") }
            }
        },
    )
}

/**
 * 工具清单页顶部的「广告范围」快捷行。
 *
 * 为什么放在列表页而不是只放设置页：用户是在这里发现「客户端只看到 14 个工具」的，
 * 让他跳两层面包屑去改设置，回到清单又要重新找。就地切换，切换前 chip 上写着每档
 * 实际条数，代价一目了然。切档只写分类/白名单两个设置项，与设置页完全同源。
 */
@Composable
private fun ToolScopeRow(
    zh: Boolean,
    activeKey: String?,
    counts: Map<String, Int>,
    onPick: (com.soreverse.mcp.mcp.ToolAdvertisePresets.Preset) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(com.soreverse.mcp.mcp.ToolAdvertisePresets.all, key = { it.key }) { p ->
            FilterChip(
                selected = activeKey == p.key,
                onClick = { onPick(p) },
                label = {
                    Text(
                        (if (zh) p.zh else p.en) + " · " + (counts[p.key] ?: 0),
                        fontSize = AppText.label,
                    )
                },
            )
        }
    }
}

// ============================================================
// MCP 工具列表页
// ============================================================

/**
 * MCP 工具列表页：顶部搜索 + 按分类分组的 Exbin 圆角卡片列表。
 * 点击一行复制工具名（便于粘贴到 MCP 客户端）。
 */
@Composable
internal fun McpToolListView(zh: Boolean, category: String?, onClose: () -> Unit) {
    val metrics = LocalUiMetrics.current
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    // 分类筛选：从外部传入的卫星分类初始化，用户可在页内切换；null = 全部
    var picked by remember(category) { mutableStateOf(category) }
    // 点击一行 → 打开工具详情（参数表），不再是"点一下只复制个名字"
    var detail by remember { mutableStateOf<ToolHandler?>(null) }
    // 「只看已禁用」：配合设置页的禁用管理，禁完之后能立刻在清单里核对
    var disabledOnly by remember { mutableStateOf(false) }
    val settings = remember(context) { com.soreverse.mcp.core.SettingsStore(context) }
    // 详情弹窗里可以直接切换禁用，改完要立刻反映到列表/统计，所以读设置时带一个版本号
    var disabledRev by remember { mutableStateOf(0) }
    val disabledSet = remember(disabledRev, settings.disabledTools) {
        settings.disabledTools.split(',').map(String::trim).filter(String::isNotBlank).toSet()
    }
    fun setDisabled(name: String, off: Boolean) {
        val next = disabledSet.toMutableSet()
        if (off) next.add(name) else next.remove(name)
        // 与服务端判定口径一致：逗号分隔、逐项 trim（空集合写空串）
        settings.disabledTools = next.joinToString(",")
        disabledRev++
    }

    val base = remember(picked, disabledOnly, disabledSet) {
        val all = ToolCatalog.ALL
        val byCat = if (picked == null) all
        else {
            val allowed = categoryMap[picked]
            if (allowed == null) all else all.filter { it.meta.category in allowed }
        }
        if (disabledOnly) byCat.filter { it.meta.name in disabledSet } else byCat
    }
    val entries = remember(base, zh) { base.map { toolEntryOf(it, zh) } }
    val shown = remember(entries, query) { filterToolEntries(entries, query) }
    // 「常用」只在未按分类筛选时出现（按分类看时再把同类工具重复一遍是噪音）
    val pinned = remember(entries, picked) {
        if (picked != null) emptyList()
        else PINNED_TOOL_IDS.mapNotNull { id -> entries.firstOrNull { it.id == id } }
    }

    // 客户端实际能看到的数量（lean / 分类收窄 / 禁用三者共同决定）：
    // App 里的清单始终是全量目录，不写清楚会让人以为「客户端少了一批工具」。
    // 虚拟屏总开关关闭时 taffy_vdisplay 不广告（与设置里手动禁用区分：不写进 disabledTools）
    val effectiveOff = remember(disabledSet, settings.virtualDisplayEnabled) {
        com.soreverse.mcp.mcp.ToolAdvertise.effectiveDisabled(disabledSet, settings.virtualDisplayEnabled)
    }
    val advertisedNow = remember(effectiveOff, settings.leanTools, settings.toolAdvertiseCategories, settings.toolAdvertiseNames) {
        // 与服务端 tools() 同一份判定（ToolAdvertise）：含名字白名单，META 永远广告
        ToolAdvertise.count(
            ToolAdvertise.catSet(settings.toolAdvertiseCategories),
            ToolAdvertise.nameSet(settings.toolAdvertiseNames),
            settings.leanTools,
            effectiveOff,
        )
    }
    val narrowed = settings.leanTools || settings.toolAdvertiseCategories.isNotBlank() ||
        settings.toolAdvertiseNames.isNotBlank() || effectiveOff.isNotEmpty()
    // 广告范围的页内快捷切换：改完 settings 不会触发重组，用一个版本号把派生值带出来
    var scopeRev by remember { mutableStateOf(0) }
    val activePresetKey = remember(scopeRev, settings.toolAdvertiseCategories, settings.toolAdvertiseNames) {
        com.soreverse.mcp.mcp.ToolAdvertisePresets.match(
            settings.toolAdvertiseCategories,
            settings.toolAdvertiseNames,
        )
    }
    val scopeCounts = remember(scopeRev, settings.leanTools, disabledSet) {
        com.soreverse.mcp.mcp.ToolAdvertisePresets.all.associate {
            it.key to com.soreverse.mcp.mcp.ToolAdvertise.countOfPreset(it, settings.leanTools, disabledSet)
        }
    }

    val title = if (picked == null) {
        if (zh) "MCP 工具列表" else "MCP Tools"
    } else {
        if (zh) "${categoryLabelZh[picked] ?: picked} 工具" else "${categoryLabelEn[picked] ?: picked} Tools"
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = title,
            subtitle = when {
                disabledOnly -> if (zh) "已禁用 ${shown.size} 个" else "${shown.size} disabled"
                // 注意：分支里的 if/else 必须写在同一行，换行会让 Kotlin 把 `else` 判给内层 if
                effectiveOff.isNotEmpty() -> if (zh) "共 ${shown.size} 个工具 · 禁用 ${effectiveOff.size} · 客户端可见 $advertisedNow" else "${shown.size} tools (${effectiveOff.size} disabled, $advertisedNow advertised)"
                narrowed -> if (zh) "共 ${shown.size} 个工具 · 客户端可见 $advertisedNow" else "${shown.size} tools ($advertisedNow advertised)"
                else -> if (zh) "共 ${shown.size} 个工具" else "${shown.size} tools"
            },
            showBack = true,
            onBack = onClose,
        )
        ToolSearchField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.padding(horizontal = metrics.pagePad),
        )
        Spacer(Modifier.height(6.dp))
        CategoryFilterRow(
            selected = picked,
            zh = zh,
            onSelect = { picked = it },
            modifier = Modifier.padding(horizontal = metrics.pagePad),
        )
        // 广告范围（只影响客户端能看到哪些工具，不影响调用）：就地可切，省一次跳设置页
        if (picked == null) {
            ToolScopeRow(
                zh = zh,
                activeKey = activePresetKey,
                counts = scopeCounts,
                onPick = { p ->
                    settings.toolAdvertiseCategories = p.categories.joinToString(",")
                    settings.toolAdvertiseNames = p.names.joinToString(",")
                    scopeRev++
                },
                modifier = Modifier.padding(horizontal = metrics.pagePad, vertical = 2.dp),
            )
        }
        if (disabledSet.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = metrics.pagePad, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = disabledOnly,
                    onClick = { disabledOnly = !disabledOnly },
                    label = {
                        Text(
                            if (zh) "只看已禁用 ${disabledSet.size}" else "Disabled only (${disabledSet.size})",
                            fontSize = AppText.label,
                        )
                    },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        if (shown.isEmpty() && disabledOnly && disabledSet.isEmpty()) {
            // 空原因是「本来就没有禁用工具」，此时提示「换关键词」会误导
            EmptyState(
                title = if (zh) "还没有禁用的工具" else "No disabled tools",
                hint = if (zh) "在工具详情里点「禁用」后，这里能集中核对。" else "Disable a tool from its detail sheet to see it here.",
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = metrics.pagePad),
            )
        } else {
            ToolEntryList(
                entries = shown,
                query = query,
                zh = zh,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = metrics.pagePad, end = metrics.pagePad, bottom = 24.dp),
                pinned = pinned,
                onPick = { e -> detail = ToolCatalog.byName[e.id] },
                disabledIds = disabledSet,
            )
        }
    }

    detail?.let { h ->
        ToolDetailDialog(
            handler = h,
            zh = zh,
            disabled = h.meta.name in disabledSet,
            onToggleDisabled = { setDisabled(h.meta.name, h.meta.name !in disabledSet) },
            advertised = ToolAdvertise.isAdvertised(
                h,
                ToolAdvertise.catSet(settings.toolAdvertiseCategories),
                ToolAdvertise.nameSet(settings.toolAdvertiseNames),
                settings.leanTools,
                disabledSet,
            ),
        ) { detail = null }
    }
}
