package com.soreverse.mcp.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * 虚拟屏脚本的「可编程」部分：变量、循环展开、断言。
 *
 * 之所以把这三件事放在 core 且做成纯函数，是因为它们**不该依赖特权通道**，
 * 也应该能被单元测试直接覆盖 —— 脚本跑错一次要等一整轮设备操作才能发现，
 * 而变量替换/循环展开错一步就是「跑错应用」。
 */
internal object VirtualDisplayScript {

    /** 断言最多读这么多字节（日志类文件常常几十 MB，读全文没有意义）。 */
    private const val ASSERT_MAX_READ = 512 * 1024

    /**
     * 展开 `repeat`：`{"action":"repeat","count":3,"steps":[...]}`。
     *
     * 展开在**执行前**一次做完（而不是运行时递归），好处是步骤数与耗时上限都能在
     * 开始前确定，也不会出现「脚本自己把自己跑爆」。最多两层嵌套、最多 [maxSteps] 步。
     */
    fun expand(steps: JSONArray, maxSteps: Int = 200): JSONArray {
        val out = JSONArray()

        fun append(src: JSONObject, depth: Int) {
            if (out.length() >= maxSteps) return
            val action = src.optString("action")
            if (action == "repeat" && depth < 2) {
                val n = src.optInt("count", 1).coerceIn(1, 50)
                val inner = src.optJSONArray("steps") ?: return
                repeat(n) {
                    for (j in 0 until inner.length()) {
                        val it = inner.optJSONObject(j) ?: continue
                        append(JSONObject(it.toString()), depth + 1)
                        if (out.length() >= maxSteps) return
                    }
                }
                return
            }
            out.put(JSONObject(src.toString()))
        }

        for (i in 0 until steps.length()) {
            append(steps.optJSONObject(i) ?: continue, 0)
            if (out.length() >= maxSteps) break
        }
        return out
    }

    /** `{{name}}` 替换（未定义的占位符原样保留，便于在日志里一眼看出漏了哪个）。 */
    fun interpolate(raw: String, vars: Map<String, String>): String {
        if (!raw.contains("{{")) return raw
        var out = raw
        for ((k, v) in vars) out = out.replace("{{$k}}", v)
        return out
    }

    /** 深拷贝一份步骤并把所有字符串值做占位符替换（嵌套的 args 对象也替换）。 */
    fun substitute(src: JSONObject, vars: Map<String, String>): JSONObject {
        val out = JSONObject()
        for (k in src.keys()) out.put(k, repl(src.opt(k), vars))
        return out
    }

    private fun repl(v: Any?, vars: Map<String, String>): Any? = when (v) {
        is String -> interpolate(v, vars)
        is JSONObject -> substitute(v, vars)
        is JSONArray -> JSONArray().also { a ->
            for (i in 0 until v.length()) a.put(repl(v.opt(i), vars))
        }
        else -> v
    }

    /**
     * 执行一条 `assert` 步骤。
     *
     * 支持的判据都很「硬」（不做模糊匹配）：
     *  - `file`：存在且非空；
     *  - `size`：字节数 ≥ `minBytes`；
     *  - `text`：文件前 512KB 含 `contains`。
     */
    fun evalAssert(step: JSONObject): Pair<Boolean, String> {
        val type = step.optString("type", "file").ifBlank { "file" }
        val path = step.optString("path")
        if (path.isBlank()) return false to "assert 需要 path"
        val f = File(path)
        return when (type) {
            "file" -> if (f.isFile && f.length() > 0) {
                true to "存在 ${f.length()}B"
            } else {
                false to "文件不存在或为空：$path"
            }
            "size" -> {
                val min = step.optLong("minBytes", 1L).coerceAtLeast(1L)
                val len = if (f.isFile) f.length() else 0L
                if (f.isFile && len >= min) true to "${len}B ≥ ${min}B" else false to "${len}B < ${min}B"
            }
            "text" -> {
                val needle = step.optString("contains")
                if (needle.isEmpty()) return false to "text 断言需要 contains"
                if (!f.isFile) return false to "文件不存在：$path"
                val txt = runCatching {
                    f.inputStream().use { it.readCapped(ASSERT_MAX_READ).toString(Charsets.UTF_8) }
                }.getOrNull() ?: return false to "读取失败：$path"
                if (txt.contains(needle)) true to "命中「${needle.take(40)}」" else false to "未命中「${needle.take(40)}」"
            }
            else -> false to "未知断言类型：$type（file|size|text）"
        }
    }

    /** 有界读：`InputStream.readNBytes` 要 API 33，这里自己来。 */
    private fun InputStream.readCapped(limit: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(limit, 64 * 1024))
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
