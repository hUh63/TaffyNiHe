package com.soreverse.mcp.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * 虚拟屏后台自动化的内置脚本模板。
 *
 * 模板里的 `{{pkg}}` 是占位符，由调用方（UI 或模型）替换成真实包名 —— 这样模板本身
 * 可以静态内置，不需要为每个 App 各存一份。
 *
 * 三个模板覆盖三种典型场景：看它长什么样（probe）、把它跑起来收日志抓包（triage）、
 * 验证冷启动链路（cold-start）。它们同时也是脚本语法的示例。
 */
internal object VirtualDisplayTemplates {

    private val PROBE = JSONArray().apply {
        put(JSONObject().put("action", "start"))
        put(JSONObject().put("action", "launch").put("pkg", "{{pkg}}"))
        put(JSONObject().put("action", "until").put("until", "activity").put("pkg", "{{pkg}}").put("timeoutSec", 20))
        put(JSONObject().put("action", "until").put("until", "stable").put("pkg", "{{pkg}}"))
        put(JSONObject().put("action", "shot").put("pkg", "{{pkg}}").put("force", true))
        put(JSONObject().put("action", "log").put("lines", 40))
    }

    private val TRIAGE = JSONArray().apply {
        put(JSONObject().put("action", "tool").put("name", "taffy_capture").put("args", JSONObject().put("action", "sniff_start")))
        put(JSONObject().put("action", "start"))
        put(JSONObject().put("action", "launch").put("pkg", "{{pkg}}"))
        put(JSONObject().put("action", "until").put("until", "activity").put("pkg", "{{pkg}}").put("timeoutSec", 20))
        put(JSONObject().put("action", "until").put("until", "stable").put("pkg", "{{pkg}}"))
        put(JSONObject().put("action", "shot").put("pkg", "{{pkg}}").put("force", true))
        put(JSONObject().put("action", "log").put("lines", 60))
        put(JSONObject().put("action", "tool").put("name", "taffy_logcat_crash").put("args", JSONObject().put("lines", 60)))
        put(JSONObject().put("action", "tool").put("name", "taffy_capture").put("args", JSONObject().put("action", "sniff_stop")))
        put(JSONObject().put("action", "tool").put("name", "taffy_capture").put("args", JSONObject().put("action", "sniff_pull")))
    }

    private val COLD_START = JSONArray().apply {
        put(JSONObject().put("action", "stop"))
        put(JSONObject().put("action", "start"))
        put(JSONObject().put("action", "launch").put("pkg", "{{pkg}}"))
        put(JSONObject().put("action", "until").put("until", "activity").put("pkg", "{{pkg}}").put("timeoutSec", 25))
        put(JSONObject().put("action", "shot").put("pkg", "{{pkg}}").put("force", true))
    }

    fun list(): JSONArray = JSONArray().apply {
        put(
            JSONObject()
                .put("id", "probe")
                .put("name", "App 快检")
                .put("en", "Probe app")
                .put("desc", "起屏 → 启动 → 等它真的起来 → 截一张 → 取启动日志")
                .put("pkgRequired", true)
                .put("steps", PROBE),
        )
        put(
            JSONObject()
                .put("id", "triage")
                .put("name", "运行体检（截图+日志+抓包）")
                .put("en", "Runtime triage")
                .put("desc", "开抓包 → 启动 → 等稳定 → 截图 → 系统日志 → 崩溃日志 → 收包")
                .put("pkgRequired", true)
                .put("steps", TRIAGE),
        )
        put(
            JSONObject()
                .put("id", "cold-start")
                .put("name", "冷启动验证")
                .put("en", "Cold start")
                .put("desc", "停屏 → 重新起屏 → 启动 → 等到前台 → 截图（验证冷链路是否可用）")
                .put("pkgRequired", true)
                .put("steps", COLD_START),
        )
    }

    /** 把模板占位符替换成真实包名（其余内容原样）。 */
    fun materialize(templateId: String, pkg: String): JSONArray? {
        val id = templateId.trim()
        val src = when (id) {
            "probe" -> PROBE
            "triage" -> TRIAGE
            "cold-start" -> COLD_START
            else -> return null
        }
        // 结构化替换：旧实现在 JSON 文本上 replace("{{pkg}}", pkg)，包名里带引号/反斜杠会把 JSON
        // 弄坏（materialize 返回 null → 调用方误报 TEMPLATE_NOT_FOUND）。substitute 逐层替换字符串值。
        val vars = mapOf("pkg" to pkg)
        val out = JSONArray()
        for (i in 0 until src.length()) {
            val o = src.optJSONObject(i) ?: continue
            out.put(VirtualDisplayScript.substitute(o, vars))
        }
        return out
    }
}
