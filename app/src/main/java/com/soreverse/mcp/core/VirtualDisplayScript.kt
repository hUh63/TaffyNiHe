package com.soreverse.mcp.core

import android.graphics.BitmapFactory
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
    fun expand(steps: JSONArray, maxSteps: Int = 200): JSONArray = expandChecked(steps, maxSteps).first

    /**
     * 与 [expand] 相同，但第二项告诉调用方「是否因为超过 [maxSteps] 而有步骤被丢掉」。
     *
     * 旧实现超限时静默截断：脚本少跑一半却显示 done，用户只能靠肉眼对比日志才发现。
     * 调用方应据第二项直接报错，而不是拿截断的脚本去跑。
     */
    fun expandChecked(steps: JSONArray, maxSteps: Int = 200): Pair<JSONArray, Boolean> {
        val out = JSONArray()
        var overflow = false

        // 返回 false = 已经因上限提前停止（overflow 已置真，后续步骤不会再被放进去）
        fun emit(src: JSONObject, depth: Int): Boolean {
            if (out.length() >= maxSteps) {
                overflow = true
                return false
            }
            val action = src.optString("action")
            if (action == "repeat") {
                if (depth >= 2) {
                    // 第 3 层 repeat 若原样留在步骤里，运行期会落到 UNKNOWN_ACTION（跑到一半才失败）；
                    // 与「超上限截断」同属静默半跑，这里直接按展开失败上报（overflow=true）。
                    overflow = true
                    return false
                }
                // count=0 = 展开为空（不做 0→1 的静默改写）；上限仍 50。
                // 越界（负数 / >50）不能 coerceIn 静默改值：-3 会整段循环无声消失、10000 只跑 50 份
                // 都仍报 done —— 与「超 maxSteps 静默截断」同类，统一走 overflow 出口。
                val n = src.optInt("count", 1)
                if (n < 0 || n > 50) {
                    overflow = true
                    return false
                }
                val inner = src.optJSONArray("steps")
                if (inner == null) {
                    // 缺 steps 的 repeat 原来 return true 什么都不 emit → 整段循环无声消失
                    overflow = true
                    return false
                }
                for (r in 0 until n) {
                    for (j in 0 until inner.length()) {
                        val it = inner.optJSONObject(j) ?: continue
                        if (!emit(JSONObject(it.toString()), depth + 1)) return false
                    }
                }
                return true
            }
            out.put(JSONObject(src.toString()))
            return true
        }

        for (i in 0 until steps.length()) {
            val src = steps.optJSONObject(i) ?: continue
            if (!emit(src, 0)) break
        }
        return out to overflow
    }

    /** `{{name}}` 替换（未定义的占位符原样保留，便于在日志里一眼看出漏了哪个）。 */
    fun interpolate(raw: String, vars: Map<String, String>): String {
        RustCore.interpolate(raw, vars)?.let { return it }
        if (!raw.contains("{{") || vars.isEmpty()) return raw
        // 单遍扫描（与 Rust 版同语义）：替换结果不再参与后续匹配。旧实现按 key 顺序逐个
        // replace，变量值里含 {{x}}（如 {{last}} 带上一步的 UI 文案）会被再展开一次，
        // 结果依赖 map 迭代顺序。未定义的占位符原样保留。
        val sb = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            val open = raw.indexOf("{{", i)
            if (open < 0) {
                sb.append(raw, i, raw.length)
                break
            }
            val close = raw.indexOf("}}", open + 2)
            if (close < 0) {
                sb.append(raw, i, raw.length)
                break
            }
            sb.append(raw, i, open)
            val key = raw.substring(open + 2, close)
            val v = if (key.isNotEmpty()) vars[key] else null
            if (v != null) sb.append(v) else sb.append(raw, open, close + 2)
            i = close + 2
        }
        return sb.toString()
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
     *  - `text`：文件前 512KB 含 `contains`；
     *  - `pixel`：截图上 `(x,y)` 的颜色接近 `color`（容差 `tolerance`，默认 24）；
     *  - `notBlack`：截图不是「几乎全黑」（视频/DRM 黑屏、白屏未加载时会失败）；
     *  - `luma`：亮度均值 ≥ `minLuma`（默认 10）。
     */
    fun evalAssert(step: JSONObject, baseDir: File? = null): Pair<Boolean, String> {
        val type = step.optString("type", "file").ifBlank { "file" }.lowercase()
        val rawPath = step.optString("path")
        if (rawPath.isBlank()) return false to "assert 需要 path"
        // 相对路径按 baseDir 解析：`path={{lastShot}}` 里只有文件名，直接 new File 会落到 App cwd（`/`）
        val path = if (rawPath.startsWith("/") || baseDir == null) rawPath else File(baseDir, rawPath).absolutePath
        val f = File(path)
        return when (type) {
            "file" -> if (f.isFile && f.length() > 0) {
                true to "存在 ${f.length()}B"
            } else {
                false to "文件不存在或为空：$path"
            }
            "size" -> {
                val min = step.optLong("minBytes", 1L).coerceAtLeast(1L)
                if (!f.isFile) return false to "文件不存在：$path"
                val len = f.length()
                if (len >= min) true to "${len}B ≥ ${min}B" else false to "${len}B < ${min}B"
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
            "pixel" -> {
                val x = step.optInt("x", -1)
                val y = step.optInt("y", -1)
                if (x < 0 || y < 0) return false to "pixel 断言需要 x / y"
                // 只解这一个像素：整张 1080x2400 解成 ARGB 要 10MB，区域解码只要几十字节
                val actual = decodePixel(path, x, y) ?: return false to "坐标越界或图片无法解码：$path"
                val expect = ScreenLuma.parseHexColor(step.optString("color"))
                    ?: return false to "color 需要 RRGGBB"
                val tol = step.optInt("tolerance", 24)
                if (ScreenLuma.colorMatches(actual, expect, tol)) {
                    true to "#%06X ≈ #%06X".format(actual and 0xFFFFFF, expect and 0xFFFFFF)
                } else {
                    false to "颜色不符：#%06X vs #%06X（容差 $tol）".format(actual and 0xFFFFFF, expect and 0xFFFFFF)
                }
            }
            "notblack" -> {
                // 亮度统计只需要 32×32 网格样本：按 160 宽采样解码（内存/解码时间降一个量级）
                val bmp = decode(path, 160) ?: return false to "图片无法解码：$path"
                try {
                    val st = ScreenLuma.stats(bmp)
                    if (st.mean < 10.0 && st.variance < 40.0) {
                        false to "画面几乎全黑（均值 %.1f，方差 %.1f）".format(st.mean, st.variance)
                    } else {
                        true to "非全黑（均值 %.1f）".format(st.mean)
                    }
                } finally {
                    bmp.recycle()
                }
            }
            "luma" -> {
                val bmp = decode(path, 160) ?: return false to "图片无法解码：$path"
                try {
                    val mean = ScreenLuma.stats(bmp).mean
                    val min = step.optDouble("minLuma", 10.0)
                    if (mean >= min) true to "均值 %.1f ≥ %.1f".format(mean, min)
                    else false to "均值 %.1f < %.1f（画面太暗）".format(mean, min)
                } finally {
                    bmp.recycle()
                }
            }
            else -> false to "未知断言类型：$type（file|size|text|pixel|notBlack|luma）"
        }
    }

    /**
     * 在最近的日志行里找命中关键字的**最后一条**（事件触发用）。
     * 空关键字或没命中返回 null —— 调用方不会把「没命中」当成命中。
     */
    fun pickHit(lines: List<String>, keyword: String): String? {
        RustCore.pickHitIndex(lines, keyword)?.let { return if (it >= 0) lines[it] else null }
        val k = keyword.trim()
        if (k.isEmpty()) return null
        for (i in lines.indices.reversed()) {
            val l = lines[i]
            if (l.contains(k, ignoreCase = true)) return l
        }
        return null
    }

    /** 周期脚本「这一轮跑完之后做什么」。 */
    enum class RoundPlan { DONE, FAIL, NEXT, NEXT_AFTER_FAIL }

    /**
     * 周期运行的一轮结束后的走向：
     *  - 成功且已是最后一轮 → DONE；
     *  - 失败且（已是最后一轮 或 不允许失败续跑）→ FAIL；
     *  - 成功且还有下一轮 → NEXT；
     *  - 失败但 keepGoing 且还有下一轮 → NEXT_AFTER_FAIL。
     */
    fun nextRound(roundOk: Boolean, round: Int, maxRounds: Int, keepGoing: Boolean): RoundPlan {
        RustCore.nextRound(roundOk, round, maxRounds, keepGoing)?.let { return it }
        val last = round >= maxRounds
        return when {
            roundOk && last -> RoundPlan.DONE
            roundOk -> RoundPlan.NEXT
            last || !keepGoing -> RoundPlan.FAIL
            else -> RoundPlan.NEXT_AFTER_FAIL
        }
    }

    /**
     * `expect` 的判定：
     *  - `ok` / `fail` 看上一步本身成败；
     *  - `found` / `notfound` 看上一步返回的 `found` 布尔（waittext / waitgone / ui 这类
     *    「等到了没有」的步骤超时也是 ok=true，必须能单独断言）。
     */
    fun expectPass(want: String, lastOk: Boolean, lastFound: Boolean): Boolean = when (want.trim().lowercase()) {
        "ok", "success" -> lastOk
        "fail", "failed" -> !lastOk
        "found" -> lastOk && lastFound
        "notfound", "not_found" -> lastOk && !lastFound
        else -> lastOk
    }

    /**
     * 只解 (x,y) 这一个像素（BitmapRegionDecoder，几十字节）；区域解码不可用/越界时回落整图解码。
     * 原来 pixel 断言直接解整张图：1080x2400 的 ARGB 是 10MB，一条断言就吃掉一屏内存。
     */
    private fun decodePixel(path: String, x: Int, y: Int): Int? {
        if (!File(path).isFile) return null
        val byRegion = runCatching {
            val d = android.graphics.BitmapRegionDecoder.newInstance(path, false)
            try {
                val one = d.decodeRegion(android.graphics.Rect(x, y, x + 1, y + 1), null)
                if (one == null) {
                    null
                } else {
                    try {
                        ScreenLuma.pixelAt(one, 0, 0)
                    } finally {
                        one.recycle()
                    }
                }
            } finally {
                runCatching { d.recycle() }
            }
        }.getOrNull()
        if (byRegion != null) return byRegion
        val bmp = decode(path) ?: return null
        return try {
            ScreenLuma.pixelAt(bmp, x, y)
        } finally {
            bmp.recycle()
        }
    }

    /** 解码图片；[maxWidth] > 0 时按 2 的幂采样到接近该宽度（亮度统计用，省内存/解码时间）。 */
    private fun decode(path: String, maxWidth: Int = 0): android.graphics.Bitmap? = runCatching {
        val f = File(path)
        if (!f.isFile) {
            null
        } else if (maxWidth <= 0) {
            BitmapFactory.decodeFile(path)
        } else {
            val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bo)
            val w = bo.outWidth
            if (w <= 0) {
                null
            } else {
                var sample = 1
                while (w / (sample * 2) >= maxWidth) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    }.getOrNull()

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
