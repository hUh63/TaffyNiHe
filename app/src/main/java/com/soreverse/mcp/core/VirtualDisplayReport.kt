package com.soreverse.mcp.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * 脚本运行报告（Markdown）。
 *
 * 为什么要落一份 md：脚本在后台跑完时用户往往不在这个页面，甚至不在 App 里。
 * 一份能直接用编辑器打开、能贴进笔记的报告，比「一串 JSON」有用得多 ——
 * 这也是虚拟屏与编辑器/笔记层的衔接点。
 *
 * 报告放在 `filesDir/vd-jobs/runs/<runId>.md`，与 `run-<runId>.json` 同目录、同生命周期。
 */
internal object VirtualDisplayReport {

    private const val MAX_ROWS = 200

    fun markdown(run: JSONObject, lines: List<JSONObject>, channel: String = "", shotDir: String = ""): String {
        val name = run.optString("name").ifBlank { run.optString("jobId") }
        val status = run.optString("status")
        val failedAt = run.optInt("failedAt", -1)
        val total = run.optInt("total", 0)
        val index = run.optInt("index", 0)
        val elapsed = run.optLong("elapsedMs", 0)
        val sb = StringBuilder()
        sb.append("# 虚拟屏脚本报告 · ").append(name).append('\n').append('\n')
        sb.append("- 运行：`").append(run.optString("runId")).append("`\n")
        sb.append("- 开始：").append(fmt(run.optLong("startedAt", 0))).append('\n')
        sb.append("- 状态：").append(statusLabel(status, failedAt)).append('\n')
        sb.append("- 进度：").append(index).append('/').append(total).append('\n')
        sb.append("- 耗时：").append(String.format(Locale.US, "%.1fs", elapsed / 1000.0)).append('\n')
        if (channel.isNotBlank()) sb.append("- 通道：").append(channel).append('\n')
        sb.append('\n').append("## 步骤").append('\n').append('\n')
        sb.append("| # | action | 结果 | 耗时 | 说明 |\n|---|---|---|---|---|\n")
        var i = 0
        for (e in lines) {
            if (i >= MAX_ROWS) break
            // action 来自脚本原文（jobsave 不校验取值）：竖线/换行同样会把整张表挤错列
            val action = e.optString("action").replace("|", "\\|").replace('\r', ' ').replace('\n', ' ')
            if (action == "run" || action == "stop-request") continue
            val ok = e.optBoolean("ok", true)
            // 错误文案常带换行：不压成空格会把 markdown 表格行截断、后面整张表错列
            val msg = e.optString("msg").replace("|", "\\|").replace('\r', ' ').replace('\n', ' ')
            sb.append("| ").append(e.optInt("i", 0) + 1).append(" | ")
                .append(action).append(" | ")
                .append(if (ok) "ok" else "**失败**").append(" | ")
                .append(e.optLong("ms", 0)).append("ms | ")
                .append(msg.take(120)).append(" |\n")
            i++
        }
        val shots = shotNames(lines)
        if (shots.isNotEmpty()) {
            sb.append('\n').append("## 截图").append('\n').append('\n')
            for (s in shots) sb.append("- ").append(s).append('\n')
        }
        sb.append('\n').append("---").append('\n').append('\n')
        // 截图目录按实际落盘位置写：配了工作区时是 <工作区>/taffy-out/vdisplay，
        // 写死 files/vdisplay/ 会让人按错误路径去文件工具里找（找不到就误以为没截图）
        val dirLabel = shotDir.ifBlank { "files/vdisplay/" }
        sb.append("由塔菲逆核虚拟屏生成。截图保存在 `").append(dirLabel).append("`，可用文件工具读取。\n")
        return sb.toString()
    }

    /**
     * 从运行日志里抽出截图文件名（去重、保持出现顺序）。
     * 步骤成功摘要是 `shot cap-xxx.png ...`，失败现场补图也走同一格式。
     */
    fun shotNames(lines: List<JSONObject>): List<String> {
        val out = ArrayList<String>()
        for (e in lines) {
            val m = e.optString("msg")
            val at = m.indexOf("shot ")
            if (at < 0) continue
            val name = m.substring(at + 5).substringBefore(' ').trim()
            if (name.startsWith("cap-") && name !in out) out.add(name)
        }
        return out
    }

