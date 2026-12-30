package com.soreverse.mcp.mcp.agent
import com.soreverse.mcp.core.safeTake

import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.RikkaAgentEngine
import com.soreverse.mcp.core.RikkaMessage
import com.soreverse.mcp.core.RikkaPart
import com.soreverse.mcp.mcp.ToolContext
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import com.soreverse.mcp.core.runCatchingCancellable

/**
 * 单个子代理的执行器。
 *
 * 一次 run 只做一件事：给定角色和任务，在自己的工具白名单里取证，产出带 EVIDENCE 的结论。
 * 所有跨节点的调度、并行、预算共享都在 [AgentOrchestrator] 里，这里刻意不管——这样单测和
 * 排查都能只看一个节点。
 */
internal class SubAgentRunner(
    private val ctx: ToolContext,
    private val engine: RikkaAgentEngine,
    private val zh: Boolean,
    private val budget: AgentBudget,
    private val runId: String,
    private val onEvent: (AgentEvent) -> Unit,
) {

    /** 单个节点的硬超时上限（还要再受全局 deadline 约束）。 */
    private val nodeTimeoutCapMs = 5 * 60_000L

    /** 正常取证阶段占总预算的比例；剩下的用于收尾协商。 */
    private val WRAP_UP_RATIO_PERCENT = 85

    /** 收尾阶段至少留这么多时间，否则不值得中断主阶段。 */
    private val WRAP_UP_MIN_MS = 15_000L

    suspend fun run(
        node: AgentNode,
        workspaceId: String,
        upstream: String,
        maxSteps: Int,
    ): NodeResult {
        val started = System.currentTimeMillis()
        val role = AgentRoles.byId(node.roleId)
            ?: return NodeResult(
                nodeId = node.id,
                role = node.roleId,
                task = node.task,
                status = "failed",
                text = "",
                error = "unknown role: ${node.roleId}",
                ms = 0L,
            )

        if (!budget.healthy()) {
            return NodeResult(
                nodeId = node.id,
                role = role.id,
                task = node.task,
                status = "skipped_budget",
                text = "",
                error = if (budget.cancelled()) "cancelled" else "budget exhausted",
                ms = 0L,
            )
        }
        if (!budget.tryConsumeAgent()) {
            return NodeResult(
                nodeId = node.id,
                role = role.id,
                task = node.task,
                status = "skipped_budget",
                text = "",
                error = "sub-agent quota reached (${budget.maxSubAgents})",
                ms = 0L,
            )
        }

        onEvent(AgentEvent.NodeStarted(node.id, role.id, node.task))

        val used = java.util.Collections.synchronizedList(ArrayList<String>())
        val toolSet = AgentKernel.catalogTools(
            ctx = ctx,
            names = role.toolNames,
            zh = zh,
            nodeId = node.id,
            budget = budget,
            workspaceId = { workspaceId },
        ) { ev ->
            if (ev is AgentEvent.ToolCalled) used.add(ev.tool)
            onEvent(ev)
        }

        val system = AgentRoles.systemPrompt(role, zh, workspaceId)
        val user = AgentRoles.taskPrompt(role, node.task, zh, upstream)
        val steps = maxSteps.coerceIn(2, role.suggestedSteps.coerceAtLeast(2))

        val remaining = (budget.wallClockMs - budget.elapsedMs()).coerceAtLeast(1_000L)
        val timeoutMs = minOf(nodeTimeoutCapMs, remaining)

        var streamed = ""
        // 断点续跑: 若上次同名节点留下了消息历史, 带着它继续, 而不是从头再来。
        val histFile = historyFile(node.id)
        val resumed = histFile.isFile
        val initialMessages = if (resumed) readHistory(histFile) else emptyList()
        if (resumed) onEvent(AgentEvent.Note("resume ${node.id} from checkpoint (${initialMessages.size} messages)"))

        // 时间预算拆两段：先用 85% 正常取证，把剩下的留给「收尾协商」。
        // 硬超时直接取消会把已经查到的证据一起丢掉（只剩流式片段），而一条
        // 「停止调用工具、按已有观察给结论」的收尾请求通常十几秒就能产出可用结论。
        var checkpointHistory: List<RikkaMessage> = initialMessages
        val canWrapUp = timeoutMs > WRAP_UP_MIN_MS + 5_000L
        val softTimeoutMs = if (canWrapUp) (timeoutMs * WRAP_UP_RATIO_PERCENT / 100) else timeoutMs

        var produced: String? = try {
            withTimeoutOrNull(softTimeoutMs) {
                engine.run(
                    systemPrompt = system,
                    userPrompt = user,
                    tools = toolSet.tools,
                    maxSteps = steps,
                    initialMessages = initialMessages,
                    onCheckpoint = { msgs ->
                        checkpointHistory = msgs
                        persistHistory(histFile, msgs)
                    },
                ) { parts ->
                    val text = parts.filterIsInstance<RikkaPart.Text>().joinToString("") { it.text }
                    if (text.length > streamed.length) {
                        onEvent(AgentEvent.TextDelta(node.id, text.substring(streamed.length)))
                        streamed = text
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            // 必须在 CancellationException 之前：它是其子类，原来排在后面永远不可达
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.e("agent[$runId/${node.id}] run failed", e)
            onEvent(AgentEvent.NodeFinished(node.id, "failed", System.currentTimeMillis() - started))
            return NodeResult(
                nodeId = node.id,
                role = role.id,
                task = node.task,
                status = "failed",
                text = streamed,
                toolsUsed = used.toList(),
                unresolvedTools = toolSet.unresolved,
                ms = System.currentTimeMillis() - started,
                error = e.message ?: e.javaClass.simpleName,
            )
        }

        if (produced == null && canWrapUp) {
            val wrapUp = if (zh) {
                "时间预算即将用完。请立刻停止调用任何工具，只根据上面已经获得的观察，输出最终结论：" +
                    "先列 EVIDENCE（每条写明来源工具与关键数值），再给结论与不确定性说明。"
            } else {
                "Time budget is almost exhausted. Stop calling tools now and answer using only the " +
                    "observations above: list EVIDENCE (tool + key values) then the conclusion and its uncertainty."
            }
            val wrapBudget = (timeoutMs - softTimeoutMs).coerceAtLeast(WRAP_UP_MIN_MS)
            onEvent(AgentEvent.Note("budget nearly exhausted, asking ${node.id} to wrap up"))
            val closing = if (checkpointHistory.isEmpty()) {
                listOf(
                    RikkaMessage("system", listOf(RikkaPart.Text(system))),
                    RikkaMessage("user", listOf(RikkaPart.Text(wrapUp))),
                )
            } else {
                checkpointHistory + RikkaMessage("user", listOf(RikkaPart.Text(wrapUp)))
            }
            produced = try {
                withTimeoutOrNull(wrapBudget) {
                    engine.run(
                        systemPrompt = system,
                        userPrompt = wrapUp,
                        tools = emptyList(),
                        maxSteps = 1,
                        initialMessages = closing,
                        onCheckpoint = { msgs -> persistHistory(histFile, msgs) },
                    ) { parts ->
                        val text = parts.filterIsInstance<RikkaPart.Text>().joinToString("") { it.text }
                        if (text.length > streamed.length) {
                            onEvent(AgentEvent.TextDelta(node.id, text.substring(streamed.length)))
                            streamed = text
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.w("agent[$runId/${node.id}] wrap-up failed: ${e.message}")
                null
            }
        }

        val ms = System.currentTimeMillis() - started
        if (produced == null) {
            onEvent(AgentEvent.NodeFinished(node.id, "timeout", ms))
            return NodeResult(
                nodeId = node.id,
                role = role.id,
                task = node.task,
                status = "timeout",
                text = streamed,
                evidence = AgentEvidenceParser.parse(streamed),
                toolsUsed = used.toList(),
                unresolvedTools = toolSet.unresolved,
                ms = ms,
                error = "node timeout after ${timeoutMs}ms",
            )
        }

        runCatching { if (histFile.isFile) histFile.delete() }
        val body = AgentEvidenceParser.body(produced)
        val evidence = AgentEvidenceParser.parse(produced)
        val reportPath = persist(node.id, role.id, node.task, produced)
        onEvent(AgentEvent.NodeFinished(node.id, "ok", ms))
        return NodeResult(
            nodeId = node.id,
            role = role.id,
            task = node.task,
            status = "ok",
            text = body,
            evidence = evidence,
            toolsUsed = used.toList(),
            unresolvedTools = toolSet.unresolved,
            ms = ms,
            reportPath = reportPath,
        )
    }

    private fun runDir(): File = File(File(ctx.context.filesDir, "agent-runs"), runId)

    private fun historyFile(nodeId: String): File = File(File(runDir(), "nodes"), "$nodeId.history.json")

    private fun readHistory(file: File): List<com.soreverse.mcp.core.RikkaMessage> = runCatching {
        if (!file.isFile) return emptyList()
        val text = file.readText(Charsets.UTF_8)
        if (text.isBlank()) return emptyList()
        AgentHistoryCodec.decode(org.json.JSONArray(text))
    }.getOrElse {
        AppLog.w("agent[$runId] read history failed: ${it.message}")
        emptyList()
    }

    private suspend fun persistHistory(file: File, messages: List<com.soreverse.mcp.core.RikkaMessage>) {
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val dir = file.parentFile
                if (dir != null && !dir.exists()) dir.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(AgentHistoryCodec.encode(messages).toString(), Charsets.UTF_8)
                // 原子替换：写一半被杀时不会留下半截 JSON 让恢复失败。
                // 不要先 delete 目标——同卷 rename(2) 本身就会原子覆盖，而先删再 rename
                // 一旦 rename 失败，旧历史也跟着没了。
                if (!tmp.renameTo(file)) {
                    AppLog.w("agent[$runId] persist history rename failed: ${file.absolutePath}")
                }
            }.onFailure { AppLog.w("agent[$runId] persist history failed: ${it.message}") }
        }
    }

    /**
     * 长报告落盘，只在结果里保留路径。
     *
     * 目的是让编排器的上下文不被单个节点的长篇推理撑爆——后续节点需要细节时按路径取，
     * 而汇总节点只需要结论。
     */
    private fun persist(nodeId: String, roleId: String, task: String, text: String): String {
        if (text.length < 8_000) return ""
        return runCatching {
            val dir = File(File(ctx.context.filesDir, "agent-runs"), runId)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "${nodeId}.md")
            file.writeText(
                buildString {
                    appendLine("# $nodeId · $roleId")
                    appendLine()
                    appendLine(task)
                    appendLine()
                    appendLine("---")
                    appendLine()
                    appendLine(text)
                },
                Charsets.UTF_8,
            )
            file.absolutePath
        }.getOrElse {
            AppLog.w("agent[$runId] persist report failed: ${it.message}")
            ""
        }
    }

    companion object {
        fun summarize(results: List<NodeResult>, zh: Boolean): String {
            if (results.isEmpty()) return ""
            return buildString {
                results.forEach { r ->
                    appendLine("### ${r.role} · ${r.nodeId} (${r.status})")
                    if (r.task.isNotBlank()) appendLine("任务：${r.task}")
                    val body = r.text.trim()
                    appendLine(if (body.length > 1200) body.safeTake(1200) + "…" else body)
                    if (r.evidence.isNotEmpty()) {
                        appendLine("证据：")
                        r.evidence.take(12).forEach { e ->
                            appendLine("- ${e.claim} @ ${e.where} [${e.confidence}]")
                        }
                    }
                    if (r.error.isNotBlank()) appendLine("错误：${r.error}")
                    appendLine()
                }
            }.trimEnd()
        }

        fun emptyBudgetJson(): JSONObject = JSONObject().put("note", "no budget")
    }
}
