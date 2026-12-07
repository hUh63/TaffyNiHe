package com.soreverse.mcp

import android.content.Context
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.DeepReportStore
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.RikkaPart
import com.soreverse.mcp.core.ok
import org.json.JSONArray
import org.json.JSONObject

internal fun loadWorkspaces(context: Context): List<WorkspaceUi> {
    val payload = EngineProvider.get(context).listWorkspaces()
    val items = payload.optJSONArray("items") ?: return emptyList()
    val localReports = DeepReportStore.ids(context)
    return (0 until items.length()).mapNotNull { index ->
        val item = items.optJSONObject(index) ?: return@mapNotNull null
        val workspaceId = item.optString("workspaceId")
        WorkspaceUi(
            id = workspaceId,
            name = item.optString("soFileName", "lib.so"),
            path = item.optString("path"),
            abi = item.optString("abi", ""),
            architecture = item.optString("architecture", "unknown"),
            bits = item.optInt("bits", 0),
            temporary = item.optBoolean("temporary", true),
            hasLocalAiReport = workspaceId in localReports,
        )
    }
}

internal fun deepReportSnapshot(path: String, model: String, messages: List<DeepChatMessage>): JSONObject =
    JSONObject()
        .put("path", path)
        .put("model", model)
        .put(
            "messages",
            JSONArray().apply {
                messages.forEach { message ->
                    put(
                        JSONObject()
                            .put("id", message.id)
                            .put("role", message.role.name)
                            .put("text", message.text)
                            .put("error", message.error)
                            .put(
                                "parts",
                                JSONArray().apply {
                                    message.parts.forEach { part ->
                                        put(
                                            when (part) {
                                                is RikkaPart.Text -> JSONObject().put("type", "text").put("text", part.text)
                                                is RikkaPart.Reasoning -> JSONObject().put("type", "reasoning").put("text", part.text)
                                                is RikkaPart.Tool -> JSONObject()
                                                    .put("type", "tool")
                                                    .put("id", part.id)
                                                    .put("name", part.name)
                                                    .put("arguments", part.arguments)
                                                    .put("result", part.result)
                                                    .put("index", part.index)
                                            },
                                        )
                                    }
                                },
                            ),
                    )
                }
            },
        )


internal fun loadSoSources(context: Context, limit: Int, zh: Boolean = false): Pair<List<SoSourceUi>, String> {
    val payload = runCatching { EngineProvider.get(context).listAvailableSos(limit = limit.coerceIn(20, 500)) }.getOrElse {
        AppLog.e("SO browser scan failed: ${it.message}")
        return emptyList<SoSourceUi>() to if (zh) "扫描失败：${it.message ?: it.javaClass.simpleName}" else "Scan failed: ${it.message ?: it.javaClass.simpleName}"
    }
    if (!payload.optBoolean("ok", true)) {
        return emptyList<SoSourceUi>() to payload.optJSONObject("error")?.optString("message", if (zh) "扫描失败" else "Scan failed").orEmpty()
    }
    val items = payload.optJSONArray("items") ?: return emptyList<SoSourceUi>() to if (zh) "未找到 SO 文件" else "No SO files found"
    val sources = (0 until items.length()).mapNotNull { index ->
        val item = items.optJSONObject(index) ?: return@mapNotNull null
        SoSourceUi(
            name = item.optString("name", item.optString("path").substringAfterLast('/')),
            path = item.optString("path"),
            source = item.optString("source", "filesystem"),
            abi = item.optString("abi", ""),
            architecture = item.optString("architecture", "unknown"),
            bits = item.optInt("bits", 0),
            size = item.optLong("size", 0L),
            stripped = item.optBoolean("stripped", false),
        )
    }
    val page = payload.optJSONObject("pagination")
    val more = if (page?.optBoolean("hasMore") == true) " + more" else ""
    if (sources.isEmpty()) {
        return sources to if (zh) "未找到 SO 文件" else "No SO files found"
    }
    return sources to "${sources.size}$more"
}

