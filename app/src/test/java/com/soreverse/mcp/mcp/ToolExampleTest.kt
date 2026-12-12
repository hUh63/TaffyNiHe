package com.soreverse.mcp.mcp

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** 调用骨架的渲染规则：必填项按类型给占位，无必填则只给工具名。 */
class ToolExampleTest {

    private class Fake(meta: ToolMeta) : ToolHandler {
        override val meta = meta
        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject = JSONObject()
    }

    private fun handler(name: String, required: List<String>, types: Map<String, String>): ToolHandler {
        val props = JSONObject()
        types.forEach { (k, v) -> props.put(k, JSONObject().put("type", v)) }
        val schema = JSONObject()
            .put("type", "object")
            .put("properties", props)
            .put("required", JSONArray(required))
        return Fake(
            ToolMeta(name, "zh", "en", "analyze", ToolClass.EXTRA) { schema },
        )
    }

    @Test
    fun rendersRequiredByType() {
        // 名字必须各不相同：ToolExample 按工具名缓存 schema，同名会串味
        val h = handler("taffy_demo_types", listOf("path", "dryRun", "limit"), mapOf(
            "path" to "string", "dryRun" to "boolean", "limit" to "integer",
        ))
        assertEquals("taffy_demo_types(path=\"…\", dryRun=false, limit=0)", ToolExample.of(h))
    }

    @Test
    fun noRequiredMeansBareName() {
        val h = handler("taffy_demo_bare", emptyList(), emptyMap())
        assertEquals("taffy_demo_bare", ToolExample.of(h))
    }

    @Test
    fun schemaIsCachedPerTool() {
        val h = handler("taffy_demo_cache", listOf("path"), mapOf("path" to "string"))
        // 同一份对象返回（缓存生效），不是每次新建
        assertEquals(ToolExample.schemaOf(h), ToolExample.schemaOf(h))
        assertEquals(listOf("path"), ToolExample.required(h))
    }
}
