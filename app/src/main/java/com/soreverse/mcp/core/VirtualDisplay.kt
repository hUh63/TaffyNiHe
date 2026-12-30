package com.soreverse.mcp.core

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * 塔菲逆核：隐藏虚拟屏（Virtual Display）控制面。
 *
 * ## 为什么必须走特权通道
 * `DisplayManager.createVirtualDisplay` 只允许「屏的 owner uid」把别的应用投上去，
 * 而且需要 `VIRTUAL_DISPLAY_FLAG_PUBLIC`。普通应用进程两者都没有 → 必须在 shell(2000)
 * 或 root 进程里建屏。这里复用 [PermissionManager] 的特权 exec（Shizuku UserService /
 * su），以 `app_process` 启动随 APK 打包的 `vd.jar` 宿主（见 assets/vdisplay/NOTICE.md）。
 *
 * ## 与「直接套一层 shell 脚本」的区别
 *  - 设备端脚本（assets/vdisplay/taffy-vd.sh）输出的全部是 `KEY=VALUE`，这里只做键值解析，
 *    不再抓自由文本（原方案大量 sed 正则，换 ROM 就失配）；
 *  - 截图走「设备侧 screencap → base64 分块回传 → App 侧落盘」，不经过 /sdcard、
 *    不产生相册残留；
 *  - 交互类动作优先用状态文件里缓存的 display id，只有「App 被用户搬回主屏」时才现查
 *    `dumpsys activity`（一次几百毫秒），避免每次点击都跑 dumpsys。
 *
 * 所有方法都可能被 UI 线程调用，**网络/特权 IO 一律由调用方放到 IO 线程**。
 * 无特权通道时统一返回 `ERROR=no_privileged_channel`，不抛异常。
 */
internal object VirtualDisplay {

    /** 功能总开关（设置 → 虚拟屏）。关闭时工具不广告、入口拒绝、后台监听停转。默认开启。 */
    fun isEnabled(ctx: Context): Boolean =
        runCatching { SettingsStore(ctx.applicationContext).virtualDisplayEnabled }.getOrDefault(true)

    const val BASE = "/data/local/tmp"
    const val SCRIPT = "$BASE/taffy-vd.sh"
    const val JAR = "$BASE/vd.jar"
    const val DISPLAY_NAME = "taffyvd"

    private const val ASSET_DIR = "vdisplay"
    private const val ASSET_JAR = "$ASSET_DIR/vd.jar"
    private const val ASSET_SH = "$ASSET_DIR/taffy-vd.sh"

    /**
     * 单块原始字节数：base64 后约 512KB，仍在 binder 事务上限（1MB）之内。
     * 原来是 160KB（base64 213KB）—— 一帧 PNG 要 5~12 次 shell 往返，实时显示时往返开销比截图本身还大；
     * 提到 384KB 后整帧传输的往返次数降到 1/3。
     */
    private const val CHUNK = 384 * 1024

    /** 单张截图上限（防止把整个内存吃满）。 */
    private const val MAX_REMOTE_BYTES = 48L * 1024 * 1024

    /** 本地保留的截图张数（截图是可再生成的调试产物，不无限增长）。 */
    private const val MAX_SHOTS = 40

    /** 已部署资产的指纹（进程内缓存，重启后首次调用会远程校验一次）。 */
    @Volatile private var deployedStamp: String = ""

    /** 本进程是否已经取过帧（首帧强制绕开设备侧 md5 去重）。 */
    /**
     * 本进程已成功取到过帧的去重命名空间（"" = MCP/脚本默认空间；"ui" / "live" = 页面）。
     * 设备侧 last-<d>-<key>.md5 跨进程保留且从不清理：App 重启后第一张若与上次末帧相同会回
     * UNCHANGED → 页面永远停在「等待画面」。所以每个命名空间在本进程的第一次都要强制取图。
     */
    private val shotSeenKeys: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    data class Shot(
        val file: File,
        val width: Int,
        val height: Int,
        val bytes: Long,
        val displayId: Int,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("file", file.absolutePath)
            .put("name", file.name)
            .put("width", width)
            .put("height", height)
            .put("bytes", bytes)
            .put("displayId", displayId)
    }

    // ── 通道 ──

    fun channelName(): String = when (PermissionManager.bestChannel()) {
        PermissionManager.Channel.ROOT -> "root"
        PermissionManager.Channel.SHIZUKU -> "shizuku"
        PermissionManager.Channel.DHIZUKU -> "dhizuku"
        else -> "none"
    }

    fun available(): Boolean = PermissionManager.bestChannel() != PermissionManager.Channel.NONE

    // ── 部署 ──

    /**
     * 把宿主 jar 与控制脚本推到 /data/local/tmp。
     *
     * 用「资产 sha256」做指纹：同版本且已部署过就只回 CACHED，不再重复写盘；
     * 脚本缺失（用户清过 /data/local/tmp、切换用户）由 [call] 的 127 分支自动重部署。
     */
    fun deploy(ctx: Context, force: Boolean = false): LinkedHashMap<String, String> {
        synchronized(this) {
            if (!available()) return linkedMapOf("OK" to "false", "ERROR" to "no_privileged_channel")
            val app = ctx.applicationContext
            val jar = readAsset(app, ASSET_JAR) ?: return linkedMapOf("OK" to "false", "ERROR" to "asset_missing:vd.jar")
            val sh = readAsset(app, ASSET_SH) ?: return linkedMapOf("OK" to "false", "ERROR" to "asset_missing:taffy-vd.sh")
            val stamp = sha256(jar) + ":" + sha256(sh)
            if (!force && stamp == deployedStamp) {
                return linkedMapOf("OK" to "true", "CACHED" to "true", "STAMP" to stamp.take(16))
            }
            // 进程重启后 deployedStamp 是空的：本地记的是同一份指纹，就先只问设备「还在不在」，
            // 而不是把 44KB 脚本 + jar 整份重推（原来每次重启 App 的首次调用要 5~7 次特权 exec）。
            val prefs = runCatching { app.getSharedPreferences("vd_prefs", Context.MODE_PRIVATE) }.getOrNull()
            if (!force && prefs?.getString("deploy_stamp", "") == stamp) {
                val chk = exec("test -s $SCRIPT && test -s $JAR && echo DEPLOYED", 15)
                if (chk.stdout.contains("DEPLOYED")) {
                    deployedStamp = stamp
                    return linkedMapOf("OK" to "true", "CACHED" to "true", "STAMP" to stamp.take(16))
                }
            }
            val rs = push(sh, SCRIPT, "755")
            val rj = push(jar, JAR, "644")
            val check = exec("test -s $SCRIPT && test -s $JAR && echo DEPLOYED", 20)
            val done = check.stdout.contains("DEPLOYED")
            if (done) {
                deployedStamp = stamp
                runCatching { prefs?.edit()?.putString("deploy_stamp", stamp)?.apply() }
            }
            val out = linkedMapOf(
                "OK" to done.toString(),
                "STAMP" to stamp.take(16),
                "SCRIPT" to if (rs.success) "ok" else "fail:" + rs.stderr.take(160),
                "JAR" to if (rj.success) "ok" else "fail:" + rj.stderr.take(160),
            )
            if (!done) out["CHECK"] = check.stdout.ifBlank { check.stderr }.take(200)
            return out
        }
    }

