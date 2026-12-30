package com.soreverse.mcp.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 虚拟屏「实时帧流」客户端（App 侧）。
 *
 * 旧的实时方式是一帧一个特权 shell 往返（截图 PNG → base64 分块回传 → 解码），帧率被
 * 截图与往返开销卡在 1~2fps。这里改成**设备侧推流**：
 *  - App 在 127.0.0.1 开一个临时 ServerSocket；
 *  - 用特权通道后台拉起 [VdStreamMain]（app_process，shell/root uid）连回来；
 *  - 助手用 SurfaceControl 镜像 + ImageReader 以显示刷新节拍抓帧（失败退化为 screencap PNG 循环），
 *    下采样成 `maxWidth` 并压成 JPEG，按 `[4字节长度][JPEG]` 连续推送；
 *  - App 侧只负责解 JPEG → 在主线程回调 Bitmap，帧率可到 30~60fps（远高于旧方式）。
 *
 * 用不上时（无通道 / 虚拟屏没跑 / 总开关关闭）[start] 直接返回 false，调用方回落旧轮询。
 */
internal object VirtualDisplayStream {

    private val main = Handler(Looper.getMainLooper())
    private val runFlag = AtomicBoolean(false)

    @Volatile private var server: ServerSocket? = null
    @Volatile private var client: Socket? = null
    @Volatile private var reader: Thread? = null
    /** 帧回调：Bitmap + 该帧对应的虚拟屏真实尺寸（握手时的 WxH，0 = 未知）。 */
    @Volatile private var frameSink: ((Bitmap, Int, Int) -> Unit)? = null
    @Volatile private var stopSink: (() -> Unit)? = null
    /** 当前流归属（页面 / 悬浮小窗各持一个 token）；只有 owner 能停流，避免一方退出把另一方的流停掉。 */
    @Volatile private var ownerToken: Any? = null

    @Volatile var running: Boolean = false
        private set
    @Volatile var fps: Int = 0
        private set
    /** 助手当前走的抓帧路线：mirror（镜像）/ png（screencap 兜底） */
    @Volatile var mode: String = ""
        private set
    @Volatile var lastError: String = ""
        private set
    @Volatile var lastFrameAt: Long = 0L
        private set
    /** 助手附加说明（目前是镜像路线失败原因，已退回 screencap 兜底时非空） */
    @Volatile var note: String = ""
        private set
    /**
     * 帧源（虚拟屏）的真实显示尺寸（设备侧握手告知）。帧位图会被下采样到 maxWidth，
     * 触控注入前必须按这个尺寸把位图坐标换算回设备坐标。0 = 未知（按位图尺寸处理）。
     */
    @Volatile var deviceWidth: Int = 0
        private set
    @Volatile var deviceHeight: Int = 0
        private set
    /**
     * 背压是否生效：客户端连续丢帧（主线程忙、消费不过来）时会通知助手端暂停抓帧/编码，
     * 恢复后再通知它继续。`stream` 状态里能看到当前是否在降载。
     */
    @Volatile var throttled: Boolean = false
        private set

    /** 帧流预设（画质 / 帧率 / 宽度），持久化在 vd_prefs/stream_profile；页面与悬浮小窗共用。 */
    data class Profile(val key: String, val zh: String, val en: String, val fps: Int, val quality: Int, val width: Int)

    val PROFILES: List<Profile> = listOf(
        Profile("saver", "省流", "Saver", 15, 60, 360),
        Profile("balanced", "均衡", "Balanced", 30, 75, 540),
        Profile("sharp", "清晰", "Sharp", 60, 88, 720),
    )
    const val DEFAULT_PROFILE: String = "balanced"

    /** 读取当前预设（读 SharedPreferences，可在 IO 线程调用；缺省/非法值回落 balanced）。 */
    fun profile(ctx: Context): Profile {
        val key = runCatching {
            ctx.applicationContext.getSharedPreferences("vd_prefs", Context.MODE_PRIVATE)
                .getString("stream_profile", DEFAULT_PROFILE)
        }.getOrNull()
        return PROFILES.firstOrNull { it.key == key } ?: PROFILES[1]
    }

    /** 设置预设；未知 key 返回 null。 */
    fun setProfile(ctx: Context, key: String): Profile? {
        val p = PROFILES.firstOrNull { it.key == key.trim().lowercase() } ?: return null
        runCatching {
            ctx.applicationContext.getSharedPreferences("vd_prefs", Context.MODE_PRIVATE)
                .edit().putString("stream_profile", p.key).apply()
        }
        return p
    }

