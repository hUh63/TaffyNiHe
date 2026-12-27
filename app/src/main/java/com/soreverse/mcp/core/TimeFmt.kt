package com.soreverse.mcp.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 线程安全的日期格式化（缓存 `DateTimeFormatter`）。
 *
 * 背景：项目里十几处 `SimpleDateFormat("…", Locale.X).format(Date(ms))` 每次调用都 new 一个
 * `SimpleDateFormat` + `Calendar`（Compose 重组 / 列表逐行渲染时会反复分配）；
 * `SimpleDateFormat` 又不是线程安全的，不能简单做成全局单例。
 * `java.time.DateTimeFormatter` 不可变 + 线程安全，按 `pattern|locale` 缓存后零分配复用。
 *
 * minSdk 29 ⇒ `java.time` 原生可用，不需要 desugaring。
 * 注意：不带时间戳的 pattern（`yyyyMMdd_HHmmss` 等）与 `SimpleDateFormat` 输出一致；
 * 用 `Instant.ofEpochMilli(ms)` + `ZoneId.systemDefault()`，等价于 `Date(ms)` 的本地时区格式化。
 */
internal object TimeFmt {

    private val cache = ConcurrentHashMap<String, DateTimeFormatter>()

    private fun formatter(pattern: String, locale: Locale): DateTimeFormatter {
        val key = pattern + "|" + locale.toLanguageTag()
        cache[key]?.let { return it }
        val f = DateTimeFormatter.ofPattern(pattern, locale).withZone(ZoneId.systemDefault())
        cache.putIfAbsent(key, f)
        return f
    }

    /** 格式化时间戳（毫秒）。pattern 非法时返回空串（与旧 `runCatching{}.getOrDefault("")` 同口径）。 */
    fun format(pattern: String, ms: Long, locale: Locale = Locale.getDefault()): String =
        runCatching { formatter(pattern, locale).format(Instant.ofEpochMilli(ms)) }.getOrDefault("")

    /** 格式化「现在」。默认 Locale.US（与旧代码里的 Locale.US 时间戳命名一致）。 */
    fun formatNow(pattern: String, locale: Locale = Locale.US): String =
        format(pattern, System.currentTimeMillis(), locale)
}
