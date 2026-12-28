package com.soreverse.mcp

import com.soreverse.mcp.core.TimeFmt

import com.soreverse.mcp.core.runCatchingCancellable

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.safeLaunch
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.mcp.ToolCatalog
import com.soreverse.mcp.mcp.ToolContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 虚拟屏「后台自动化」面板。
 *
 * 这里体现的是虚拟屏真正的用法：**不需要被看着**。
 *  - 用户手动操作时打开录制，操作被记成步骤，一键存成脚本；
 *  - 脚本在后台线程串行执行（起屏 → 启动 → 等前台 → 等稳定 → 截图 → 拉日志/抓包），
 *    页面关掉、App 退后台，脚本继续跑；
 *  - 内置模板给了三个开箱即用的流程。
 *
 * 执行与持久化都在工具层（`taffy_vdisplay` + `core/VirtualDisplayJob`），UI 只是入口 ——
 * 关掉界面不影响脚本，这也是「不强求看得见」的落地方式。
 */
@Composable
internal fun AutomationCard(
    t: UiText,
    pkg: String,
    recordOn: Boolean,
    onToggleRecord: () -> Unit,
    recSteps: List<JSONObject>,
    onClearRecord: () -> Unit,
    onPickPkg: () -> Unit,
    /** 用编辑器打开报告（md）—— 报告是给人看的，弹窗里只能看片段。 */
    onOpenEditor: (String) -> Unit = {},
) {
    val zh = t.zh
    val recCount = recSteps.size
    val context = LocalContext.current
    val appFg = rememberAppForeground()
    val toolCtx = remember {
        ToolContext(
            context.applicationContext,
            SettingsStore(context),
            EngineProvider.get(context),
            runCatching { EngineProvider.getBinaryEngine(context) }.getOrNull(),
        )
    }
    val bg = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    DisposableEffect(Unit) { onDispose { bg.cancel() } }

    var jobs by remember { mutableStateOf<List<ScriptRow>>(emptyList()) }
    var templates by remember { mutableStateOf<List<TemplateRow>>(emptyList()) }
    var run by remember { mutableStateOf<JSONObject?>(null) }
    var runId by remember { mutableStateOf("") }
    var seq by remember { mutableStateOf(0L) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showSave by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var editRow by remember { mutableStateOf<ScriptRow?>(null) }
    var editNew by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf("") }
    var editErr by remember { mutableStateOf("") }
    var showReport by remember { mutableStateOf(false) }
    var reportMd by remember { mutableStateOf("") }
    var reportFile by remember { mutableStateOf("") }
    var reportShots by remember { mutableStateOf<List<String>>(emptyList()) }
    // 周期运行（定时巡检）：给某条脚本设间隔 + 轮数
    var loopFor by remember { mutableStateOf<ScriptRow?>(null) }
    var loopSec by remember { mutableStateOf("30") }
    var loopRounds by remember { mutableStateOf("0") }
    var loopKeep by remember { mutableStateOf(true) }
    // 日志触发（事件驱动）：命中 logcat 关键字自动跑脚本
    var watches by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var showWatch by remember { mutableStateOf(false) }
    var watchKeyword by remember { mutableStateOf("") }
    var watchJobId by remember { mutableStateOf("") }
    var watchInterval by remember { mutableStateOf("5") }
    var watchCooldown by remember { mutableStateOf("30") }

    /** 只有「真的在跑」才算忙：跑完/停止后按钮立刻可用（原来必须点「收起」才能再跑）。 */
    val canRun = busy.isEmpty() && !(run?.optBoolean("running", false) == true)

    fun call(action: String, extra: JSONObject = JSONObject()): JSONObject {
        val h = ToolCatalog.byName["taffy_vdisplay"]
            ?: return JSONObject().put("ok", false).put("error", "TOOL_MISSING")
        val args = JSONObject(extra.toString()).put("action", action)
        return runCatching { h.handle(toolCtx, args) }
            .getOrElse { JSONObject().put("ok", false).put("error", it.message ?: "failed") }
    }

    suspend fun reloadJobs() {
        val r = withContext(Dispatchers.IO) { call("jobs") }
        val arr = r.optJSONArray("jobs") ?: JSONArray()
        val out = ArrayList<ScriptRow>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ScriptRow(
                    o.optString("id"),
                    o.optString("name"),
                    o.optString("pkg"),
                    o.optInt("stepCount", 0),
                    o.optString("lastStatus", ""),
                    o.optLong("lastRunAt", 0L),
                ),
            )
        }
        jobs = out
    }

    suspend fun reloadWatches() {
        val r = withContext(Dispatchers.IO) { call("watchlist") }
        val arr = r.optJSONArray("watches") ?: JSONArray()
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
        watches = out
    }

    suspend fun reloadTemplates() {
        val tr = withContext(Dispatchers.IO) { call("templates") }
        val arr = tr.optJSONArray("templates") ?: JSONArray()
        val out = ArrayList<TemplateRow>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(TemplateRow(o.optString("id"), o.optString("name"), o.optString("en")))
        }
        templates = out
    }

    suspend fun launchRun(extraArgs: JSONObject) {
        busy = "run"
        error = ""
        lines = emptyList()
        seq = 0L
        run = null
        runId = ""
        // jobrun 会读写脚本/模板文件（磁盘 IO）：放 IO 线程；busy 用 finally 复位（取消/异常也不卡按钮）
        val r = try {
            withContext(Dispatchers.IO) { call("jobrun", extraArgs) }
        } finally {
            busy = ""
        }
        if (!r.optBoolean("ok", false)) {
            error = errOf(r)
            // JOB_BUSY：直接接管正在跑的那个 run，而不是让用户对着错误码发呆
            val cur = r.optString("currentRunId")
            if (cur.isNotBlank()) {
                runId = cur
                run = JSONObject().put("running", true)
                error = ""
            }
            return
        }
        runId = r.optString("runId")
        run = r
        reloadJobs()
    }

    LaunchedEffect(appFg) {
        if (!appFg) return@LaunchedEffect
        reloadJobs()
        reloadTemplates()
        reloadWatches()
        // 回到页面时若后台还有脚本在跑（进程内状态），直接接上进度轮询
        if (runId.isBlank()) {
            val st = withContext(Dispatchers.IO) { call("jobstatus") }
            if (st.optBoolean("running", false) && st.optString("runId").isNotBlank()) {
                seq = 0L
                lines = emptyList()
                run = st
                runId = st.optString("runId")
            }
        }
    }

    // 运行中：700ms 一轮，状态 + 增量日志（只传新增条目）
    LaunchedEffect(runId, appFg) {
        if (runId.isBlank() || !appFg) return@LaunchedEffect
        while (isActive) {
            val st = withContext(Dispatchers.IO) { call("jobstatus", JSONObject().put("runId", runId)) }
            run = st
            val lr = withContext(Dispatchers.IO) {
                call("joblog", JSONObject().put("runId", runId).put("sinceSeq", seq).put("limit", 40))
            }
            seq = lr.optLong("seq", seq)
            val arr = lr.optJSONArray("lines")
            if (arr != null && arr.length() > 0) {
                val add = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    add.add(fmtLine(e))
                }
                lines = (lines + add).takeLast(60)
            }
            if (!st.optBoolean("running", false)) break
            delay(700)
        }
    }

    GlassGroup {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.PlayArrow,
                    null,
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (zh) "后台自动化" else "Background automation",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (zh) "不需要停留在本页" else "Runs in background",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                if (zh) "起屏 → 启动 → 等前台 → 等画面稳定 → 截图 / 日志 / 抓包，全部在后台串行执行。"
                else "Start display → launch → wait foreground → wait stable → shot / logs / capture, all in background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ── 录制 ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (zh) "录制我的操作" else "Record my taps", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                if (recCount > 0) {
                    Text(
                        if (zh) "$recCount 步" else "$recCount steps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = { nameDraft = ""; showSave = true }) {
                        Text(if (zh) "保存" else "Save")
                    }
                    TextButton(onClick = onClearRecord) {
                        Text(if (zh) "清空" else "Clear")
                    }
                }
                Switch(checked = recordOn, onCheckedChange = { onToggleRecord() })
            }

            // ── 模板 ──
            if (templates.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    for (tp in templates) {
                        FilledTonalButton(
                            onClick = {
                                if (pkg.isBlank()) {
                                    onPickPkg()
                                } else {
                                    bg.safeLaunch { launchRun(JSONObject().put("template", tp.id).put("pkg", pkg)) }
                                }
                            },
                            enabled = canRun,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 30.dp),
                        ) {
                            Text(
                                if (zh) tp.name else tp.en,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pkg.isBlank()) {
                    Text(
                        if (zh) "选一个应用后模板才能运行（模板里用包名占位）" else "Pick a package first",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── 当前运行 ──
            val cur = run
            if (cur != null && runId.isNotBlank()) {
                val running = cur.optBoolean("running", false)
                val idx = cur.optInt("index", 0)
                val total = cur.optInt("total", 0)
                val st = cur.optString("status")
                val rnd = cur.optInt("round", 1)
                val rnds = cur.optInt("rounds", 1)
                val waitingNext = cur.optLong("nextRoundAt", 0L) > 0L
                val roundText = when {
                    rnds == 0 || rnd > 1 || waitingNext -> "  ·  " + (if (zh) "第 $rnd 轮" else "round $rnd")
                    rnds > 1 -> "  ·  " + (if (zh) "第 $rnd/$rnds 轮" else "$rnd/$rnds")
                    else -> ""
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (running) (if (waitingNext) (if (zh) "等待下一轮" else "Waiting") else (if (zh) "运行中" else "Running"))
                            else statusLabel(st, zh)) + "  $idx/$total" + roundText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (st == "failed") MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.weight(1f))
                        if (running) {
                            IconButton(
                                onClick = { bg.safeLaunch { call("jobstop") } },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(Icons.Default.Stop, null, Modifier.size(18.dp))
                            }
                        } else {
                            TextButton(onClick = { runId = ""; run = null }) {
                                Text(if (zh) "收起" else "Hide", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (total > 0) {
                        LinearProgressIndicator(
                            progress = { idx.toFloat() / total },
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                        )
                    }
                    if (lines.isNotEmpty()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (l in lines.takeLast(8)) {
                                Text(
                                    l,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // ── 我的脚本 ──
            if (jobs.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (zh) "我的脚本" else "My scripts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        editRow = null
                        editNew = true
                        editErr = ""
                        // 用 JSON 对象拼模板而不是字符串插值：包名来自输入框，含 " 或 \ 时
                        // 插值会把模板拼成非法 JSON（用户只会看到「不是合法的 JSON 数组」）。
                        editText = JSONArray()
                            .put(JSONObject().put("action", "start"))
                            .put(JSONObject().put("action", "launch").put("pkg", pkg))
                            .put(JSONObject().put("action", "until").put("until", "stable"))
                            .put(JSONObject().put("action", "shot").put("force", true))
                            .toString(2)
                    }) {
                        Text(if (zh) "新建" else "New", style = MaterialTheme.typography.labelMedium)
                    }
                }
                for (j in jobs) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                j.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildString {
                                append(if (j.pkg.isBlank()) (if (zh) "未绑定应用" else "No package") else j.pkg)
                                append("  ·  ")
                                append(if (zh) "${j.steps} 步" else "${j.steps} steps")
                                if (j.lastRunAt > 0) {
                                    append("  ·  ")
                                    append(if (zh) "上次" else "last ")
                                    append(statusLabel(j.lastStatus, zh))
                                    append(' ')
                                    append(agoText(j.lastRunAt, zh))
                                }
                            }
                            Text(
                                sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (j.lastStatus == "failed") MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = {
                                val usePkg = if (j.pkg.isBlank()) pkg else j.pkg
                                if (usePkg.isBlank()) {
                                    onPickPkg()
                                } else {
                                    loopSec = "30"
                                    loopRounds = "0"
                                    loopKeep = true
                                    loopFor = j
                                }
                            },
                            enabled = canRun,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = if (zh) "周期运行" else "Run periodically",
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                val usePkg = if (j.pkg.isBlank()) pkg else j.pkg
                                if (usePkg.isBlank()) {
                                    onPickPkg()
                                } else {
                                    bg.safeLaunch {
                                        launchRun(JSONObject().put("jobId", j.id).put("pkg", usePkg))
                                    }
                                }
                            },
                            enabled = canRun,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = {
                                bg.safeLaunch {
                                    val r = call("jobreport", JSONObject().put("jobId", j.id))
                                    val md = r.optString("markdown")
                                    val arr = r.optJSONArray("shots")
                                    val paths = ArrayList<String>()
                                    if (arr != null) {
                                        for (i in 0 until arr.length()) {
                                            val p = arr.optJSONObject(i)?.optString("path").orEmpty()
                                            if (p.isNotBlank()) paths.add(p)
                                        }
                                    }
                                    withContext(Dispatchers.Main) {
                                        reportMd = md.ifBlank { errOf(r) }
                                        reportFile = r.optString("file")
                                        reportShots = paths
                                        showReport = true
                                    }
                                }
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Default.Description,
                                null,
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                bg.safeLaunch {
                                    val r = call("jobget", JSONObject().put("jobId", j.id))
                                    val arr = r.optJSONArray("steps")
                                    withContext(Dispatchers.Main) {
                                        editErr = ""
                                        editNew = false
                                        editRow = j
                                        editText = arr?.toString(2) ?: "[]"
                                        if (arr == null) editErr = errOf(r)
                                    }
                                }
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                null,
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                bg.safeLaunch {
                                    call("jobrm", JSONObject().put("jobId", j.id))
                                    reloadJobs()
                                }
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                null,
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // ── 日志触发（事件驱动） ──
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (zh) "日志触发" else "Log triggers",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        watchKeyword = ""
                        watchJobId = jobs.firstOrNull()?.id ?: ""
                        watchInterval = "5"
                        watchCooldown = "30"
                        showWatch = true
                    },
                    enabled = jobs.isNotEmpty(),
                ) {
                    Text(if (zh) "添加" else "Add", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (watches.isEmpty()) {
                Text(
                    if (zh) "监听 logcat 关键字：命中新行就自动跑一条脚本（例如崩溃关键字触发抓现场）。"
                    else "Watch a logcat keyword and auto-run a script when a new line matches.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (w in watches) {
                val wid = w.optString("id")
                val wOn = w.optBoolean("enabled", true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (zh) "「" else "\"") + w.optString("keyword") + (if (zh) "」→ " else "\" → ") + w.optString("jobName"),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val lastAt = w.optLong("lastFiredAt", 0L)
                        val subW = buildString {
                            append(if (zh) "每 ${w.optInt("intervalSec", 5)}s 检查" else "every ${w.optInt("intervalSec", 5)}s")
                            append("  ·  ")
                            append(if (zh) "冷却 ${w.optInt("cooldownSec", 30)}s" else "cooldown ${w.optInt("cooldownSec", 30)}s")
                            append("  ·  ")
                            append(if (zh) "已触发 ${w.optInt("firedCount")} 次" else "${w.optInt("firedCount")}x")
                            if (lastAt > 0) append("  ·  ").append(agoText(lastAt, zh))
                        }
                        Text(
                            subW,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = wOn,
                        onCheckedChange = { on ->
                            bg.safeLaunch {
                                call("watchtoggle", JSONObject().put("watchId", wid).put("enabled", on))
                                reloadWatches()
                            }
                        },
                    )
                    IconButton(
                        onClick = {
                            bg.safeLaunch {
                                call("watchrm", JSONObject().put("watchId", wid))
                                reloadWatches()
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            null,
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (busy.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(if (zh) "正在启动…" else "Starting…", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (error.isNotBlank()) {
                Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    val lf = loopFor
    if (lf != null) {
        val z = zh
        AlertDialog(
            onDismissRequest = { loopFor = null },
            title = { Text(if (z) "周期运行「${lf.name}」" else "Run “${lf.name}” periodically") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = loopSec,
                        onValueChange = { loopSec = it.filter { c -> c.isDigit() }.take(4) },
                        singleLine = true,
                        label = { Text(if (z) "间隔（秒）" else "Interval (s)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = loopRounds,
                        onValueChange = { loopRounds = it.filter { c -> c.isDigit() }.take(4) },
                        singleLine = true,
                        label = { Text(if (z) "轮数（0 = 不限，直到停止）" else "Rounds (0 = until stopped)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (z) "某一轮失败后继续" else "Keep going after a failed round", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        Switch(checked = loopKeep, onCheckedChange = { loopKeep = it })
                    }
                    Text(
                        if (z) "每轮都从第一步重新跑。需要「打开应用」的脚本建议把 start/launch 放在脚本开头；巡检上限 60 分钟，随时可在运行行点停止。"
                        else "Each round restarts from step 1. Max 60 minutes; stop anytime from the running row.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sec = loopSec.toIntOrNull()?.coerceIn(1, 3600) ?: 30
                        val rds = loopRounds.toIntOrNull()?.coerceIn(0, 9999) ?: 0
                        val job = lf
                        loopFor = null
                        val usePkg = if (job.pkg.isBlank()) pkg else job.pkg
                        bg.safeLaunch {
                            launchRun(
                                JSONObject().put("jobId", job.id).put("pkg", usePkg)
                                    .put("intervalSec", sec).put("rounds", rds)
                                    .put("keepGoing", loopKeep).put("maxSec", 3600),
                            )
                        }
                    },
                ) { Text(if (z) "开始" else "Start") }
            },
            dismissButton = {
                TextButton(onClick = { loopFor = null }) { Text(if (z) "取消" else "Cancel") }
            },
        )
    }

    if (showWatch) {
        val z = zh
        AlertDialog(
            onDismissRequest = { showWatch = false },
            title = { Text(if (z) "日志触发" else "Log trigger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = watchKeyword,
                        onValueChange = { watchKeyword = it.take(120) },
                        singleLine = true,
                        label = { Text(if (z) "关键字（如 FATAL EXCEPTION）" else "Keyword") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = watchInterval,
                            onValueChange = { watchInterval = it.filter { c -> c.isDigit() }.take(3) },
                            singleLine = true,
                            label = { Text(if (z) "检查间隔秒" else "Interval s") },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = watchCooldown,
                            onValueChange = { watchCooldown = it.filter { c -> c.isDigit() }.take(4) },
                            singleLine = true,
                            label = { Text(if (z) "冷却秒" else "Cooldown s") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        if (z) "命中时运行的脚本" else "Script to run",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (j in jobs) {
                            val chipMod = Modifier.heightIn(min = 30.dp)
                            val pad = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            if (j.id == watchJobId) {
                                FilledTonalButton(
                                    onClick = { watchJobId = j.id },
                                    contentPadding = pad,
                                    modifier = chipMod,
                                ) {
                                    Text(j.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            } else {
                                TextButton(
                                    onClick = { watchJobId = j.id },
                                    contentPadding = pad,
                                    modifier = chipMod,
                                ) {
                                    Text(j.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                    Text(
                        if (z) "命中关键字的新日志行且不在冷却期时自动跑该脚本（虚拟屏正被占用则等下一跳）。App 进程存活时生效。"
                        else "Runs the script when a new matching log line appears (skipped while a script is running). Active while the app process lives.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val kw = watchKeyword.trim()
                        val job = watchJobId
                        val iv = watchInterval.toIntOrNull()?.coerceIn(2, 300) ?: 5
                        val cd = watchCooldown.toIntOrNull()?.coerceIn(0, 3600) ?: 30
                        showWatch = false
                        if (kw.isNotEmpty() && job.isNotEmpty()) {
                            bg.safeLaunch {
                                val r = call(
                                    "watchadd",
                                    JSONObject().put("jobId", job).put("keyword", kw)
                                        .put("intervalSec", iv).put("cooldownSec", cd),
                                )
                                error = if (r.optBoolean("ok", false)) "" else errOf(r)
                                reloadWatches()
                            }
                        }
                    },
                    enabled = watchKeyword.isNotBlank() && watchJobId.isNotBlank(),
                ) { Text(if (z) "创建" else "Create") }
            },
            dismissButton = {
                TextButton(onClick = { showWatch = false }) { Text(if (z) "取消" else "Cancel") }
            },
        )
    }

    if (showReport) {
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text(if (zh) "最近一次运行报告" else "Last run report") },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        reportMd,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (reportShots.isNotEmpty()) {
                        Text(
                            if (zh) "截图（${reportShots.size}）" else "Screenshots (${reportShots.size})",
                            fontFamily = FontFamily.Default,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (p in reportShots) {
                                // 图片解码放 IO 线程：在主线程组合期 decodeFile（1080p 截图 ~20-50ms/张）
                                // 会把打开报告的点击卡住
                                val bmpState = produceState<Bitmap?>(initialValue = null, key1 = p) {
                                    value = withContext(Dispatchers.IO) {
                                        runCatchingCancellable { BitmapFactory.decodeFile(p) }.getOrNull()
                                    }
                                }
                                val bmp = bmpState.value
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = p.substringAfterLast('/'),
                                        modifier = Modifier.height(130.dp).widthIn(max = 220.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reportFile.isNotBlank()) {
                        TextButton(onClick = {
                            showReport = false
                            onOpenEditor(reportFile)
                        }) { Text(if (zh) "编辑器打开" else "Open in editor") }
                    }
                    TextButton(onClick = { showReport = false }) { Text(if (zh) "关闭" else "Close") }
                }
            },
        )
    }

    if (editRow != null || editNew) {
        AlertDialog(
            onDismissRequest = { editRow = null; editNew = false },
            title = {
                Text(
                    if (editNew) (if (zh) "新建脚本" else "New script")
                    else (if (zh) "编辑「${editRow?.name ?: ""}」" else "Edit script"),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (zh) "步骤是 JSON 数组。action：tap/taptext（按文字点）/swipe/key/text/launch、until（等变化/稳定/前台）、shot、log、tool（调其它工具）、set（变量）、assert（file/size/text/pixel/notBlack/luma/ui 断言）、expect（断言上一步 ok/fail）、repeat（循环）。变量写 {{name}}，截图可用 {{lastShot}}。"
                        else "JSON steps: tap/swipe/key/text/launch, until, shot, log, tool, set, assert(file/size/text/pixel/notBlack/luma/ui), expect, repeat. Variables: {{name}}, screenshot: {{lastShot}}.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = editText,
                        onValueChange = { editText = it; editErr = "" },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 300.dp),
                    )
                    if (editErr.isNotBlank()) {
                        Text(editErr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val arr = runCatching { JSONArray(editText) }.getOrNull()
                    if (arr == null || arr.length() == 0) {
                        editErr = if (zh) "不是合法的 JSON 数组（或为空）" else "Invalid JSON array"
                        return@TextButton
                    }
                    val row = editRow
                    bg.safeLaunch {
                        val r = call(
                            "jobsave",
                            JSONObject()
                                .put("jobId", row?.id ?: "")
                                .put("jobName", row?.name ?: (if (zh) "自定义脚本" else "Custom"))
                                .put("pkg", if (row?.pkg.isNullOrBlank()) pkg else row!!.pkg)
                                .put("steps", arr),
                        )
                        if (!r.optBoolean("ok", false)) {
                            withContext(Dispatchers.Main) { editErr = errOf(r) }
                        } else {
                            reloadJobs()
                            withContext(Dispatchers.Main) { editRow = null; editNew = false }
                        }
                    }
                }) { Text(if (zh) "保存" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { editRow = null; editNew = false }) {
                    Text(if (zh) "取消" else "Cancel")
                }
            },
        )
    }

    if (showSave) {
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text(if (zh) "保存为脚本" else "Save as script") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (zh) "已录制 $recCount 步操作，之后可一键重放（后台执行）。"
                        else "$recCount recorded steps.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it.take(40) },
                        singleLine = true,
                        label = { Text(if (zh) "名称（可留空）" else "Name (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val arr = JSONArray()
                    for (st in recSteps) arr.put(st)
                    val name = nameDraft.ifBlank {
                        (if (zh) "录制 " else "Recorded ") + TimeFmt.formatNow("MM-dd HH:mm", java.util.Locale.getDefault())
                    }
                    bg.safeLaunch {
                        val r = call(
                            "jobsave",
                            JSONObject().put("jobName", name).put("pkg", pkg).put("steps", arr),
                        )
                        if (r.optBoolean("ok", false)) {
                            reloadJobs()
                            withContext(Dispatchers.Main) {
                                error = ""
                                onClearRecord()
                            }
                        } else {
                            withContext(Dispatchers.Main) { error = errOf(r) }
                        }
                    }
                    showSave = false
                }) { Text(if (zh) "保存" else "Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSave = false }) { Text(if (zh) "取消" else "Cancel") }
            },
        )
    }
}

private data class ScriptRow(
    val id: String,
    val name: String,
    val pkg: String,
    val steps: Int,
    val lastStatus: String = "",
    val lastRunAt: Long = 0L,
)

private data class TemplateRow(val id: String, val name: String, val en: String)

private fun fmtLine(e: JSONObject): String {
    val ok = e.optBoolean("ok", true)
    val action = e.optString("action")
    val ms = e.optLong("ms", 0)
    val msg = e.optString("msg")
    return "${if (ok) "·" else "✗"} ${e.optInt("i", 0) + 1} $action ${if (ms > 0) "${ms}ms" else ""} $msg".trim()
}

private fun agoText(at: Long, zh: Boolean): String {
    val d = System.currentTimeMillis() - at
    if (d < 60_000) return if (zh) "刚刚" else "just now"
    val min = d / 60_000
    if (min < 60) return if (zh) "${min}分钟前" else "${min}m ago"
    val hr = min / 60
    if (hr < 24) return if (zh) "${hr}小时前" else "${hr}h ago"
    return if (zh) "${hr / 24}天前" else "${hr / 24}d ago"
}

private fun statusLabel(st: String, zh: Boolean): String = when (st) {
    "done" -> if (zh) "已完成" else "Done"
    "failed" -> if (zh) "失败" else "Failed"
    "stopped" -> if (zh) "已停止" else "Stopped"
    else -> if (zh) "运行中" else "Running"
}

private fun errOf(r: JSONObject): String {
    val e = r.optJSONObject("error")
    if (e != null) {
        val code = e.optString("code")
        val m = e.optString("message")
        return if (m.isBlank()) code else "$code：$m"
    }
    return r.optString("error").ifBlank { "启动失败" }
}
