package com.soreverse.mcp.core

import android.content.Context
import android.content.SharedPreferences

/**
 * AI 通道故障转移：配了多条通道时，请求前先确认「现在能用哪一条」。
 *
 * 为什么放在请求前探测，而不是「失败后再换通道重试」：AI 请求是长连接流式（一轮可能跑几分钟、
 * 中间反复执行工具）。失败重放会重复副作用（工具已经跑过了），入口处选一条通的通道便宜得多。
 *
 * 探测本身有代价（一次 max_tokens=1 的对话请求），所以：
 *  - 只有一条通道时直接跳过（没有可切换的目标，探测纯属多一次网络请求）；
 *  - 成功过的通道缓存 5 分钟；
 *  - 全挂时最多探 [MAX_PROBES] 条，避免把用户卡在启动上。
 */
internal object AiFailover {

    /** 成功通道缓存：这段时间内不再重复探测。 */
    private const val OK_TTL_MS = 5 * 60_000L

    /** 一次最多探几条（按激活通道优先排序）。 */
    private const val MAX_PROBES = 3

    /** 探测用短超时：正常通道几百毫秒就回，挂掉的通道不该按对话超时去等。 */
    private const val PROBE_CONNECT_TIMEOUT_MS = 5_000
    private const val PROBE_READ_TIMEOUT_MS = 8_000

    @Volatile
    private var lastOkChannelId: String = ""

    @Volatile
    private var lastOkAtMs: Long = 0L

    /** 值得换通道的失败：网络不通 / 鉴权 / 配额 / 模型或端点不存在 / 上游 5xx。 */
    fun isRetryable(result: AiProbe.Result): Boolean =
        !result.ok && (
            result.httpCode == 0 ||
                result.httpCode == 401 || result.httpCode == 403 ||
                result.httpCode == 404 || result.httpCode == 408 ||
                result.httpCode == 429 || result.httpCode >= 500
            )

    /**
     * 选一条当前能用的通道（激活通道优先，其次按列表顺序）。
     *
     * 找到可用的会把它设为激活通道（用户下次打开设置也能看到切到了哪条）。
     * 全部不可用时返回 null，调用方沿用当前配置 —— 行为与没开故障转移完全一致。
     */
    suspend fun resolveUsableChannel(
        context: Context,
        prefs: SharedPreferences,
        force: Boolean = false,
    ): AiChannel? {
        val channels = AiChannelStore.channels(context, prefs)
        if (channels.isEmpty()) return null
        // 单通道没有可切换的目标：探测只会白白多一次网络请求（AI 请求入口每 5 分钟最多一次），
        // 探出问题也无人可换。直接返回它，故障转移在单通道下退化为「不介入」。
        if (channels.size == 1) return channels.first()

        val now = System.currentTimeMillis()
        if (!force) {
            channels.firstOrNull { it.id == lastOkChannelId }?.let { cached ->
                if (now - lastOkAtMs < OK_TTL_MS) return cached
            }
        }

        val activeId = AiChannelStore.activeId(context, prefs)
        val ordered = channels.sortedByDescending { it.id == activeId }.take(MAX_PROBES)
        for (channel in ordered) {
            val key = AiChannelStore.apiKey(context, channel.id)
            val result = AiProbe.probe(channel, key, PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS)
            if (result.ok) {
                if (channel.id != activeId) {
                    // setActive 会 invalidate 成功缓存，所以顺序必须是「先切通道、再写缓存」
                    AiChannelStore.setActive(context, prefs, channel.id)
                    AppLog.i("AI 通道自动切换: ${channel.name}（${result.latencyMs}ms）")
                }
                lastOkChannelId = channel.id
                lastOkAtMs = System.currentTimeMillis()
                return channel
            }
            // 配置类错误（端点为空 / key 没填）同样继续看下一条：多通道下常常是某条没配全
        }
        return null
    }

    /** 通道配置变更（保存 / 手动切换 / 删除）后清缓存。 */
    fun invalidate() {
        lastOkChannelId = ""
        lastOkAtMs = 0L
    }
}
