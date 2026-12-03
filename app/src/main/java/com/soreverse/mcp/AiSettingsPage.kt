package com.soreverse.mcp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.DeepAnalysisService
import com.soreverse.mcp.core.AiGatewayServer
import com.soreverse.mcp.core.AiProbe
import com.soreverse.mcp.core.SettingsStore
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import com.soreverse.mcp.core.safeLaunch

internal data class RequestField(val key: String, val value: String)

/** 服务商预设端点（openrouter/xai 走 openai 协议）。 */
private fun endpointFor(chip: String): String = when (chip) {
    "anthropic" -> "https://api.anthropic.com"
    "gemini" -> "https://generativelanguage.googleapis.com"
    "openrouter" -> "https://openrouter.ai/api/v1"
    "xai" -> "https://api.x.ai/v1"
    else -> "https://api.openai.com/v1"
}

private fun officialForPreset(preset: String): String = when {
    preset.contains("anthropic.com") -> "api.anthropic.com"
    preset.contains("googleapis.com") -> "generativelanguage.googleapis.com"
    preset.contains("openrouter.ai") -> "openrouter.ai"
    preset.contains("x.ai") -> "api.x.ai"
    else -> "api.openai.com"
}

internal fun parseRequestFields(raw: String): List<RequestField> {
    val json = runCatching { Json.parseToJsonElement(raw.ifBlank { "{}" }) as JsonObject }.getOrNull() ?: return emptyList()
    return json.map { (key, value) ->
        RequestField(key, if (value is JsonPrimitive && value !== JsonNull) value.content else value.toString())
    }
}

internal fun serializeRequestFields(fields: List<RequestField>, typedValues: Boolean): String {
    return buildJsonObject {
        fields.filter { it.key.isNotBlank() }.forEach { field ->
            val value = field.value.trim()
            val parsed = if (!typedValues) {
                JsonPrimitive(field.value)
            } else {
                when {
                    value.equals("null", true) -> JsonNull
                    value.equals("true", true) -> JsonPrimitive(true)
                    value.equals("false", true) -> JsonPrimitive(false)
                    value.toLongOrNull() != null -> JsonPrimitive(value.toLong())
                    value.toDoubleOrNull() != null -> JsonPrimitive(value.toDouble())
                    value.startsWith("{") -> runCatching { Json.parseToJsonElement(value) as JsonObject }.getOrElse { JsonPrimitive(field.value) }
                    value.startsWith("[") -> runCatching { Json.parseToJsonElement(value) as JsonArray }.getOrElse { JsonPrimitive(field.value) }
                    else -> JsonPrimitive(field.value)
                }
            }
            put(field.key.trim(), parsed)
        }
    }.toString()
}

