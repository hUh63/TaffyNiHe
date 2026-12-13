package com.soreverse.mcp.core

import android.content.Context
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.mcp.SchemaBuilder
import com.soreverse.mcp.mcp.ToolCatalog
import com.soreverse.mcp.mcp.ToolContext
import com.soreverse.mcp.service.McpForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONObject as OrgJSONObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class DeepAnalysisEvent(
    val kind: Kind,
    val text: String,
    val toolName: String = "",
) {
    enum class Kind { STATUS, THINKING, TOOL, FINALIZING, TEXT, ERROR, DONE }
}

/** 拉模型目录需要的四项：不同通道之间只有这四项不同。 */
internal data class AiCatalogTarget(
    val provider: String,
    val endpoint: String,
    val apiKey: String,
    val headersJson: String,
)

class DeepAnalysisService(private val appContext: Context) {
    private val _events = MutableSharedFlow<DeepAnalysisEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<DeepAnalysisEvent> = _events
    private val _reportDraft = MutableStateFlow("")
    val reportDraft: StateFlow<String> = _reportDraft
    private val _partsDraft = MutableStateFlow<List<RikkaPart>>(emptyList())
    val partsDraft: StateFlow<List<RikkaPart>> = _partsDraft
    private val _workspaceId = MutableStateFlow("")
    val workspaceId: StateFlow<String> = _workspaceId

    fun resetReportDraft(resetWorkspace: Boolean = true) {
        _reportDraft.value = ""
        _partsDraft.value = emptyList()
        if (resetWorkspace) _workspaceId.value = ""
    }

