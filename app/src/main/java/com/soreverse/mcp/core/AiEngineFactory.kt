package com.soreverse.mcp.core

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import org.json.JSONObject

/**
 * 按当前设置构造 [RikkaAgentEngine]（含多通道故障转移探测）。
 *
 * 为什么放在 core 而不是 `mcp.agent`：AI 深度分析（core→core 直接用）、多智能体编排
 * （mcp.agent）、通用 AI 对话页（UI 层）三条链路都要构造它。UI 直接 import mcp.agent
 * 会形成 `com.soreverse.mcp -> mcp.agent -> core -> com.soreverse.mcp` 的包依赖环，
 * 架构门禁直接判 ERROR；把工厂沉到 core 后三条链路都只是「向下依赖」。
 */
internal object AiEngineFactory {

    fun client(): OkHttpClient = OkHttpClient.Builder().withCompromisedCaBlocklist()
        .connectTimeout(20, TimeUnit.SECONDS)
        // 流式接口：长报告可能持续输出几分钟，读超时要长；单次停顿由 SSE 心跳兜底
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * 构造前先确认「现在能用哪条 AI 通道」（多通道故障转移）；探测失败不阻塞，
     * 沿用当前激活通道 —— 与没开故障转移时完全一致。
     */
    suspend fun create(settings: SettingsStore): RikkaAgentEngine {
        settings.ensureUsableAiChannel()
        return RikkaAgentEngine(
            client = client(),
            provider = settings.aiProvider,
            endpoint = settings.aiEndpoint,
            apiKey = settings.aiApiKey,
            model = settings.aiModel,
            temperature = settings.aiTemperature,
            customHeaders = stringMap(settings.aiCustomHeadersJson),
            customBody = additionalBody(settings),
            // 单点透传：AI 深度分析、子代理、通用对话三条链路同时生效
            toolSchemaMode = settings.aiToolSchemaMode,
        )
    }

    private fun stringMap(raw: String): Map<String, String> {
        val obj = runCatching { JSONObject(raw.ifBlank { "{}" }) }.getOrNull() ?: return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isNotBlank()) put(key, obj.optString(key))
            }
        }
    }

    private fun additionalBody(settings: SettingsStore): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        val body = runCatching { JSONObject(settings.aiCustomBodyJson.ifBlank { "{}" }) }.getOrNull()
            ?: return out
        val keys = body.keys()
        while (keys.hasNext()) {
            val key = keys.next().trim()
            if (key.isBlank()) continue
            val value = body.opt(key)
            out[key] = runCatching {
                Json.parseToJsonElement(
                    when (value) {
                        null, JSONObject.NULL -> "null"
                        is String -> JSONObject.quote(value)
                        else -> value.toString()
                    },
                )
            }.getOrElse { JsonPrimitive(value?.toString().orEmpty()) }
        }
        return out
    }
}