    /**
     * 启动帧流（阻塞等待助手连回，最多约 3.5s，**必须在 IO 线程调用**）。
     *
     * @param onFrame 在主线程回调；每帧一个已解码 Bitmap + 该帧的虚拟屏真实尺寸（dw, dh；0 = 未知）。
     *   尺寸**随帧带上**：流停时 cleanup 会把 deviceWidth/Height 清零，回调方若在读回调里
     *   再去读那两个静态量，可能拿到 0 → 坐标换算退回位图尺寸 → 点击整体偏位。
     *   （调用方不要长期持有旧帧以外的引用）
     * @param onStop 流意外结束时在主线程回调（主动 [stop] 不会触发）
     */
    private val startLock = Any()

    fun start(
        ctx: Context,
        maxFps: Int = 30,
        quality: Int = 75,
        maxWidth: Int = 540,
        owner: Any? = null,
        onFrame: (Bitmap, Int, Int) -> Unit,
        onStop: () -> Unit = {},
    ): Boolean {
        synchronized(startLock) {
            // owner 隔离的 TOCTOU：调用方「ownedByOther 检查 → start()」不是原子的，而 stop() 是无条件的 ——
            // 页面与小窗同时起流时后到者会把先到者的流掐掉。持锁复核：别的 owner 正在推流就拒绝（调用方走回落）。
            val cur = ownerToken
            if (running && owner != null && cur != null && cur !== owner) {
                lastError = "owned_by_other"
                return false
            }
            stop()
        }
        lastError = ""
        fps = 0
        mode = ""
        note = ""
        deviceWidth = 0
        deviceHeight = 0
        throttled = false
        lastFrameAt = 0L
        val app = ctx.applicationContext
        if (!VirtualDisplay.isEnabled(app)) {
            lastError = "disabled"
            return false
        }
        if (!VirtualDisplay.available()) {
            lastError = "no_privileged_channel"
            return false
        }
        val st = runCatching { VirtualDisplay.status(app) }.getOrNull()
        if (st == null || !st.optBoolean("running", false)) {
            lastError = "not_running"
            return false
        }
        val disp = st.optInt("displayId", -1)
        if (disp < 0) {
            lastError = "no_display"
            return false
        }
        val apk = runCatching {
            app.packageManager.getApplicationInfo(app.packageName, 0).sourceDir
        }.getOrNull().orEmpty()
        if (apk.isBlank() || !java.io.File(apk).canRead()) {
            lastError = "no_apk_path"
            return false
        }
        return try {
            val serverSock = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
            serverSock.soTimeout = 3500
            server = serverSock
            val port = serverSock.localPort
            val cls = VdStreamMain::class.java.name
            val q = apk.replace("'", "")
            // 设备侧后台拉起助手：setsid 脱离会话 + 重定向 stdin/stdout，父 shell 立刻返回。
            // 包装成 `sh -c "..."` 是因为 ShizukuUserService.execProcess 只对 sh -c 前缀走 shell 解析，
            // 其余命令会被 Runtime.exec(String) 按空格切开（引号与 & 全部失效）。
            val inner = "setsid sh -c \"CLASSPATH='$q' app_process -Djava.class.path='$q' /system/bin $cls " +
                "$port $disp ${maxFps.coerceIn(1, 120)} ${quality.coerceIn(30, 100)} ${maxWidth.coerceIn(160, 2400)}\" " +
                ">/dev/null 2>&1 < /dev/null &"
            val esc = inner.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("`", "\\`")
            val cmd = "sh -c \"$esc\""
            runCatching { PermissionManager.exec(cmd, 20) }
            val sock = serverSock.accept()
            client = sock
            frameSink = onFrame
            stopSink = onStop
            ownerToken = owner ?: Any()
            runFlag.set(true)
            running = true
            val t = Thread({ readLoop(sock) }, "taffy-vd-stream").apply { isDaemon = true }
            reader = t
            t.start()
            true
        } catch (e: Throwable) {
            lastError = if (e is java.net.SocketTimeoutException) "helper_timeout" else (e.message ?: e.javaClass.simpleName)
            cleanup(false)
            false
        }
    }

