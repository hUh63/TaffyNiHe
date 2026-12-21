package com.soreverse.mcp.core

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.obj(name: String): JSONObject = optJSONObject(name) ?: JSONObject()
// 注意：JSONObject.optString(name, default) 对「键存在且值为 JSON null」返回字面量 "null"
// （org.json 会把 JSONObject.NULL 转成字符串 "null"），调用方拿 "null" 去当路径/包名就会错。
// 显式 JSON null / 缺键一律走 default。
fun JSONObject.str(name: String, default: String = ""): String =
    if (!has(name) || isNull(name)) default else optString(name, default)
fun JSONObject.intValue(name: String, default: Int = 0): Int = if (has(name)) optInt(name, default) else default
fun JSONObject.doubleValue(name: String, default: Double = 0.0): Double = if (has(name)) optDouble(name, default) else default
fun JSONObject.bool(name: String, default: Boolean = false): Boolean = if (has(name)) optBoolean(name, default) else default

fun Iterable<Any?>.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(it) }
    return arr
}

fun ok(payload: JSONObject = JSONObject()): JSONObject {
    payload.put("ok", true)
    if (!payload.has("nextActions")) payload.put("nextActions", JSONArray())
    return payload
}

fun err(code: String, message: String, argument: String? = null, badValue: Any? = null, vararg extra: Pair<String, Any?>): JSONObject {
    val error = JSONObject()
        .put("code", code)
        .put("message", message)
        .put("severity", "error")
        .put("recoverable", true)
        .put("retrySameArguments", false)
        .put("diagnostics", JSONObject())
    if (argument != null) error.put("argument", argument)
    if (badValue != null) error.put("badValue", badValue)
    val diag = error.getJSONObject("diagnostics")
    extra.forEach { (k, v) -> if (v != null) diag.put(k, v) }
    return JSONObject().put("ok", false).put("error", error).put("nextActions", JSONArray())
}
