package com.soreverse.mcp.mcp

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.KeyEvent
import java.io.ByteArrayOutputStream
import com.soreverse.mcp.core.VirtualDisplay
import com.soreverse.mcp.core.VirtualDisplayJob
import com.soreverse.mcp.core.VirtualDisplayReport
import com.soreverse.mcp.core.VirtualDisplayScript
import com.soreverse.mcp.core.VirtualDisplayStream
import com.soreverse.mcp.core.VirtualDisplayTemplates
import com.soreverse.mcp.core.err
import com.soreverse.mcp.core.ok
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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

    /**
     * 工具回复的统一收口。
     *
     * VirtualDisplay 层用 `ok=false + error=<code字符串>` 表示失败，而 MCP 协议要求
     * `error` 是对象、`ok` 必须如实。原来各 action 直接 `ok(...)` 包一层，会把失败
     * 盖成 `ok=true` —— 脚本步骤的失败判断、`expect` 与失败现场截图全都因此失效。
     */
    private fun reply(r: JSONObject): JSONObject {
        if (r.optBoolean("ok", true)) return ok(r)
        val raw = r.opt("error")
        val code = when (raw) {
            is JSONObject -> raw.optString("code", "VDISPLAY_FAILED")
            else -> raw?.toString().orEmpty().ifBlank { "VDISPLAY_FAILED" }
        }
        r.put("ok", false)
        if (raw !is JSONObject) {
            r.put(
                "error",
                JSONObject().put("code", code).put("message", code).put("severity", "error")
                    .put("recoverable", true).put("retrySameArguments", false)
                    .put("diagnostics", JSONObject()),
            )
        }
        if (!r.has("nextActions")) r.put("nextActions", JSONArray())
        return r
    }

    /** 虚拟屏总开关关闭时仍放行的 action：查询类 + 清理类（停脚本/停监听/停屏），不产生特权动作。 */
    private val DISABLED_STILL_ALLOWED = setOf(
        "status", "diag", "info", "log", "templates", "stream",
        "jobs", "jobget", "jobstatus", "joblog", "jobstop", "jobrm",
        "watchlist", "watchrm", "watchtoggle", "stop",
    )

    private val tool: ToolHandler = object : ToolHandler {
        override val meta = ToolMeta(
            "taffy_vdisplay",
            "【虚拟屏·后台跑 App】在设备上创建一块隐藏虚拟屏（shell/root 身份，VirtualDisplay），把任意应用启动到这块屏上并注入点击/滑动/按键/文本，再把画面截图回传 —— 全程不占用用户正在用的主屏。action=status 查状态；stream 查实时帧流状态（是否运行/帧率/镜像或兜底/镜像失败原因/虚拟屏宽高/是否降载 throttled/上次错误）；start/stop 启停；launch 投放应用到虚拟屏（可指定 Activity，不指定则用 launcher；只在虚拟屏里起新任务，绝不把手机切到该应用前台）；tap/swipe/key/text 注入操作（坐标空间与截图一致，等于主屏分辨率；key 传 keyCode 或按键名 back/home/enter/del/tab/space 等）；scroll 按方向滚动（up/down/left/right，免坐标，可 times 连滑）；activity 查虚拟屏当前前台组件（pkg/activity，一次 dumpsys）；ui/uilist/taptext/waittext 在 Android 11+ 按 display 抓无障碍层级（读的是虚拟屏而不是主屏）；taptext 按文字/资源 ID 点击（坐标由无障碍层级现算，不用写死；nth 选第几个，wait 先等它出现再点）；waittext 等某段文字出现（可 tap=true 出现即点）；waitgone 等某段文字消失（等「加载中」遮罩退场）；ui 不带文字时返回当前页面节点清单（文本/描述/资源ID/坐标/是否可点，uilist 等价）；shot 截图并回传本地文件；park/takeover 搬回主屏；reclaim 把掉到主屏/别的屏的该包任务搬回虚拟屏；where/apps/tasks 查询；snapshot=状态+任务一次取；screenon/wake 绕过锁屏息屏；anim 关闭系统动画缩放加速自动化（可恢复）；until=等画面变化/等稳定/等某 Activity 成为前台/等某文字消失（gone，文字给 value；一次调用替掉多次往返）；float=在其他应用之上开虚拟屏悬浮小窗（实时画面 + 拖动/缩放/点按操作；标题栏双击最大化、长按调透明度、贴边自动吸附，floatOn=false 关闭）；flow=一次串行多步。**后台自动化**：jobsave 保存脚本（步骤可含 action=tool 调其它工具，如日志/抓包/文件）、jobs/jobget/jobrm 管理、jobrun 后台执行（默认立即返回 runId，不需要停留在任何页面；intervalSec/rounds/keepGoing 可做周期巡检）；**事件触发**：watchadd 监听 logcat 关键字（命中新行且不在冷却期就自动 jobrun 指定脚本）、watchlist/watchrm/watchtoggle 管理（App 进程存活时生效，不抢占正在跑的脚本）、jobstatus/joblog/jobstop 查询与停止、templates 内置模板（probe/triage/cold-start）。虚拟屏不需要被看着：脚本在后台跑，页面关掉也继续。可在「设置 → 虚拟屏」的「启用虚拟屏」开关整体关闭（关闭后本工具不广告，调用返回 VDISPLAY_DISABLED）。需要 root 或已授权的 Shizuku。",
            "Hidden virtual display: create a shell/root-owned VirtualDisplay, launch any app onto it, inject taps/swipes/keys/text and capture screenshots without touching the user's foreground screen. action=status reports state; start/stop manage the display; launch puts an app (optional explicit activity, else its launcher) onto the virtual display only — it always creates the task there and never brings the app to the phone's foreground; tap/swipe/key/text inject input (same coordinate space as screenshots = main display size); scroll swipes by direction without coordinates (up/down/left/right, times=N to repeat); activity reports the current foreground component (pkg/activity) on the virtual display; on Android 11+ ui/uilist/taptext/waittext dump the accessibility tree per display (the virtual display, not the phone screen); taptext taps by text/content-desc/resource-id using bounds from that tree (nth picks the Nth match; wait seconds waits for it first); waittext waits until a text appears (tap=true taps it when found); waitgone waits until a text disappears (e.g. a loading overlay); until=gone does the same as a conditional wait (value=text); ui without text returns the visible text nodes with coordinates and a clickable flag; shot captures and returns a local file (inline=true also returns base64); park moves the task back to the main display in the background, takeover moves it back and brings it to front, reclaim moves a task that ended up on the main display back onto the virtual display; where tells which display a package is on; apps lists launchable apps; diag/info/log are diagnostics. Requires root or granted Shizuku.",
            "runtime",
            ToolClass.EXTRA,
            heavy = false,
        ) {
            objectSchema(props {
                "action".oneOf(
                    "status (默认) | start | stop | open | launch | tap | swipe | key | text | shot | park | takeover | reclaim | where | apps | info | diag | log | deploy | tasks | parktask | longpress | doubletap | wait | record | snapshot | screenon | wake | ime | flow（open=启动+投放+等首帧+截图；wait=设备侧等画面变化；snapshot=状态+任务一次取；screenon=保持亮屏绕过锁屏；flow=一次调用执行多步）| float（悬浮小窗：floatOn=true 开/false 关）",
                    "status", "stream", "start", "stop", "launch", "tap", "swipe", "key", "text",
                    "shot", "park", "takeover", "reclaim", "where", "apps", "info", "diag", "log", "deploy", "open",
                    "tasks", "parktask", "longpress", "doubletap", "wait", "record",
                    "snapshot", "screenon", "wake", "anim", "ime", "flow", "until", "float",
                    "jobsave", "jobs", "jobget", "jobrun", "jobstatus", "joblog", "jobstop", "jobrm", "templates",
                    "jobreport", "assert", "ui", "uilist", "taptext", "waittext", "waitgone", "watchadd", "watchlist", "watchrm", "watchtoggle",
                    "scroll", "activity",
                )
                "pkg" str "包名（launch/where/tap/swipe/key/text/shot/reclaim 的可选目标；注入类动作只会打到虚拟屏自己的显示器，绝不会退回主屏）"
                "activity" str "launch: Activity 类名（不含包名）；留空则解析 launcher"
                "x" int "tap: 横坐标"
                "y" int "tap: 纵坐标"
                "x1" int "swipe: 起点横坐标"
                "y1" int "swipe: 起点纵坐标"
                "x2" int "swipe: 终点横坐标"
                "y2" int "swipe: 终点纵坐标"
                "durationMs" int "swipe: 滑动时长（默认 300）"
                "dir" str "scroll: 手指滑动方向 up|down|left|right（up = 内容向下翻，看后面的内容）"
                "amount" num "scroll: 滑动距离占屏高（上下）或屏宽（左右）的比例（0.05~0.9，默认 0.5）"
                "times" int "scroll: 连续滑几次（1~10，默认 1）"
                "keyCode" int "key: Android keycode（如 4=BACK、3=HOME）；与 key（按键名）二选一，keyCode 优先"
                "key" str "key: 按键名（back / home / enter / del / tab / space / esc / up / down / left / right / menu / search / recent / power / volume_up / volume_down / mute / page_up / page_down / move_home / move_end，或单个字母/数字）；比记 keycode 方便"
                "text" str "text: 要输入的文本（input text 仅支持 ASCII）"
                "nth" int "taptext/waittext: 同名控件出现多次时点第几个（默认 1）"
                "tap" bool "waittext: 找到后直接点击（默认 false）"
                "wait" int "taptext: 先等该文字出现再点（秒，0=不等直接点）"
                "lines" int "log: 尾部行数（默认 30）"
                "inline" bool "shot: 同时返回 base64（≤512KB 整张；更大时给 ≤540px JPEG 缩略图 thumbnailBase64，服务端仍以文件为主）"
                "query" str "apps: 按包名/应用名过滤"
                "limit" int "apps: 返回条数（默认 60）"
                "settleMs" int "open: 投放后等待首帧的毫秒数（默认 800）"
                "force" bool "shot: 跳过 md5 去重，强制返回画面（默认 false）"
                "taskId" int "parktask: 要搬回主屏的任务 id（来自 tasks）"
                "mode".oneOf("record: start (默认) | stop | state（查询设备侧是否正在录）", "start", "stop", "state")
                "timeoutSec" int "wait: 最多等多少秒（默认 20，上限 30）；record: 录制时长秒数（默认 60，上限 180）"
                "bitRate" int "record: 码率（默认 4000000）"
                "stayOn" bool "screenon: true 保持亮屏（默认），false 恢复系统设置"
                "animOn" bool "anim: true（默认）= 关闭系统动画缩放（0）加速/稳定自动化（原值保存，stop 或 anim=false 恢复）；false = 恢复原值"
                "floatOn" bool "float: true（默认）= 在其他应用之上开出虚拟屏悬浮小窗（实时画面、可拖动/缩放/直接点按操作，需悬浮窗权限）；false = 关闭小窗"
                "streamProfile" str "stream: 帧流预设 saver（省流 15fps·360px）| balanced（均衡 30fps·540px）| sharp（清晰 60fps·720px）；给出则保存并返回生效预设（页面与小窗共用），非法值报错"
                "note" str "jobrun: 备注（写进任务历史摘要，如触发来源「日志触发」）"
                "steps" arr "flow/jobsave: 步骤数组，每项是一个参数对象（含 action 与参数）。flow 最多 20 步；jobsave 最多 200 步。步骤里 action=tool 可调其它工具（给 name 与 args）；另有 set/assert(file|size|text|pixel|notBlack|luma|ui)/expect(want=ok|fail|found|notfound)/repeat/sleep(ms|sec) 由编排层处理"
                "until".oneOf("until: change (默认，等画面变化) | stable (等画面稳定) | activity (等某 Activity 成为前台) | gone (等某段文字从界面消失)", "change", "stable", "activity", "gone")
                "stableMs" int "until=stable: 连续静止多少毫秒算稳定（默认 700）"
                "value" str "until=activity: 目标 Activity 类名尾段（如 MainActivity）；留空表示只要是该包在前台即可"
                "jobId" str "jobrun/jobget/jobrm: 脚本 id（jobsave 时给则覆盖同名 id）"
                "jobName" str "jobsave/jobrun: 脚本名称（jobrun 可用名字代替 id）"
                "maxSec" int "jobrun: 总时长上限秒（默认 600，上限 3600）；周期运行时给足（覆盖全部轮次）"
                "runId" str "jobstatus/joblog: 运行 id（留空取当前）"
                "sinceSeq" int "joblog: 只取该序号之后的新日志（增量拉取，默认 0=全部）"
                "waitSec" int "jobrun: 同步等待秒数（默认 0=立即返回 runId，异步后台跑）"
                "template" str "jobrun: 直接用内置模板跑（probe | triage | cold-start），需同时给 pkg"
                "autoStop" bool "jobrun: 脚本结束后自动 stop 虚拟屏（释放屏与保持亮屏，默认 false）"
                "retry" int "jobrun: 整段失败后重试次数（0~3，默认 0）。失败常常是冷启动慢"
                "intervalSec" int "jobrun: 周期运行间隔秒（0=单次，默认 0）。配合 rounds 做定时巡检：每轮从第一步重新跑；watchadd: 取 logcat 检查间隔秒（默认 5）"
                "rounds" int "jobrun: 周期运行总轮数（默认 1；0=不限直到 jobstop 或 maxSec）"
                "keepGoing" bool "jobrun: 某一轮失败后是否继续下一轮（默认 false=失败即停）"
                "keyword" str "watchadd: 监听 logcat 关键字（不区分大小写；命中新行即触发脚本）"
                "cooldownSec" int "watchadd: 触发后的冷却秒数（默认 30，期间不重复触发）"
                "watchId" str "watchrm/watchtoggle: 监听 id（来自 watchlist）"
                "enabled" bool "watchtoggle: 显式设为启用/停用（不传则翻转当前状态）"
                "type".oneOf("assert: file (默认) | size | text | pixel | notBlack | luma | ui", "file", "size", "text", "pixel", "notBlack", "luma", "ui")
                "contains" str "assert type=text/ui、ui、waitgone: 要匹配的文本（waitgone = 等它从界面上消失）"
                "color" str "assert type=pixel: 期望颜色 RRGGBB"
                "tolerance" int "assert type=pixel: 颜色容差（默认 24）"
                "minBytes" int "assert type=size: 最小字节数"
                "minLuma" num "assert type=luma: 最小亮度均值（默认 10）"
                "vars" str "jobsave: 脚本变量（JSON 对象文本，键值都是字符串）。步骤里用 {{name}} 引用，另有内置 {{now}} {{date}} {{lastShot}} {{last}} {{lastOk}}"
            })
        }

        override fun handle(ctx: ToolContext, args: JSONObject): JSONObject {
            val action = args.optString("action", "status").ifBlank { "status" }
            val pkg = args.optString("pkg", "")
            val enabled = VirtualDisplay.isEnabled(ctx.context)
            if (!enabled && action !in DISABLED_STILL_ALLOWED) {
                return err(
                    "VDISPLAY_DISABLED",
                    "虚拟屏功能已关闭（设置 → 虚拟屏 的「启用虚拟屏」开关）。",
                    "action", action,
                    "nextActions" to JSONArray().put("打开 设置 → 虚拟屏，开启「启用虚拟屏」后重试"),
                )
            }
            return when (action) {
                "stream" -> {
                    val want = args.optString("streamProfile", "").trim().lowercase()
                    if (want.isNotEmpty() && VirtualDisplayStream.setProfile(ctx.context, want) == null) {
                        return err(
                            "INVALID_ARGUMENT", "未知帧流预设：$want（可选 saver / balanced / sharp）", "streamProfile", want,
                            "profiles" to JSONArray().apply { for (p in VirtualDisplayStream.PROFILES) put(p.key) },
                        )
                    }
                    val o = VirtualDisplayStream.status()
                    o.put("profile", VirtualDisplayStream.profile(ctx.context).key)
                    o.put(
                        "profiles",
                        JSONArray().apply {
                            for (p in VirtualDisplayStream.PROFILES) {
                                put(JSONObject().put("key", p.key).put("fps", p.fps).put("quality", p.quality).put("width", p.width))
                            }
                        },
                    )
                    reply(o)
                }
                "status" -> {
                    if (!enabled) {
                        reply(
                            JSONObject().put("ok", true).put("enabled", false).put("running", false)
                                .put("note", "virtual display disabled by settings"),
                        )
                    } else {
                        val st = VirtualDisplay.status(ctx.context)
                        if (!st.has("enabled")) st.put("enabled", true)
                        reply(st)
                    }
                }
                "start" -> {
                    if (!VirtualDisplay.available()) return noChannel()
                    val depl = VirtualDisplay.deploy(ctx.context)
                    if (depl["OK"] != "true") {
                        return err("DEPLOY_FAILED", "宿主部署失败：${depl["ERROR"] ?: depl["CHECK"] ?: depl}", "deploy", depl)
                    }
                    reply(VirtualDisplay.start(ctx.context))
                }
                "stop" -> reply(VirtualDisplay.stop(ctx.context))
                "deploy" -> {
                    val d = VirtualDisplay.deploy(ctx.context, force = true)
                    val o = jsonOf(d)
                    o.put("ok", d["OK"] == "true")
                    if (d["OK"] != "true") o.put("error", d["ERROR"] ?: d["CHECK"] ?: "deploy_failed")
                    reply(o)
                }
                "diag" -> reply(VirtualDisplay.diag(ctx.context))
                "info" -> reply(VirtualDisplay.info(ctx.context))
                "log" -> reply(VirtualDisplay.log(ctx.context, args.optInt("lines", 30)))
                "open" -> open(ctx, args)
                "launch" -> {
                    if (pkg.isBlank()) return err("ARGUMENT_REQUIRED", "launch 需要 pkg", "pkg", pkg)
                    reply(VirtualDisplay.launch(ctx.context, pkg, args.optString("activity", "")))
                }
                "where" -> reply(VirtualDisplay.where(ctx.context, pkg))
                "activity" -> reply(VirtualDisplay.activity(ctx.context, pkg))
                "tap" -> reply(VirtualDisplay.tap(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
                "swipe" -> reply(
                    VirtualDisplay.swipe(
                        ctx.context,
                        args.optInt("x1", -1), args.optInt("y1", -1),
                        args.optInt("x2", -1), args.optInt("y2", -1),
                        args.optInt("durationMs", 300), pkg,
                    )
                )
                "scroll" -> reply(
                    VirtualDisplay.scroll(
                        ctx.context,
                        args.optString("dir", "up"),
                        args.optDouble("amount", 0.5),
                        args.optInt("durationMs", 300),
                        args.optInt("times", 1),
                        pkg,
                    )
                )
                "key" -> {
                    // keyCode 优先；没给就按按键名解析（back/home/enter/del/tab/up/down/... 或单个字母/数字）
                    val code = args.optInt("keyCode", -1).takeIf { it > 0 }
                        ?: keyCodeByName(args.optString("key", ""))
                    if (code <= 0) {
                        return err(
                            "ARGUMENT_REQUIRED",
                            "key 需要 keyCode（如 4=BACK）或按键名 key（如 back / home / enter / del / tab / space）",
                            "keyCode", args.optInt("keyCode", -1),
                        )
                    }
                    reply(VirtualDisplay.key(ctx.context, code, pkg))
                }
                "text" -> {
                    val t = args.optString("text", "")
                    if (t.isEmpty()) return err("ARGUMENT_REQUIRED", "text 需要非空 text", "text", t)
                    reply(VirtualDisplay.text(ctx.context, t, pkg))
                }
                "shot" -> shot(ctx, args, pkg)
                "wait" -> wait(ctx, args, pkg)
                "tasks" -> ok(tasksJson(ctx))
                "parktask" -> reply(VirtualDisplay.parkTask(ctx.context, args.optInt("taskId", -1)))
                "longpress" -> reply(VirtualDisplay.longPress(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
                "doubletap" -> reply(VirtualDisplay.doubleTap(ctx.context, args.optInt("x", -1), args.optInt("y", -1), pkg))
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
                "float" -> {
                    val svc = com.soreverse.mcp.service.VirtualDisplayFloatService
                    val c = ctx.context
                    val want = if (args.has("floatOn")) args.optBoolean("floatOn", true) else true
                    if (want) {
                        if (!android.provider.Settings.canDrawOverlays(c)) {
                            reply(JSONObject().put("ok", false).put("error", "overlay_permission_required"))
                        } else {
                            val started = svc.start(c, pkg)
                            reply(JSONObject().put("ok", started).put("running", svc.isRunning).put("overlayGranted", true))
                        }
                    } else {
                        svc.stop(c)
                        reply(JSONObject().put("ok", true).put("running", false))
                    }
                }
                "screenon" -> reply(VirtualDisplay.screenOn(ctx.context, args.optBoolean("stayOn", true)))
                "anim" -> reply(VirtualDisplay.anim(ctx.context, args.optBoolean("animOn", true)))
                "wake" -> reply(VirtualDisplay.wake(ctx.context))
                "ime" -> ok(JSONObject().put("ime", VirtualDisplay.currentIme(ctx.context)))
                "flow" -> flow(ctx, args)
                "until" -> until(ctx, args, pkg)
                "jobsave" -> jobSave(ctx, args, pkg)
                "jobs" -> {
                    val arr = JSONArray()
                    for (j in VirtualDisplayJob.list(ctx.context)) arr.put(j.toJson())
                    ok(JSONObject().put("count", arr.length()).put("jobs", arr))
                }
                "jobget" -> {
                    val j = VirtualDisplayJob.get(ctx.context, args.optString("jobId", ""))
                        ?: return err("JOB_NOT_FOUND", "找不到脚本", "jobId", args.optString("jobId", ""))
                    ok(j.toJson().put("steps", JSONArray(j.steps)).put("pkg", j.pkg))
                }
                "jobrun" -> jobRun(ctx, args)
                "jobstatus" -> ok(VirtualDisplayJob.status(args.optString("runId", ""), ctx.context))
                "joblog" -> ok(
                    VirtualDisplayJob.logs(
                        args.optString("runId", ""),
                        args.optLong("sinceSeq", 0L),
                        args.optInt("limit", 120),
                    ),
                )
                "jobstop" -> ok(JSONObject().put("stopped", VirtualDisplayJob.stop()))
                "jobrm" -> {
                    val id = args.optString("jobId", "")
                    if (id.isBlank()) return err("ARGUMENT_REQUIRED", "jobrm 需要 jobId", "jobId", id)
                    ok(JSONObject().put("removed", VirtualDisplayJob.remove(ctx.context, id)))
                }
                "templates" -> ok(JSONObject().put("templates", VirtualDisplayTemplates.list()))
                "jobreport" -> {
                    val wantJob = args.optString("jobId", "")
                    var rid = args.optString("runId", "").ifBlank {
                        if (wantJob.isNotBlank()) {
                            VirtualDisplayReport.latestRunId(ctx.context, wantJob).orEmpty()
                        } else {
                            VirtualDisplayJob.status("").optString("runId")
                        }
                    }
                    if (rid.isBlank()) {
                        // 进程重启 / 多次运行后内存里的 last 已不是想要的：直接按磁盘上最新的报告兜底
                        val disk = VirtualDisplayReport.latestRunIdAny(ctx.context).orEmpty()
                        if (disk.isNotBlank()) rid = disk
                    }
                    if (rid.isBlank()) return err("NO_RUN", "还没有运行记录")
                    val md = VirtualDisplayReport.read(ctx.context, rid)
                        ?: return err("REPORT_NOT_FOUND", "找不到报告（运行记录可能已被清理）", "runId", rid)
                    val f = File(ctx.context.filesDir, "vd-jobs/runs/run-$rid.md")
                    // 报告里引用的截图 → 回传本地路径（存在才给），UI 可直接显示缩略图
                    val shotDir = VirtualDisplay.shotDir(ctx.context)
                    val shots = JSONArray()
                    for (n in VirtualDisplayReport.shotsInMarkdown(md)) {
                        val sf = File(shotDir, n)
                        shots.put(
                            JSONObject().put("name", n)
                                .put("path", if (sf.isFile) sf.absolutePath else "")
                                .put("bytes", if (sf.isFile) sf.length() else 0L),
                        )
                    }
                    ok(
                        JSONObject()
                            .put("runId", rid)
                            .put("file", f.absolutePath)
                            .put("markdown", md.take(12000))
                            .put("shots", shots),
                    )
                }
                "tool" -> runStep(ctx, args)
                "assert" -> assertStep(ctx, args)
                "ui" -> {
                    val n = args.optString("contains", "").ifBlank { args.optString("text", "") }
                    if (n.isBlank()) {
                        // 没给文字 = 要「这一屏上有什么」：返回节点清单（uilist）
                        reply(VirtualDisplay.uiList(ctx.context, pkg, args.optInt("limit", 60)))
                    } else {
                        reply(VirtualDisplay.uiContains(ctx.context, n, pkg))
                    }
                }
                "uilist" -> reply(VirtualDisplay.uiList(ctx.context, pkg, args.optInt("limit", 60)))
                "taptext" -> {
                    val n = args.optString("text", "")
                    if (n.isBlank()) return err("ARGUMENT_REQUIRED", "taptext 需要 text（要点的文字 / content-desc / resource-id）", "text", n)
                    val w = args.optInt("wait", 0)
                    val nth = args.optInt("nth", 1)
                    if (w > 0) {
                        reply(VirtualDisplay.waitText(ctx.context, n, w, nth, pkg, tap = true))
                    } else {
                        reply(VirtualDisplay.tapText(ctx.context, n, pkg, nth))
                    }
                }
                "waittext" -> {
                    val n = args.optString("text", "").ifBlank { args.optString("contains", "") }
                    if (n.isBlank()) return err("ARGUMENT_REQUIRED", "waittext 需要 text（要等它出现的文字 / content-desc / 资源 ID）", "text", n)
                    reply(
                        VirtualDisplay.waitText(
                            ctx.context, n, args.optInt("timeoutSec", 8), args.optInt("nth", 1), pkg,
                            tap = args.optBoolean("tap", false),
                        ),
                    )
                }
                "waitgone" -> {
                    val n = args.optString("text", "").ifBlank { args.optString("contains", "") }
                    if (n.isBlank()) return err("ARGUMENT_REQUIRED", "waitgone 需要 text（要等它消失的文字 / content-desc / 资源 ID）", "text", n)
                    reply(VirtualDisplay.waitGone(ctx.context, n, args.optInt("timeoutSec", 8), pkg))
                }
                "watchadd" -> {
                    val jid = args.optString("jobId", "")
                    val j = if (jid.isNotBlank()) VirtualDisplayJob.get(ctx.context, jid) else {
                        val nm = args.optString("jobName", "")
                        if (nm.isBlank()) null else VirtualDisplayJob.list(ctx.context).firstOrNull { it.name == nm }
                    }
                    if (j == null) return err("JOB_NOT_FOUND", "watchadd 需要存在的 jobId（或 jobName）", "jobId", jid)
                    val kw = args.optString("keyword", "").ifBlank { args.optString("text", "") }
                    if (kw.isBlank()) return err("ARGUMENT_REQUIRED", "watchadd 需要 keyword", "keyword", kw)
                    val w = VirtualDisplayWatch.add(
                        ctx.context, j.id, kw,
                        args.optInt("intervalSec", 5), args.optInt("cooldownSec", 30),
                    ) ?: return err("WATCH_ADD_FAILED", "监听创建失败（关键字为空或过长）", "keyword", kw)
                    ok(w.toJson())
                }
                "watchlist" -> {
                    val arr = JSONArray()
                    for (w in VirtualDisplayWatch.list(ctx.context)) arr.put(w.toJson())
                    if (arr.length() > 0) VirtualDisplayWatch.ensureStarted(ctx.context)
                    ok(JSONObject().put("count", arr.length()).put("watches", arr))
                }
                "watchrm" -> {
                    val wid = args.optString("watchId", "")
                    if (wid.isBlank()) return err("ARGUMENT_REQUIRED", "watchrm 需要 watchId", "watchId", wid)
                    ok(JSONObject().put("removed", VirtualDisplayWatch.remove(ctx.context, wid)))
                }
                "watchtoggle" -> {
                    val wid = args.optString("watchId", "")
                    if (wid.isBlank()) return err("ARGUMENT_REQUIRED", "watchtoggle 需要 watchId", "watchId", wid)
                    val want: Boolean? = if (args.has("enabled")) args.optBoolean("enabled", true) else null
                    val w = VirtualDisplayWatch.toggle(ctx.context, wid, want)
                        ?: return err("WATCH_NOT_FOUND", "找不到监听", "watchId", wid)
                    ok(w.toJson())
                }
                "park" -> reply(VirtualDisplay.park(ctx.context))
                "takeover" -> reply(VirtualDisplay.takeover(ctx.context))
                "reclaim" -> reply(VirtualDisplay.reclaim(ctx.context, pkg))
                "apps" -> ok(listApps(ctx, args.optString("query", ""), args.optInt("limit", 60)))
                else -> err("UNKNOWN_ACTION", "未知 action: $action", "action", action)
            }
        }

        /**
         * 条件等待：把「操作 → sleep → 截图 → 再看一眼」压成一次调用。
         *
         * 三种判据各有适用面：
         *  - activity：等某个页面真的成为前台（dumpsys 一次 30~60ms，最便宜）；
         *  - stable：等画面不再变化（截图 md5 比对，适合「加载完就静止」的页面）；
         *  - change：等画面**开始**变化（点完按钮验证「有没有反应」）。
         */
        private fun until(ctx: ToolContext, args: JSONObject, pkg: String): JSONObject {
            val what = args.optString("until", "change").ifBlank { "change" }
            val t = args.optInt("timeoutSec", 12)
            val inline = args.optBoolean("inline", false)
            return when (what) {
                "activity" -> reply(VirtualDisplay.waitAct(ctx.context, pkg, args.optString("value", ""), t))
                "gone" -> {
                    // 等某段文字从界面上消失（等「加载中」遮罩退场），与 waitgone 同一实现
                    val n = args.optString("value", "").ifBlank { args.optString("contains", "") }
                    if (n.isBlank()) return err("ARGUMENT_REQUIRED", "until=gone 需要 value（要等它消失的文字）", "value", n)
                    reply(VirtualDisplay.waitGone(ctx.context, n, t, pkg))
                }
                "stable" -> {
                    val f = VirtualDisplay.waitStable(ctx.context, pkg, t, args.optInt("stableMs", 700))
                        ?: return err("WAIT_FAILED", "等待失败：显示器未运行或截图不可用", "pkg", pkg)
                    // 设备侧已判定稳定但整帧回传/落盘失败：与「画面一直在变」是两回事，必须分开报
                    if (f.reason.isNotBlank()) {
                        return err(
                            "WAIT_SHOT_FAILED",
                            "画面已稳定，但截图回传失败（${f.reason}）：检查设备存储与特权通道后重试",
                            "pkg", pkg,
                        )
                    }
                    val o = JSONObject().put("stable", f.changed)
                    f.shot?.let { o.put("shot", shotJson(it, inline)) }
                    if (!f.changed) o.put("hint", "超时内画面一直在变（仍有动画/视频），可加大 timeoutSec 或改用 until=activity")
                    ok(o)
                }
                "change" -> {
                    val f = VirtualDisplay.waitFrame(ctx.context, pkg, t)
                        ?: return err("WAIT_FAILED", "等待失败：显示器未运行或截图不可用", "pkg", pkg)
                    // 设备侧已判定画面变化但取图/回传失败：与「画面一直没变」必须分开报
                    if (f.reason.isNotBlank()) {
                        return err(
                            "WAIT_SHOT_FAILED",
                            "画面已变化，但截图回传失败（${f.reason}）：检查设备存储与特权通道后重试",
                            "pkg", pkg,
                        )
                    }
                    val o = JSONObject().put("changed", f.changed)
                    f.shot?.let { o.put("shot", shotJson(it, inline)) }
                    if (!f.changed) o.put("hint", "超时内画面没有变化（可能是静态页，或操作没生效）")
                    ok(o)
                }
                else -> err("UNKNOWN_UNTIL", "until 只支持 change / stable / activity / gone", "until", what)
            }
        }

        /**
         * 断言：本地判据（file/size/text/pixel/notBlack/luma）走 [VirtualDisplayScript]，
         * `ui` 需要设备侧 dump（`uiautomator`），所以放在工具层。
         */
        /**
         * 失败现场：自动补一张截图（截图本身失败就忽略），事后能直接看出卡在哪一屏，
         * 而不是只有一行错误码。截图类步骤失败不需要再截（本来就是截不到）。
         */
        private val noCrashShotActions = setOf("shot", "status", "snapshot", "tasks", "log", "ui")

        private fun withCrashShot(ctx: ToolContext, r: JSONObject, action: String = ""): JSONObject {
            if (r.optBoolean("ok", false)) return r
            if (action in noCrashShotActions) return r
            runCatching {
                VirtualDisplay.shot(ctx.context, "", force = true)?.shot?.let {
                    r.put("shot", shotJson(it, false))
                }
            }
            return r
        }

        private fun assertStep(ctx: ToolContext, step: JSONObject): JSONObject {
            val type = step.optString("type", "file").ifBlank { "file" }
            if (type.equals("ui", true)) {
                val needle = step.optString("contains").ifBlank { step.optString("text") }
                if (needle.isBlank()) return err("ARGUMENT_REQUIRED", "ui 断言需要 contains", "contains", "")
                val r = VirtualDisplay.uiContains(ctx.context, needle, step.optString("pkg"))
                if (!r.optBoolean("ok", true)) {
                    // no_display / no_privileged_channel 不是「dump 失败」：原来一律报 UI_DUMP_FAILED，
                    // 会让人误以为是 ROM 不支持 uiautomator
                    val code = r.optString("error").ifBlank { "VDISPLAY_FAILED" }
                    if (code == "dump_failed" || code == "dump_empty") {
                        return err(
                            "UI_DUMP_FAILED", "界面层级 dump 失败（部分 ROM 不支持）",
                            "pkg", step.optString("pkg"), "cause" to code,
                        )
                    }
                    return err(
                        code.uppercase(),
                        when (code) {
                            "no_display" -> "虚拟屏未运行（先 action=start）"
                            "no_privileged_channel" -> "没有 root / Shizuku 通道"
                            "needle_required" -> "ui 断言需要 contains"
                            else -> "界面查询失败：$code"
                        },
                        "pkg", step.optString("pkg"),
                    )
                }
                return if (r.optBoolean("found", false)) {
                    ok(JSONObject().put("detail", "界面含「${needle.take(40)}」"))
                } else {
                    err("ASSERT_FAILED", "界面未找到「${needle.take(40)}」", "contains", needle)
                }
            }
            val (okA, msgA) = VirtualDisplayScript.evalAssert(step, VirtualDisplay.shotDir(ctx.context))
            return if (okA) {
                ok(JSONObject().put("detail", msgA))
            } else {
                err("ASSERT_FAILED", msgA, "path", step.optString("path"))
            }
        }

        private fun jobSave(ctx: ToolContext, args: JSONObject, pkg: String): JSONObject {
            val steps = args.optJSONArray("steps")
                ?: return err("ARGUMENT_REQUIRED", "jobsave 需要 steps 数组", "steps", null)
            val job = VirtualDisplayJob.save(
                ctx.context,
                args.optString("jobName", ""),
                pkg,
                steps.toString(),
                args.optString("jobId", ""),
                args.optJSONObject("vars")?.toString() ?: args.optString("vars").ifBlank { "{}" },
            ) ?: return err(
                "JOB_SAVE_FAILED",
                "保存失败：steps 必须是 1~${VirtualDisplayJob.MAX_STEPS} 个步骤的 JSON 数组",
                "steps", null,
            )
            return ok(job.toJson())
        }

        /**
         * 后台执行脚本。
         *
         * 默认立即返回 runId（异步）—— 虚拟屏不需要被看着，页面可以关、App 可以退到后台，
         * 脚本继续跑。需要「这一轮等它跑完」时才传 waitSec。
         */
        private fun jobRun(ctx: ToolContext, args: JSONObject): JSONObject {
            val tpl = args.optString("template", "")
            val id = args.optString("jobId", "")
            val job = if (tpl.isNotBlank()) {
                val tPkg = args.optString("pkg", "")
                if (tPkg.isBlank()) return err("ARGUMENT_REQUIRED", "template 需要同时给 pkg", "pkg", tPkg)
                val steps = VirtualDisplayTemplates.materialize(tpl, tPkg)
                    ?: return err("TEMPLATE_NOT_FOUND", "没有这个模板：$tpl", "template", tpl)
                VirtualDisplayJob.save(ctx.context, "模板·$tpl", tPkg, steps.toString(), "tpl-$tpl")
                    ?: return err("JOB_SAVE_FAILED", "模板脚本保存失败", "template", tpl)
            } else if (id.isNotBlank()) {
                VirtualDisplayJob.get(ctx.context, id)
            } else {
                val name = args.optString("jobName", "")
                if (name.isBlank()) {
                    return err("ARGUMENT_REQUIRED", "jobrun 需要 jobId 或 jobName", "jobId", id)
                }
                VirtualDisplayJob.list(ctx.context).firstOrNull { it.name == name }
            } ?: return err("JOB_NOT_FOUND", "找不到脚本（先用 jobs 看看有哪些）", "jobId", id)
            val effJob = if (args.optBoolean("autoStop", false)) {
                val arr = runCatching { JSONArray(job.steps) }.getOrDefault(JSONArray())
                val lastAction = arr.optJSONObject(arr.length() - 1)?.optString("action")
                if (lastAction != "stop") arr.put(JSONObject().put("action", "stop"))
                job.copy(steps = arr.toString())
            } else {
                job
            }
            val overrides = LinkedHashMap<String, String>()
            val varsObj = args.optJSONObject("vars")
            if (varsObj != null) {
                for (k in varsObj.keys()) overrides[k] = varsObj.optString(k)
            } else {
                runCatching {
                    val o = JSONObject(args.optString("vars").ifBlank { "{}" })
                    for (k in o.keys()) overrides[k] = o.optString(k)
                }
            }
            args.optString("pkg").takeIf { it.isNotBlank() }?.let { overrides.putIfAbsent("pkg", it) }
            val r = VirtualDisplayJob.start(
                ctx.context,
                effJob,
                args.optInt("maxSec", 600).coerceIn(30, 3600) * 1000L,
                args.optInt("retry", 0),
                overrides,
                args.optInt("intervalSec", 0),
                args.optInt("rounds", 1),
                args.optBoolean("keepGoing", false),
                args.optString("note", "").take(120),
            ) { step -> runStep(ctx, step) }
            if (!r.optBoolean("ok", false)) return r
            val runId = r.optString("runId")
            val waitSec = args.optInt("waitSec", 0)
            if (waitSec <= 0) return ok(r.put("hint", "已转入后台执行。用 jobstatus / joblog 轮询，jobstop 停止。"))
            val deadline = System.currentTimeMillis() + waitSec.coerceIn(1, 120) * 1000L
            while (System.currentTimeMillis() < deadline) {
                val st = VirtualDisplayJob.status(runId, ctx.context)
                if (!st.optBoolean("running", false)) {
                    return ok(
                        st.put("waited", true)
                            .put("log", VirtualDisplayJob.logs(runId, 0L, 60).optJSONArray("lines")),
                    )
                }
                runCatching { Thread.sleep(400) }
            }
            return ok(
                VirtualDisplayJob.status(runId, ctx.context).put("waited", false)
                    .put("hint", "等待超时但脚本仍在后台运行；用 jobstatus/joblog 继续查，或 jobstop 停止。"),
            )
        }

        /**
         * 执行单个步骤。执行器在 core 层（[VirtualDisplayJob]），这里负责「步骤语义」：
         *  - `action=tool`：转发给别的工具（日志/抓包/文件/导出），这是「脚本驱动整个工具集」的入口；
         *  - 其它 action：就是本工具的普通 action，直接递归 [handle]。
         * 禁止在步骤里再启动脚本（自嵌套会让「谁在跑」变得无法解释）。
         */
        private fun runStep(ctx: ToolContext, step: JSONObject): JSONObject {
            val a = step.optString("action", "status").ifBlank { "status" }
            if (a == "tool") {
                val name = step.optString("name", "")
                if (name.isBlank()) return err("ARGUMENT_REQUIRED", "tool 步骤需要 name", "name", name)
                if (name == "taffy_vdisplay" || name == "taffy_agent_run") {
                    return err("STEP_FORBIDDEN", "脚本步骤里不能再调用 $name", "name", name)
                }
                val handler = ToolCatalog.byName[name]
                    ?: return err("TOOL_NOT_FOUND", "没有这个工具：$name", "name", name)
                val sub = step.optJSONObject("args") ?: JSONObject()
                val r = runCatching { handler.handle(ctx, sub) }.getOrElse {
                    err("TOOL_STEP_FAILED", it.message ?: "工具步骤失败", "name", name)
                }
                return withCrashShot(ctx, r)
            }
            if (a == "jobrun" || a == "jobstop" || a == "jobsave" || a == "jobrm" || a == "jobs") {
                return err("STEP_FORBIDDEN", "脚本步骤不能调用 $a", "action", a)
            }
            return withCrashShot(ctx, handle(ctx, step), a)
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
            if (frame.reason.isNotBlank()) {
                return err("WAIT_SHOT_FAILED", "画面已变化，但截图回传失败（${frame.reason}）：检查设备存储与特权通道后重试", "pkg", pkg)
            }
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
                val r = VirtualDisplay.recordStop(ctx.context)
                return if (r.optBoolean("ok", false)) ok(r)
                else reply(r)
            }
            if (mode == "state") {
                return ok(VirtualDisplay.recordState(ctx.context))
            }
            val secs = args.optInt("timeoutSec", 60).coerceIn(5, 180)
            return reply(VirtualDisplay.recordStart(ctx.context, secs, args.optInt("bitRate", 4_000_000)))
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
                    // 大图（1080p PNG 常 1~3MB）整张内联会撑爆 MCP 响应：补一张 ≤540px 的 JPEG 缩略图，
                    // 模型能直接「看见」这一屏，而不是只拿到一个文件路径。
                    // 先只读尺寸再按 inSampleSize 采样解码（缩略图最大 540 宽，原图直接解是 8MB 位图）。
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val srcW = bounds.outWidth
                    val maxW = 540
                    if (srcW > 0) {
                        var sample = 1
                        while (srcW / (sample * 2) >= maxW) sample *= 2
                        val bmp = runCatching {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                        }.getOrNull()
                        if (bmp != null) {
                            val tw = if (bmp.width > maxW) maxW else bmp.width
                            val th = if (bmp.width > maxW) (bmp.height.toLong() * maxW / bmp.width).toInt() else bmp.height
                            val small = if (tw != bmp.width) Bitmap.createScaledBitmap(bmp, tw, th.coerceAtLeast(1), true) else bmp
                            val bos = ByteArrayOutputStream()
                            if (small.compress(Bitmap.CompressFormat.JPEG, 78, bos)) {
                                val tb = bos.toByteArray()
                                if (tb.size <= 400 * 1024) {
                                    o.put("thumbnailWidth", tw)
                                    o.put("thumbnailHeight", small.height)
                                    o.put("thumbnailMime", "image/jpeg")
                                    o.put("thumbnailBase64", android.util.Base64.encodeToString(tb, android.util.Base64.NO_WRAP))
                                }
                            }
                            if (small !== bmp) small.recycle()
                            bmp.recycle()
                        }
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
                val innerAction = step.optString("action", "status")
                if (innerAction == "sleep") {
                    // 固定等待（与脚本编排层 sleep 同语义：ms 优先，否则 sec）
                    val rawMs = step.optLong("ms", 0L)
                    val ms = (if (rawMs > 0) rawMs else step.optLong("sec", 1L) * 1000L).coerceIn(0L, 60_000L)
                    runCatching { Thread.sleep(ms) }
                    results.put(JSONObject().put("index", i).put("action", "sleep").put("ok", true).put("ms", ms))
                    continue
                }
                if (innerAction == "flow" || innerAction in setOf("jobrun", "jobstop", "jobsave", "jobrm", "jobs")) {
                    // 嵌套 flow / 脚本嵌套会把「谁在跑」变成无法解释的状态
                    failedAt = i
                    results.put(
                        JSONObject().put("index", i).put("ok", false).put("error", "nested_flow_forbidden")
                            .put("action", innerAction),
                    )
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
            if (steps.length() > n) o.put("truncated", steps.length() - n)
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
                    return reply(
                        JSONObject().put("stage", "start").put("result", s)
                            .put("ok", false).put("error", s.optString("error").ifBlank { "start_failed" }),
                    )
                }
                started = true
            }
            val l = VirtualDisplay.launch(ctx.context, pkg, args.optString("activity", ""))
            if (!l.optBoolean("ok", false)) {
                return reply(
                    JSONObject().put("stage", "launch").put("result", l)
                        .put("ok", false).put("error", l.optString("error").ifBlank { "launch_failed" }),
                )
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
         * 可启动应用清单（30 分钟进程内缓存）。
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
            if (now - appsCacheAt < 1_800_000L && appsCache.isNotEmpty()) return appsCache
            synchronized(appsLock) {
                if (now - appsCacheAt < 1_800_000L && appsCache.isNotEmpty()) return appsCache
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

/** 按键名 → Android KeyEvent keycode（未知/空返回 -1）。`keyCode` 也可直接传数字。 */
private fun keyCodeByName(raw: String): Int {
    val k = raw.trim().lowercase().replace("keycode_", "").replace('-', '_').replace(' ', '_')
    if (k.isEmpty()) return -1
    if (k.length == 1) {
        val c = k[0]
        if (c in '0'..'9') return KeyEvent.KEYCODE_0 + (c - '0')
        if (c in 'a'..'z') return KeyEvent.KEYCODE_A + (c - 'a')
    }
    return when (k) {
        "back" -> KeyEvent.KEYCODE_BACK
        "home" -> KeyEvent.KEYCODE_HOME
        "enter", "return", "ok" -> KeyEvent.KEYCODE_ENTER
        "del", "delete", "backspace" -> KeyEvent.KEYCODE_DEL
        "forward_del", "forward_delete" -> KeyEvent.KEYCODE_FORWARD_DEL
        "tab" -> KeyEvent.KEYCODE_TAB
        "space" -> KeyEvent.KEYCODE_SPACE
        "esc", "escape" -> KeyEvent.KEYCODE_ESCAPE
        "up" -> KeyEvent.KEYCODE_DPAD_UP
        "down" -> KeyEvent.KEYCODE_DPAD_DOWN
        "left" -> KeyEvent.KEYCODE_DPAD_LEFT
        "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
        "center", "dpad_center" -> KeyEvent.KEYCODE_DPAD_CENTER
        "menu" -> KeyEvent.KEYCODE_MENU
        "search" -> KeyEvent.KEYCODE_SEARCH
        "recent", "app_switch", "overview" -> KeyEvent.KEYCODE_APP_SWITCH
        "power" -> KeyEvent.KEYCODE_POWER
        "volume_up", "vol_up" -> KeyEvent.KEYCODE_VOLUME_UP
        "volume_down", "vol_down" -> KeyEvent.KEYCODE_VOLUME_DOWN
        "mute", "volume_mute" -> KeyEvent.KEYCODE_VOLUME_MUTE
        "camera" -> KeyEvent.KEYCODE_CAMERA
        "move_home", "line_start" -> KeyEvent.KEYCODE_MOVE_HOME
        "move_end", "line_end" -> KeyEvent.KEYCODE_MOVE_END
        "page_up" -> KeyEvent.KEYCODE_PAGE_UP
        "page_down" -> KeyEvent.KEYCODE_PAGE_DOWN
        "play_pause", "media_play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        else -> -1
    }
}