    private fun push(bytes: ByteArray, dest: String, mode: String): RootShell.Result {
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        // base64 字符集不含引号/反斜杠/$，外层再经 PrivilegeManager 的 quoteArg 包裹是安全的。
        // 必须分块：单个 argv 元素上限 MAX_ARG_STRLEN=128KB（Linux 内核硬限，超了 sh 直接 E2BIG 失败），
        // 整份 base64 塞一条 printf 时资产一涨（脚本 + jar 合计 >96KB 原始 → >128KB base64）部署就永久失败。
        // 块长取 48000（4 的倍数，base64 4 字符一组解码，逐块 append 结果与整段解码一致）。
        val chunks = if (b64.isEmpty()) listOf("") else b64.chunked(48000)
        var last: RootShell.Result = exec(": > $dest.tmp", 15)
        if (!last.success) return last
        for (c in chunks) {
            last = exec("printf %s '$c' | base64 -d >> $dest.tmp", 30)
            if (!last.success) {
                exec("rm -f $dest.tmp", 10)
                return last
            }
        }
        return exec("chmod $mode $dest.tmp && mv -f $dest.tmp $dest", 20)
    }

    private fun readAsset(ctx: Context, name: String): ByteArray? = runCatching {
        ctx.assets.open(name).use { input ->
            val out = ByteArrayOutputStream(16 * 1024)
            val buf = ByteArray(8192)
            var total = 0
            var overflow = false
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > 512 * 1024) { overflow = true; break }
                out.write(buf, 0, n)
            }
            if (overflow) null else out.toByteArray()
        }
    }.getOrNull()

    private fun sha256(bytes: ByteArray): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes)
        HexCodec.hex(md.digest())
    }.getOrDefault("")

    // ── 执行 ──

    private fun exec(cmd: String, timeoutSec: Long): RootShell.Result =
        runCatching { PermissionManager.exec(cmd, timeoutSec) }
            .getOrElse { RootShell.Result(-1, "", it.message ?: "exec failed") }

    /**
     * 跑一条控制面命令并解析成键值表。
     *
     * 127 / "No such file" 视为「脚本没部署」→ 自动部署一次再重试（用户清理过
     * /data/local/tmp 是最常见的失败原因，不能让用户自己去修）。
     */
    fun call(ctx: Context, args: String, timeoutSec: Long = 25): LinkedHashMap<String, String> {
        if (!available()) return linkedMapOf("ERROR" to "no_privileged_channel")
        var r = exec("sh $SCRIPT $args", timeoutSec)
        var m = kvText(r.stdout + "\n" + r.stderr)
        // 脚本没部署（127 / No such file）或设备上还是旧脚本（unknown_action，应用升级后最常见）
        // → 重新部署一次再试，而不是把「未知命令」丢给用户。
        if (r.code == 127 || r.stderr.contains("No such file", true) || r.stdout.contains("No such file", true) ||
            m["ERROR"] == "unknown_action"
        ) {
            deploy(ctx, force = true)
            r = exec("sh $SCRIPT $args", timeoutSec)
            m = kvText(r.stdout + "\n" + r.stderr)
        }
        if (m.isEmpty()) m["RAW"] = (r.stdout + r.stderr).trim().take(2000)
        if (!r.success && !m.containsKey("EXIT")) m["EXIT"] = r.code.toString()
        return m
    }

    private fun kvText(text: String): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val i = t.indexOf('=')
            if (i <= 0) continue
            val key = t.substring(0, i)
            if (key.isEmpty() || key.any { !(it.isLetterOrDigit() || it == '_') }) continue
            out[key] = t.substring(i + 1)
        }
        return out
    }

    // ── 状态 ──

    fun status(ctx: Context): JSONObject = statusFrom(call(ctx, "status", 20))

    /**
     * 状态 + 任务一次取回。
     *
     * UI 每轮轮询原本要起两次特权 shell（status 一次、tasks 一次），合并成一次
     * exec 后轮询成本直接减半 —— 这是「减少负载」里最直接的一处。
     */
    fun snapshot(ctx: Context): Pair<JSONObject, List<TaskRow>> {
        val m = call(ctx, "snapshot", 25)
        return statusFrom(m) to tasksFrom(m)
    }

    private fun statusFrom(m: Map<String, String>): JSONObject {
        val state = m["STATE"] ?: "UNKNOWN"
        val o = JSONObject()
        o.put("available", available())
        o.put("channel", channelName())
        o.put("state", state)
        o.put("running", state == "RUNNING")
        o.put("displayId", m["DISPLAY"]?.toIntOrNull() ?: -1)
        o.put("pid", m["PID"]?.toIntOrNull() ?: -1)
        o.put("task", m["TASK"]?.toIntOrNull() ?: -1)
        o.put("pkg", m["PKG"] ?: "")
        o.put("name", m["NAME"] ?: "")
        o.put("uptimeSec", m["UPTIME"]?.toLongOrNull() ?: 0L)
        o.put("size", m["SIZE"] ?: "")
        // 保持亮屏是设备侧状态：页面重建/重进后要能如实反映，不能只靠本地 remember
        o.put("stayOn", m["STAYON"] == "1")
        m["ERROR"]?.let { o.put("error", it) }
        m["EXIT"]?.let { o.put("exit", it) }
        return o
    }

    fun info(ctx: Context): JSONObject {
        val m = call(ctx, "info", 25)
        val o = JSONObject()
        for ((k, v) in m) o.put(k.lowercase(), v)
        o.put("available", available())
        o.put("channel", channelName())
        return o
    }

    fun diag(ctx: Context): JSONObject {
        val m = call(ctx, "diag", 25)
        val o = JSONObject()
        for ((k, v) in m) o.put(k.lowercase(), v)
        o.put("available", available())
        o.put("channel", channelName())
        o.put("jar", "$JAR")
        o.put("script", SCRIPT)
        return o
    }

    // ── 生命周期 ──

    fun start(ctx: Context, timeoutSec: Long = 30): JSONObject = action(ctx, "start", timeoutSec)

    // 45s：stop 要清虚拟屏上的任务（每个 force-stop）+ 等宿主退出，脚本已把「恢复系统设置」前移；
    // 原来的 25s 在任务多时容易顶到超时，把用户手机的息屏时间/动画缩放留在被改状态。
    fun stop(ctx: Context, timeoutSec: Long = 45): JSONObject = action(ctx, "stop", timeoutSec)

    fun park(ctx: Context): JSONObject = action(ctx, "park", 30)

    fun takeover(ctx: Context): JSONObject = action(ctx, "takeover", 30)

    /**
     * 把应用投放到虚拟屏。**只会落在这块虚拟屏里**：主屏已有同包任务时用
     * NEW_TASK|MULTIPLE_TASK 另起一份，单实例应用会结束主屏那份再投放 ——
     * 不会把用户的手机切到该应用前台（脚本侧回 `ISOLATED=...` 说明走了哪条兜底）。
     */
    fun launch(ctx: Context, pkg: String, activity: String = "", timeoutSec: Long = 40): JSONObject {
        if (pkg.isBlank()) return errorJson("package_required")
        if (!isPackageName(pkg)) return errorJson("invalid_package")
        if (activity.isNotBlank() && !isComponentTail(activity)) return errorJson("invalid_activity")
        val arg = if (activity.isBlank()) "launch ${shq(pkg)}" else "launch ${shq(pkg)} ${shq(activity)}"
        return action(ctx, arg, timeoutSec)
    }

    fun where(ctx: Context, pkg: String = ""): JSONObject {
        val m = call(ctx, "where" + pkgSuffix(pkg), 20)
        return kvJson(m)
    }

    /**
     * 虚拟屏当前前台的组件（pkg/activity）。
     *
     * 一次 dumpsys（30~60ms），比 `until=activity` 干等 20s 便宜 —— 模型/脚本想知道
     * 「刚才那一下点进了哪个页面」时用它，而不是再跑一次等待。
     */
    fun activity(ctx: Context, pkg: String = ""): JSONObject {
        val m = call(ctx, "activity" + pkgSuffix(pkg), 20)
        val top = m["TOP"].orEmpty()
        val o = JSONObject()
        o.put("ok", m["OK"] != "false" && m["ERROR"] == null)
        o.put("found", m["FOUND"] == "1" && top.isNotBlank())
        m["DISPLAY"]?.toIntOrNull()?.let { o.put("displayId", it) }
        if (top.isNotBlank()) {
            o.put("component", top)
            o.put("package", m["PKG"] ?: top.substringBefore('/'))
            o.put("activity", m["ACT"] ?: top.substringAfter('/', ""))
        }
        m["ERROR"]?.let { o.put("error", it) }
        return o
    }

    fun log(ctx: Context, lines: Int = 30): JSONObject {
        val n = lines.coerceIn(1, 400)
        val m = call(ctx, "log $n", 20)
        val text = StringBuilder()
        for (i in 1..n) {
            val line = m["L$i"] ?: continue
            text.append(line).append('\n')
        }
        val body = text.toString().trimEnd()
        val o = JSONObject()
        o.put("lines", body)
        // 按行数统计（原实现数 '\n'，最后一行没有换行时会少 1）
        o.put("count", if (body.isEmpty()) 0 else body.count { it == '\n' } + 1)
        m["ERROR"]?.let { o.put("error", it) }
        return o
    }

    // ── 输入注入 ──

    fun tap(ctx: Context, x: Int, y: Int, pkg: String = ""): JSONObject {
        if (x < 0 || y < 0) return errorJson("invalid_coordinates")
        val m = call(ctx, "tap $x $y" + pkgSuffix(pkg), 20)
        return kvJson(m)
    }

    fun swipe(ctx: Context, x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300, pkg: String = ""): JSONObject {
        // 缺参兜底 -1 时不能静静地把 `swipe -1 -1 -1 -1` 丢给 input（它接受负坐标并退出 0，
        // 一步什么都没滑的操作会被报成 ok=true —— 和 tap 的校验口径保持一致）。
        if (x1 < 0 || y1 < 0 || x2 < 0 || y2 < 0) return errorJson("invalid_coordinates")
        val d = durationMs.coerceIn(50, 5000)
        val m = call(ctx, "swipe $x1 $y1 $x2 $y2 $d" + pkgSuffix(pkg), 20)
        return kvJson(m)
    }

    /**
     * 不带坐标的滚动：按虚拟屏尺寸比例算起止点（模型/脚本不必记分辨率）。
     *
     * [dir] 是**手指滑动方向**：`up` = 手指向上滑（看下面的内容）；`down` / `left` / `right` 同理。
     * [amount] 为滑动距离占屏高（上下）或屏宽（左右）的比例（0.05~0.9，默认 0.5），
     * [times] 连续滑几次（1~10），每次之间留 120ms 让列表停稳。
     */
    fun scroll(
        ctx: Context,
        dir: String,
        amount: Double = 0.5,
        durationMs: Int = 300,
        times: Int = 1,
        pkg: String = "",
    ): JSONObject {
        val d = dir.trim().lowercase()
        if (d != "up" && d != "down" && d != "left" && d != "right") return errorJson("invalid_direction")
        val n = times.coerceIn(1, 10)
        val a = if (amount.isNaN()) 0.5 else amount.coerceIn(0.05, 0.9)
        val wh = screenSize(ctx) ?: return errorJson("no_display_size")
        val w = wh.first
        val h = wh.second
        val dur = durationMs.coerceIn(50, 5000)
        val ep = scrollEndpoints(d, w, h, a)
        val x1 = ep[0]
        val y1 = ep[1]
        val x2 = ep[2]
        val y2 = ep[3]
        var last = JSONObject()
        for (i in 0 until n) {
            last = swipe(ctx, x1, y1, x2, y2, dur, pkg)
            if (!last.optBoolean("ok", true)) {
                last.put("done", i)
                last.put("dir", d)
                return last
            }
            if (i < n - 1) runCatching { Thread.sleep(120) }
        }
        last.put("dir", d)
        last.put("amount", a)
        last.put("times", n)
        last.put("width", w)
        last.put("height", h)
        return last
    }

    /**
     * 滚动滑动的起止坐标（x1,y1,x2,y2）。[dir] 为手指方向：up = 从下往上滑（看下面的内容）。
     * 纯函数（不碰设备），单测直接断言坐标。
     */
    internal fun scrollEndpoints(dir: String, w: Int, h: Int, amount: Double): IntArray {
        val a = if (amount.isNaN()) 0.5 else amount.coerceIn(0.05, 0.9)
        val cx = w / 2
        val cy = h / 2
        val lo = 0.5 - a / 2
        val hi = 0.5 + a / 2
        return when (dir) {
            "up" -> intArrayOf(cx, (h * hi).roundToInt(), cx, (h * lo).roundToInt())
            "down" -> intArrayOf(cx, (h * lo).roundToInt(), cx, (h * hi).roundToInt())
            "left" -> intArrayOf((w * hi).roundToInt(), cy, (w * lo).roundToInt(), cy)
            "right" -> intArrayOf((w * lo).roundToInt(), cy, (w * hi).roundToInt(), cy)
            else -> intArrayOf(cx, cy, cx, cy)
        }
    }

    /** 虚拟屏尺寸（WxH）：优先 state 里的 size，缺失时退到 info 的 MAIN。 */
    private fun screenSize(ctx: Context): Pair<Int, Int>? {
        parseFrameSize(status(ctx).optString("size").substringBefore('@'))?.let { return it }
        val m = call(ctx, "info", 20)
        return parseFrameSize(m["MAIN"]?.substringBefore('@').orEmpty())
    }

    fun longPress(ctx: Context, x: Int, y: Int, pkg: String = ""): JSONObject {
        if (x < 0 || y < 0) return errorJson("invalid_coordinates")
        return kvJson(call(ctx, "longpress $x $y" + pkgSuffix(pkg), 25))
    }

    fun doubleTap(ctx: Context, x: Int, y: Int, pkg: String = ""): JSONObject {
        if (x < 0 || y < 0) return errorJson("invalid_coordinates")
        return kvJson(call(ctx, "dtap $x $y" + pkgSuffix(pkg), 25))
    }

    fun key(ctx: Context, keyCode: Int, pkg: String = ""): JSONObject {
        if (keyCode <= 0) return errorJson("invalid_keycode")
        val m = call(ctx, "key $keyCode" + pkgSuffix(pkg), 20)
        return kvJson(m)
    }

    /**
     * 文本注入。注意 `input text` 只接受 ASCII（Android 的 input 命令限制），
     * 中文需要目标 App 支持 intent 直达 —— 这里不做假成功，直接返回提示。
     */
    fun text(ctx: Context, value: String, pkg: String = ""): JSONObject {
        if (value.isEmpty()) return errorJson("empty_text")
        val ascii = value.all { it.code in 32..126 }
        if (ascii) return kvJson(call(ctx, "text " + shq(value) + pkgSuffix(pkg), 20))
        // 非 ASCII：`input text` 会静默失败。若当前输入法就是 ADBKeyboard，
        // 改走它的 base64 广播（UTF-8），这是 Android 上唯一不需要 root 的中文注入口。
        val ime = currentIme(ctx)
        if (ime.contains("adbkeyboard", true)) {
            val b64 = Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val o = kvJson(call(ctx, "textb64 $b64", 25))
            o.put("via", "adbkeyboard")
            o.put("hint", "已通过 ADBKeyboard 广播输入；若没收到，请确认焦点在虚拟屏上的输入框")
            return o
        }
        val o = errorJson("NON_ASCII_INPUT_UNSUPPORTED")
        o.put("ime", ime)
        o.put(
            "hint",
            "input text 只接受 ASCII，且当前输入法不是 ADBKeyboard。装上 ADBKeyboard 并把当前输入法切成它，" +
                "之后中文会自动走广播输入；也可以改用应用自身的 intent/深链直达目标页。",
        )
        return o
    }

    // ── 截图 ──

    /** 一帧结果：changed=false 表示与上一帧完全相同（脚本已按 md5 去重，没有回传字节）。 */
    data class Frame(val changed: Boolean, val shot: Shot?, val reason: String = "")

    /**
     * 截取虚拟屏（或 App 当前所在屏）。
     *
     * force=false 时设备侧按 md5 去重：画面与上一张完全相同只回 `UNCHANGED=1`，
     * 不产生整帧 base64 回传 —— 自动刷新时绝大多数帧是静止的。
     */
    fun shot(ctx: Context, pkg: String = "", force: Boolean = false, timeoutSec: Long = 120, md5Key: String = ""): Frame? {
        // 设备侧 md5 缓存在 /data/local/tmp 跨进程保留：App 重启后第一张如果恰好与「上一轮
        // 最后一次截图」相同，会被判成 UNCHANGED 而拿不到画面。所以推模式首帧强制取图。
        // md5Key 非空 = 独立去重命名空间（页面实时刷新用 "live"、手动截图用 "ui"）：
        // 与默认空间（MCP/脚本 shot）互不干扰，否则页面 350ms 一刷就会把 MCP 的 shot 刷成 UNCHANGED。
        val effKey = md5Key.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }
            ?: ""
        val effForce = force || !shotSeenKeys.contains(effKey)
        // 参数位置固定：shot <pkg> <force> <md5key>；key 非空时 force 位必须显式给 0/1 占位
        val args = when {
            effKey.isNotEmpty() -> "shot " + shq(pkg) + " " + (if (effForce) "1" else "0") + " " + effKey
            effForce -> "shot " + shq(pkg) + " 1"
            else -> "shot " + shq(pkg)
        }
        val m = call(ctx, args, timeoutSec)
        if (m["OK"] == "false") return null
        if (m["UNCHANGED"] == "1") return Frame(false, null)
        val shot = downloadShot(ctx, m) ?: return null
        // 拿到过一帧之后才认为「设备侧已有可对比的上一帧」；之前失败不算，否则界面可能一直空白
        shotSeenKeys.add(effKey)
        return Frame(true, shot)
    }

    /**
     * 实时显示用的一帧：设备侧 md5 没变只回 changed=false（不回传整帧），变了才下载。
     *
     * 与 [shot] 的区别：
     *  - 不强制取图（force 不传）→ 静止画面省掉整帧传输；
     *  - 落盘固定写 `<shotDir>/live-<md5Key>.png`（覆盖写，不产生一堆临时截图，也不进 pruneShots 计数）。
     */
    fun liveFrame(ctx: Context, pkg: String = "", timeoutSec: Long = 45, md5Key: String = "live"): Frame? {
        // 独立 md5 命名空间（页面 "live"、悬浮小窗 "livef"）：实时轮询与 MCP/脚本 shot 共用一份 md5 时，
        // 轮询一刷新就把设备侧 last-<d>.md5 改成当前画面，MCP shot(force=false) 之后恒回 UNCHANGED 且没有图。
        // 页面与小窗若也共用一个命名空间：谁先到谁更新 md5，另一方拿到 UNCHANGED → 随机丢帧停旧图。
        // 本进程第一次实时取帧强制一次：last-<d>-<key>.md5 跨进程保留，复活后若画面与上次末帧
        // 相同会一直回 UNCHANGED → 画面永远空白。之后照旧按 md5 去重。
        val key = md5Key.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } } ?: "live"
        val forceLive = !shotSeenKeys.contains(key)
        val m = call(ctx, "shot " + shq(pkg) + (if (forceLive) " 1 " else " 0 ") + key, timeoutSec)
        if (m["OK"] == "false") return null
        if (m["UNCHANGED"] == "1") return Frame(false, null)
        val path = m["SHOT"] ?: return null
        val size = m["SIZE"]?.toLongOrNull() ?: 0L
        if (path.isBlank() || !path.startsWith(BASE)) return null
        val bytes = readRemote(path, size, deleteAfter = true)
        if (bytes == null) {
            exec("rm -f $path", 10)
            return null
        }
        // 只记本命名空间：不代表 MCP shot 或别的调用方已有可对比的上一帧
        shotSeenKeys.add(key)
        val dir = shotDir(ctx)
        val f = File(dir, "live-$key.png")
        val okWrite = runCatching {
            // 临时文件必须唯一：页面与小窗并发回落时固定名 tmp 会互相截断，rename 出半截 PNG
            val tmp = File(dir, "live-$key-" + System.nanoTime() + "-" + (100..999).random() + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) {
                f.writeBytes(bytes)
                tmp.delete()
            }
        }.isSuccess
        if (!okWrite) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return Frame(
            true,
            Shot(
                f,
                opts.outWidth.coerceAtLeast(0),
                opts.outHeight.coerceAtLeast(0),
                bytes.size.toLong(),
                m["DISPLAY"]?.toIntOrNull() ?: -1,
            ),
        )
    }

    /**
     * 设备侧轮询直到画面变化（「点完按钮等加载」用），只回传变化后的那一帧。
     *
     * 比 App 端循环 shot 少 N 次 binder 往返与 N 次整帧传输，是这里最省钱的一步。
     */
    fun waitFrame(ctx: Context, pkg: String = "", timeoutSec: Int = 20): Frame? {
        val t = timeoutSec.coerceIn(2, 30)
        val m = call(ctx, "wait $t" + pkgSuffix(pkg), (t + 45).toLong())
        if (m["OK"] == "false") return null
        if (m["CHANGED"] != "1") return Frame(false, null)
        // 设备侧已判定变化但取图/回传失败：与「画面一直没变」是两回事，用 reason 区分
        val shot = downloadShot(ctx, m) ?: return Frame(false, null, "shot_fetch_failed")
        return Frame(true, shot)
    }

    /** 等到目标包（或当前虚拟屏）的前台 activity 命中 [activityTail]；超时返回 found=false（不是错误）。 */
    fun waitAct(ctx: Context, pkg: String = "", activityTail: String = "", timeoutSec: Int = 15): JSONObject {
        val t = timeoutSec.coerceIn(2, 30)
        var arg = "waitact $t"
        if (pkg.isNotBlank() || activityTail.isNotBlank()) arg += " " + shq(pkg)
        if (activityTail.isNotBlank()) arg += " " + shq(activityTail)
        val m = call(ctx, arg, (t + 30).toLong())
        if (m["OK"] == "false") return kvJson(m)
        val o = kvJson(m)
        o.put("found", m["FOUND"] == "1")
        o.put("waitedMs", m["WAITED"]?.toIntOrNull() ?: 0)
        return o
    }

    /** 等到画面稳定（连续相同帧累计 ≥ stableMs），返回稳定后的那一帧。 */
    fun waitStable(ctx: Context, pkg: String = "", timeoutSec: Int = 12, stableMs: Int = 700): Frame? {
        val t = timeoutSec.coerceIn(2, 30)
        val sm = stableMs.coerceIn(200, 5000)
        val m = call(ctx, "waitstable $t $sm" + pkgSuffix(pkg), (t + 45).toLong())
        if (m["OK"] == "false") return null
        if (m["STABLE"] != "1") return Frame(false, null)
        // 设备侧已稳定但取图/回传失败：不能报成「画面一直在变」，要给调用方一个可区分的失败原因
        val shot = downloadShot(ctx, m) ?: return Frame(false, null, "shot_fetch_failed")
        return Frame(true, shot)
    }

    private fun downloadShot(ctx: Context, m: Map<String, String>): Shot? {
        val path = m["SHOT"] ?: return null
        val size = m["SIZE"]?.toLongOrNull() ?: 0L
        val saved = saveRemote(ctx, path, size, "png") ?: return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(saved.second, 0, saved.second.size, opts)
        return Shot(
            saved.first,
            opts.outWidth.coerceAtLeast(0),
            opts.outHeight.coerceAtLeast(0),
            saved.second.size.toLong(),
            m["DISPLAY"]?.toIntOrNull() ?: -1,
        )
    }

    /** 把设备侧文件取回并落盘（取完即从设备删除），返回 (本地文件, 字节)。 */
    private fun saveRemote(ctx: Context, path: String, size: Long, ext: String): Pair<File, ByteArray>? {
        if (path.isBlank() || !path.startsWith(BASE)) return null
        val bytes = readRemote(path, size, deleteAfter = true)
        if (bytes == null) {
            exec("rm -f $path", 15)
            return null
        }
        val dir = shotDir(ctx)
        val f = File(dir, "cap-" + System.currentTimeMillis() + "-" + (100..999).random() + "." + ext)
        val okWrite = runCatching {
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) {
                f.writeBytes(bytes)
                tmp.delete()
            }
        }.isSuccess
        if (!okWrite) return null
        pruneShots(dir)
        return f to bytes
    }

    // ── 任务栈 ──

    data class TaskRow(val taskId: Int, val pkg: String, val visible: Boolean)

    /** 虚拟屏上的任务（可见的排前面）。 */
    fun tasks(ctx: Context): List<TaskRow> = tasksFrom(call(ctx, "tasks", 20))

    /**
     * 任务列表 + 设备侧错误（tool 层 action=tasks 用）。
     *
     * 原来 tool 直接 `ok(tasksJson)`：屏没起来 / 特权通道没授权时 `call()` 里的
     * `ERROR=no_display` 被 `tasksFrom` 丢掉，返回 `ok=true, count=0` —— 脚本的 expect 会通过，
     * 模型会得出「虚拟屏上没有任务」的错误结论。这里把 ERROR 一并带出（`ok=false + error=<code>`）。
     */
    fun tasksResult(ctx: Context): JSONObject {
        val m = call(ctx, "tasks", 20)
        val rows = tasksFrom(m)
        val arr = JSONArray()
        for (r in rows) {
            arr.put(JSONObject().put("taskId", r.taskId).put("package", r.pkg).put("visible", r.visible))
        }
        val o = JSONObject()
        o.put("count", rows.size)
        o.put("tasks", arr)
        val e = m["ERROR"]
        if (e != null) {
            o.put("ok", false)
            o.put("error", e)
            m["RAW"]?.let { o.put("raw", it) }
        }
        return o
    }

    private fun tasksFrom(m: Map<String, String>): List<TaskRow> {
        val out = ArrayList<TaskRow>()
        for ((k, v) in m) {
            if (!k.startsWith("TASK")) continue
            val p = v.split('|')
            if (p.size < 2) continue
            val id = p[0].toIntOrNull() ?: continue
            out.add(TaskRow(id, p[1], p.getOrNull(2) == "1"))
        }
        out.sortByDescending { it.visible }
        return out
    }

    // ── 绕开锁屏 / 息屏限制 ──

    /**
     * 保持亮屏（可选，默认关）。
     *
     * 虚拟屏在锁屏/息屏时会被 Keyguard 盖住，抓到的只有锁屏时钟。打开这个开关后
     * 会 `svc power stayon true` + 临时拉长息屏时间（原值记录在设备侧，off 或
     * stop 时自动恢复），并唤醒 + 尝试 `wm dismiss-keyguard`（无密码时有效）。
     */
    fun screenOn(ctx: Context, enable: Boolean): JSONObject =
        kvJson(call(ctx, "screenon " + (if (enable) "on" else "off"), 25))

    /** 唤醒屏幕并尝试解除锁屏。 */
    fun wake(ctx: Context): JSONObject = kvJson(call(ctx, "wake", 20))

    /**
     * 关闭系统动画缩放（窗口/过渡/动画时长 = 0）加速并稳定自动化；enable=false 恢复原值。
     * 原值保存在设备侧，stop 时也会自动恢复。
     */
    fun anim(ctx: Context, enable: Boolean): JSONObject =
        kvJson(call(ctx, "anim " + (if (enable) "1" else "0"), 25))

    /** 当前输入法（判断能否走 ADBKeyboard 输入非 ASCII）。 */
    fun currentIme(ctx: Context): String = call(ctx, "ime", 15)["IME"].orEmpty()

    /**
     * 无障碍层级里是否含某段文字（「按钮/标题真的在」）。
     *
     * dump 在设备侧做、匹配也在设备侧做，只回 `FOUND=1/0` —— XML 动辄几百 KB，
     * 回传给 App 再 grep 一遍纯属浪费。dump 失败会明确回 `ERROR=dump_failed`
     * （和「没找到」是两件完全不同的事，不能混）。
     */
    /**
     * 按无障碍文字/ID 点击：坐标由设备侧从 `bounds` 现算，脚本不必写死坐标。
     *
     * 精确匹配 `text=` / `content-desc=` / `resource-id=`，都没命中再退化成本地包含匹配。
     * 代价是 dump 一次 1~3s —— 换来的是一份脚本换分辨率/换语种/布局下移都不用改。
     */
    fun tapText(ctx: Context, needle: String, pkg: String = "", nth: Int = 1): JSONObject {
        if (needle.isBlank()) return errorJson("needle_required")
        val n = nth.coerceIn(1, 50)
        val m = call(ctx, "taptext " + shq(needle) + " " + shq(pkg) + " " + n, 40)
        val o = kvJson(m)
        m["X"]?.toIntOrNull()?.let { o.put("x", it) }
        m["Y"]?.toIntOrNull()?.let { o.put("y", it) }
        m["BOUNDS"]?.takeIf { it.isNotBlank() }?.let { o.put("bounds", it) }
        o.put("nth", n)
        return o
    }

    /**
     * 等某段文字出现（`waittext`）。自动化里「等页面加载完 / 等按钮出来」是最常见的一步，
     * 原来只能 `until stable` 靠画面猜。超时回 found=false（不是错误）；只有全程 dump
     * 都失败才是 dump_failed —— 两者必须在返回里分清。
     *
     * [tap] 为 true 时找到就地点击（坐标同样由 bounds 现算，不写死）。
     */
    fun waitText(
        ctx: Context,
        needle: String,
        timeoutSec: Int = 8,
        nth: Int = 1,
        pkg: String = "",
        tap: Boolean = false,
    ): JSONObject {
        if (needle.isBlank()) return errorJson("needle_required")
        val t = timeoutSec.coerceIn(1, 30)
        val n = nth.coerceIn(1, 50)
        val m = call(ctx, "waittext " + shq(needle) + " " + t + " " + n + " " + shq(pkg), (t + 35).toLong())
        if (m["OK"] == "false") return kvJson(m)
        val found = m["FOUND"] == "1"
        val o = JSONObject()
        o.put("found", found)
        o.put("waitedMs", m["WAITED"]?.toIntOrNull() ?: 0)
        o.put("timeoutSec", t)
        o.put("nth", n)
        val b = m["BOUNDS"].orEmpty()
        if (found) {
            if (b.isNotBlank()) o.put("bounds", b)
            val c = UiTree.centerOf(b)
            if (c != null) {
                o.put("x", c.first)
                o.put("y", c.second)
                if (tap) {
                    val tr = tap(ctx, c.first, c.second, pkg)
                    o.put("tapped", tr.optBoolean("ok", false))
                }
            }
        }
        return o
    }

    /**
     * 当前页面的节点清单（`uilist`）：给人和 AI「看这一屏上有什么可点的」。
     *
     * 设备侧只回「有文字的节点」，XML 不出设备。解析放在 [UiTree]（纯函数可单测）。
     */
    fun uiList(ctx: Context, pkg: String = "", limit: Int = 60): JSONObject {
        val n = limit.coerceIn(1, 200)
        val m = call(ctx, "uilist " + shq(pkg) + " " + n, 30)
        if (m["OK"] == "false") return kvJson(m)
        val nodes = UiTree.parse(m, n)
        val arr = JSONArray()
        for (node in nodes) arr.put(node.toJson())
        val o = JSONObject()
        o.put("count", nodes.size)
        o.put("nodes", arr)
        m["SIZE"]?.toIntOrNull()?.let { o.put("xmlBytes", it) }
        return o
    }

    fun uiContains(ctx: Context, needle: String, pkg: String = ""): JSONObject {
        if (needle.isBlank()) return errorJson("needle_required")
        val m = call(ctx, "ui " + shq(needle) + pkgSuffix(pkg), 30)
        val o = kvJson(m)
        o.put("found", m["FOUND"] == "1")
        return o
    }

    /**
     * 等某段文字从界面上消失（`waitgone`）—— 与 [waitText] 成对：等「加载中」遮罩退场、
     * 等弹窗关掉。超时仍可见回 gone=false（不是错误）；全程 dump 失败回 dump_failed。
     */
    fun waitGone(ctx: Context, needle: String, timeoutSec: Int = 8, pkg: String = ""): JSONObject {
        if (needle.isBlank()) return errorJson("needle_required")
        val t = timeoutSec.coerceIn(1, 30)
        val m = call(ctx, "waitgone " + shq(needle) + " " + t + pkgSuffix(pkg), (t + 35).toLong())
        if (m["OK"] == "false") return kvJson(m)
        val gone = m["GONE"] == "1"
        val o = JSONObject()
        o.put("gone", gone)
        // 同时回 found：脚本的 expect(want=found/notfound) 判的是上一步的 found 布尔，
        // waittext 用它表示「等到了」，waitgone 用它表示「确实消失了」。
        o.put("found", gone)
        o.put("waitedMs", m["WAITED"]?.toIntOrNull() ?: 0)
        o.put("timeoutSec", t)
        return o
    }

    fun parkTask(ctx: Context, taskId: Int): JSONObject {
        if (taskId <= 0) return errorJson("invalid_task")
        return kvJson(call(ctx, "parktask $taskId", 25))
    }

    /**
     * 把误落到主屏（或别的屏）的该包任务搬回虚拟屏。
     *
     * 「虚拟屏里跑的后台应用」不该停留在手机前台：正常 launch 已经保证落在虚拟屏，
     * 这里给用户/AI 一个显式的兜底动作（例如用户点到了「接管/停放」，或系统把任务顶了出去）。
     */
    fun reclaim(ctx: Context, pkg: String = ""): JSONObject {
        val p = pkg.trim()
        if (p.isNotEmpty() && !isPackageName(p)) return errorJson("invalid_package")
        return kvJson(call(ctx, if (p.isEmpty()) "reclaim" else "reclaim " + shq(p), 25))
    }

    // ── 录屏 ──

    fun recordStart(ctx: Context, seconds: Int = 60, bitRate: Int = 4_000_000): JSONObject {
        val sec = seconds.coerceIn(5, 180)
        val br = bitRate.coerceIn(500_000, 20_000_000)
        // 回传走特权 exec 分块 base64，单文件上限 48MB：预估超限就明确拒绝，而不是录完拿不回来
        val estimate = sec.toLong() * br / 8L
        if (estimate > MAX_REMOTE_BYTES) {
            val o = errorJson("record_too_large")
            o.put("estimateBytes", estimate)
            o.put("limitBytes", MAX_REMOTE_BYTES)
            o.put("hint", "预估 ${estimate / 1048576}MB 超过回传上限 ${MAX_REMOTE_BYTES / 1048576}MB，请降低码率或缩短时长")
            return o
        }
        return kvJson(call(ctx, "record start $sec $br", 25))
    }

    /**
     * 设备侧是否正在录屏（`record state`）。
     * 页面组合会被销毁、App 也可能重启 —— 只看本地状态会出现「设备还在录、界面显示未录」，
     * 再点录制就会起第二个 screenrecord（脚本侧已拒绝 already_recording，这里用于把界面显示对齐）。
     */
    fun recordState(ctx: Context): JSONObject {
        val m = call(ctx, "record state", 20)
        val o = kvJson(m)
        val on = m["RECORDING"] == "1"
        o.put("recording", on)
        o.put("file", if (on) (m["FILE"] ?: "") else "")
        return o
    }

    /** 停止录屏并取回 mp4（设备侧文件删除）。返回 {ok, file, bytes} 或 {ok=false, error}。 */
    fun recordStop(ctx: Context): JSONObject {
        val m = call(ctx, "record stop", 90)
        if (m["OK"] == "false") return kvJson(m)
        val path = m["FILE"] ?: return errorJson("no_recording")
        val size = m["SIZE"]?.toLongOrNull() ?: 0L
        // 空文件 / 超限的两条早退分支：设备侧 rec.pid 已删、screenrecord 已杀，这份 mp4
        // 再没有引用方 —— 不删就会永久留在 /data/local/tmp/.vs（还会被后续 start 留成「最新一份」）。
        if (size <= 0L) {
            exec("rm -f $path", 15)
            return errorJson("record_empty")
        }
        if (size > MAX_REMOTE_BYTES) {
            exec("rm -f $path", 15)
            val o = errorJson("record_too_large")
            o.put("bytes", size)
            o.put("hint", "录制文件 ${size / 1048576}MB 超过回传上限 ${MAX_REMOTE_BYTES / 1048576}MB，设备侧临时文件已删除")
            return o
        }
        val saved = saveRemote(ctx, path, size, "mp4") ?: return errorJson("record_fetch_failed")
        return JSONObject().put("ok", true).put("file", saved.first.absolutePath).put("bytes", saved.second.size.toLong())
    }

    private fun readRemote(path: String, size: Long, deleteAfter: Boolean = false): ByteArray? {
        if (size <= 0L || size > MAX_REMOTE_BYTES) return null
        val total = size.toInt()
        // 预分配一整块按偏移填：原来 ByteArrayOutputStream(size) 之后再 toByteArray() 还要再拷一份，
        // 48MB 录制峰值直接翻倍成 96MB。块读不满就立刻失败：少一截的截图/录像是坏文件，
        // 旧代码按 take 推进偏移、下一块 skip 错位，只会把数据读花后静默交出去。
        val out = ByteArray(total)
        var off = 0
        while (off < total) {
            val want = minOf(CHUNK, total - off)
            val count = (want + 1023) / 1024
            val r = exec("dd if=$path bs=1024 skip=${off / 1024} count=$count 2>/dev/null | base64", 45)
            if (!r.success) return null
            // 快路径：`Base64.DEFAULT` 的解码器本身跳过换行/空白，直接解原串可省掉 b64Compact 的整串拷贝
            // （每块 384KB = 512KB base64 字符串，实时帧每帧都要来一次）。解码器若不接受空白再回落过滤路径。
            val part = runCatching { Base64.decode(r.stdout, Base64.DEFAULT) }.getOrNull()
                ?: runCatching { Base64.decode(b64Compact(r.stdout), Base64.DEFAULT) }.getOrNull()
                ?: return null
            if (part.size < want) return null
            System.arraycopy(part, 0, out, off, want)
            off += want
        }
        // 全部块解码成功后再删设备侧文件：旧实现把 `&& rm -f` 拼在管道后面，sh 的管道退出码取最后一个
        // 命令（base64 恒 0）→ dd 失败也照样删，结果是「数据没拿到、文件也没了」。
        if (deleteAfter) runCatching { exec("rm -f $path", 15) }
        return out
    }

    /** base64 命令输出只有 base64 字符与换行：没有就原样返回，有就一遍过滤（省掉两次整串 replace 拷贝）。 */
    private fun b64Compact(s: String): String {
        for (c in s) {
            if (c == '\n' || c == '\r' || c == ' ') {
                val sb = StringBuilder(s.length)
                for (x in s) if (x != '\n' && x != '\r' && x != ' ') sb.append(x)
                return sb.toString()
            }
        }
        return s.trim()
    }

    /** 截图/录制目录：配了工作区就放 `<工作区>/taffy-out/vdisplay`，否则应用私有目录。 */
    fun shotDir(ctx: Context): File {
        val app = ctx.applicationContext
        val ws = runCatching { WorkspacePolicy.workDirPath(app) }.getOrNull()
        val root = runCatching { OutputPaths.productRoot(ws, app.filesDir) }.getOrElse { File(app.filesDir, "vdisplay") }
        val dir = File(root, "vdisplay")
        runCatching { dir.mkdirs() }
        return dir
    }

    private fun pruneShots(dir: File) {
        runCatching {
            val files = dir.listFiles { f -> f.isFile && (f.name.startsWith("cap-") || f.name.startsWith("shot-")) }
                ?: return
            if (files.size <= MAX_SHOTS) return
            files.sortedBy { it.lastModified() }.take(files.size - MAX_SHOTS).forEach { it.delete() }
        }
    }

    // ── 内部工具 ──

    private fun action(ctx: Context, cmd: String, timeoutSec: Long): JSONObject = kvJson(call(ctx, cmd, timeoutSec))

    /** KEY=VALUE → JSON，同时保证 `ok` 字段与 `error` 语义一致，UI/MCP 两端共用一套判断。 */
    private fun kvJson(m: Map<String, String>): JSONObject {
        val o = JSONObject()
        for ((k, v) in m) o.put(k.lowercase(), v)
        val failed = m["ERROR"] != null || m["OK"] == "false" || m["STATE"] == "FAIL"
        o.put("ok", !failed)
        m["ERROR"]?.let { o.put("error", it) }
        return o
    }

    private fun errorJson(code: String): JSONObject = JSONObject().put("ok", false).put("error", code)

    private fun pkgSuffix(pkg: String): String = if (pkg.isBlank()) "" else " " + shq(pkg)

    private fun isPackageName(s: String): Boolean =
        s.length in 3..200 && s.all { it.isLetterOrDigit() || it == '.' || it == '_' }

    private fun isComponentTail(s: String): Boolean =
        s.length in 1..200 && s.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '$' }

    /** 单引号包裹（唯一的 shell 元字符处理入口；里面的单引号按 POSIX 方式断开拼接）。 */
    private fun shq(s: String): String {
        if (s.isEmpty()) return "''"
        val sb = StringBuilder(s.length + 4)
        sb.append('\'')
        for (c in s) {
            if (c == '\'') sb.append("'\\''") else sb.append(c)
        }
        sb.append('\'')
        return sb.toString()
    }
}
