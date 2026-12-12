package com.soreverse.mcp.mcp

import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 调用骨架（`name(必填参数=占位)`）。
 *
 * 「先发现再调用」的最后一步是参数：只给 required 名单，模型仍可能写错键名/类型，
 * 用户复制参数表也要手抄。这里把 schema 里的必填项按类型渲染成一条可直接照抄的骨架，
 * 服务端（`taffy_tool_find` 的 `example`）与 App 内工具详情共用同一份实现。
 *
 * schema 按工具名缓存：一次检索最多 100 条命中，反复构造 schema 没有意义。
 */
internal object ToolExample {

    private val schemaCache = ConcurrentHashMap<String, JSONObject>()

    fun schemaOf(handler: ToolHandler): JSONObject =
        schemaCache.getOrPut(handler.meta.name) {
            runCatching { handler.meta.schemaBuilder(SchemaBuilder) }.getOrNull() ?: JSONObject()
        }

    fun required(handler: ToolHandler): List<String> {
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

    fun of(handler: ToolHandler): String {
        val req = required(handler)
        if (req.isEmpty()) return handler.meta.name
        val props = schemaOf(handler).optJSONObject("properties")
        val args = req.joinToString(", ") { key ->
            val t = props?.optJSONObject(key)?.optString("type").orEmpty()
            key + "=" + placeholder(t)
        }
        return handler.meta.name + "(" + args + ")"
    }
}
