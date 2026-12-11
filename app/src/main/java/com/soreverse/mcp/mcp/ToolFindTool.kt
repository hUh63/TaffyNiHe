package com.soreverse.mcp.mcp

import com.soreverse.mcp.core.ToolStats
import com.soreverse.mcp.core.bool
import com.soreverse.mcp.core.intValue
import com.soreverse.mcp.core.ok
import com.soreverse.mcp.core.str
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 工具发现（tool discovery）。
 *
 * 目录里有上百个工具，模型（和人）都记不住全部名字；开启 leanTools / 分类收窄 / 名字白名单后，
 * 部分工具还会从 tools/list 里折叠掉。这个工具让「先发现、再调用」变成两步，而不是逼
 * 用户/模型把整份 tools/list 塞进上下文：
 *
 *  - 支持关键词（名称/中英文描述/分类）、`/正则/`、分类过滤、重型/轻量过滤；
 *  - 返回每条命中的必需参数，避免调用时再猜参数名；
 *  - `sort=recent` 按本机实际调用热度排序（收窄后「我常用什么」比「猜名字」可靠）；
 *  - 默认只回 20 条，limit 上限 100，响应体积可控。
 *
 * 它自己永远出现在 tools/list 里（meta 类，非 generic），所以折叠模式下也能找到入口。
 */
object ToolFindTool {

    private const val MAX_DESC = 140

    private fun brief(s: String, max: Int = MAX_DESC): String {
        val t = s.replace('\n', ' ').trim()
        return if (t.length <= max) t else t.take(max - 1) + "…"
    }

    // schema 构造要走一遍 builder；find 每次最多回 100 条，连续检索时没必要重建。
    // 同一份缓存喂给 required / example / inputSchema 三处，避免各算一遍。
    private val schemaCache = ConcurrentHashMap<String, JSONObject>()

    private fun schemaOf(handler: ToolHandler): JSONObject =
        schemaCache.getOrPut(handler.meta.name) {
            runCatching { handler.meta.schemaBuilder(SchemaBuilder) }.getOrNull() ?: JSONObject()
        }

    private fun requiredArgs(handler: ToolHandler): List<String> {
        val arr = schemaOf(handler).optJSONArray("required") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }

    private fun placeholder(type: String): String = when (type) {
        "integer", "number" -> "0"
        "boolean" -> "false"
        "array" -> "[]"
        "object" -> "{}"
        else -> "\"…\""
    }

    /**
     * 一条可直接照抄的调用骨架（`name(必填参数=占位)`）。
     *
     * 「先发现再调用」的最后一步是参数名：只给 required 列表，模型仍可能写错键名/类型。
     * 给一条骨架，等于把这一步也做薄了。
     */
    private fun exampleOf(handler: ToolHandler): String {
        val req = requiredArgs(handler)
        if (req.isEmpty()) return handler.meta.name
        val props = schemaOf(handler).optJSONObject("properties")
        val args = req.joinToString(", ") { key ->
            val t = props?.optJSONObject(key)?.optString("type").orEmpty()
            key + "=" + placeholder(t)
        }
        return handler.meta.name + "(" + args + ")"
    }

    private fun clsName(handler: ToolHandler): String = when (handler.meta.cls) {
        ToolClass.CORE -> "core"
        ToolClass.META -> "meta"
        ToolClass.EXTRA -> "extra"
    }