    /**
     * 停止帧流。[owner] 非空时只在当前流属于该 owner 时才停（页面/悬浮小窗共用一个单例，
     * 不能因为其中一方退出就把另一方的流也掐了）；[owner] 为空表示无条件停止（新 start 前清理用）。
     */
    fun stop(owner: Any? = null) {
        if (owner != null && ownerToken !== owner) return
        runFlag.set(false)
        runCatching { reader?.interrupt() }
        reader = null
        cleanup(false)
    }

    /** 当前流是否由 [owner] 持有并运行中。 */
    fun isOwner(owner: Any?): Boolean = running && owner != null && ownerToken === owner

    /**
     * 是否有「另一个 owner」的帧流正在跑。
     *
     * 帧流是单例（一个 ServerSocket / 一个设备侧助手）：页面与悬浮小窗共用它，
     * 后 start 的会把前一个 stop 掉。调用方先看这个，别的 owner 在用时就不抢，走自己的回落。
     */
    fun ownedByOther(owner: Any?): Boolean = running && owner != null && ownerToken !== owner

    fun status(): JSONObject = JSONObject()
        .put("running", running)
        .put("fps", fps)
        .put("mode", mode)
        .put("note", note)
        .put("width", deviceWidth)
        .put("height", deviceHeight)
        .put("throttled", throttled)
        .put("error", lastError)
        .put("lastFrameAt", lastFrameAt)

    private fun readLoop(sock: Socket) {
        try {
            sock.tcpNoDelay = true
            val din = DataInputStream(BufferedInputStream(sock.getInputStream(), 1 shl 16))
            // 本帧流的设备尺寸快照（局部变量：cleanup 清零静态量不影响已入队的帧）
            var frameDw = 0
            var frameDh = 0
            val hsLen = din.readInt()
            if (hsLen in 1..1024) {
                val hb = ByteArray(hsLen)
                din.readFully(hb)
                val hs = String(hb, Charsets.UTF_8)
                // 握手格式：mode[|note[|WxH]]（note=镜像失败原因；WxH=虚拟屏真实尺寸，用于触控坐标换算）
                val parts = hs.split('|')
                mode = parts.getOrElse(0) { "" }
                if (parts.size > 1) note = parts[1]
                parseFrameSize(parts.getOrNull(2))?.let { (w, h) ->
                    deviceWidth = w
                    deviceHeight = h
                    frameDw = w
                    frameDh = h
                }
            } else {
                throw IOException("bad handshake")
            }
            var frames = 0
            var t0 = System.currentTimeMillis()
            // 读缓冲复用：每帧 new ByteArray(len) 在 30~60fps 下是每秒几 MB 的无谓分配
            var buf = ByteArray(192 * 1024)
            // 主线程忙不过来时只保留最新一帧（不排队）：否则 30~60fps 下 handler 队列越积越长，
            // 每帧各持一个解码位图（540x1200 ≈ 2.6MB），延迟和内存一起炸。
            val latest = AtomicReference<Bitmap?>(null)
            val drain = AtomicBoolean(false)
            // 反向控制通道：往 socket 写 1 个字节告诉助手「客户端忙，先别抓帧/编码」('T') 或「恢复」('R')。
            // 助手侧的 watchdog 线程本来就在读这个 socket 直到 EOF，顺带解析这两个字节即可。
            val ctrlOut = runCatching { sock.getOutputStream() }.getOrNull()
            // 本帧流自己的背压标志（成员 throttled 是给 status()/UI 看的快照，CAS 用这个）
            val throttledFlag = AtomicBoolean(false)
            val deliver = Runnable {
                // 旧流的遗留回调（已经被 stop/新 start 取代）：不要拿旧帧覆盖新流的画面
                if (client !== sock) return@Runnable
                drain.set(false)
                // 主线程把上一帧取走了 = 它空出来了：若之前降过载，立刻叫助手恢复抓帧
                // （必须在 deliver 里发：助手被降载后不再发帧，readLoop 会阻塞在读上，等不到下一帧）
                if (throttledFlag.compareAndSet(true, false)) {
                    throttled = false
                    runCatching { ctrlOut?.write('R'.code); ctrlOut?.flush() }
                }
                val b = latest.getAndSet(null) ?: return@Runnable
                val cb = frameSink
                if (cb != null) runCatching { cb(b, frameDw, frameDh) }
            }
            var skipped = 0
            // `client === sock`：stop() 后立刻 start() 时 runFlag 会被新流重新置 true，
            // 只看 runFlag 会让旧线程继续读旧 socket（直到被 close 抛出为止）。
            while (runFlag.get() && client === sock) {
                val len = din.readInt()
                if (len <= 0 || len > 8 * 1024 * 1024) break
                if (len > buf.size) buf = ByteArray(len)
                din.readFully(buf, 0, len)
                // 上一帧还在主线程队列里没被取走（drain=true）→ 这帧连 JPEG 解码都省掉，直接丢。
                // 画面总是看最新的，解码与位图分配（540x1200 ≈ 2.6MB/帧）才是这里最贵的开销。
                if (drain.get()) {
                    skipped++
                    // 连续被丢 ≥ 6 帧：主线程确实消费不过来 → 叫助手别急着抓帧/编码（省设备端 CPU 与电）
                    if (skipped >= 6 && throttledFlag.compareAndSet(false, true)) {
                        throttled = true
                        runCatching { ctrlOut?.write('T'.code); ctrlOut?.flush() }
                    }
                    continue
                }
                skipped = 0
                if (throttledFlag.compareAndSet(true, false)) {
                    throttled = false
                    runCatching { ctrlOut?.write('R'.code); ctrlOut?.flush() }
                }
                val bmp = runCatching { BitmapFactory.decodeByteArray(buf, 0, len) }.getOrNull() ?: continue
                frames++
                lastFrameAt = System.currentTimeMillis()
                val now = System.currentTimeMillis()
                if (now - t0 >= 1000) {
                    fps = ((frames * 1000L) / (now - t0)).toInt()
                    frames = 0
                    t0 = now
                }
                // 被替换的未消费帧要 recycle：背压抖动时 main 还没取走就来了新帧，
                // 旧图既没进回调也没人回收（540x1200 ≈ 2.6MB native 内存/帧，只等 GC）。
                latest.getAndSet(bmp)?.let { old -> if (old !== bmp) runCatching { old.recycle() } }
                if (drain.compareAndSet(false, true)) main.post(deliver)
            }
        } catch (_: Throwable) {
            // 对端断开 / 被 stop
        } finally {
            cleanup(true, sock)
        }
    }