internal fun openSoForUi(context: Context, path: String, zh: Boolean = false): Pair<SoDetailUi?, String> {
    val engine = EngineProvider.get(context)
    // 使用持久工作区（temporary=false）：分析后工作区保留，会出现在"已打开的工作区"列表中。
    val opened = engine.open(path, temporary = false)
    if (!opened.optBoolean("ok", true)) {
        return null to opened.optJSONObject("error")?.optString("message", "Open failed").orEmpty()
    }
    val workspaceId = opened.optString("workspaceId")
    val analyzed = engine.analyze(workspaceId, "")
    if (!analyzed.optBoolean("ok", true)) {
        return null to analyzed.optJSONObject("error")?.optString("message", "Analyze failed").orEmpty()
    }
    val counts = opened.optJSONObject("counts") ?: JSONObject()
    val overview = analyzed.optJSONObject("overview")
        ?: analyzed.takeIf { it.has("securityFeatures") || it.has("entropy") || it.has("difficulty") }
        ?: engine.overview(workspaceId)
    val detail = SoDetailUi(
        workspaceId = workspaceId,
        name = opened.optString("soFileName", overview.optString("fileName", "lib.so")),
        path = opened.optString("inputPath", path),
        architecture = opened.optString("architecture", overview.optString("architectureCode", "unknown")),
        bits = opened.optInt("bits", overview.optInt("bits", 0)),
        entryPoint = opened.optString("entryPoint", overview.optString("entryPoint", "0x0")),
        stripped = analyzed.optBoolean("stripped", overview.optBoolean("stripped", counts.optInt("symbols", 0) == 0)),
        hasDebugInfo = analyzed.optBoolean("hasDebugInfo", overview.optBoolean("hasDebugInfo", false)),
        hasJniOnLoad = analyzed.optBoolean("hasJniOnLoad", overview.optBoolean("hasJniOnLoad", false)),
        sectionCount = counts.optInt("sections", overview.optInt("sectionCount", 0)),
        symbolCount = counts.optInt("symbols", overview.optInt("symbolCount", 0)),
        dynsymCount = counts.optInt("dynsyms", overview.optInt("dynsymCount", 0)),
        stringCount = counts.optInt("strings", overview.optInt("stringCount", 0)),
        overview = overview,
    )
    return detail to if (zh) "已完成 ${detail.name} 的程序基础分析" else "Basic analysis completed for ${detail.name}"
}

/**
 * 分析已打开的工作区（不会关闭工作区）。
 *
 * 与 [openSoForUi] 不同，此函数直接使用已存在的 workspaceId 进行分析，
 * 不会创建临时工作区也不会在分析后关闭工作区。
 * 适用于从工作区列表中点击"基础分析"的场景。
 */
internal fun analyzeWorkspaceForUi(context: Context, workspaceId: String, zh: Boolean = false): Pair<SoDetailUi?, String> {
    val engine = EngineProvider.get(context)
    val listing = engine.listWorkspaces()
    val items = listing.optJSONArray("items") ?: return null to (if (zh) "无工作区" else "No workspaces")
    val item = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
        .firstOrNull { it.optString("workspaceId") == workspaceId }
        ?: return null to (if (zh) "工作区不存在" else "Workspace not found")
    val analyzed = engine.analyze(workspaceId, "")
    if (!analyzed.optBoolean("ok", true)) {
        return null to analyzed.optJSONObject("error")?.optString("message", (if (zh) "分析失败" else "Analyze failed")).orEmpty()
    }
    val overview = analyzed.optJSONObject("overview")
        ?: analyzed.takeIf { it.has("securityFeatures") || it.has("entropy") || it.has("difficulty") }
        ?: engine.overview(workspaceId)
    val detail = SoDetailUi(
        workspaceId = workspaceId,
        name = item.optString("soFileName", overview.optString("fileName", "lib.so")),
        path = item.optString("path"),
        architecture = item.optString("architecture", overview.optString("architectureCode", "unknown")),
        bits = item.optInt("bits", overview.optInt("bits", 0)),
        entryPoint = overview.optString("entryPoint", "0x0"),
        stripped = analyzed.optBoolean("stripped", overview.optBoolean("stripped", false)),
        hasDebugInfo = analyzed.optBoolean("hasDebugInfo", overview.optBoolean("hasDebugInfo", false)),
        hasJniOnLoad = analyzed.optBoolean("hasJniOnLoad", overview.optBoolean("hasJniOnLoad", false)),
        sectionCount = overview.optInt("sectionCount", 0),
        symbolCount = overview.optInt("symbolCount", 0),
        dynsymCount = overview.optInt("dynsymCount", 0),
        stringCount = overview.optInt("stringCount", 0),
        overview = overview,
    )
    return detail to (if (zh) "已完成 ${detail.name} 的程序基础分析" else "Basic analysis completed for ${detail.name}")
}