    val find: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta(
            "taffy_tool_find",
            "【工具检索】按关键词 / 分类 / 正则查找工具，返回名称、分类、是否重型、必需参数、是否已广告与一句话说明。" +
                "工具很多记不住名字、或开启 leanTools / 收窄后部分工具不在 tools/list 里时，先用它定位再调用。" +
                "query 为空则按分类列出（配合 category / heavy / preset / limit 收窄）；sort=recent 按本机调用热度排序；每条附带 example 调用骨架。",
            "Search the built-in tool catalog by keyword, category or /regex/ and return name, category, " +
                "heavy flag, required args, advertised flag and a one-line description. Use it when a tool name " +
                "is unknown or hidden by lean mode / advertise narrowing. Empty query lists by category; " +
                "sort=recent orders by local usage.",
            "meta", ToolClass.META,
        ) {
            objectSchema(props {
                "query" str "关键词（匹配工具名/中英文描述/分类）；可写 /正则/；为空表示不过滤"
                "category" str "限定分类（如 analyze / edit / apk / file / build / device / meta）"
                "heavy" bool "true=只看重型工具，false=只看轻量工具，不传=全部"
                "limit" int "最多返回条数，默认 20，范围 1..100"
                "includeCategories" bool "true 时附带分类清单与各分类工具数（默认 false）"
                "schema" bool "true 时每条附带完整 inputSchema（渐进披露：先 find 拿 schema 再调用；此时 limit 上限 10）"
                "preset" str "只列某档位的分类：all / core / re / so / apk / min；传 list 返回档位清单（含各档条数）"
                "advertisedOnly" bool "true 时只返回当前会被客户端看到的工具（调试广告范围）"
                "sort" str "排序：relevance（默认，名字匹配优先）/ recent（本机调用热度）/ heavy（重型优先）"
                "usage" bool "true 时每条附带本机调用次数、平均耗时、最近调用时间（sort=recent 时自动开启）"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val q = args.str("query").trim()
            val cat = args.str("category").trim()
            val includeSchema = args.bool("schema", false)
            val advertisedOnly = args.bool("advertisedOnly", false)
            val presetKey = args.str("preset").trim()
            val preset = if (presetKey.isBlank() || presetKey.equals("list", true)) null
            else ToolAdvertisePresets.byKey(presetKey)
            val settings = ctx.settings
            val lean = settings.leanTools
            val advCats = settings.toolAdvertiseCategories
            val advNames = settings.toolAdvertiseNames
            val advCatSet = ToolAdvertise.catSet(advCats)
            val advNameSet = ToolAdvertise.nameSet(advNames)
            val disabledSet = ToolAdvertise.disabledSet(settings.disabledTools)
            if (presetKey.equals("list", true)) {
                val arr = JSONArray()
                ToolAdvertisePresets.all.forEach { p ->
                    arr.put(
                        JSONObject()
                            .put("key", p.key)
                            .put("zh", p.zh)
                            .put("en", p.en)
                            .put("categories", JSONArray(p.categories))
                            .apply { if (p.names.isNotEmpty()) put("names", JSONArray(p.names)) }
                            // 各档此刻真正会广告多少条：切之前就知道代价
                            .put("toolCount", ToolAdvertise.countOfPreset(p, lean, disabledSet)),
                    )
                }
                return ok(
                    JSONObject()
                        .put("presets", arr)
                        .put("activePreset", ToolAdvertisePresets.match(advCats, advNames))
                        .put("advertisedCount", ToolAdvertise.count(advCatSet, advNameSet, lean, disabledSet))
                        .put("totalCatalogCount", ToolCatalog.ALL.size),
                )
            }
            val limit = args.intValue("limit", 20).coerceIn(1, if (includeSchema) 10 else 100)
            val heavyFilter: Boolean? = if (args.has("heavy")) args.bool("heavy", false) else null
            val includeCategories = args.bool("includeCategories", false)
            val sort = args.str("sort").trim().lowercase()
            val includeUsage = args.bool("usage", false) || sort == "recent"

            // /regex/ 写法：两端都是斜杠且长度 > 2 才当正则，否则按普通关键词
            val regex = if (q.length > 2 && q.startsWith("/") && q.endsWith("/")) {
                runCatching { Regex(q.substring(1, q.length - 1), RegexOption.IGNORE_CASE) }.getOrNull()
            } else null

            val all = ToolCatalog.ALL
            val presetCats = preset?.categories?.toSet() ?: emptySet()
            val presetNames = preset?.names?.toSet() ?: emptySet()
            // 「是否出现在 tools/list」与设置页/服务端同一份判定（ToolAdvertise）
            fun advertisedOf(h: ToolHandler): Boolean =
                ToolAdvertise.isAdvertised(h, advCatSet, advNameSet, lean, disabledSet)

            val matched = all.filter { h ->
                val m = h.meta
                if (cat.isNotBlank() && !m.category.equals(cat, ignoreCase = true)) return@filter false
                // 档位过滤：META（工具检索等）永远保留，与服务端广告规则一致
                if (presetNames.isNotEmpty()) {
                    if (m.name !in presetNames && m.cls != ToolClass.META) return@filter false
                } else if (presetCats.isNotEmpty() && m.category !in presetCats && m.cls != ToolClass.META) {
                    return@filter false
                }
                if (heavyFilter != null && m.heavy != heavyFilter) return@filter false
                if (advertisedOnly && !advertisedOf(h)) return@filter false
                if (q.isBlank()) return@filter true
                val hay = "${m.name} ${m.zh} ${m.en} ${m.category}"
                if (regex != null) regex.containsMatchIn(hay) else hay.contains(q, ignoreCase = true)
            }

            // 命中排序：名字精确 > 名字前缀 > 名字包含 > 仅描述命中。
            // 不排序的话，搜 "cfg" 会把描述里顺带提到 cfg 的工具排在真名前面。
            val relevance = compareBy<ToolHandler>(
                { h ->
                    val n = h.meta.name
                    when {
                        n.equals(q, true) || n.equals("taffy_$q", true) -> 0
                        n.startsWith("taffy_$q", true) -> 1
                        n.contains(q, true) -> 2
                        else -> 3
                    }
                },
                { it.meta.name },
            )
            val usageMap = if (includeUsage) ToolStats.usageSnapshot() else emptyMap()
            fun usageOf(h: ToolHandler): ToolStats.Usage? = usageMap[h.meta.name]
            val ordered = when (sort) {
                "recent" -> matched.sortedWith(
                    compareByDescending<ToolHandler> { usageOf(it)?.calls ?: 0L }
                        .thenByDescending { usageOf(it)?.lastAt ?: 0L }
                        .thenBy { it.meta.name },
                )
                "heavy" -> matched.sortedWith(
                    compareByDescending<ToolHandler> { it.meta.heavy }.thenBy { it.meta.name },
                )
                else -> matched.sortedWith(relevance)
            }

            val items = JSONArray()
            ordered.take(limit).forEach { h ->
                val m = h.meta
                val item = JSONObject()
                    .put("name", m.name)
                    .put("category", m.category)
                    .put("class", clsName(h))
                    .put("heavy", m.heavy)
                    .put("advertised", advertisedOf(h))
                    .put("required", JSONArray(requiredArgs(h)))
                    .put("summary", brief(m.zh.ifBlank { m.en }))
                item.put("example", exampleOf(h))
                if (includeSchema) item.put("inputSchema", schemaOf(h))
                if (includeUsage) {
                    val u = usageOf(h)
                    item.put("calls", u?.calls ?: 0L)
                        .put("avgMs", (u?.avgMicros ?: 0L) / 1000.0)
                        .put("lastUsedAt", u?.lastAt ?: 0L)
                }
                items.put(item)
            }

            val out = JSONObject()
                .put("query", q)
                .put("totalCatalogCount", all.size)
                .put("leanTools", lean)
                // 当前真正会出现在 tools/list 的数量（与 advertised 标注同口径）
                .put("advertisedCount", ToolAdvertise.count(advCatSet, advNameSet, lean, disabledSet))
                .apply { if (preset != null) put("preset", preset.key) }
                .apply { if (advCatSet.isNotEmpty()) put("advertiseCategories", JSONArray(advCatSet.toList())) }
                .apply { if (advNameSet.isNotEmpty()) put("advertiseNames", JSONArray(advNameSet.toList())) }
                .put("sort", if (sort.isBlank()) "relevance" else sort)
                .put("matched", matched.size)
                .put("returned", items.length())
                .put("tools", items)
            if (presetKey.isNotBlank() && !presetKey.equals("list", true) && preset == null) {
                out.put("warning", "unknown preset: $presetKey")
                out.put("presets", JSONArray(ToolAdvertisePresets.all.map { it.key }))
            }
            if (matched.isEmpty() && q.isNotBlank()) {
                // 零命中常常是名字打错，而不是「没有这个能力」
                val guess = ToolNameSuggestion.suggest(q)
                if (guess.isNotEmpty()) out.put("didYouMean", JSONArray(guess))
            }
            val unknown = ToolAdvertise.unknownNames(advNameSet)
            if (unknown.isNotEmpty()) out.put("unknownAdvertiseNames", JSONArray(unknown))
            if (matched.size > items.length()) {
                out.put("truncated", true)
                out.put("hint", "还有 ${matched.size - items.length()} 条未返回；用 category/heavy 收窄或调大 limit（上限 100）。")
            }
            if (includeCategories) {
                val cats = JSONObject()
                all.groupBy { it.meta.category }.toSortedMap().forEach { (k, v) ->
                    cats.put(k, v.size)
                }
                out.put("categories", cats)
            }
            return ok(out)
        }
    }

    val ALL: List<ToolHandler> = listOf(find)
}
