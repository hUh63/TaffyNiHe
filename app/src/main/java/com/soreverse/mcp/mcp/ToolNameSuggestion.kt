package com.soreverse.mcp.mcp

import com.soreverse.mcp.core.RustCore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 工具名纠错。
 *
 * 为什么要它：工具目录上百个名字，模型（和人）打错一个字母就是 `TOOL_NOT_FOUND`，
 * 而错误体里只有一句「name」。开着 lean/收窄时更明显——用户记得「有个 open」却想不起全名。
 * 这里按编辑距离 + 前缀/包含关系给出最多 3 个候选，并把「下一步怎么查」一起写进错误体，
 * 让一次失败就能自愈，而不是靠反复试错烧上下文。
 *
 * 纯函数 + 只读目录，不产生任何副作用；仅在调用失败时执行，正常路径零成本。
 */
internal object ToolNameSuggestion {

    private const val MAX_SUGGESTIONS = 3

    /** 归一化：小写、去 `taffy_` 前缀、非字母数字统一成下划线（`so-open` 与 `so_open` 等价）。 */
    private fun norm(raw: String): String {
        val lower = raw.trim().lowercase().removePrefix("taffy_")
        val sb = StringBuilder(lower.length)
        for (c in lower) sb.append(if (c.isLetterOrDigit() || c == '_') c else '_')
        return sb.toString().trim('_')
    }

    /** 编辑距离（两行滚动数组，长度都很短，无需优化）。 */
    private fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** 名字越短容错越小：`cfg` 与 `cf` 只差一个字母，但它们是不同工具。 */
    private fun budget(len: Int): Int = when {
        len <= 4 -> 1
        len <= 8 -> 2
        else -> 3
    }

    fun suggest(name: String, known: Collection<String>, limit: Int = MAX_SUGGESTIONS): List<String> {
        RustCore.suggestNames(name, known, limit)?.let { return it }
        val n = norm(name)
        if (n.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<String, Int>>()
        for (k in known) {
            val kn = norm(k)
            if (kn.isEmpty()) continue
            val d = distance(n, kn)
            val close = d <= budget(n.length) ||
                kn.startsWith(n) || kn.contains(n) || n.contains(kn)
            if (close) scored.add(k to d)
        }
        scored.sortWith(compareBy({ it.second }, { it.first }))
        return scored.take(limit).map { it.first }
    }

    fun suggest(name: String): List<String> = suggest(name, ToolCatalog.names)

    /**
     * 统一的自愈错误体：与项目其它错误同形状（ok/error/nextActions），
     * 额外带 `didYouMean`，客户端可原样渲染。
     */
    fun notFound(name: String): JSONObject {
        val s = suggest(name)
        val err = JSONObject()
            .put("code", "TOOL_NOT_FOUND")
            .put("message", name)
            .put("recoverable", true)
        if (s.isNotEmpty()) err.put("didYouMean", JSONArray(s))
        val next = JSONArray()
        if (s.isNotEmpty()) next.put("改用建议的名字：" + s.joinToString(", "))
        next.put("用 taffy_tool_find(query=\"…\") 检索正确名字")
        return JSONObject().put("ok", false).put("error", err).put("nextActions", next)
    }
}
