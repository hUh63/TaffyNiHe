package com.soreverse.mcp.mcp.agent
import com.soreverse.mcp.core.safeTake

import com.soreverse.mcp.core.AiEngineFactory
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.HeavyGate
import com.soreverse.mcp.core.RikkaAgentEngine
import com.soreverse.mcp.core.RikkaTool
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.err
import com.soreverse.mcp.mcp.SchemaBuilder
import com.soreverse.mcp.mcp.ToolCatalog
import com.soreverse.mcp.mcp.ToolContext
import com.soreverse.mcp.mcp.ToolPolicy
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject
import com.soreverse.mcp.core.runCatchingCancellable

/** 一次编排运行的预算。超限即停止派生/停止工具调用，而不是无限跑下去。 */
internal class AgentBudget(
    val maxSubAgents: Int = 5,
    val maxToolCalls: Int = 80,
    val wallClockMs: Long = 8 * 60_000L,
    /** 仅供单测注入起始时间；正常构造一律用「现在」。 */
    startedAtMs: Long = System.currentTimeMillis(),
) {
    private val agents = AtomicInteger(0)
    private val tools = AtomicInteger(0)
    private val startedAt = startedAtMs

    @Volatile
    private var cancelledFlag = false

    fun tryConsumeAgent(): Boolean = agents.incrementAndGet() <= maxSubAgents

    fun tryConsumeTool(): Boolean = tools.incrementAndGet() <= maxToolCalls

    fun agentsUsed(): Int = agents.get()
    fun toolsUsed(): Int = tools.get()

    fun elapsedMs(): Long = System.currentTimeMillis() - startedAt

    fun expired(): Boolean = elapsedMs() > wallClockMs

    companion object {
        /** toolResultMaxChars 未设置（0）时使用的默认工具结果上限（字符）。 */
        const val DEFAULT_TOOL_RESULT_LIMIT = 60_000
    }

    fun cancel() {
        cancelledFlag = true
    }

    fun cancelled(): Boolean = cancelledFlag

    /** 是否还能继续：没取消、没超时、还有代理额度。 */
    fun healthy(): Boolean = !cancelled() && !expired()

    /**
     * 随预算消耗递减的工具结果上限（借鉴太墟 harness「当前轮工具结果按预算先行压缩」）。
     *
     * 一次工具结果太长，会把后续每一步的上下文都顶满（既贵又容易让模型忘掉任务）；
     * 越接近收尾，越应该「少灌数据、多给结论」。预算过半开始收紧，剩 15% 时压到 1/4。
     */
    fun toolResultLimit(base: Int): Int {
        // base 是设置项 toolResultMaxChars（默认 0 = 未设置）：旧实现 `if (base <= 0) return base` 让
        // 整套预算压缩在默认配置下形同虚设（子代理工具结果数百 KB 原样进 messages，每步重发）。
        val b = if (base <= 0) DEFAULT_TOOL_RESULT_LIMIT else base
        val pct = if (wallClockMs <= 0) 0 else (elapsedMs() * 100 / wallClockMs).toInt()
        val factor = when {
            pct >= 85 -> 25
            pct >= 65 -> 50
            pct >= 40 -> 75
            else -> 100
        }
        return (b.toLong() * factor / 100).toInt().coerceAtLeast(2_000)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("maxSubAgents", maxSubAgents)
        .put("maxToolCalls", maxToolCalls)
        .put("wallClockMs", wallClockMs)
        .put("agentsUsed", agentsUsed())
        .put("toolsUsed", toolsUsed())
        .put("elapsedMs", elapsedMs())
        .put("cancelled", cancelled())
        .put("expired", expired())
}

/** 编排事件（给 UI 实时刷新用）。 */
internal sealed interface AgentEvent {
    data class NodeStarted(val nodeId: String, val role: String, val task: String) : AgentEvent
    data class NodeFinished(val nodeId: String, val status: String, val ms: Long) : AgentEvent
    data class ToolCalled(val nodeId: String, val tool: String, val ok: Boolean) : AgentEvent
    data class TextDelta(val nodeId: String, val text: String) : AgentEvent
    data class Note(val message: String) : AgentEvent
}

/** 打包好的工具集：真正可用的 + 声明了但目录里没有的（后者必须显式报告，不能静默丢）。 */
internal class AgentToolSet(
    val tools: List<RikkaTool>,
    val unresolved: List<String>,
)

/**
 * 智能体内核：把「AI 引擎 + MCP 工具」接起来的最小胶水。
 *
 * 只做四件有分歧的事：
 *  1. 从 SettingsStore 读同一套 AI 配置（与分析页的深度分析共用，用户不用配两遍）
 *  2. 按角色白名单把 catalog handler 包成模型可调用的工具
 *  3. 工具失败转成结构化错误返回给模型（不让一次失败中断整条链）
 *  4. 工作区继承 + 结果截断（子代理不必重新 open 目标，长结果不撑爆上下文）
 */
internal object AgentKernel {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 构造引擎（含多通道故障转移探测）。真正的构造逻辑在 core/[AiEngineFactory]：
     * UI 层（通用 AI 对话页）也要用它，放在这里会被架构门禁判成包依赖环。
     */
    suspend fun engine(settings: SettingsStore): RikkaAgentEngine = AiEngineFactory.create(settings)

    fun missingConfig(settings: SettingsStore): List<String> = buildList {
        if (settings.aiEndpoint.isBlank()) add("aiEndpoint")
        if (settings.aiApiKey.isBlank()) add("aiApiKey")
        if (settings.aiModel.isBlank()) add("aiModel")
    }

    fun isConfigured(settings: SettingsStore): Boolean = missingConfig(settings).isEmpty()



    private fun truncate(text: String, limit: Int): String =
        if (limit <= 0 || text.length <= limit) text else text.safeTake(limit) + "…[truncated ${text.length - limit} chars]"

    /**
     * 把白名单里的工具包成 [RikkaTool]。
     *
     * 模型看到的只有白名单内的工具——这是角色边界的强制实现，不是提示词层面的建议。
     */
    fun catalogTools(
        ctx: ToolContext,
        names: List<String>,
        zh: Boolean,
        nodeId: String,
        budget: AgentBudget,
        workspaceId: () -> String,
        onEvent: (AgentEvent) -> Unit,
    ): AgentToolSet {
        val unresolved = names.filterNot { ToolCatalog.byName.containsKey(it) }
        val tools = names.mapNotNull { name ->
            val handler = ToolCatalog.byName[name] ?: return@mapNotNull null
            RikkaTool(
                name = name,
                description = if (zh) handler.meta.zh else handler.meta.en,
                schema = handler.meta.schemaBuilder.invoke(SchemaBuilder),
            ) { args ->
                if (!budget.tryConsumeTool()) {
                    err("BUDGET_EXHAUSTED", "工具调用额度已用完（${budget.maxToolCalls} 次），请基于已有证据收尾", "node", nodeId)
                        .toString()
                } else {
                    val effective = inheritWorkspace(name, args, workspaceId())
                    val limit = budget.toolResultLimit(ctx.settings.toolResultMaxChars)
                    // 与服务端 / taffy_script 同一条入口策略：禁用工具 / 破坏性拦截 / 限频 / 自身 artifact
                    // 守卫 / WorkspacePolicy。子代理是第四条入口，旧实现直接 handler.handle 全部绕过
                    // （子代理能读写塔菲自己的 APK、能越过工作区限制写任意文件）。
                    val denied = ToolPolicy.precheck(ctx.context, name, effective, "agent")
                    if (denied != null) {
                        AppLog.i("agent[$nodeId] tool $name denied by policy")
                        onEvent(AgentEvent.ToolCalled(nodeId, name, false))
                        truncate(denied.toString(), limit)
                    } else {
                        AppLog.i("agent[$nodeId] tool $name args=${effective.toString().safeTake(400)}")
                        // heavy 闸门同样共用：子代理并发调重工具必须排队，否则两个 native 引擎状态互踩
                        val heavy = name in ToolCatalog.heavyNames
                        val lease = if (heavy) HeavyGate.acquire(60_000, 60L * 60L * 1000L) else 0L
                        if (heavy && lease == 0L) {
                            onEvent(AgentEvent.ToolCalled(nodeId, name, false))
                            truncate(
                                err("SERVER_BUSY", "另一个分析任务正在运行，子代理重工具排队超时: $name", "tool", name).toString(),
                                limit,
                            )
                        } else {
                            try {
                                val payload = withContext(Dispatchers.IO) {
                                    runCatchingCancellable { handler.handle(ctx, effective) }
                                        .getOrElse { error ->
                                            AppLog.e("agent[$nodeId] tool failed $name", error)
                                            err("TOOL_EXECUTION_FAILED", error.message ?: error.javaClass.simpleName, "tool", name)
                                        }
                                }
                                onEvent(AgentEvent.ToolCalled(nodeId, name, payload.optBoolean("ok", true)))
                                AppLog.i("agent[$nodeId] tool $name done ok=${payload.optBoolean("ok", true)}")
                                truncate(payload.toString(), limit)
                            } finally {
                                if (heavy) HeavyGate.release(lease)
                            }
                        }
                    }
                }
            }
        }
        // 外部 MCP 工具（「MCP 客户端」页里打开 AI 直连后，远端工具会作为 mcp_<endpoint>_<tool> 出现）
        val external = com.soreverse.mcp.core.McpAiBridge.buildToolsBlocking(ctx.context)
        return AgentToolSet(tools + external, unresolved)
    }

    /** 子代理不必重复打开目标：缺 workspaceId 时自动补上编排器的工作区。 */
    private fun inheritWorkspace(name: String, args: JSONObject, current: String): JSONObject {
        if (name == "taffy_so_open" || current.isBlank()) return args
        if (args.optString("workspaceId").isNotBlank()) return args
        return JSONObject(args.toString()).apply { put("workspaceId", current) }
    }

    /** 从 taffy_so_open 的结果里取工作区 id（编排器需要，以便后续节点复用）。 */
    fun workspaceOf(payload: JSONObject): String =
        payload.optString("workspaceId").ifBlank { payload.optJSONObject("workspace")?.optString("id").orEmpty() }
}
