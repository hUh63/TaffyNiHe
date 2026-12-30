package com.soreverse.mcp

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.soreverse.mcp.core.UiTree
import com.soreverse.mcp.core.VdView
import com.soreverse.mcp.core.VdViewMode
import com.soreverse.mcp.core.VirtualDisplay
import com.soreverse.mcp.core.VirtualDisplayStream
import com.soreverse.mcp.core.VirtualDisplayJob
import com.soreverse.mcp.core.runCatchingCancellable
import com.soreverse.mcp.core.safeLaunch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 虚拟屏（隐藏 display）控制台。
 *
 * 交互设计目标：把「后台跑 App」做成可见、可操作的一件事 ——
 * 截图当遥控器用（点图 = tap、拖图 = swipe），状态与操作结果都在同一页，
 * 不需要去命令行或 MCP 客户端里拼参数。
 *
 * 所有特权 IO 都在 IO 线程执行；轮询只在本页可见时进行（离开组合即取消）。
 */
/**
 * perform() 里的「纯输入注入」动作：只改虚拟屏画面，不改状态快照里的运行态 / 包名 /
 * 任务栈 —— 做完不必再跑一次特权 snapshot（每次点击/滑动少等一次 shell exec）。
 */
private val VD_INPUT_ONLY_ACTIONS = setOf("tap", "swipe", "scroll", "key", "text", "taptext", "wait")