@Composable
private fun RequestFieldsEditor(
    title: String,
    fields: List<RequestField>,
    keyHint: String,
    valueHint: String,
    emptyText: String,
    onChange: (List<RequestField>) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { onChange(fields + RequestField("", "")) }) { Text("+") }
        }
        if (fields.isEmpty()) {
            Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        fields.forEachIndexed { index, field ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = field.key,
                    onValueChange = { next -> onChange(fields.toMutableList().also { it[index] = field.copy(key = next) }) },
                    label = { Text(keyHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(AppShape.md),
                    modifier = Modifier.weight(0.9f),
                )
                Text(":", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = field.value,
                    onValueChange = { next -> onChange(fields.toMutableList().also { it[index] = field.copy(value = next) }) },
                    label = { Text(valueHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(AppShape.md),
                    modifier = Modifier.weight(1.1f),
                )
                TextButton(onClick = { onChange(fields.filterIndexed { itemIndex, _ -> itemIndex != index }) }) { Text("−") }
            }
        }
    }
}

@Composable
internal fun SettingsAiDeepPage(
    t: UiText,
    settings: SettingsStore,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deepService = remember { DeepAnalysisService(context.applicationContext) }
    var provider by remember { mutableStateOf(settings.aiProvider) }
    var endpoint by remember { mutableStateOf(settings.aiEndpoint) }
    var apiKey by remember { mutableStateOf(settings.aiApiKey) }
    var model by remember { mutableStateOf(settings.aiModel) }
    var temperature by remember { mutableStateOf(settings.aiTemperature.toString()) }
    var maxIterations by remember { mutableStateOf(settings.aiMaxIterations.toString()) }
    var historySoftLimit by remember { mutableStateOf(settings.aiHistorySoftLimit.toString()) }
    var headerFields by remember { mutableStateOf(parseRequestFields(settings.aiCustomHeadersJson)) }
    var bodyFields by remember { mutableStateOf(parseRequestFields(settings.aiCustomBodyJson)) }
    var systemPrompt by remember { mutableStateOf(settings.aiSystemPrompt) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelQuery by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var loadingModels by remember { mutableStateOf(false) }
    var toolSchemaMode by rememberSaveable { mutableStateOf(settings.aiToolSchemaMode) }
    // 本地 AI 网关
    var gatewayPort by rememberSaveable {
        mutableStateOf(if (settings.aiGatewayPort == 0) "8787" else settings.aiGatewayPort.toString())
    }
    var gatewayToken by rememberSaveable { mutableStateOf(settings.aiGatewayToken) }
    var gatewayRunning by remember { mutableStateOf(AiGatewayServer.isRunning()) }
    var gatewayMessage by remember { mutableStateOf("") }
    var gatewayStats by remember { mutableStateOf(AiGatewayServer.snapshot()) }
    // 多通道
    var channels by remember { mutableStateOf(settings.aiChannels()) }
    var activeChannel by remember { mutableStateOf(settings.aiActiveChannelId()) }
    var channelName by rememberSaveable { mutableStateOf("") }
    // 每条通道各自的模型列表（探测一次后缓存，切通道立即可以用，不用再等一轮网络）
    var channelModels by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var probing by remember { mutableStateOf(false) }
    var probeStatus by remember { mutableStateOf("") }

    fun reloadChannelState() {
        provider = settings.aiProvider
        endpoint = settings.aiEndpoint
        apiKey = settings.aiApiKey
        model = settings.aiModel
        temperature = settings.aiTemperature.toString()
        headerFields = parseRequestFields(settings.aiCustomHeadersJson)
        bodyFields = parseRequestFields(settings.aiCustomBodyJson)
    }

    fun refreshChannels() {
        channels = settings.aiChannels()
        activeChannel = settings.aiActiveChannelId()
        reloadChannelState()
        // 没探测过的通道要清空列表：留着上一条通道的模型会让人点选到不属于这条通道的模型名
        models = channelModels[activeChannel].orEmpty()
    }

    SettingsScaffold(
        title = if (t.zh) "AI 深度分析" else "AI deep analysis",
        onBack = onBack,
    ) {
        item("content") {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
        GlassGroup(
            title = if (t.zh) "AI 通道" else "AI channels",
            footer = if (t.zh) "每条通道有自己的协议 / 端点 / key / 模型 / 采样参数；系统提示词与工具策略是全局的。换中转站时切一条通道即可，不会出现「换了 key 忘了换端点」的错配。老配置已自动迁成「默认通道」。"
            else "Each channel carries its own provider / endpoint / key / model / sampling. System prompt and tool policy stay global. Your previous single-channel setup was migrated into \"默认通道\".",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(
                    items = channels.map { it.id to it.name },
                    selected = activeChannel,
                    onSelected = { id ->
                        settings.aiSetActiveChannel(id)
                        activeChannel = settings.aiActiveChannelId()
                        reloadChannelState()
                        models = channelModels[activeChannel].orEmpty()
                        status = ""
                    },
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    OutlinedTextField(
                        value = channelName,
                        onValueChange = { channelName = it },
                        label = { Text(if (t.zh) "通道名称（新建 / 重命名用）" else "Channel name (new / rename)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                ) {
                    SecondaryActionButton(
                        if (t.zh) "新建" else "New",
                        {
                            settings.aiCreateChannel(channelName)
                            channelName = ""
                            refreshChannels()
                        },
                        Modifier.weight(1f),
                    )
                    SecondaryActionButton(
                        if (t.zh) "重命名" else "Rename",
                        {
                            settings.aiRenameChannel(activeChannel, channelName)
                            channelName = ""
                            refreshChannels()
                        },
                        Modifier.weight(1f),
                    )
                    SecondaryActionButton(
                        if (t.zh) "删除" else "Delete",
                        {
                            if (settings.aiRemoveChannel(activeChannel)) refreshChannels()
                        },
                        Modifier.weight(1f),
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    SecondaryActionButton(
                        if (probing) (if (t.zh) "测试中…" else "Testing…") else (if (t.zh) "测试当前通道" else "Test channel"),
                        {
                            if (!probing) {
                                probing = true
                                probeStatus = if (t.zh) "正在发一条 1 token 的测试请求…" else "Sending a 1-token test request…"
                                scope.safeLaunch {
                                    val ch = settings.aiChannels().firstOrNull { it.id == activeChannel }
                                    if (ch == null) {
                                        probeStatus = if (t.zh) "找不到当前通道" else "Channel not found"
                                    } else {
                                        val r = AiProbe.probe(ch, settings.aiApiKey)
                                        probeStatus = if (r.ok) {
                                            "OK · ${r.latencyMs} ms · ${ch.provider}/${ch.model}"
                                        } else {
                                            "${r.message} · ${r.latencyMs} ms"
                                        }
                                    }
                                    probing = false
                                }
                            }
                        },
                        Modifier.weight(1f),
                    )
                    if (probeStatus.isNotBlank()) {
                        Text(
                            probeStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (probeStatus.startsWith("OK")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(2f),
                        )
                    }
                }
                // 用 prefs 作为唯一事实来源：页面被销毁重建（或备份恢复改了开关）后，
                // rememberSaveable 会把旧值恢复回来显示成「没改过」，与真实配置不一致。
                var failoverEnabled by remember(settings.aiFailoverEnabled) { mutableStateOf(settings.aiFailoverEnabled) }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (t.zh) "通道故障转移" else "Channel failover",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            if (t.zh) "发请求前先探测当前通道，挂了自动切到能用的那条（多通道生效，成功缓存 5 分钟）"
                            else "Probe before a request and switch to a working channel (multiple channels, 5-min cache)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = failoverEnabled,
                        onCheckedChange = {
                            failoverEnabled = it
                            settings.aiFailoverEnabled = it
                        },
                    )
                }
                Text(
                    if (t.zh) "当前：${channels.firstOrNull { it.id == activeChannel }?.name ?: "-"} · 共 ${channels.size} 条（至少保留一条）"
                    else "Current: ${channels.firstOrNull { it.id == activeChannel }?.name ?: "-"} · ${channels.size} total (at least one kept)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
        }

        GlassGroup(title = if (t.zh) "协议兼容" else "Provider") {
            // openrouter / xai 是 OpenAI 协议的预设端点（存储层面 provider 仍为 openai）
            val selectedChip = when {
                provider == "openai" && endpoint.contains("openrouter.ai") -> "openrouter"
                provider == "openai" && endpoint.contains("x.ai") -> "xai"
                else -> provider
            }
            ChipRow(
                listOf(
                    "openai" to "OpenAI/兼容",
                    "anthropic" to "Anthropic/兼容",
                    "gemini" to "Gemini",
                    "openrouter" to "OpenRouter",
                    "xai" to "Grok",
                ),
                selectedChip,
            ) { chip ->
                val targetProvider = if (chip == "openrouter" || chip == "xai") "openai" else chip
                provider = targetProvider
                settings.aiProvider = targetProvider
                // 仅当当前端点为其他服务商官方端点（或为空）时自动填预设，不覆盖自定义端点
                val preset = endpointFor(chip)
                val officials = listOf("api.openai.com", "api.anthropic.com", "generativelanguage.googleapis.com", "openrouter.ai", "api.x.ai")
                val onOtherOfficial = officials.any { endpoint.contains(it) } && !endpoint.contains(officialForPreset(preset))
                if (onOtherOfficial || endpoint.isBlank()) {
                    endpoint = preset
                    settings.aiEndpoint = endpoint
                }
            }
        }
        GlassGroup(
            title = if (t.zh) "工具调用" else "Tool calling",
            footer = if (t.zh) {
                "原生调用：走 provider 的 function calling，约束最强，但工具 schema 每轮随请求重发；" +
                    "Skills 风格：把工具写成 Markdown 文档注入系统提示词，模型用 <tool_call> 文本发起调用，" +
                    "适合不支持 function calling 的中转/小模型，工具多时也更省 token。" +
                    "模型不遵循 <tool_call> 约定时请切回原生——那条路是 API 级约束，不会写成散文。"
            } else {
                "Native: provider-level function calling (strongest constraint, full schema resent every turn). " +
                    "Skills-like: tools documented as Markdown inside the system prompt and invoked via <tool_call> blocks " +
                    "(works with gateways/models lacking function calling; cheaper for large tool sets). " +
                    "If the model ignores the <tool_call> convention, switch back to native."
            },
        ) {
            ChipRow(
                listOf(
                    "full" to if (t.zh) "原生调用" else "Native",
                    "skills_like" to if (t.zh) "Skills 风格" else "Skills-like",
                ),
                toolSchemaMode,
            ) { chip ->
                toolSchemaMode = chip
                settings.aiToolSchemaMode = chip
            }
        }
        GlassGroup(footer = if (t.zh) "OpenAI 兼容: DeepSeek / Moonshot / Kimi / GLM / Groq / OpenRouter / xAI 等；Anthropic 兼容: 多数中转站；Gemini 为 Google 原生协议。自定义 headers/body 用于服务商差异字段。" else "OpenAI-compatible: DeepSeek/Moonshot/Kimi/GLM/Groq/OpenRouter/xAI; Anthropic-compatible gateways; native Gemini. Use custom headers/body for vendor-specific fields.") {
            OutlinedTextField(
                value = endpoint,
                onValueChange = { endpoint = it; settings.aiEndpoint = it },
                label = { Text(if (t.zh) "API 端点" else "API endpoint") },
                singleLine = true,
                shape = RoundedCornerShape(AppShape.md),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; settings.aiApiKey = it },
                label = { Text("API Key") },
                singleLine = true,
                shape = RoundedCornerShape(AppShape.md),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; settings.aiModel = it },
                label = { Text(if (t.zh) "模型" else "Model") },
                singleLine = true,
                shape = RoundedCornerShape(AppShape.md),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                PrimaryActionButton(
                    if (loadingModels) (if (t.zh) "探测中…" else "Probing…") else (if (t.zh) "探测全部通道的模型" else "Probe models (all channels)"),
                    {
                        if (!loadingModels) {
                            loadingModels = true
                            val all = settings.aiChannels()
                            status = if (t.zh) "正在探测 ${all.size} 条通道…" else "Probing ${all.size} channel(s)…"
                            scope.safeLaunch {
                                val collected = LinkedHashMap<String, List<String>>()
                                val failed = ArrayList<String>()
                                for (ch in all) {
                                    val result = deepService.listModelsFor(ch)
                                    val got = result.getOrNull()
                                    if (got != null) collected[ch.id] = got
                                    else failed += "${ch.name}: ${result.exceptionOrNull()?.message ?: (if (t.zh) "失败" else "failed")}"
                                }
                                loadingModels = false
                                channelModels = channelModels + collected
                                models = collected.values.flatten().distinct().sorted()
                                status = when {
                                    collected.isEmpty() -> (if (t.zh) "探测失败：${failed.firstOrNull().orEmpty()}" else "Probe failed: ${failed.firstOrNull().orEmpty()}")
                                    failed.isEmpty() -> if (t.zh) "已获取 ${models.size} 个模型（${collected.size} 条通道）" else "Fetched ${models.size} models from ${collected.size} channel(s)"
                                    else -> (if (t.zh) "已获取 ${models.size} 个模型（${collected.size} 条通道），${failed.size} 条失败：${failed.first()}" else "Fetched ${models.size} from ${collected.size} channel(s); ${failed.size} failed: ${failed.first()}")
                                }
                            }
                        }
                    }, Modifier.fillMaxWidth(),
                )
            }
            if (status.isNotBlank()) {
                Text(status, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (models.isNotEmpty()) {
                Text(if (t.zh) "可选模型" else "Available models", modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(
                    value = modelQuery,
                    onValueChange = { modelQuery = it },
                    label = { Text(if (t.zh) "搜索模型" else "Search models") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                )
                val visibleModels = remember(models, modelQuery) {
                    models.asSequence()
                        .filter { modelQuery.isBlank() || it.contains(modelQuery, ignoreCase = true) }
                        .take(50)
                        .toList()
                }
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    visibleModels.forEachIndexed { index, candidate ->
                        Text(
                            candidate,
                            color = if (candidate == model) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (candidate == model) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    model = candidate
                                    settings.aiModel = candidate
                                }
                                .padding(vertical = 9.dp),
                        )
                        if (index < visibleModels.lastIndex) GroupDivider()
                    }
                    if (visibleModels.size == 50) {
                        Text(
                            if (t.zh) "仅显示前 50 项，请继续输入关键词缩小范围" else "Showing the first 50 results; refine your search",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
        GlassGroup(title = if (t.zh) "采样与深度" else "Sampling & depth") {
            DecimalSettingRow(
                label = "Temperature",
                value = temperature,
                suffix = "0–2",
                supporting = if (t.zh) "0.0 更稳定，数值越高输出越发散；常用范围 0.0–1.0。" else "0.0 is deterministic; higher values are more varied. Typical range: 0.0–1.0.",
                onValue = { temperature = it },
                onApply = {
                val v = it.coerceIn(0f, 2f)
                settings.aiTemperature = v
                temperature = v.toString()
            },
            )
            GroupDivider()
            NumberSettingRow(if (t.zh) "最大迭代" else "Max iterations", maxIterations, { maxIterations = it }, {
                settings.aiMaxIterations = it
                maxIterations = settings.aiMaxIterations.toString()
            }, if (t.zh) "轮" else "runs")
            GroupDivider()
            NumberSettingRow(if (t.zh) "历史压缩阈值" else "History soft limit", historySoftLimit, { historySoftLimit = it }, {
                settings.aiHistorySoftLimit = it
                historySoftLimit = settings.aiHistorySoftLimit.toString()
            }, if (t.zh) "条消息" else "msgs")
        }
        GlassGroup(
            title = if (t.zh) "自定义请求" else "Custom request",
            footer = if (t.zh) "同名字段覆盖默认请求，不同名字段增量加入。请求体会自动识别数字、布尔值、null、对象和数组。" else "Matching keys override defaults; new keys are appended. Body values detect numbers, booleans, null, objects, and arrays.",
        ) {
            RequestFieldsEditor(
                title = if (t.zh) "请求头" else "Headers",
                fields = headerFields,
                keyHint = if (t.zh) "键名" else "Key",
                valueHint = if (t.zh) "值" else "Value",
                emptyText = if (t.zh) "未添加自定义请求头" else "No custom headers",
            ) {
                headerFields = it
                settings.aiCustomHeadersJson = serializeRequestFields(it, false)
            }
            GroupDivider()
            RequestFieldsEditor(
                title = if (t.zh) "请求体字段" else "Body fields",
                fields = bodyFields,
                keyHint = if (t.zh) "键名" else "Key",
                valueHint = if (t.zh) "值" else "Value",
                emptyText = if (t.zh) "未添加自定义请求体字段" else "No custom body fields",
            ) {
                bodyFields = it
                settings.aiCustomBodyJson = serializeRequestFields(it, true)
            }
        }
        GlassGroup(title = if (t.zh) "深度逆向提示词" else "Deep analysis prompt") {
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it; settings.aiSystemPrompt = it },
                label = { Text(if (t.zh) "系统提示词" else "System prompt") },
                minLines = 8,
                shape = RoundedCornerShape(AppShape.md),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
            SecondaryActionButton(if (t.zh) "恢复默认提示词" else "Reset prompt", {
                systemPrompt = SettingsStore.DEFAULT_AI_SYSTEM_PROMPT
                settings.aiSystemPrompt = systemPrompt
            }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp))
        }
    
        GlassGroup(
            title = if (t.zh) "本地 AI 网关" else "Local AI gateway",
            footer = if (t.zh) "把这里配好的渠道暴露成 OpenAI 兼容的 /v1/chat/completions，电脑上的 ChatBox / Cherry Studio / Cline 直接当 OpenAI 用，key 不用再填一遍。只监听 127.0.0.1——要给电脑用请先 adb forward tcp:端口 tcp:端口，或开隧道。只支持 OpenAI 兼容渠道；anthropic/gemini 会明确拒绝而不是猜着转协议。"
            else "Exposes this channel as an OpenAI-compatible /v1/chat/completions so desktop clients can use it without a second copy of the key. Binds 127.0.0.1 only - use adb forward or a tunnel. OpenAI-compatible channels only.",
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = gatewayPort,
                        onValueChange = { v -> gatewayPort = v.filter { c -> c.isDigit() }.take(5) },
                        label = { Text(if (t.zh) "端口" else "Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (gatewayRunning) (if (t.zh) "运行中" else "running") else (if (t.zh) "已停止" else "stopped"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (gatewayRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = gatewayToken,
                    onValueChange = { gatewayToken = it },
                    label = { Text(if (t.zh) "访问 token（可空 = 不校验）" else "Access token (blank = none)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryActionButton(
                    if (gatewayRunning) (if (t.zh) "停止网关" else "Stop gateway") else (if (t.zh) "启动网关" else "Start gateway"),
                    {
                        if (gatewayRunning) {
                            AiGatewayServer.stop()
                            gatewayRunning = false
                            gatewayMessage = if (t.zh) "网关已停止" else "Gateway stopped"
                        } else {
                            settings.aiGatewayPort = gatewayPort.toIntOrNull() ?: 0
                            settings.aiGatewayToken = gatewayToken
                            val outcome = AiGatewayServer.start(context)
                            gatewayRunning = AiGatewayServer.isRunning()
                            gatewayMessage = if (outcome.first) {
                                if (t.zh) "已监听 127.0.0.1:${settings.aiGatewayPort}" else "Listening on 127.0.0.1:${settings.aiGatewayPort}"
                            } else {
                                outcome.second
                            }
                        }
                        gatewayStats = AiGatewayServer.snapshot()
                    },
                    Modifier.fillMaxWidth(),
                )
                if (gatewayMessage.isNotBlank()) {
                    Text(
                        gatewayMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (gatewayRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (t.zh) "请求 ${gatewayStats.optLong("requests")} · tokens ${gatewayStats.optLong("totalTokens")}（prompt ${gatewayStats.optLong("promptTokens")} / completion ${gatewayStats.optLong("completionTokens")}）"
                        else "${gatewayStats.optLong("requests")} requests · ${gatewayStats.optLong("totalTokens")} tokens",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { gatewayStats = AiGatewayServer.snapshot() }) {
                        Text(if (t.zh) "刷新" else "Refresh")
                    }
                    TextButton(onClick = {
                        AiGatewayServer.resetStats()
                        gatewayStats = AiGatewayServer.snapshot()
                    }) { Text(if (t.zh) "清零" else "Reset") }
                }
            }
        }


            }
        }
    }
}