    /** 从报告 markdown 的「## 截图」段解析截图文件名（jobreport 回传可预览的本地路径用）。 */
    fun shotsInMarkdown(md: String): List<String> {
        val out = ArrayList<String>()
        var inSec = false
        for (raw in md.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("## ")) {
                inSec = l == "## 截图"
                continue
            }
            if (!inSec) continue
            if (!l.startsWith("- ")) continue
            val n = l.substring(2).trim()
            if (n.isEmpty()) continue
            if (n.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' } && n !in out) out.add(n)
        }
        return out
    }

    fun write(ctx: Context, runId: String, md: String): File? = runCatching {
        val dir = File(ctx.filesDir, "vd-jobs/runs").apply { mkdirs() }
        val f = File(dir, "run-$runId.md")
        AtomicWrite.text(f, md)
        f
    }.getOrNull()

    /** 脚本变量 `{{date}}` 用（本地时区）。 */
    fun nowText(): String = runCatching {
        TimeFmt.formatNow("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    }.getOrDefault(System.currentTimeMillis().toString())

    /**
     * 某脚本最近一次运行的 runId。
     *
     * 读的是每个 run 旁边的 `.meta.json`（几百字节），而不是完整 run 记录 ——
     * 完整记录含全部 steps，30 份加起来上兆，为了取一个 id 全解析一遍不值得。
     */
    fun latestRunId(ctx: Context, jobId: String): String? {
        if (jobId.isBlank()) return null
        val dir = File(ctx.filesDir, "vd-jobs/runs")
        val fs = dir.listFiles { f -> f.isFile && f.name.startsWith("run-") && f.name.endsWith(".meta.json") }
            ?: return null
        var bestAt = 0L
        var bestId: String? = null
        for (f in fs) {
            val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: continue
            if (o.optString("jobId") != jobId) continue
            val at = o.optLong("endedAt", 0L).takeIf { it > 0 } ?: o.optLong("startedAt", 0L)
            if (at >= bestAt) {
                bestAt = at
                bestId = o.optString("runId")
            }
        }
        return bestId
    }

    /**
     * 磁盘上最近一次运行的 runId（按报告 .md 的修改时间）。
     * 进程重启后内存里的 run 记录已空，jobreport 不传 runId 时用它兜底。
     */
    fun latestRunIdAny(ctx: Context): String? {
        val dir = File(ctx.filesDir, "vd-jobs/runs")
        val fs = dir.listFiles { f -> f.isFile && f.name.startsWith("run-") && f.name.endsWith(".md") }
            ?: return null
        val f = fs.maxByOrNull { it.lastModified() } ?: return null
        return f.name.removePrefix("run-").removeSuffix(".md").ifBlank { null }
    }

    /** 运行元信息（供 [latestRunId] 与列表使用）。 */
    fun writeMeta(ctx: Context, run: JSONObject) {
        runCatching {
            val dir = File(ctx.filesDir, "vd-jobs/runs").apply { mkdirs() }
            AtomicWrite.text(
                File(dir, "run-${run.optString("runId")}.meta.json"),
                JSONObject()
                    .put("runId", run.optString("runId"))
                    .put("jobId", run.optString("jobId"))
                    .put("name", run.optString("name"))
                    .put("status", run.optString("status"))
                    .put("startedAt", run.optLong("startedAt"))
                    .put("endedAt", run.optLong("endedAt"))
                    .put("total", run.optInt("total"))
                    // 进度/周期字段：进程被杀后 jobstatus(runId) 只读 meta，缺了这些字段
                    // 周期运行在页面上会被显示成「单次运行、进度 0/N」
                    .put("index", run.optInt("index"))
                    .put("round", run.optInt("round", 1))
                    .put("rounds", run.optInt("rounds", 1))
                    .put("intervalSec", run.optInt("intervalSec", 0))
                    .put("failedAt", run.optInt("failedAt", -1))
                    .toString(),
            )
        }
    }

    fun read(ctx: Context, runId: String): String? {
        if (runId.isBlank() || runId.any { !(it.isLetterOrDigit() || it == '-') }) return null
        val f = File(ctx.filesDir, "vd-jobs/runs/run-$runId.md")
        return if (f.isFile) runCatching { f.readText() }.getOrNull() else null
    }

    private fun statusLabel(status: String, failedAt: Int): String = when (status) {
        "done" -> "完成"
        "failed" -> if (failedAt >= 0) "失败（第 ${failedAt + 1} 步）" else "失败"
        "stopped" -> "已停止"
        else -> status
    }

    private fun fmt(ms: Long): String {
        if (ms <= 0L) return "-"
        return runCatching {
            TimeFmt.format("yyyy-MM-dd HH:mm:ss", ms, Locale.getDefault())
        }.getOrDefault(ms.toString())
    }
}