    /**
     * 收尾。[bySocket] 非空表示由某条 readLoop 的 finally 调用：只有它仍是「当前这条流」
     * （client === bySocket）时才动共享状态 —— 否则（已经被新流取代）只关掉它自己的 socket。
     * 原来没有这个判定：stop() 之后马上 start()，旧线程的 finally 会把**新**流的 client
     * 关掉并把 running 置 false，表现为「刚连上就断」。
     */
    private fun cleanup(notify: Boolean, bySocket: Socket? = null) = synchronized(startLock) {
        // 「身份判定 → 改共享状态」必须与 start()/stop() 同锁原子：读线程的 finally 不在
        // startLock 里，旧流的收尾若判定通过后被新 start() 插队，会把刚建立的新流整个清掉。
        if (bySocket != null && client !== bySocket) {
            runCatching { bySocket.close() }
            return@synchronized
        }
        val wasRunning = runFlag.getAndSet(false) || running
        val cb = stopSink
        running = false
        fps = 0
        throttled = false
        // 会话级读数必须一起清零：deviceWidth/Height 是进程级静态字段（只在 start() 里清），
        // 流停掉后帧源回到全尺寸截图，残留的旧握手尺寸会让 toDevice 的 rx=dw/bw ≠ 1 → 点击整体缩放偏位；
        // mode/note/lastFrameAt 残留则让 action=stream 在流已停止时仍报「镜像运行中」。
        deviceWidth = 0
        deviceHeight = 0
        mode = ""
        note = ""
        lastFrameAt = 0L
        runCatching { client?.close() }
        runCatching { server?.close() }
        client = null
        server = null
        ownerToken = null
        if (notify && wasRunning && cb != null) main.post { runCatching { cb() } }
        frameSink = null
        stopSink = null
    }
}

/** 握手里的 "WxH" → (w, h)；缺省/非法/越界（1..16384）返回 null。 */
internal fun parseFrameSize(s: String?): Pair<Int, Int>? {
    val t = s?.trim().orEmpty()
    val i = t.indexOf('x')
    if (i <= 0 || i >= t.length - 1) return null
    val w = t.substring(0, i).toIntOrNull() ?: return null
    val h = t.substring(i + 1).toIntOrNull() ?: return null
    if (w !in 1..16384 || h !in 1..16384) return null
    return w to h
}