@Composable
internal fun VirtualDisplayPage(
    t: UiText,
    onOpenPermissions: () -> Unit = {},
    onDest: (SettingsDest) -> Unit = {},
    onOpenChat: () -> Unit = {},
) {
    val zh = t.zh
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val vdPrefs = remember { ctx.applicationContext.getSharedPreferences("vd_prefs", android.content.Context.MODE_PRIVATE) }
    // 记住上次使用的包名（跨进程）：重开页面不用重新选
    var pkg by rememberSaveable { mutableStateOf(runCatching { vdPrefs.getString("last_pkg", "") ?: "" }.getOrDefault("")) }
    var shot by remember { mutableStateOf<VirtualDisplay.Shot?>(null) }
    // 最近一帧画面放在 State 对象里：只给「画面区 / 全屏对话框」这些叶子读，
    // 不让顶层 composable 直接读值 —— 否则实时帧流 30~60fps 每帧都把整个页面重组一遍。
    val frameState = remember { mutableStateOf<Bitmap?>(null) }
    // 当前帧对应的「虚拟屏真实尺寸」：帧流帧是下采样的（maxWidth ≤ 540），触控坐标换算需要真实尺寸；
    // 而 VirtualDisplayStream.deviceWidth 是进程级静态量、停流即清零 —— 仍拿着旧下采样帧时会退回
    // 按位图尺寸换算（rx 从 2 变 1），点击整体缩到左上 1/4。所以 (dw, dh) 跟着帧一起记。
    var frameDw by remember { mutableIntStateOf(0) }
    var frameDh by remember { mutableIntStateOf(0) }
    // 所有写帧的地方都走这里：帧与它的设备尺寸必须同时更新（全尺寸帧/截图传 0 = 按位图尺寸）
    fun putFrame(b: Bitmap?, dw: Int = 0, dh: Int = 0) {
        frameDw = dw
        frameDh = dh
        frameState.value = b
    }
    var logs by remember { mutableStateOf("") }
    var showApps by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    var showTapText by remember { mutableStateOf(false) }
    var tapTextValue by rememberSaveable { mutableStateOf("") }
    var showNodes by remember { mutableStateOf(false) }
    var nodes by remember { mutableStateOf<List<UiTree.Node>>(emptyList()) }
    var nodesBusy by remember { mutableStateOf(false) }
    var nodesErr by remember { mutableStateOf("") }
    // 节点清单的筛选词（一屏 200 个节点时按文字/资源 ID 收窄）
    var nodesQuery by remember { mutableStateOf("") }
    var textValue by rememberSaveable { mutableStateOf("") }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var autoShot by rememberSaveable { mutableStateOf(false) }
    // 实时显示（设备侧推流帧流，回落单飞 md5 轮询）+ 帧率 / 抓帧路线读数
    var realtime by rememberSaveable { mutableStateOf(false) }
    var liveFps by remember { mutableStateOf(0) }
    var liveMode by remember { mutableStateOf("") }
    var liveNote by remember { mutableStateOf("") }
    // 帧流背压是否在生效（客户端主线程忙 → 已通知助手端暂停抓帧/编码）
    var liveThrottled by remember { mutableStateOf(false) }
    // 帧流预设（saver / balanced / sharp）：省流 15fps·360px / 均衡 30fps·540px / 清晰 60fps·720px
    var streamProfile by rememberSaveable {
        mutableStateOf(runCatching { VirtualDisplayStream.profile(ctx).key }.getOrDefault(VirtualDisplayStream.DEFAULT_PROFILE))
    }
    // 视图适配模式（fit 自适应 / fill 填满 / stretch 拉伸 / custom 自定义缩放平移），跨次打开记住
    var viewMode by rememberSaveable { mutableStateOf(runCatching { vdPrefs.getString("view_mode", "fit") ?: "fit" }.getOrDefault("fit")) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // 自定义视图大小（dp）：宽 0 = 铺满可用宽度；高默认 400dp。用户可自由改宽高，不只是比例。
    var viewW by rememberSaveable { mutableStateOf(runCatching { vdPrefs.getInt("view_w", 0) }.getOrDefault(0)) }
    var viewH by rememberSaveable { mutableStateOf(runCatching { vdPrefs.getInt("view_h", 400) }.getOrDefault(400)) }
    var floatOn by remember { mutableStateOf(runCatching { com.soreverse.mcp.service.VirtualDisplayFloatService.isRunning }.getOrDefault(false)) }
    // 帧流归属 token：只有本页能停自己开的流（另一处也在用帧流时不会被误停）
    val streamOwner = remember { Any() }
    var tasks by remember { mutableStateOf<List<VirtualDisplay.TaskRow>>(emptyList()) }
    var fullView by remember { mutableStateOf(false) }
    // 录制状态放进程内（同 VirtualDisplayRecord.on）：页面组合销毁后设备侧 screenrecord 仍在录，
    // 用 remember 会丢成「未录」→ 再点录制又起一个 screenrecord（rec.pid 被覆盖，旧进程成孤儿）。
    var recording by VirtualDisplayRecord.recording
    var recPath by VirtualDisplayRecord.recPath
    var stayOn by remember { mutableStateOf(false) }
    var recordOn by VirtualDisplayRecord.on
    var recSteps by VirtualDisplayRecord.steps
    var blackHint by remember { mutableStateOf(false) }
    /** 后台脚本进度（读进程内状态，零特权调用）。 */
    var jobBadge by remember { mutableStateOf("") }
    // 虚拟屏功能总开关（设置 → 虚拟屏）：关闭后本页只保留开关，轮询/截图/MCP/后台监听全部停掉
    var enabled by remember {
        mutableStateOf(runCatching { com.soreverse.mcp.core.SettingsStore(ctx.applicationContext).virtualDisplayEnabled }.getOrDefault(true))
    }
    val appFg = rememberAppForeground()

    LaunchedEffect(pkg) {
        if (pkg.isNotBlank()) runCatching { vdPrefs.edit().putString("last_pkg", pkg).apply() }
    }

    val running = status?.optBoolean("running", false) == true

    // 录制状态与设备侧对齐：VirtualDisplayRecord 能跨组合存活，但 App 被杀重启后它又是 false ——
    // 设备侧 screenrecord 还在录时界面必须显示「停止录制」（否则再点「录制」会被 already_recording 拒掉，
    // 用户既停不掉也拿不回刚才那段）。
    LaunchedEffect(running, enabled, appFg) {
        if (!enabled) return@LaunchedEffect
        if (!running) {
            if (VirtualDisplayRecord.recording.value) {
                VirtualDisplayRecord.recording.value = false
                VirtualDisplayRecord.recPath.value = ""
            }
            return@LaunchedEffect
        }
        val st = withContext(Dispatchers.IO) {
            runCatchingCancellable { VirtualDisplay.recordState(ctx) }.getOrNull()
        } ?: return@LaunchedEffect
        val on = st.optBoolean("recording", false)
        VirtualDisplayRecord.recording.value = on
        val f = st.optString("file")
        if (on && f.isNotBlank()) VirtualDisplayRecord.recPath.value = f
    }

    fun failText(r: JSONObject): String {
        // open/launch 这类「多阶段」动作把失败原因放在 result 里，外层只有 stage——
        // 之前会退化成「操作失败」，看不出是起屏失败还是投放失败。
        val inner = r.optJSONObject("result")
        val stage = r.optString("stage")
        // error 可能是字符串（core 层 kvJson），也可能是 {code,message} 对象（MCP 工具层 reply/err）——
        // 直接把对象 optString 出来会显示成一整串 JSON。
        fun codeOf(o: JSONObject?): String {
            if (o == null) return ""
            val obj = o.optJSONObject("error")
            if (obj != null) return obj.optString("code").ifBlank { obj.optString("message") }.ifBlank { "error" }
            val str = o.optString("error")
            return if (str.isBlank() || str == "null") "" else str
        }
        val e = codeOf(r).ifBlank { codeOf(inner) }
        if (e.isBlank() && stage.isNotBlank()) {
            return if (zh) "「$stage」阶段失败（原因见下方日志）" else "Stage $stage failed (see logs)"
        }
        return when (e) {
            "no_privileged_channel" -> if (zh) "没有 root / Shizuku 权限，无法创建虚拟屏" else "No root/Shizuku channel"
            "jar_missing" -> if (zh) "宿主部署失败（jar 缺失），点「重新部署」重试" else "Deploy failed (jar missing)"
            "start_timeout" -> if (zh) "启动超时：可看下方日志排查" else "Start timed out; check logs"
            "no_display" -> if (zh) "虚拟屏未运行" else "Display not running"
            "no_launcher" -> if (zh) "该包没有 launcher Activity，请手动填 Activity" else "No launcher activity for this package"
            "input_failed" -> if (zh) "输入注入失败（Android 9 及以下不支持 -d 指定显示器）" else "Input injection failed"
            "shot_failed" -> if (zh) "截图失败（锁屏/息屏或 DRM 画面无法截取）" else "Screenshot failed"
            "package_required", "invalid_package" -> if (zh) "包名不合法" else "Invalid package"
            "invalid_coordinates" -> if (zh) "坐标不合法" else "Invalid coordinates"
            "not_found" -> if (zh) "界面上找不到这段文字（页面可能还没加载完）" else "Text not found on screen"
            "bad_bounds" -> if (zh) "节点坐标解析失败（该节点可能没有 bounds）" else "Bad node bounds"
            "record_too_large" -> if (zh) "录制体积超过回传上限（请降低码率或缩短时长）" else "Recording too large (lower bitrate or shorter)"
            "record_start_failed" -> if (zh) "录屏启动失败（该 ROM 可能不支持虚拟屏录屏）" else "screenrecord failed to start"
            "record_empty" -> if (zh) "录制文件为空（录制未真正开始）" else "Recording is empty"
            "record_fetch_failed" -> if (zh) "录制文件取回失败" else "Failed to fetch recording"
            "dump_empty" -> if (zh) "无障碍层级 dump 为空（画面可能还没渲染完）" else "Accessibility dump was empty"
            "dump_failed" -> if (zh) "无障碍层级 dump 失败（部分 ROM 不支持，可用坐标点击替代）" else "uiautomator dump failed"
            "dump_unsupported" -> if (zh) "无法确认这份层级属于虚拟屏（系统不支持按屏 dump，可用坐标点击替代）" else "Accessibility dump is not verifiably from the virtual display"
            "NON_ASCII_INPUT_UNSUPPORTED", "non_ascii_input_unsupported" ->
                if (zh) "input text 只支持 ASCII；装 ADBKeyboard 并设为当前输入法后可自动输入中文"
                else "input text only supports ASCII; install ADBKeyboard and set it as the current IME"
            else -> e.ifBlank { r.optString("RAW").ifBlank { if (zh) "操作失败" else "Failed" } }
        }
    }

    suspend fun refreshStatusNow() {
        // snapshot = status + tasks 一次取回：轮询从「两次特权 shell」降到一次
        val (st, ts) = withContext(Dispatchers.IO) { VirtualDisplay.snapshot(ctx) }
        status = st
        tasks = ts
        stayOn = st.optBoolean("stayOn", false)
        jobBadge = runCatching {
            val js = VirtualDisplayJob.status()
            if (js.optBoolean("running", false)) "${js.optInt("index", 0)}/${js.optInt("total", 0)}" else ""
        }.getOrDefault("")
        floatOn = runCatching { com.soreverse.mcp.service.VirtualDisplayFloatService.isRunning }.getOrDefault(false)
        if (st.optBoolean("running") && st.optString("pkg").isNotBlank() && pkg.isBlank()) {
            pkg = st.optString("pkg")
        }
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        runCatching { com.soreverse.mcp.core.SettingsStore(ctx.applicationContext).virtualDisplayEnabled = on }
        if (on) {
            runCatching { com.soreverse.mcp.mcp.VirtualDisplayWatch.ensureStarted(ctx) }
        } else {
            // 关闭：停掉后台脚本与虚拟屏本身，清掉错误与自动刷新
            error = ""
            autoShot = false
            runCatching { VirtualDisplayJob.stop() }
            runCatching { com.soreverse.mcp.service.VirtualDisplayFloatService.stop(ctx) }
            floatOn = false
            scope.safeLaunch {
                busy = ""
                // 只有真的在跑才走特权调用；关闭态不做任何 shell（status/snapshot 会触发部署）
                if (status?.optBoolean("running", false) == true) {
                    withContext(Dispatchers.IO) { runCatchingCancellable { VirtualDisplay.stop(ctx) } }
                }
                status = null
                tasks = emptyList()
                shot = null
                putFrame(null)
                jobBadge = ""
            }
        }
    }

    fun takeShot(auto: Boolean = false) {
        if (busy.isNotEmpty()) return
        busy = "shot"
        if (!auto) error = ""
        scope.safeLaunch {
            // busy 必须在 finally 里清：VirtualDisplay.shot 抛异常（shell 往返/JSON/解码）时
            // safeLaunch 会吞掉异常，旧实现只在三条正常返回路径上 clear → busy 永久停在
            // "shot"，此后截图/点击/开始停止/问 AI 全部被 `if (busy.isNotEmpty()) return` 挡住。
            try {
                // 自动刷新不强制：设备侧会按 md5 去重，静止画面直接返回 changed=false，
                // 既省一次整帧传输，也省一次解码与重组（画面没变就什么都不用做）。
                // md5Key="ui"：页面自己的截图去重空间，与 MCP/脚本的 shot 默认空间隔离
                // （共用一份时页面自动刷新会把 MCP 的 shot 刷成 UNCHANGED 且没有图）
                val frame = runCatchingCancellable {
                    withContext(Dispatchers.IO) { VirtualDisplay.shot(ctx, pkg, force = !auto, md5Key = "ui") }
                }.getOrNull()
                if (frame == null) {
                    if (!auto) error = if (zh) "截图失败（锁屏/息屏或该画面无法截取）" else "Screenshot failed"
                    return@safeLaunch
                }
                val s = frame.shot
                if (!frame.changed || s == null) return@safeLaunch
                val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(s.file.absolutePath) }
                shot = s
                putFrame(bmp)
                blackHint = bmp != null && com.soreverse.mcp.core.ScreenLuma.looksBlack(bmp)
                if (bmp == null) error = if (zh) "截图解码失败" else "Decode failed"
            } finally {
                busy = ""
            }
        }
    }

    fun perform(name: String, block: suspend () -> JSONObject) {
        if (busy.isNotEmpty()) return
        busy = name
        error = ""
        scope.safeLaunch {
            // 同样用 finally 兜住 busy：取消（runCatchingCancellable 会重抛 CancellationException）
            // 或安全启动块里任何意外异常，旧写法都会让 busy 卡在动作名上
            var started = false
            try {
                val r = withContext(Dispatchers.IO) {
                    runCatchingCancellable { block() }.getOrElse {
                        JSONObject().put("ok", false).put("error", it.message ?: "failed")
                    }
                }
                started = r.optBoolean("ok", false)
                if (!started) {
                    error = failText(r)
                    if (name == "start") {
                        logs = withContext(Dispatchers.IO) { VirtualDisplay.log(ctx, 20).optString("lines") }
                    }
                }
                // 纯输入注入不改变状态快照（运行态/包名/任务栈），跳过这次特权 snapshot
                if (name !in VD_INPUT_ONLY_ACTIONS) refreshStatusNow()
            } finally {
                busy = ""
            }
            // 启动成功后等画面稳定再截一张，否则拿到的是空白过渡帧
            if (name == "start" && started) {
                delay(900)
                takeShot(auto = true)
            }
        }
    }

    /** 录制：只记「用户真的做了的操作」，重放时再走同一套注入逻辑。 */
    fun rec(step: JSONObject) {
        if (!recordOn) return
        // 空包名的 launch 重放必然失败，不记（否则脚本一跑就停在这一步）
        if (step.optString("action") == "launch" && step.optString("pkg").isBlank()) return
        recSteps = recSteps + step
    }

    fun tapAt(vx: Int, vy: Int) {
        rec(JSONObject().put("action", "tap").put("x", vx).put("y", vy))
        perform("tap") { VirtualDisplay.tap(ctx, vx, vy, pkg) }
    }

    /** 把当前屏（节点坐标 / 是否可点 / 最近截图）交给 AI 对话页，直接问下一步怎么做。 */
    fun askAi() {
        if (busy.isNotEmpty()) return
        busy = "ai"
        scope.safeLaunch {
            try {
            val r = runCatchingCancellable {
                withContext(Dispatchers.IO) { VirtualDisplay.uiList(ctx, pkg, 40) }
            }.getOrNull()
            val list = ArrayList<UiTree.Node>()
            if (r != null && r.optBoolean("ok", true)) {
                val arr = r.optJSONArray("nodes")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        list.add(
                            UiTree.Node(
                                o.optString("text"), o.optString("desc"), o.optString("id"),
                                o.optString("bounds"), o.optInt("x"), o.optInt("y"),
                                clickable = o.optBoolean("clickable", false),
                            ),
                        )
                    }
                }
            }
                ChatBridge.pending.value = UiTree.screenPrompt(
                    pkg = pkg,
                    displayId = status?.optInt("displayId", -1) ?: -1,
                    nodes = list,
                    shotPath = shot?.file?.absolutePath.orEmpty(),
                )
                onOpenChat()
            } finally {
                // 与 takeShot/perform 同一条约束：busy 必须走 finally 复位（screenPrompt/onOpenChat
                // 抛异常时旧写法会把 busy 永久卡在 "ai"，之后所有操作都被挡住）
                busy = ""
            }
        }
    }

    /** 开/关悬浮小窗（没有悬浮窗权限时引导去系统授权页）。 */
    fun toggleFloat() {
        val svc = com.soreverse.mcp.service.VirtualDisplayFloatService
        if (floatOn || svc.isRunning) {
            svc.stop(ctx)
            floatOn = false
            return
        }
        if (!android.provider.Settings.canDrawOverlays(ctx)) {
            error = if (zh) "需要「显示在其他应用上层」权限：请在系统设置里允许塔菲逆核显示悬浮窗后重试"
            else "Overlay permission required: allow 'Display over other apps' and retry"
            runCatching {
                val i = Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + ctx.packageName),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            }
            return
        }
        val started = svc.start(ctx, pkg)
        floatOn = started
        if (!started) error = if (zh) "悬浮窗启动失败" else "Failed to start floating window"
    }

    // 进入页面 / 回到前台：先拿状态；若已运行且还没有画面则顺手截一张
    LaunchedEffect(appFg, enabled) {
        if (!appFg || !enabled) return@LaunchedEffect
        refreshStatusNow()
        if (status?.optBoolean("running", false) == true && frameState.value == null) takeShot(auto = true)
        // 轻量轮询：只为更新「运行状态/已运行时长/当前应用/后台脚本进度」。
        // 状态本来就是分钟级变化的事件，2.5s 一次纯属浪费一次特权 shell —— 4s/10s 足够。
        while (isActive) {
            delay(if (status?.optBoolean("running", false) == true) 4000 else 10000)
            runCatchingCancellable { refreshStatusNow() }
        }
    }

    // 自动刷新画面（用户显式打开才跑）：3s 一张，与手动操作互斥，避免叠加截图
    LaunchedEffect(autoShot, running, appFg, enabled, realtime) {
        if (!autoShot || realtime || !running || !appFg || !enabled) return@LaunchedEffect
        while (isActive) {
            delay(3000)
            if (busy.isEmpty()) takeShot(auto = true)
        }
    }

    // 实时显示（v1.8.45）：优先走设备侧推流（镜像抓帧 → JPEG → 本地 socket，30~60fps）；
    // 起不来（无通道 / 助手启动超时）时回落到「设备侧 md5 去重 + 单飞 liveFrame」轮询，
    // 最多轮询 ~15s 再回头重试推流（助手偶发超时不会永远停在慢速轮询）；
    // 另一个 owner（悬浮小窗）在推流时不抢它，等它停下来下一次自然接上。
    LaunchedEffect(realtime, running, appFg, enabled, streamProfile) {
        if (!realtime || !running || !appFg || !enabled) {
            VirtualDisplayStream.stop(streamOwner)
            return@LaunchedEffect
        }
        liveFps = 0
        liveMode = ""
        liveNote = ""
        liveThrottled = false
        try {
            // 全黑提示的采样没必要 30fps 每帧算：最多 800ms 一次
            var lastLumaAt = 0L
            while (isActive) {
                // 另一个 owner（悬浮小窗）正在推流：不抢它，也不轮询（省掉设备侧的 shell 往返），
                // 等它停下来下一次循环自然接上
                if (VirtualDisplayStream.ownedByOther(streamOwner)) {
                    liveMode = "other"
                    liveFps = 0
                    liveThrottled = false
                    delay(600)
                    continue
                }
                val streamed = withContext(Dispatchers.IO) {
                    val prof = VirtualDisplayStream.profile(ctx)
                    VirtualDisplayStream.start(
                        ctx,
                        maxFps = prof.fps,
                        quality = prof.quality,
                        maxWidth = prof.width,
                        owner = streamOwner,
                        onFrame = { b, dw, dh ->
                            // 尺寸随帧带上：流停了 deviceWidth 会被清零，但旧帧还挂在界面上
                            putFrame(b, dw, dh)
                            val now = System.currentTimeMillis()
                            if (now - lastLumaAt >= 800L) {
                                lastLumaAt = now
                                blackHint = com.soreverse.mcp.core.ScreenLuma.looksBlack(b)
                            }
                        },
                    )
                }
                if (streamed) {
                    liveMode = VirtualDisplayStream.mode
                    liveNote = VirtualDisplayStream.note
                    while (isActive && VirtualDisplayStream.isOwner(streamOwner)) {
                        delay(500)
                        liveFps = VirtualDisplayStream.fps
                        liveThrottled = VirtualDisplayStream.throttled
                        if (liveMode.isEmpty()) liveMode = VirtualDisplayStream.mode
                        if (liveNote.isEmpty()) liveNote = VirtualDisplayStream.note
                    }
                    VirtualDisplayStream.stop(streamOwner)
                    if (!isActive) return@LaunchedEffect
                    delay(300)
                }
                // 回落：liveFrame 单飞轮询（有界：~30 轮之后回头再试一次推流）
                liveMode = "poll"
                var frames = 0
                var t0 = System.currentTimeMillis()
                var polls = 0
                while (isActive && polls < 30) {
                    val f = withContext(Dispatchers.IO) {
                        runCatchingCancellable { VirtualDisplay.liveFrame(ctx, pkg, md5Key = "live") }.getOrNull()
                    }
                    val s = f?.shot
                    if (f?.changed == true && s != null) {
                        val b = withContext(Dispatchers.IO) {
                            runCatchingCancellable { BitmapFactory.decodeFile(s.file.absolutePath) }.getOrNull()
                        }
                        if (b != null) {
                            shot = s
                            putFrame(b)
                            val now = System.currentTimeMillis()
                            if (now - lastLumaAt >= 800L) {
                                lastLumaAt = now
                                blackHint = com.soreverse.mcp.core.ScreenLuma.looksBlack(b)
                            }
                            frames++
                            if (now - t0 >= 2000) {
                                liveFps = ((frames * 1000L) / (now - t0)).toInt()
                                frames = 0
                                t0 = now
                            }
                        }
                    } else {
                        delay(350)
                    }
                    polls++
                }
            }
        } finally {
            VirtualDisplayStream.stop(streamOwner)
        }
    }

    // 视图模式变化：记住选择并把自定义缩放/平移复位
    LaunchedEffect(viewMode) {
        runCatching { vdPrefs.edit().putString("view_mode", viewMode).apply() }
        zoom = 1f
        pan = Offset.Zero
    }

    // 自定义视图宽高：持久化
    LaunchedEffect(viewW, viewH) {
        runCatching { vdPrefs.edit().putInt("view_w", viewW).putInt("view_h", viewH).apply() }
    }

    // 应用列表只加载一次（查询 launcher 应用，按名称排序）
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            // 0（而不是 MATCH_ALL）：MATCH_ALL 会把被停用的组件也列出来，选中后启动必然失败
            val rs = runCatching { pm.queryIntentActivities(intent, 0) }
                .getOrDefault(emptyList())
            rs.mapNotNull { ri ->
                val ai = ri.activityInfo ?: return@mapNotNull null
                val p = ai.packageName ?: return@mapNotNull null
                if (p == ctx.packageName) return@mapNotNull null
                if (!ai.enabled) return@mapNotNull null
                val label = runCatching { ai.loadLabel(pm)?.toString() ?: p }.getOrDefault(p)
                label to p
            }.distinctBy { it.second }.sortedBy { it.first.lowercase() }.take(400)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("state") {
            GlassGroup {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(
                                    if (running) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(4.dp),
                                ),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (running) (if (zh) "虚拟屏运行中" else "Virtual display running")
                            else (if (zh) "虚拟屏未启动" else "Virtual display stopped"),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.weight(1f))
                        if (jobBadge.isNotBlank()) {
                            Text(
                                if (zh) "脚本 $jobBadge" else "job $jobBadge",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        val ch = status?.optString("channel").orEmpty()
                        if (ch.isNotBlank() && ch != "none") {
                            Text(
                                ch,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (zh) "启用虚拟屏功能" else "Enable virtual display",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (zh) "关闭后本页操作隐藏、taffy_vdisplay 不再向 MCP 客户端广告，后台监听停转"
                                else "When off, controls hide, taffy_vdisplay is not advertised to MCP clients and watchers pause",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = enabled, onCheckedChange = { setEnabled(it) })
                    }
                    val s = status
                    if (s != null) {
                        val d = s.optInt("displayId", -1)
                        val sz = s.optString("size")
                        val up = s.optLong("uptimeSec", 0L)
                        val app = s.optString("pkg")
                        val line1 = buildString {
                            if (d >= 0) append(if (zh) "显示器 #" else "display #").append(d)
                            if (sz.isNotBlank()) {
                                if (isNotEmpty()) append("  ·  ")
                                append(sz)
                            }
                            if (up > 0) {
                                if (isNotEmpty()) append("  ·  ")
                                append(if (zh) "已运行 " else "up ")
                                append(if (up >= 60) "${up / 60}${if (zh) " 分" else "m"}" else "${up}s")
                            }
                        }
                        if (line1.isNotBlank()) {
                            Text(
                                line1,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (app.isNotBlank()) {
                            Text(
                                app,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (running) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (zh) "保持亮屏（锁屏时虚拟屏会被 Keyguard 盖住）" else "Keep screen on (Keyguard covers the virtual display)",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Switch(
                                    checked = stayOn,
                                    onCheckedChange = { v ->
                                        stayOn = v
                                        perform("screenon") { VirtualDisplay.screenOn(ctx, v) }
                                    },
                                    enabled = busy.isEmpty(),
                                )
                            }
                        }
                        if (!s.optBoolean("available", true)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Warning,
                                    null,
                                    Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (zh) "需要 root 或已授权的 Shizuku" else "Root or granted Shizuku required",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                TextButton(onClick = onOpenPermissions) {
                                    Text(if (zh) "去授权" else "Grant", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!enabled) {
            item("off") {
                GlassGroup {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (zh) "虚拟屏已关闭" else "Virtual display is off",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (zh) "界面控制、MCP 工具（taffy_vdisplay）与后台日志监听均已停用；打开上面的开关即可恢复。"
                            else "Controls, the taffy_vdisplay MCP tool and background log watchers are paused. Turn the switch above on to resume.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (enabled) {

        if (error.isNotBlank()) {
            item("error") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        error,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    IconButton(onClick = { error = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, null, Modifier.size(16.dp))
                    }
                }
            }
        }

        item("automation") {
            AutomationCard(
                t = t,
                pkg = pkg,
                recordOn = recordOn,
                onToggleRecord = { recordOn = !recordOn },
                recSteps = recSteps,
                onClearRecord = { recSteps = emptyList() },
                onPickPkg = { showApps = true },
                onOpenEditor = { path ->
                    EditorBridge.pendingPath.value = path
                    onDest(SettingsDest.Python)
                },
            )
        }

        item("actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!running) {
                    Button(
                        onClick = {
                            perform("start") {
                                val dep = VirtualDisplay.deploy(ctx)
                                if (dep["OK"] != "true") {
                                    return@perform JSONObject().put("ok", false)
                                        .put("error", dep["ERROR"] ?: "deploy_failed")
                                }
                                // 首次截图由 perform("start") 成功后的统一分支负责（这里 busy 还没释放，takeShot 会被挡掉）
                                VirtualDisplay.start(ctx)
                            }
                        },
                        enabled = busy.isEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (busy == "start") {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (zh) "启动虚拟屏" else "Start display")
                    }
                } else {
                    Button(
                        onClick = { perform("stop") { VirtualDisplay.stop(ctx) } },
                        enabled = busy.isEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (busy == "stop") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Stop, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (zh) "停止" else "Stop")
                    }
                }
                OutlinedButton(onClick = { takeShot() }, enabled = busy.isEmpty() && running) {
                    if (busy == "shot") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (zh) "截图" else "Shot")
                }
            }
        }

        item("deploy") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (zh) "首次使用会部署宿主到 /data/local/tmp（约 15KB）" else "First run deploys host to /data/local/tmp (~15KB)",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!running) {
                    TextButton(
                        onClick = {
                            // 一键演示：部署 + 启屏 + 打开系统设置 + 截图，让第一次使用就能看到效果
                            perform("demo") {
                                val dep = VirtualDisplay.deploy(ctx)
                                if (dep["OK"] != "true") {
                                    return@perform JSONObject().put("ok", false)
                                        .put("error", dep["ERROR"] ?: "deploy_failed")
                                }
                                val s = VirtualDisplay.start(ctx)
                                if (!s.optBoolean("ok", false)) return@perform s
                                val l = VirtualDisplay.launch(ctx, "com.android.settings")
                                delay(1600)
                                val sh = VirtualDisplay.shot(ctx, "com.android.settings", force = true)?.shot
                                if (sh != null) {
                                    putFrame(BitmapFactory.decodeFile(sh.file.absolutePath))
                                    shot = sh
                                }
                                JSONObject().put("ok", l.optBoolean("ok", false)).put("launch", l)
                            }
                        },
                        enabled = busy.isEmpty(),
                    ) { Text(if (zh) "试一下" else "Try") }
                }

                TextButton(
                    onClick = { perform("deploy") { jsonOf(VirtualDisplay.deploy(ctx, force = true)) } },
                    enabled = busy.isEmpty(),
                ) { Text(if (zh) "重新部署" else "Redeploy") }
            }
        }

        if (running) {
            item("launch") {
                GlassGroup(title = if (zh) "运行应用" else "Run an app") {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = pkg,
                                onValueChange = { pkg = it.trim() },
                                singleLine = true,
                                label = { Text(if (zh) "包名" else "Package") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = { showApps = true }) {
                                Icon(Icons.Default.List, if (zh) "选择应用" else "Pick app")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    rec(JSONObject().put("action", "launch").put("pkg", pkg))
                                    perform("launch") { VirtualDisplay.launch(ctx, pkg) }
                                },
                                enabled = busy.isEmpty() && pkg.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) { Text(if (zh) "启动到此屏" else "Launch here") }
                            OutlinedButton(
                                onClick = { perform("park") { VirtualDisplay.park(ctx) } },
                                enabled = busy.isEmpty(),
                            ) {
                                Icon(Icons.Default.SwapHoriz, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (zh) "停放" else "Park")
                            }
                            OutlinedButton(
                                onClick = { perform("takeover") { VirtualDisplay.takeover(ctx) } },
                                enabled = busy.isEmpty(),
                            ) {
                                Icon(Icons.Default.MyLocation, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (zh) "接管" else "Take over")
                            }
                        }
                        Text(
                            if (zh) "停放 = 搬回主屏但不抢前台；接管 = 搬回并置前。任务结束建议先停放再停止。在虚拟屏里启动/操控只作用于虚拟屏，不会把手机切到该应用。"
                            else "Park = move back to main display without taking focus. Take over = move back and focus. Park before stopping. Launching/controlling here stays inside the virtual display and never brings the app to your phone's foreground.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(onClick = { onDest(SettingsDest.Capture) }, enabled = busy.isEmpty()) {
                                Text(if (zh) "抓包" else "Capture", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(onClick = { onDest(SettingsDest.LogcatViewer) }, enabled = busy.isEmpty()) {
                                Text(if (zh) "该 App 日志" else "Logcat", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(onClick = { onDest(SettingsDest.DexExplorer) }, enabled = busy.isEmpty()) {
                                Text(if (zh) "DEX / APK" else "DEX", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(onClick = { askAi() }, enabled = busy.isEmpty()) {
                                Text(if (zh) "问 AI" else "Ask AI", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { perform("reclaim") { VirtualDisplay.reclaim(ctx, pkg) } },
                                enabled = busy.isEmpty() && pkg.isNotBlank(),
                            ) {
                                Text(if (zh) "拉回虚拟屏" else "Reclaim", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            if (tasks.isNotEmpty()) {
                item("tasks") {
                    GlassGroup(title = if (zh) "虚拟屏任务" else "Tasks on the display") {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            tasks.forEach { tr ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        tr.pkg + "  #" + tr.taskId,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (tr.visible) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { perform("parktask") { VirtualDisplay.parkTask(ctx, tr.taskId) } },
                                        enabled = busy.isEmpty(),
                                    ) { Text(if (zh) "停放" else "Park", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }
            }

            item("screen") {
                val vmMode = VdViewMode.of(viewMode)
                GlassGroup(title = if (zh) "画面" else "Screen") {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (blackHint) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (zh) "画面几乎全黑：视频 / 游戏 / DRM 内容在虚拟屏上通常不渲染，建议改到前台操作"
                                    else "Screen is nearly black: video/games/DRM usually do not render on a virtual display",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (zh) "点击 = 点按 · 拖动 = 滑动" else "Tap = click · drag = swipe",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (zh) {
                                    if (realtime && running && liveMode.isNotEmpty()) {
                                        val m = when (liveMode) {
                                            "mirror" -> "镜像"
                                            "png" -> "兜底"
                                            "poll" -> "轮询"
                                            "other" -> "悬浮窗"
                                            else -> liveMode
                                        }
                                        val base = if (liveFps > 0) "实时 $liveFps fps · $m" else "实时 · $m"
                                        if (liveThrottled) "$base · 降载中" else base
                                    } else {
                                        "实时显示"
                                    }
                                } else if (liveThrottled) "Live · throttled" else "Live",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (realtime) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = realtime,
                                onCheckedChange = { v ->
                                    realtime = v
                                    if (v) autoShot = false
                                },
                                enabled = running && enabled,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (zh) "视图" else "View",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (zh) "悬浮窗" else "Float",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (floatOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = floatOn,
                                onCheckedChange = { toggleFloat() },
                                enabled = running && enabled,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (zh) "自动" else "Auto",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = autoShot,
                                onCheckedChange = { v ->
                                    autoShot = v
                                    if (v) realtime = false
                                },
                                enabled = running && enabled && !realtime,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VdViewMode.entries.forEach { m ->
                                val on = vmMode == m
                                RemoteKey((if (zh) m.zh else m.en) + (if (on) " ✓" else ""), null, true) {
                                    viewMode = m.key
                                }
                            }
                            if (vmMode == VdViewMode.CUSTOM && frameState.value != null) {
                                RemoteKey("−", null, true) { zoom = (zoom / 1.25f).coerceIn(0.5f, 6f) }
                                Text(
                                    "${(zoom * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                RemoteKey("+", null, true) { zoom = (zoom * 1.25f).coerceIn(0.5f, 6f) }
                                // 自定义视图大小（宽/高独立调节；宽=满宽或固定 dp）
                                RemoteKey(if (zh) "宽−" else "W−", null, true) {
                                    viewW = ((if (viewW <= 0) 320 else viewW) - 40).coerceIn(160, 1200)
                                }
                                Text(
                                    if (viewW > 0) "${viewW}dp" else (if (zh) "满宽" else "Full"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                RemoteKey(if (zh) "宽+" else "W+", null, true) {
                                    viewW = ((if (viewW <= 0) 320 else viewW) + 40).coerceIn(160, 1200)
                                }
                                RemoteKey(if (zh) "高−" else "H−", null, true) {
                                    viewH = (viewH - 40).coerceIn(160, 1600)
                                }
                                Text(
                                    "${viewH}dp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                RemoteKey(if (zh) "高+" else "H+", null, true) {
                                    viewH = (viewH + 40).coerceIn(160, 1600)
                                }
                                RemoteKey(if (zh) "复位" else "Reset", null, true) {
                                    zoom = 1f
                                    pan = Offset.Zero
                                    viewW = 0
                                    viewH = 400
                                }
                            }
                        }
                        if (realtime) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    if (zh) "画质" else "Quality",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                VirtualDisplayStream.PROFILES.forEach { pf ->
                                    val on = streamProfile == pf.key
                                    RemoteKey((if (zh) pf.zh else pf.en) + " ${pf.fps}fps" + (if (on) " ✓" else ""), null, true) {
                                        if (VirtualDisplayStream.setProfile(ctx, pf.key) != null) streamProfile = pf.key
                                    }
                                }
                            }
                        }
                        if (realtime && liveMode == "png" && liveNote.isNotBlank()) {
                            Text(
                                (if (zh) "镜像不可用，已退回 screencap 兜底：" else "Mirror unavailable, fell back to screencap: ") + liveNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        val bmp = frameState.value
                        if (bmp == null) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (busy == "shot") CircularProgressIndicator(Modifier.size(26.dp))
                                else Text(
                                    if (zh) "点「截图」获取当前画面" else "Tap Shot to capture",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            // 实时帧流每帧都是新 Bitmap：手势闭包用 rememberUpdatedState 取最新帧，
                            // 不能让 bitmap 当 pointerInput 的 key（否则每帧重启手势，实时画面里点不动）
                            val bmpNow = rememberUpdatedState(bmp)
                            val ratio = if (bmp.height > 0) bmp.width.toFloat() / bmp.height else 0.5f
                            // 自定义视图的双指缩放/平移回调（单指仍是 tap/swipe）
                            val xform: ((Float, Offset) -> Unit)? = if (vmMode == VdViewMode.CUSTOM) {
                                { z, d ->
                                    zoom = (zoom * z).coerceIn(0.5f, 6f)
                                    pan = Offset(pan.x + d.x, pan.y + d.y)
                                }
                            } else {
                                null
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                val maxH = 470.dp
                                val fitW = if (maxWidth / ratio <= maxH) maxWidth else maxH * ratio
                                val boxMod = when (vmMode) {
                                    VdViewMode.FIT -> Modifier.width(fitW).aspectRatio(ratio)
                                    VdViewMode.FILL, VdViewMode.STRETCH -> Modifier.fillMaxWidth().height(400.dp)
                                    VdViewMode.CUSTOM -> {
                                        val wMod = if (viewW > 0) Modifier.width(viewW.dp) else Modifier.fillMaxWidth()
                                        wMod.height(viewH.dp)
                                    }
                                }
                                Box(
                                    boxMod
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black, RoundedCornerShape(8.dp))
                                        .onSizeChanged { boxSize = it }
                                        // key 里不能放 bmp：实时帧流每帧都是新位图，key 一变 Compose 就取消并重启
                                        // 手势协程 —— 按下还没抬手就被打断，实时画面里点不动/滑不动。
                                        .pointerInput(vmMode) {
                                            remoteTouch(
                                                onTap = tapLbl@{ off ->
                                                    // liveMode="other"：悬浮小窗在推流，本页画面是旧帧且不会刷新
                                                    // —— 照旧图算坐标去 tap 只会点到别处，直接忽略。
                                                    if (liveMode == "other") return@tapLbl
                                                    val bb = bmpNow.value
                                                    if (bb != null && bb.width > 0 && bb.height > 0 &&
                                                        boxSize.width > 0 && boxSize.height > 0
                                                    ) {
                                                        val m = VdView.mapFor(
                                                            vmMode, boxSize.width.toFloat(), boxSize.height.toFloat(),
                                                            bb.width, bb.height, zoom, pan.x, pan.y,
                                                        )
                                                        // 帧流位图是下采样的：按虚拟屏真实尺寸把坐标换算回设备坐标
                                                        val (vx, vy) = m.toDevice(
                                                            off.x, off.y, bb.width, bb.height,
                                                            frameDw, frameDh,
                                                        )
                                                        tapAt(vx, vy)
                                                    }
                                                },
                                                onSwipe = swipeLbl@{ a, b, ms ->
                                                    if (liveMode == "other") return@swipeLbl
                                                    val bb = bmpNow.value
                                                    if (bb != null && bb.width > 0 && bb.height > 0 &&
                                                        boxSize.width > 0 && boxSize.height > 0
                                                    ) {
                                                        val m = VdView.mapFor(
                                                            vmMode, boxSize.width.toFloat(), boxSize.height.toFloat(),
                                                            bb.width, bb.height, zoom, pan.x, pan.y,
                                                        )
                                                        val (x1, y1) = m.toDevice(
                                                            a.x, a.y, bb.width, bb.height,
                                                            frameDw, frameDh,
                                                        )
                                                        val (x2, y2) = m.toDevice(
                                                            b.x, b.y, bb.width, bb.height,
                                                            frameDw, frameDh,
                                                        )
                                                        rec(
                                                            JSONObject().put("action", "swipe")
                                                                .put("x1", x1).put("y1", y1)
                                                                .put("x2", x2).put("y2", y2)
                                                                .put("durationMs", ms),
                                                        )
                                                        perform("swipe") { VirtualDisplay.swipe(ctx, x1, y1, x2, y2, ms, pkg) }
                                                    }
                                                },
                                                onTransform = xform,
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val imgMod = if (vmMode == VdViewMode.CUSTOM) {
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(
                                                scaleX = zoom,
                                                scaleY = zoom,
                                                translationX = pan.x,
                                                translationY = pan.y,
                                            )
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = imgMod,
                                        contentScale = when (vmMode) {
                                            VdViewMode.FIT -> ContentScale.FillBounds
                                            VdViewMode.FILL -> ContentScale.Crop
                                            VdViewMode.STRETCH -> ContentScale.FillBounds
                                            VdViewMode.CUSTOM -> ContentScale.Fit
                                        },
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RemoteKey(if (zh) "返回" else "Back", Icons.Default.ChevronLeft, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "key").put("keyCode", 4))
                                perform("key") { VirtualDisplay.key(ctx, 4, pkg) }
                            }
                            RemoteKey("Home", Icons.Default.Home, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "key").put("keyCode", 3))
                                perform("key") { VirtualDisplay.key(ctx, 3, pkg) }
                            }
                            RemoteKey(if (zh) "最近" else "Recents", Icons.Default.List, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "key").put("keyCode", 187))
                                perform("key") { VirtualDisplay.key(ctx, 187, pkg) }
                            }
                            RemoteKey(if (zh) "电源" else "Power", Icons.Default.PowerSettingsNew, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "key").put("keyCode", 26))
                                perform("key") { VirtualDisplay.key(ctx, 26, pkg) }
                            }
                            RemoteKey(if (zh) "输入" else "Text", Icons.Default.Create, busy.isEmpty() && running) {
                                showText = true
                            }
                            // 免坐标滚动：手指上滑 = 看下面的内容（不依赖分辨率，脚本录制同样能用）
                            RemoteKey(if (zh) "上滑" else "Scroll ↓", null, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "scroll").put("dir", "up").put("amount", 0.5))
                                perform("scroll") { VirtualDisplay.scroll(ctx, "up", 0.5, 300, 1, pkg) }
                            }
                            RemoteKey(if (zh) "下滑" else "Scroll ↑", null, busy.isEmpty() && running) {
                                rec(JSONObject().put("action", "scroll").put("dir", "down").put("amount", 0.5))
                                perform("scroll") { VirtualDisplay.scroll(ctx, "down", 0.5, 300, 1, pkg) }
                            }
                            // 按无障碍文字点击：不依赖坐标，布局变了脚本也不用改
                            RemoteKey(if (zh) "按文字" else "By text", Icons.Default.Search, busy.isEmpty() && running) {
                                tapTextValue = ""
                                showTapText = true
                            }
                            // 这一屏上有什么：读无障碍层级列出可读节点，点一行直接点那个位置
                            RemoteKey(if (zh) "元素" else "Nodes", Icons.Default.List, busy.isEmpty() && running) {
                                nodes = emptyList()
                                nodesErr = ""
                                nodesQuery = ""
                                showNodes = true
                            }
                            // 设备侧等画面变化：一次往返 + 只回传变化后的那一帧
                            RemoteKey(if (zh) "等变化" else "Wait", null, busy.isEmpty() && running) {
                                perform("wait") {
                                    val f = VirtualDisplay.waitFrame(ctx, pkg, 20)
                                    val s2 = f?.shot
                                    if (s2 != null) {
                                        putFrame(BitmapFactory.decodeFile(s2.file.absolutePath))
                                        shot = s2
                                    }
                                    JSONObject().put("ok", f != null).put("changed", f?.changed ?: false)
                                }
                            }
                            RemoteKey(if (zh) "全屏" else "Zoom", null, frameState.value != null) { fullView = true }
                            RemoteKey(
                                if (recording) (if (zh) "停止录制" else "Stop rec") else (if (zh) "录制" else "Rec"),
                                null,
                                busy.isEmpty() && running,
                            ) {
                                perform("record") {
                                    if (!recording) {
                                        val r = VirtualDisplay.recordStart(ctx, 60, 4_000_000)
                                        if (r.optBoolean("ok", false)) {
                                            recording = true
                                            recPath = r.optString("file")
                                        }
                                        r
                                    } else {
                                        val r = VirtualDisplay.recordStop(ctx)
                                        recording = false
                                        if (r.optBoolean("ok", false)) recPath = r.optString("file")
                                        r
                                    }
                                }
                            }
                        }
                        val meta = buildString {
                            if (shot != null) {
                                append(shot!!.width).append('×').append(shot!!.height)
                                append(" · ").append(shot!!.bytes / 1024).append("KB")
                            }
                            if (recPath.isNotBlank()) {
                                if (isNotEmpty()) append("  ·  ")
                                append(if (recording) (if (zh) "录制中" else "recording") else recPath.substringAfterLast('/'))
                            }
                        }
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }

            item("log") {
                GlassGroup(title = if (zh) "宿主日志" else "Host log") {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (zh) "启动失败/黑屏时先看这里" else "Check this when start fails",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = {
                                    scope.safeLaunch {
                                        logs = withContext(Dispatchers.IO) { VirtualDisplay.log(ctx, 40).optString("lines") }
                                    }
                                },
                                enabled = busy.isEmpty(),
                            ) { Text(if (zh) "刷新" else "Reload") }
                        }
                        Text(
                            logs.ifBlank { if (zh) "（尚未读取）" else "(not loaded)" },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 16,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        }
    }

    // 全屏对话框单独成 composable：帧位图只在它里面读，页面顶层不随帧重组
    if (fullView) {
        VdFullViewDialog(frameState, zh) { fullView = false }
    }

    if (showApps) {
        var q by remember { mutableStateOf("") }
        val filtered = remember(q, apps) {
            val k = q.trim().lowercase()
            if (k.isEmpty()) apps else apps.filter { it.first.lowercase().contains(k) || it.second.lowercase().contains(k) }
        }
        Dialog(onDismissRequest = { showApps = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (zh) "选择应用" else "Pick an app", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    singleLine = true,
                    label = { Text(if (zh) "搜索名称或包名" else "Search name or package") },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.height(380.dp)) {
                    items(filtered.take(200), key = { it.second }) { (label, p) ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                p,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 1.dp),
                            )
                            TextButton(
                                onClick = {
                                    pkg = p
                                    showApps = false
                                    rec(JSONObject().put("action", "launch").put("pkg", p))
                                    perform("launch") { VirtualDisplay.launch(ctx, p) }
                                },
                            ) { Text(if (zh) "启动到此屏" else "Launch here") }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showApps = false }) { Text(if (zh) "关闭" else "Close") }
                }
            }
        }
    }

    if (showTapText) {
        Dialog(onDismissRequest = { showTapText = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (zh) "按文字点击" else "Tap by text", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = tapTextValue,
                    onValueChange = { tapTextValue = it },
                    singleLine = true,
                    label = { Text(if (zh) "文字 / content-desc / 资源 ID" else "Text / content-desc / resource id") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (zh) "坐标由无障碍层级现算，布局变化不影响；dump 需要 1~3 秒。找不到会明确报错。"
                    else "Coordinates come from the accessibility tree; dump takes 1-3s.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showTapText = false }) { Text(if (zh) "取消" else "Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val v = tapTextValue.trim()
                            showTapText = false
                            if (v.isNotEmpty()) {
                                rec(JSONObject().put("action", "taptext").put("text", v))
                                perform("taptext") { VirtualDisplay.tapText(ctx, v, pkg) }
                            }
                        },
                        enabled = tapTextValue.isNotBlank(),
                    ) { Text(if (zh) "点击" else "Tap") }
                }
            }
        }
    }

    if (showNodes) {
        LaunchedEffect(showNodes) {
            // 每次打开都从干净状态开始：上次的报错不能一直挂在弹窗里
            nodesErr = ""
            nodesBusy = true
            try {
                val r = withContext(Dispatchers.IO) { VirtualDisplay.uiList(ctx, pkg, 60) }
                if (r.optBoolean("ok", true)) {
                    val arr = r.optJSONArray("nodes")
                    val list = ArrayList<UiTree.Node>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            list.add(
                                UiTree.Node(
                                    o.optString("text"), o.optString("desc"), o.optString("id"),
                                    o.optString("bounds"), o.optInt("x"), o.optInt("y"),
                                    clickable = o.optBoolean("clickable", false),
                                ),
                            )
                        }
                    }
                    nodes = list
                } else {
                    nodesErr = failText(r)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                nodesErr = e.message ?: (if (zh) "读取失败" else "Failed")
            } finally {
                nodesBusy = false
            }
        }
        Dialog(onDismissRequest = { showNodes = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (zh) "页面元素" else "Screen nodes", style = MaterialTheme.typography.titleMedium)
                if (nodesBusy) {
                    Text(
                        if (zh) "正在读取无障碍层级…（1~3 秒）" else "Reading the accessibility tree (1-3s)…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (nodesErr.isNotBlank()) {
                    Text(nodesErr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (!nodesBusy && nodesErr.isBlank() && nodes.isEmpty()) {
                    Text(
                        if (zh) "这一屏没有可读的文字节点" else "No text nodes on this screen",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (nodes.isNotEmpty()) {
                    val q = nodesQuery.trim()
                    val shown = if (q.isEmpty()) nodes else nodes.filter { it.label.contains(q, true) || it.id.contains(q, true) }
                    if (nodes.size > 6) {
                        OutlinedTextField(
                            value = nodesQuery,
                            onValueChange = { nodesQuery = it },
                            singleLine = true,
                            placeholder = { Text(if (zh) "筛选节点（文字 / 资源 ID）" else "Filter nodes (text / id)") },
                            textStyle = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (shown.isEmpty()) {
                        Text(
                            if (zh) "没有匹配「$q」的节点" else "No nodes match \"$q\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(shown) { n ->
                            val lbl = n.label
                            if (lbl.isNotBlank()) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showNodes = false
                                            rec(JSONObject().put("action", "tap").put("x", n.cx).put("y", n.cy))
                                            perform("tap") { VirtualDisplay.tap(ctx, n.cx, n.cy, pkg) }
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        lbl.take(60),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                    )
                                    if (n.clickable) {
                                        Text(
                                            if (zh) "可点" else "tappable",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = 6.dp),
                                        )
                                    }
                                    Text(
                                        "${n.cx},${n.cy}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showNodes = false }) { Text(if (zh) "关闭" else "Close") }
                }
            }
        }
    }

    if (showText) {
        Dialog(onDismissRequest = { showText = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (zh) "向虚拟屏输入文本" else "Type into the display", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    singleLine = true,
                    label = { Text(if (zh) "文本（ASCII；非 ASCII 自动走 ADBKeyboard）" else "Text (ASCII; non-ASCII via ADBKeyboard)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (zh) "系统 input 命令只吃 ASCII；文本含中文时会自动检测当前输入法 —— 若已装并切换到 ADBKeyboard 就走 base64 广播输入，否则明确报错。"
                    else "Input only takes ASCII; for CJK the app auto-detects ADBKeyboard and uses its base64 broadcast (otherwise errors clearly).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showText = false }) { Text(if (zh) "取消" else "Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val v = textValue
                            showText = false
                            rec(JSONObject().put("action", "text").put("text", v))
                            perform("text") { VirtualDisplay.text(ctx, v, pkg) }
                        },
                        enabled = textValue.isNotBlank(),
                    ) { Text(if (zh) "发送" else "Send") }
                }
            }
        }
    }
}

/**
 * 单指手势：移动超过阈值 → swipe，否则 → tap。
 *
 * 不用 detectTapGestures + detectDragGestures 叠加（同一次 down 会被两个 detector
 * 抢，表现为「点一下也滑一下」），这里只有一个手势循环，判定权在本地。
 */
/**
 * 极低成本的「黑屏/未渲染」判定：按 32×32 网格采样，算亮度均值与方差。
 *
 * 为什么需要它：视频、Unity/UE 游戏、DRM 内容在普通 VirtualDisplay 上不会渲染
 * （secure content 只走 secure display），用户看到的是全黑画面，但系统一切正常。
 * 这里不假装能修，只负责把「这不是你操作错了」说清楚。
 */

/** 遥控按键（紧凑的一行 chip 式按钮；icon 为 null 时只显示文字）。 */
@Composable
private fun RemoteKey(
    label: String,
    icon: ImageVector?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private suspend fun PointerInputScope.remoteTouch(
    onTap: (Offset) -> Unit,
    onSwipe: (Offset, Offset, Int) -> Unit,
    onTransform: ((Float, Offset) -> Unit)? = null,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = down.position
        val started = System.currentTimeMillis()
        var last = start
        var moved = false
        var multi = false
        var haveTwo = false
        var prev1 = Offset.Zero
        var prev2 = Offset.Zero
        while (true) {
            val ev = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                // 双指：自定义视图的缩放/平移（单指仍是 tap/swipe）
                multi = true
                moved = true
                if (onTransform != null) {
                    val p1 = pressed[0].position
                    val p2 = pressed[1].position
                    if (!haveTwo) {
                        haveTwo = true
                        prev1 = p1
                        prev2 = p2
                    } else {
                        val prevD = (prev1 - prev2).getDistance().coerceAtLeast(1f)
                        val curD = (p1 - p2).getDistance()
                        val prevC = (prev1 + prev2) / 2f
                        val curC = (p1 + p2) / 2f
                        onTransform(curD / prevD, curC - prevC)
                        prev1 = p1
                        prev2 = p2
                    }
                }
                ev.changes.forEach { it.consume() }
                continue
            }
            haveTwo = false
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (ch.pressed) {
                if (!multi) {
                    last = ch.position
                    if ((last - start).getDistance() > 18f) moved = true
                }
                ch.consume()
            } else {
                ch.consume()
                break
            }
        }
        if (multi) return@awaitEachGesture
        val dt = (System.currentTimeMillis() - started).toInt()
        if (moved) onSwipe(start, last, dt.coerceIn(80, 3000)) else onTap(start)
    }
}

/** 全屏看虚拟屏画面（双指缩放/平移）；帧 State 在内部读取，避免整个设置页随帧重组。 */
@Composable
private fun VdFullViewDialog(frameState: State<Bitmap?>, zh: Boolean, onDismiss: () -> Unit) {
    val bmp = frameState.value ?: return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        var scale by remember { mutableStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val ts = rememberTransformableState { zoom, panChange, _ ->
            scale = (scale * zoom).coerceIn(1f, 8f)
            pan += panChange
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = pan.x, translationY = pan.y)
                    .transformable(ts),
                contentScale = ContentScale.Fit,
            )
            Row(Modifier.align(Alignment.TopEnd)) {
                TextButton(onClick = { scale = 1f; pan = Offset.Zero }) {
                    Text(if (zh) "复位" else "Reset", color = Color.White)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, null, tint = Color.White)
                }
            }
        }
    }
}

private fun jsonOf(m: Map<String, String>): JSONObject {
    val o = JSONObject()
    for ((k, v) in m) o.put(k.lowercase(), v)
    o.put("ok", m["OK"] != "false" && m["ERROR"] == null)
    return o
}

/**
 * 录制状态放在进程内：设置子页是 `when(dest)` 直接切换，页面组合会被销毁，
 * `remember` 会丢；而「录到一半切去看了眼别的东西」是很常见的动作。
 */
internal object VirtualDisplayRecord {
    val on = androidx.compose.runtime.mutableStateOf(false)
    val steps = androidx.compose.runtime.mutableStateOf<List<JSONObject>>(emptyList())
    /** 设备侧 screenrecord 是否在录 + 本次录像的设备侧路径（页面重建/切页后仍在）。 */
    val recording = androidx.compose.runtime.mutableStateOf(false)
    val recPath = androidx.compose.runtime.mutableStateOf("")
}
