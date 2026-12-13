package com.soreverse.mcp.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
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

    fun markdown(run: JSONObject, lines: List<JSONObject>, channel: String = ""): String {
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
        val shots = ArrayList<String>()
        var i = 0
        for (e in lines) {
            if (i >= MAX_ROWS) break
            val action = e.optString("action")
            if (action == "run" || action == "stop-request") continue
            val ok = e.optBoolean("ok", true)
            val msg = e.optString("msg").replace("|", "\\|")
            sb.append("| ").append(e.optInt("i", 0) + 1).append(" | ")
                .append(action).append(" | ")
                .append(if (ok) "ok" else "**失败**").append(" | ")
                .append(e.optLong("ms", 0)).append("ms | ")
                .append(msg.take(120)).append(" |\n")
            val m = e.optString("msg")
            val at = m.indexOf("shot ")
            if (at >= 0) {
                val shotName = m.substring(at + 5).substringBefore(' ').trim()
                if (shotName.startsWith("cap-")) shots.add(shotName)
            }
            i++
        }
        if (shots.isNotEmpty()) {
            sb.append('\n').append("## 截图").append('\n').append('\n')
            for (s in shots.distinct()) sb.append("- ").append(s).append('\n')
        }
        sb.append('\n').append("---").append('\n').append('\n')
        sb.append("由塔菲逆核虚拟屏生成。截图保存在 App 私有目录 `files/vdisplay/`，可用文件工具读取。\n")
        return sb.toString()
    }

    fun write(ctx: Context, runId: String, md: String): File? = runCatching {
        val dir = File(ctx.filesDir, "vd-jobs/runs").apply { mkdirs() }
        val f = File(dir, "run-$runId.md")
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(md)
        if (!tmp.renameTo(f)) {
            f.writeText(md)
            tmp.delete()
        }
        f
    }.getOrNull()

    /** 脚本变量 `{{date}}` 用（本地时区）。 */
    fun nowText(): String = runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
    }.getOrDefault(System.currentTimeMillis().toString())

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
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))
        }.getOrDefault(ms.toString())
    }
}