    suspend fun listModels(settings: SettingsStore): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            requireModelCatalogConfigured(settings)
            fetchModelCatalog(catalogTarget(settings))
        }.onFailure { AppLog.e("SOMCP-DeepAnalysis", "Model listing failed", it) }
    }

    /**
     * 按**指定通道**拉模型列表（多通道下不能只探激活通道：用户切过去之前就想知道某条通道有哪些模型）。
     *
     * key 从通道自己的 SecretStore 槽位取，所以不必切激活通道，也不会把请求打到错的中转站。
     */
    internal suspend fun listModelsFor(channel: AiChannel): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            require(channel.endpoint.isNotBlank()) { "通道「${channel.name}」还没配端点" }
            val key = AiChannelStore.apiKey(appContext, channel.id)
            require(key.isNotBlank()) { "通道「${channel.name}」还没配 API key" }
            fetchModelCatalog(
                AiCatalogTarget(
                    provider = channel.provider,
                    endpoint = channel.endpoint,
                    apiKey = key,
                    headersJson = channel.headersJson,
                )
            )
        }.onFailure { AppLog.e("SOMCP-DeepAnalysis", "Model listing failed (${channel.name})", it) }
    }

    private fun catalogTarget(settings: SettingsStore) = AiCatalogTarget(
        provider = settings.aiProvider,
        endpoint = settings.aiEndpoint,
        apiKey = settings.aiApiKey,
        headersJson = settings.aiCustomHeadersJson,
    )

    private fun fetchModelCatalog(t: AiCatalogTarget): List<String> {
        if (t.provider == "gemini") return fetchGeminiModels(t)
        val client = OkHttpClient.Builder().withCompromisedCaBlocklist()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val customHeaders = parseStringMap(t.headersJson)
        val models = linkedSetOf<String>()
        val seenCursors = mutableSetOf<String>()
        var cursor: String? = null
        var nextUrl: String? = null

        repeat(50) {
            val baseUrl = nextUrl ?: modelCatalogUrl(t.provider, t.endpoint, cursor)
            val request = Request.Builder()
                .url(baseUrl)
                .header("Accept", "application/json")
                .apply {
                    if (t.provider == "anthropic") {
                        safeHeader("x-api-key", t.apiKey)
                        header("anthropic-version", "2023-06-01")
                    } else {
                        safeHeader("Authorization", "Bearer ${t.apiKey}")
                    }
                    customHeaders.forEach { (name, value) -> safeHeader(name, value) }
                }
                .build()
            val page = client.newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    error("Model listing failed: HTTP ${response.code} ${body.take(300)}")
                }
                parseModelPage(body)
            }
            models.addAll(page.models)
            if (models.size >= 5_000) return models.take(5_000).sorted()
            val continuation = page.nextUrl ?: page.cursor
            if (!page.hasMore || continuation.isNullOrBlank()) return models.sorted()
            if (!seenCursors.add(continuation)) error("Model pagination cursor did not advance")
            nextUrl = page.nextUrl
            cursor = page.cursor
        }
        return models.sorted()
    }

    // Gemini 模型目录：GET /v1beta/models?pageSize=200（header x-goog-api-key）
    private fun fetchGeminiModels(t: AiCatalogTarget): List<String> {
        val client = OkHttpClient.Builder().withCompromisedCaBlocklist()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val base = t.endpoint.trimEnd('/').let { if (it.contains("/v1beta")) it else "$it/v1beta" }
        val customHeaders = parseStringMap(t.headersJson)
        val request = Request.Builder()
            .url("$base/models?pageSize=200")
            .header("x-goog-api-key", t.apiKey)
            .apply { customHeaders.forEach { (name, value) -> safeHeader(name, value) } }
            .build()
        val body = client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) error("Model listing failed: HTTP ${response.code} ${text.take(300)}")
            text
        }
        val root = OrgJSONObject(body)
        val arr = root.optJSONArray("models") ?: return emptyList()
        val models = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val methods = m.optJSONArray("supportedGenerationMethods")
            val supports = methods == null || (0 until methods.length()).any { methods.optString(it) == "generateContent" }
            if (!supports) continue
            m.optString("name").removePrefix("models/").takeIf(String::isNotBlank)?.let { models += it }
        }
        return models.sorted()
    }

    private fun modelCatalogUrl(provider: String, endpoint: String, cursor: String?): String {        val endpoint = endpoint.trimEnd('/')
        val path = when {
            endpoint.endsWith("/models") -> endpoint
            provider == "anthropic" && endpoint.endsWith("/v1") -> "$endpoint/models"
            provider == "anthropic" -> "$endpoint/v1/models"
            else -> "$endpoint/models"
        }
        return path.toHttpUrl().newBuilder().apply {
            if (provider == "anthropic") {
                addQueryParameter("limit", "100")
                cursor?.let { addQueryParameter("after_id", it) }
            } else {
                cursor?.let { addQueryParameter("cursor", it) }
            }
        }.build().toString()
    }

    private fun parseModelPage(raw: String): ModelPage {
        val text = raw.trim()
        val rootArray = if (text.startsWith("[")) JSONArray(text) else null
        val root = if (rootArray == null) OrgJSONObject(text) else null
        val array = rootArray
            ?: listOf("data", "models", "items")
                .firstNotNullOfOrNull { root?.optJSONArray(it) }
            ?: JSONArray()
        val models = buildList {
            for (index in 0 until array.length()) {
                when (val item = array.opt(index)) {
                    is String -> item.takeIf(String::isNotBlank)?.let(::add)
                    is OrgJSONObject -> listOf("id", "model_id", "model", "name")
                        .firstNotNullOfOrNull { key -> item.optString(key).takeIf(String::isNotBlank) }
                        ?.let(::add)
                }
            }
        }
        val pagination = root?.optJSONObject("pagination")
        val nextValue = listOfNotNull(
            root?.optString("next_cursor")?.takeIf(String::isNotBlank),
            root?.optString("last_id")?.takeIf(String::isNotBlank),
            pagination?.optString("next_cursor")?.takeIf(String::isNotBlank),
        ).firstOrNull()
        val nextUrl = listOfNotNull(
            root?.optString("next")?.takeIf { it.startsWith("http") },
            pagination?.optString("next")?.takeIf { it.startsWith("http") },
        ).firstOrNull()
        val hasMore = root?.optBoolean("has_more", false) == true ||
            nextValue != null || nextUrl != null
        return ModelPage(models, hasMore, nextValue, nextUrl)
    }

    private data class ModelPage(
        val models: List<String>,
        val hasMore: Boolean,
        val cursor: String?,
        val nextUrl: String?,
    )

    /**
     * 阻塞入口，供 MCP 工具层调用（工具 handler 是同步的）。
     *
     * 与 [DynamicAnalysisService.analyzeSync] 同款模式：内部仍是 [analyze] 的协程实现，
     * 只是在这里把结果同步取回。工具已被重活闸门限流，阻塞发生在一个专用线程上。
     */
    fun analyzeSync(path: String, settings: SettingsStore, zh: Boolean, request: String = ""): Result<String> =
        runBlocking(Dispatchers.IO) { analyze(path, settings, zh, request) }

    suspend fun analyze(path: String, settings: SettingsStore, zh: Boolean, request: String = ""): Result<String> = withContext(Dispatchers.IO) {
        _reportDraft.value = ""
        var lastFailure: Throwable? = null
        repeat(3) { attempt ->
            // 重试时强制重新探测：上一轮大概率是 429/5xx/网络中断，忽略 5 分钟成功缓存，
            // 有机会切到另一条通道（单通道时 AiFailover 会直接短路，不产生额外请求）。
            val result = analyzeOnce(path, settings, zh, request, forceFailover = attempt > 0)
            if (result.isSuccess) return@withContext result
            val failure = result.exceptionOrNull() ?: return@withContext result
            if (failure is CancellationException) throw failure
            lastFailure = failure
            if (attempt == 2 || !isRetryable(failure)) {
                val message = friendlyError(failure, zh)
                emit(DeepAnalysisEvent.Kind.ERROR, message)
                return@withContext Result.failure(IllegalStateException(message, failure))
            }
            val waitSeconds = retryAfterSeconds(failure)
            emit(
                DeepAnalysisEvent.Kind.STATUS,
                if (zh) "服务繁忙，${waitSeconds} 秒后自动重试（${attempt + 2}/3）…" else "Service busy. Retrying in ${waitSeconds}s (${attempt + 2}/3)…",
            )
            delay(waitSeconds * 1_000L)
        }
        Result.failure(lastFailure ?: IllegalStateException(if (zh) "AI 深度分析失败" else "AI deep analysis failed"))
    }

    private suspend fun analyzeOnce(
        path: String,
        settings: SettingsStore,
        zh: Boolean,
        request: String,
        forceFailover: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            if (!McpForegroundService.isRunning()) {
                error(if (zh) "请先开启 MCP 服务后再进行 AI 深度分析" else "Start the MCP service before AI deep analysis")
            }
            // 多通道故障转移：先确认当前通道可用（全挂时沿用原配置，不阻塞）
            settings.ensureUsableAiChannel(force = forceFailover)
            requireConfigured(settings)
            emit(DeepAnalysisEvent.Kind.STATUS, if (zh) "正在初始化 AI 会话…" else "Initializing AI session…")
            val userPrompt = buildUserPrompt(path, zh, request)
            val engine = RikkaAgentEngine(
                client = OkHttpClient.Builder().withCompromisedCaBlocklist().connectTimeout(20, TimeUnit.SECONDS).readTimeout(10, TimeUnit.MINUTES).writeTimeout(120, TimeUnit.SECONDS).retryOnConnectionFailure(true).build(),
                provider = settings.aiProvider,
                endpoint = settings.aiEndpoint,
                apiKey = settings.aiApiKey,
                model = settings.aiModel,
                temperature = settings.aiTemperature,
                customHeaders = parseStringMap(settings.aiCustomHeadersJson),
                customBody = buildAdditionalProperties(settings),
                toolSchemaMode = settings.aiToolSchemaMode,
            )
            val tools = buildRikkaTools(settings, zh)
            var lastReasoning = ""
            val finalReport = engine.run(
                settings.aiSystemPrompt,
                userPrompt,
                tools,
                settings.aiMaxIterations.coerceIn(20, 256),
                requiredTools = REQUIRED_EVIDENCE_TOOLS,
            ) { parts ->
                _partsDraft.value = parts
                val report = parts.filterIsInstance<RikkaPart.Text>().joinToString("") { it.text }
                if (report.isNotEmpty()) _reportDraft.value = report
                val reasoning = parts.filterIsInstance<RikkaPart.Reasoning>().joinToString("") { it.text }
                if (reasoning.length > lastReasoning.length) {
                    emit(DeepAnalysisEvent.Kind.THINKING, reasoning.drop(lastReasoning.length))
                    lastReasoning = reasoning
                }
            }
            if (finalReport.isBlank()) error(if (zh) "模型返回了空的分析结果" else "The model returned an empty analysis result")
            _reportDraft.value = finalReport
            emit(DeepAnalysisEvent.Kind.DONE, finalReport)
            finalReport
        }.onFailure { AppLog.e("SOMCP-DeepAnalysis", "AI deep analysis failed", it) }
    }

    private fun isRetryable(error: Throwable): Boolean {
        val message = generateSequence(error) { it.cause }.joinToString("\n") { it.message.orEmpty() }
        return Regex("(?:Status code:|SSE HTTP|HTTP)\\s*(408|409|425|429|5\\d\\d)", RegexOption.IGNORE_CASE).containsMatchIn(message) ||
            message.contains("rate_limit_error", true) ||
            message.contains("rate limit", true) ||
            message.contains("concurrency limit", true) ||
            message.contains("retry later", true) ||
            message.contains("timeout", true) ||
            message.contains("temporarily unavailable", true)
    }

    private fun retryAfterSeconds(error: Throwable): Int {
        val message = generateSequence(error) { it.cause }.joinToString("\n") { it.message.orEmpty() }
        return Regex("retry_after[\\\"']?\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(3, 120)
            ?: if (message.contains("concurrency limit", true)) 5 else 10
    }

    private fun friendlyError(error: Throwable, zh: Boolean): String {
        val message = generateSequence(error) { it.cause }.joinToString("\n") { it.message.orEmpty() }
        val status = Regex("(?:Status code:|SSE HTTP|HTTP)\\s*(\\d{3})", RegexOption.IGNORE_CASE).find(message)?.groupValues?.getOrNull(1)
        val retryAfter = retryAfterSeconds(error)
        return when {
            status == "504" -> if (zh) "模型服务网关超时（504）。已自动重试仍未恢复，请等待约 $retryAfter 秒后再试。" else "Model gateway timed out (504). Automatic retry did not recover; try again in about ${retryAfter}s."
            status == "429" -> if (zh) "模型服务请求过于频繁（429），请等待约 $retryAfter 秒后重试。" else "Model service rate limit reached (429). Retry in about ${retryAfter}s."
            message.contains("concurrency limit", true) || message.contains("rate_limit_error", true) -> if (zh) "模型服务并发额度仍然繁忙，已自动重试 3 次，请稍后再试。" else "The model service concurrency limit is still busy after 3 retries. Try again later."
            status != null -> if (zh) "模型服务请求失败（HTTP $status），请检查端点状态或稍后重试。" else "Model request failed (HTTP $status). Check the endpoint or retry later."
            else -> error.message?.lineSequence()?.firstOrNull()?.take(220) ?: if (zh) "AI 深度分析失败" else "AI deep analysis failed"
        }
    }

    private fun buildUserPrompt(path: String, zh: Boolean, request: String): String {
        val focus = request.trim().takeIf(String::isNotBlank)
        return if (zh) {
            """请对以下 Android native SO 执行深度逆向分析，并输出结构化报告。
目标文件: $path
${focus?.let { "用户本轮问题: $it" }.orEmpty()}

必须按以下阶段调用 MCP 工具取证：
taffy_so_open → taffy_analyze_functions → taffy_analyze_cfg → taffy_analyze_xrefs → taffy_analyze_crypto → taffy_analysis_report
每个阶段都必须依据前序工具结果填写 workspaceId、函数定位符等参数，不得用中间文字代替工具调用。

最终报告请包含：概览、安全特征、关键函数、加密/网络、攻击面、可行性、下一步建议。
只有完成必要取证后，才返回最终 Markdown 报告；不要把中间计划当作最终报告，也不要在报告前后添加“接下来将……”之类的过程性文字。"""
        } else {
            """Perform a deep reverse-engineering analysis of this Android native SO and produce a structured report.
Target file: $path
${focus?.let { "User request for this turn: $it" }.orEmpty()}

Gather evidence through every MCP stage in this order:
taffy_so_open → taffy_analyze_functions → taffy_analyze_cfg → taffy_analyze_xrefs → taffy_analyze_crypto → taffy_analysis_report
Use workspace IDs, function locators, and other arguments from prior tool results. Never replace a required tool call with intermediate prose.

Final report sections: Overview, Security, Key Functions, Crypto/Network, Attack Surface, Feasibility, Next Steps.
Only after gathering the necessary evidence, return the final Markdown report. Do not present an intermediate plan as the final report, and do not add process text such as “next I will…” before or after it."""
        }
    }

    private fun buildRikkaTools(settings: SettingsStore, zh: Boolean): List<RikkaTool> {
        val engine = EngineProvider.get(appContext)
        val binaryEngine = runCatching { EngineProvider.getBinaryEngine(appContext) }.getOrNull()
        val ctx = ToolContext(appContext, settings, engine, binaryEngine)
        val baseTools = DEEP_TOOL_NAMES.mapNotNull { name ->
            val handler = ToolCatalog.byName[name] ?: return@mapNotNull null
            val schema = handler.meta.schemaBuilder.invoke(SchemaBuilder)
            RikkaTool(
                name = name,
                description = if (zh) handler.meta.zh else handler.meta.en,
                schema = schema,
            ) { args ->
                emit(DeepAnalysisEvent.Kind.TOOL, if (zh) "调用工具 $name" else "Calling tool $name", name)
                AppLog.i("AI tool call $name args=${args.toString().take(600)}")
                val effectiveArgs = JSONObject(args.toString()).apply {
                    if (name != "taffy_so_open" && optString("workspaceId").isBlank()) {
                        _workspaceId.value.takeIf(String::isNotBlank)?.let { put("workspaceId", it) }
                    }
                    // AI 深度分析打开的 SO 使用持久工作区（temporary=false），
                    // 使其分析后保留在"已打开的工作区"列表中，便于追溯与继续分析。
                    if (name == "taffy_so_open" && !has("temporary")) {
                        put("temporary", false)
                    }
                }
                runCatching { handler.handle(ctx, effectiveArgs) }
                    .onSuccess { payload ->
                        if (name == "taffy_so_open") {
                            payload.optString("workspaceId").takeIf(String::isNotBlank)?.let {
                                _workspaceId.value = it
                            }
                        }
                        AppLog.i("AI tool completed $name result=${payload.toString().take(600)}")
                    }
                    .onFailure { error ->
                        AppLog.e("AI tool failed $name", error)
                    }
                    .getOrThrow()
                    .let { payload ->
                        val text = payload.toString()
                        val limit = settings.toolResultMaxChars
                        val result = if (limit <= 0 || text.length <= limit) text else text.take(limit) + "…"
                        emit(DeepAnalysisEvent.Kind.TOOL, if (zh) "工具完成 $name" else "Tool completed $name", name)
                        if (name == "taffy_analysis_report") emit(DeepAnalysisEvent.Kind.FINALIZING, if (zh) "MCP 取证已完成" else "MCP evidence complete")
                        result
                    }
            }
        }

        // 外部 MCP 工具（用户打开 AI 直连后生效；失败静默降级，不影响本地工具）
        val external = McpAiBridge.buildToolsBlocking(appContext)
        return baseTools + external
    }

    private fun parseStringMap(raw: String): Map<String, String> {
        val obj = runCatching { OrgJSONObject(raw.ifBlank { "{}" }) }.getOrNull() ?: return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isNotBlank()) put(key, obj.optString(key))
            }
        }
    }

    private fun buildAdditionalProperties(settings: SettingsStore): Map<String, JsonElement> {
        val properties = LinkedHashMap<String, JsonElement>()
        val body = runCatching { OrgJSONObject(settings.aiCustomBodyJson.ifBlank { "{}" }) }.getOrNull()
            ?: return properties
        val keys = body.keys()
        while (keys.hasNext()) {
            val key = keys.next().trim()
            if (key.isBlank()) continue
            val value = body.opt(key)
            properties[key] = runCatching {
                Json.parseToJsonElement(
                    when (value) {
                        null, OrgJSONObject.NULL -> "null"
                        is String -> OrgJSONObject.quote(value)
                        else -> value.toString()
                    },
                )
            }.getOrElse { JsonPrimitive(value?.toString().orEmpty()) }
        }
        return properties
    }


    private fun requireConfigured(settings: SettingsStore) {
        if (settings.aiApiKey.isBlank()) error("AI API key is empty")
        if (settings.aiModel.isBlank()) error("AI model is empty")
        if (settings.aiEndpoint.isBlank()) error("AI endpoint is empty")
    }

    private fun requireModelCatalogConfigured(settings: SettingsStore) {
        if (settings.aiApiKey.isBlank()) error("AI API key is empty")
        if (settings.aiEndpoint.isBlank()) error("AI endpoint is empty")
    }

    private fun emit(kind: DeepAnalysisEvent.Kind, text: String, toolName: String = "") {
        _events.tryEmit(DeepAnalysisEvent(kind, text, toolName))
    }

    private companion object {
        val DEEP_TOOL_NAMES = listOf(
            "taffy_so_open",
            "taffy_analyze_functions",
            "taffy_analyze_cfg",
            "taffy_analyze_xrefs",
            "taffy_analyze_crypto",
            "taffy_analysis_report",
            "taffy_search_strings",
            "taffy_search_bytes",
            "taffy_read_disasm",
            "taffy_read_hexdump",
            "taffy_meta_info",
            // 运行时可观测：AI 能直接在隐藏虚拟屏上把 App 跑起来验证结论
            "taffy_vdisplay",
        )
        val REQUIRED_EVIDENCE_TOOLS = listOf(
            "taffy_so_open",
            "taffy_analyze_functions",
            "taffy_analyze_cfg",
            "taffy_analyze_xrefs",
            "taffy_analyze_crypto",
            "taffy_analysis_report",
        )

    }
}
