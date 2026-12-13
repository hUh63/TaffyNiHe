package com.soreverse.mcp.mcp

import android.content.Intent
import com.soreverse.mcp.core.VirtualDisplay
import com.soreverse.mcp.core.err
import com.soreverse.mcp.core.ok
import org.json.JSONArray
import org.json.JSONObject

/**
 * 塔菲逆核：隐藏虚拟屏（后台跑 App，不占用户前台）。
 *
 * 能力面（对应设备端控制面 taffy-vd.sh）：
 *  - 生命周期：status / start / stop / deploy / diag / info / log
 *  - 投放：launch <pkg> [activity]、where <pkg>
 *  - 操作：tap / swipe / key / text（坐标空间 = 主屏分辨率，与截图一致）
 *  - 观察：shot（截图回传为本地文件，可选内联 base64）
 *  - 收尾：park（搬回主屏后台、不抢前台）/ takeover（搬回并置前）
 *
 * 前置：需要 root 或已授权的 Shizuku（shell uid）。没有特权通道时返回
 * `no_privileged_channel`，而不是静默失败。
 */
object VirtualDisplayTool {

    private val tool: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta(
            "taffy_vdisplay",
            "【虚拟屏·后台跑 App】在设备上创建一块隐藏虚拟屏（shell/root 身份，VirtualDisplay），把任意应用启动到这块屏上并注入点击/滑动/按键/文本，再把画面截图回传 —— 全程不占用用户正在用的主屏。action=status 查状态；start/stop 启停；launch 投放应用（可指定 Activity，不指定则用 launcher）；tap/swipe/key/text 注入操作（坐标空间与截图一致，等于主屏分辨率）；shot 截图并回传本地文件（inline=true 时同时给 base64）；park 把任务搬回主屏后台、takeover 搬回并置前；where 查某包当前在哪块屏；apps 列出可启动应用；diag/info/log 自检与诊断。需要 root 或已授权的 Shizuku。",
            "Hidden virtual display: create a shell/root-owned VirtualDisplay, launch any app onto it, inject taps/swipes/keys/text and capture screenshots without touching the user's foreground screen. action=status reports state; start/stop manage the display; launch puts an app (optional explicit activity, else its launcher) on it; tap/swipe/key/text inject input (same coordinate space as screenshots = main display size); shot captures and returns a local file (inline=true also returns base64); park moves the task back to the main display in the background, takeover moves it back and brings it to front; where tells which display a package is on; apps lists launchable apps; diag/info/log are diagnostics. Requires root or granted Shizuku.",
            "runtime",
            ToolClass.EXTRA,
            heavy = false,
        ) {
            objectSchema(props {
                "action".oneOf(
                    "status (默认) | start | stop | open | launch | tap | swipe | key | text | shot | park | takeover | where | apps | info | diag | log | deploy | tasks | parktask | longpress | doubletap | wait | record | snapshot | screenon | wake | ime | flow（open=启动+投放+等首帧+截图；wait=设备侧等画面变化；snapshot=状态+任务一次取；screenon=保持亮屏绕过锁屏；flow=一次调用执行多步）",
                    "status", "start", "stop", "launch", "tap", "swipe", "key", "text",
                    "shot", "park", "takeover", "where", "apps", "info", "diag", "log", "deploy", "open",
                    "tasks", "parktask", "longpress", "doubletap", "wait", "record",
                    "snapshot", "screenon", "wake", "ime", "flow",
                )
                "pkg" str "包名（launch/where/tap/swipe/key/text/shot 的可选目标；给出时会自动跟随该应用当前所在的显示器）"
                "activity" str "launch: Activity 类名（不含包名）；留空则解析 launcher"
                "x" int "tap: 横坐标"
                "y" int "tap: 纵坐标"
                "x1" int "swipe: 起点横坐标"
                "y1" int "swipe: 起点纵坐标"
                "x2" int "swipe: 终点横坐标"
                "y2" int "swipe: 终点纵坐标"
                "durationMs" int "swipe: 滑动时长（默认 300）"
                "keyCode" int "key: Android keycode（如 4=BACK、3=HOME）"
                "text" str "text: 要输入的文本（input text 仅支持 ASCII）"
                "lines" int "log: 尾部行数（默认 30）"
                "inline" bool "shot: 同时返回 base64（服务端仍以文件为主）"
                "query" str "apps: 按包名/应用名过滤"
                "limit" int "apps: 返回条数（默认 60）"
                "settleMs" int "open: 投放后等待首帧的毫秒数（默认 800）"
                "force" bool "shot: 跳过 md5 去重，强制返回画面（默认 false）"
                "taskId" int "parktask: 要搬回主屏的任务 id（来自 tasks）"
                "mode".oneOf("record: start (默认) | stop", "start", "stop")
                "timeoutSec" int "wait: 最多等多少秒（默认 20，上限 30）；record: 录制时长秒数（默认 60，上限 180）"
                "bitRate" int "record: 码率（默认 4000000）"
                "stayOn" bool "screenon: true 保持亮屏（默认），false 恢复系统设置"
                "steps" arr "flow: 步骤数组，每项是一个参数对象（含 action 与参数），最多 20 步，串行执行"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val action = args.optString("action", "status").ifBlank { "status" }
            val pkg = args.optString("pkg", "")
            return when (action) {
                "status" -> ok(VirtualDisplay.status(ctx.context))
                "start" -> {
                    if (!VirtualDisplay.available()) return noChannel()
                    val depl = VirtualDisplay.deploy(ctx.context)
                    if (depl["OK"] != "true") {
                        return err("DEPLOY_FAILED", "宿主部署失败：${depl["ERROR"] ?: depl["CHECK"] ?: depl}", "deploy", depl)
                    }
                    ok(VirtualDisplay.start(ctx.context))
                }
                "stop" -> ok(VirtualDisplay.stop(ctx.context))
                "deploy" -> ok(jsonOf(VirtualDisplay.deploy(ctx.context, force = true)))
                "diag" -> ok(VirtualDisplay.diag(ctx.context))
                "info" -> ok(VirtualDisplay.info(ctx.context))
                "log" -> ok(VirtualDisplay.log(ctx.context, args.optInt("lines", 30)))
                "open" -> open(ctx, args)
                "launch" -> {
                    if (pkg.isBlank()) return err("ARGUMENT_REQUIRED", "launch 需要 pkg", "pkg", pkg)
                    ok(VirtualDisplay.launch(ctx.context, pkg, args.optString("activity", "")))
                }
                "where" -> ok(VirtualDisplay.where(ctx.context, pkg))
                "tap" -> ok(VirtualDisplay.tap(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
                "swipe" -> ok(
                    VirtualDisplay.swipe(
                        ctx.context,
                        args.optInt("x1", -1), args.optInt("y1", -1),
                        args.optInt("x2", -1), args.optInt("y2", -1),
                        args.optInt("durationMs", 300), pkg,
                    )
                )
                "key" -> ok(VirtualDisplay.key(ctx.context, args.optInt("keyCode", -1), pkg))
                "text" -> {
                    val t = args.optString("text", "")
                    if (t.isEmpty()) return err("ARGUMENT_REQUIRED", "text 需要非空 text", "text", t)
                    ok(VirtualDisplay.text(ctx.context, t, pkg))
                }
                "shot" -> shot(ctx, args, pkg)
                "wait" -> wait(ctx, args, pkg)
                "tasks" -> ok(tasksJson(ctx))
                "parktask" -> ok(VirtualDisplay.parkTask(ctx.context, args.optInt("taskId", -1)))
                "longpress" -> ok(VirtualDisplay.longPress(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
                "doubletap" -> ok(VirtualDisplay.doubleTap(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
                "record" -> record(ctx, args)
                "snapshot" -> {
                    val (st, ts) = VirtualDisplay.snapshot(ctx.context)
                    val arr = JSONArray()
                    for (r in ts) {
                        arr.put(JSONObject().put("taskId", r.taskId).put("package", r.pkg).put("visible", r.visible))
                    }
                    val o = JSONObject()
                    o.put("status", st)
                    o.put("tasks", arr)
                    ok(o)
                }
                "screenon" -> ok(VirtualDisplay.screenOn(ctx.context, args.optBoolean("stayOn", true)))
                "wake" -> ok(VirtualDisplay.wake(ctx.context))
                "ime" -> ok(JSONObject().put("ime", VirtualDisplay.currentIme(ctx.context)))
                "flow" -> flow(ctx, args)
                "park" -> ok(VirtualDisplay.park(ctx.context))
                "takeover" -> ok(VirtualDisplay.takeover(ctx.context))
                "apps" -> ok(listApps(ctx, args.optString("query", ""), args.optInt("limit", 60)))
                else -> err("UNKNOWN_ACTION", "未知 action: $action", "action", action)
            }
        }

        private fun shot(ctx: ToolContext, args: JSONObject, pkg: String): JSONObject {
            val frame = VirtualDisplay.shot(ctx.context, pkg, args.optBoolean("force", false))
                ?: return err(
                    "SHOT_FAILED",
                    "截图失败：显示器未运行、或该应用位于无法截取的显示器（锁屏/息屏时也会失败）",
                    "pkg", pkg,
                )
            val s = frame.shot
            if (!frame.changed || s == null) {
                val o = JSONObject()
                o.put("unchanged", true)
                o.put("hint", "画面与上一帧完全相同（设备侧 md5 去重，未回传字节）。需要强制取图请传 force=true。")
                return ok(o)
            }
            return ok(shotJson(s, args.optBoolean("inline", false)))
        }

        /**
         * 设备侧等待画面变化。AI 端「点一下 → 等加载完 → 看结果」原本是
         * shot / sleep / shot 多次往返，这里一次调用搞定，且只回传变化后的那一帧。
         */
        private fun wait(ctx: ToolContext, args: JSONObject, pkg: String): JSONObject {
            val t = args.optInt("timeoutSec", 20)
            val frame = VirtualDisplay.waitFrame(ctx.context, pkg, t)
                ?: return err("WAIT_FAILED", "等待失败：显示器未运行或截图不可用", "pkg", pkg)
            val o = JSONObject()
            o.put("changed", frame.changed)
            o.put("timeoutSec", t.coerceIn(2, 30))
            val s = frame.shot
            if (s != null) {
                o.put("shot", shotJson(s, args.optBoolean("inline", false)))
            } else {
                o.put("hint", "超时内画面没有变化（可能是静态页，或操作没生效）")
            }
            return ok(o)
        }

        private fun tasksJson(ctx: ToolContext): JSONObject {
            val rows = VirtualDisplay.tasks(ctx.context)
            val arr = JSONArray()
            for (r in rows) {
                val o = JSONObject()
                o.put("taskId", r.taskId)
                o.put("package", r.pkg)
                o.put("visible", r.visible)
                arr.put(o)
            }
            val o = JSONObject()
            o.put("count", rows.size)
            o.put("tasks", arr)
            return o
        }

        private fun record(ctx: ToolContext, args: JSONObject): JSONObject {
            val mode = args.optString("mode", "start").ifBlank { "start" }
            if (mode == "stop") {
                val f = VirtualDisplay.recordStop(ctx.context)
                    ?: return err("RECORD_STOP_FAILED", "没有正在进行的录制，或取回失败")
                val o = JSONObject()
                o.put("file", f.absolutePath)
                o.put("bytes", f.length())
                return ok(o)
            }
            val secs = args.optInt("timeoutSec", 60).coerceIn(5, 180)
            return ok(VirtualDisplay.recordStart(ctx.context, secs, args.optInt("bitRate", 4_000_000)))
        }

        private fun shotJson(shot: VirtualDisplay.Shot, inline: Boolean): JSONObject {
            val o = shot.toJson()
            if (inline) {
                // 内联只给「够小」的图，避免把 MCP 响应撑爆（服务端自带上限）
                runCatching {
                    val bytes = shot.file.readBytes()
                    if (bytes.size <= 512 * 1024) {
                        o.put("base64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
                    } else {
                        o.put("inlineSkipped", "file > 512KB")
                    }
                }
            }
            return o
        }

        /**
         * 批量步骤：一次调用串行执行多步（最多 20 步）。
         *
         * 这是「减少往返」最有效的一条：AI 端原本每一步都要一次 HTTP 往返
         * （每次几百毫秒到数秒），现在「点一下 → 等加载 → 截图 → 再点」可以一次发完。
         *
         * 单步失败不中断（AI 需要看到到底是哪一步没生效），返回里带 failedAt。
         */
        private fun flow(ctx: ToolContext, args: JSONObject): JSONObject {
            val steps = args.optJSONArray("steps")
                ?: return err("ARGUMENT_REQUIRED", "flow 需要 steps 数组", "steps", null)
            val n = steps.length().coerceAtMost(20)
            if (n <= 0) return err("ARGUMENT_REQUIRED", "flow 的 steps 不能为空", "steps", null)
            val results = JSONArray()
            var failedAt = -1
            for (i in 0 until n) {
                val step = steps.optJSONObject(i)
                if (step == null) {
                    failedAt = i
                    results.put(JSONObject().put("index", i).put("ok", false).put("error", "invalid_step"))
                    continue
                }
                if (step.optString("action", "status") == "flow") {
                    failedAt = i
                    results.put(JSONObject().put("index", i).put("ok", false).put("error", "nested_flow_forbidden"))
                    continue
                }
                val r = runCatching { handle(ctx, step) }.getOrElse {
                    JSONObject().put("ok", false).put("error", it.message ?: "step failed")
                }
                val item = JSONObject()
                item.put("index", i)
                item.put("action", step.optString("action", "status"))
                val okStep = r.optBoolean("ok", false)
                item.put("ok", okStep)
                if (!okStep) {
                    if (failedAt < 0) failedAt = i
                    val eObj = r.optJSONObject("error")
                    if (eObj != null) {
                        item.put("error", eObj.optString("code"))
                        item.put("message", eObj.optString("message"))
                    } else {
                        r.optString("error").takeIf { it.isNotBlank() }?.let { item.put("error", it) }
                    }
                }
                // 把每步的关键结果带回去（截图/unchanged 等），避免 AI 再补一次查询
                r.optJSONObject("shot")?.let { item.put("shot", it) }
                if (r.has("changed")) item.put("changed", r.optBoolean("changed"))
                if (r.has("unchanged")) item.put("unchanged", r.optBoolean("unchanged"))
                results.put(item)
            }
            val o = JSONObject()
            o.put("steps", results)
            o.put("count", results.length())
            if (failedAt >= 0) o.put("failedAt", failedAt)
            return ok(o)
        }

        /**
         * 一步到位：必要时启屏 → 投放 → 等首帧 → 截图。
         *
         * AI 客户端原本要 start/launch/shot 三次往返（每次几百毫秒到数秒），
         * 这里合成一次调用，并把每段结果都带回去便于定位卡在哪一步。
         */
        private fun open(ctx: ToolContext, args: JSONObject): JSONObject {
            val pkg = args.optString("pkg", "")
            if (pkg.isBlank()) return err("ARGUMENT_REQUIRED", "open 需要 pkg", "pkg", pkg)
            if (!VirtualDisplay.available()) return noChannel()
            val dep = VirtualDisplay.deploy(ctx.context)
            if (dep["OK"] != "true") return err("DEPLOY_FAILED", "宿主部署失败", "deploy", dep)
            val st = VirtualDisplay.status(ctx.context)
            var started = false
            if (!st.optBoolean("running", false)) {
                val s = VirtualDisplay.start(ctx.context)
                if (!s.optBoolean("ok", false)) {
                    return ok(JSONObject().put("stage", "start").put("result", s))
                }
                started = true
            }
            val l = VirtualDisplay.launch(ctx.context, pkg, args.optString("activity", ""))
            if (!l.optBoolean("ok", false)) {
                return ok(JSONObject().put("stage", "launch").put("result", l))
            }
            runCatching { Thread.sleep(args.optInt("settleMs", 800).coerceIn(0, 8000).toLong()) }
            val shot = VirtualDisplay.shot(ctx.context, pkg, force = true)?.shot
            val o = JSONObject()
            o.put("stage", "shot")
            o.put("started", started)
            o.put("launch", l)
            if (shot == null) {
                o.put("shotFailed", true)
                o.put("hint", "起屏与投放成功，但截图失败（可能仍在冷启动、或该画面不可截取）")
            } else {
                o.put("shot", shotJson(shot, args.optBoolean("inline", false)))
            }
            return ok(o)
        }

        /**
         * 可启动应用清单（5 分钟进程内缓存）。
         *
         * queryIntentActivities 在装了两三百个应用的机器上要几十到上百毫秒，
         * 而 AI 端经常连问几次「有哪些应用」—— 缓存掉这段重复解析。
         * 不传 MATCH_ALL：它会把被停用（disabled）的组件也列出来，用户选了「启动」
         * 只会得到 ActivityNotFound。
         */
        @Volatile private var appsCacheAt = 0L
        @Volatile private var appsCache: List<Triple<String, String, String>> = emptyList()
        private val appsLock = Any()

        private fun allApps(ctx: ToolContext): List<Triple<String, String, String>> {
            val now = System.currentTimeMillis()
            if (now - appsCacheAt < 300_000L && appsCache.isNotEmpty()) return appsCache
            synchronized(appsLock) {
                if (now - appsCacheAt < 300_000L && appsCache.isNotEmpty()) return appsCache
                val pm = ctx.context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val rs = runCatching { pm.queryIntentActivities(intent, 0) }
                    .getOrDefault(emptyList())
                val out = ArrayList<Triple<String, String, String>>(rs.size)
                for (ri in rs) {
                    val ai = ri.activityInfo ?: continue
                    val p = ai.packageName ?: continue
                    if (p == ctx.context.packageName) continue
                    if (!ai.enabled) continue
                    val label = runCatching { ai.loadLabel(pm)?.toString() ?: p }.getOrDefault(p)
                    out.add(Triple(label, p, ai.name ?: ""))
                }
                appsCache = out.distinctBy { it.second }.sortedBy { it.first.lowercase() }
                appsCacheAt = now
                return appsCache
            }
        }

        private fun listApps(ctx: ToolContext, query: String, limit: Int): JSONObject {
            val q = query.trim().lowercase()
            val cap = limit.coerceIn(1, 300)
            val rows = JSONArray()
            var n = 0
            for ((label, p, act) in allApps(ctx)) {
                if (q.isNotEmpty() && !label.lowercase().contains(q) && !p.lowercase().contains(q)) continue
                val row = JSONObject()
                row.put("package", p)
                row.put("label", label)
                row.put("activity", act)
                rows.put(row)
                n++
                if (n >= cap) break
            }
            val o = JSONObject()
            o.put("count", n)
            o.put("apps", rows)
            return o
        }

        private fun noChannel(): JSONObject = err(
            "NO_PRIVILEGED_CHANNEL",
            "虚拟屏需要 root 或已授权的 Shizuku（shell uid 才能创建承载其他应用的 VirtualDisplay）",
            "channel", VirtualDisplay.channelName(),
        )

        private fun jsonOf(m: Map<String, String>): JSONObject {
            val o = JSONObject()
            for ((k, v) in m) o.put(k.lowercase(), v)
            return o
        }
    }

    val ALL = listOf(tool)
}
