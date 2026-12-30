package com.soreverse.mcp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.soreverse.mcp.MainActivity
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.VdView
import com.soreverse.mcp.core.VdViewMode
import com.soreverse.mcp.core.VirtualDisplay
import com.soreverse.mcp.core.VirtualDisplayStream
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 虚拟屏**悬浮小窗**（类似系统小窗模式）：把虚拟屏画面挂到「其他应用之上」的悬浮窗里，
 * 可拖动标题栏移动、拖右下角调节大小、钮收起/暂停/关闭，画面实时刷新；
 * 在小窗画面上点按/拖动 = 直接向虚拟屏注入 tap/swipe（映射公式与页面共用 [VdView]）。
 *
 * 为什么用原生 View 而不是 Compose：Service 里挂 ComposeView 需要自造 LifecycleOwner，
 * 宿主 App 切后台后容易崩；小窗只是「一张图 + 标题栏 + 缩放手柄」，原生 View 更稳更快。
 */
class VirtualDisplayFloatService : Service() {

    companion object {
        const val ACTION_STOP = "com.soreverse.mcp.action.VD_FLOAT_STOP"
        private const val CHANNEL_ID = "taffy_vd_float"
        private const val NOTIF_ID = 0x4144
        private const val EXTRA_PKG = "pkg"

        /** 小窗是否在显示（进程内；页面轮询/状态读取它）。 */
        @Volatile
        var isRunning: Boolean = false
            private set

        /** 启动小窗（需已授予悬浮窗权限；虚拟屏总开关关闭时拒绝）。 */
        fun start(ctx: Context, pkg: String = ""): Boolean {
            val app = ctx.applicationContext
            if (!VirtualDisplay.isEnabled(app)) return false
            if (!Settings.canDrawOverlays(app)) return false
            return runCatching {
                val i = Intent(app, VirtualDisplayFloatService::class.java).putExtra(EXTRA_PKG, pkg)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(i) else app.startService(i)
                true
            }.getOrDefault(false)
        }

        fun stop(ctx: Context) {
            runCatching {
                val app = ctx.applicationContext
                app.stopService(Intent(app, VirtualDisplayFloatService::class.java))
            }
        }

        fun status(ctx: Context): JSONObject = JSONObject()
            .put("running", isRunning)
            .put("overlayGranted", Settings.canDrawOverlays(ctx))
            .put("enabled", VirtualDisplay.isEnabled(ctx))
    }

    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var content: FrameLayout? = null
    private var image: ImageView? = null
    private var hint: TextView? = null
    private var pauseBtn: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val alive = AtomicBoolean(true)
    private val paused = AtomicBoolean(false)
    /** 帧流归属 token（小窗自己的，不会误停页面的流） */
    private val streamOwner = Any()
    private var pkg: String = ""
    private var frameThread: Thread? = null

    private var bmpW = 0
    private var bmpH = 0
    // 当前帧对应的虚拟屏真实尺寸（帧流帧是下采样位图，坐标换算要用它）。
    // 不能读 VirtualDisplayStream.deviceWidth：那个静态量停流即清零（暂停小窗就停流），
    // 而界面还挂着停流前的下采样帧 —— 换算会退回位图尺寸 → 点击坐标缩到左上 1/4。
    private var frameDw = 0
    private var frameDh = 0
    private var userResized = false
    /** 进入最大化前的 userResized（还原时恢复，而不是无条件置 false 丢掉手动尺寸）。 */
    private var userResizedBeforeMax = false
    private var contentVisible = true
    private var savedHeight = 0
    // 标题栏双击 → 最大化 / 还原（还原时回到最大化之前的窗口大小与位置）
    private var maxed = false
    private var savedX = 0
    private var savedY = 0
    private var savedW = 0
    private var savedH = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        pkg = ""
        startAsForeground()
        if (!Settings.canDrawOverlays(this)) {
            AppLog.w("虚拟屏小窗", "没有悬浮窗权限，无法显示")
            stopSelf()
            return
        }
        isRunning = true
        attachWindow()
        startFrameLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val p = intent?.getStringExtra(EXTRA_PKG)
        if (!p.isNullOrBlank()) pkg = p
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        alive.set(false)
        isRunning = false
        runCatching { VirtualDisplayStream.stop(streamOwner) }
        runCatching { frameThread?.interrupt() }
        frameThread = null
        root?.let { v -> runCatching { wm?.removeView(v) } }
        root = null
        runCatching { io.shutdownNow() }
        super.onDestroy()
    }

    // ──────────────── 前台通知 ────────────────

    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "虚拟屏小窗", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("塔菲逆核 · 虚拟屏小窗")
            .setContentText("标题栏：双击最大化 · 长按调透明度 · ✕ 关闭")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    // ──────────────── 悬浮窗 ────────────────

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private fun attachWindow() {
        val wm0 = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = wm0
        val initW = dp(180)
        val initH = dp(360)
        val lp = WindowManager.LayoutParams(
            initW, initH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW() - initW).coerceAtLeast(dp(8))
            y = dp(120)
        }
        params = lp

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#F2101216"))
                setStroke(dp(1), Color.parseColor("#40FFFFFF"))
            }
            clipToOutline = true
        }

        // 标题栏（拖动手柄）
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
        }
        val handle = TextView(this).apply {
            text = "⠿"
            setTextColor(Color.parseColor("#B3FFFFFF"))
            textSize = 13f
            setPadding(dp(2), dp(2), dp(6), dp(2))
        }
        bar.addView(handle)
        val title = TextView(this).apply {
            text = "虚拟屏小窗"
            setTextColor(Color.parseColor("#E6FFFFFF"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        bar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val pause = TextView(this).apply {
            text = "⏸"
            setTextColor(Color.parseColor("#B3FFFFFF"))
            textSize = 13f
            setPadding(dp(7), dp(2), dp(7), dp(2))
            setOnClickListener { togglePause() }
        }
        pauseBtn = pause
        bar.addView(pause)
        val minBtn = TextView(this).apply {
            text = "▁"
            setTextColor(Color.parseColor("#B3FFFFFF"))
            textSize = 13f
            setPadding(dp(7), dp(2), dp(7), dp(2))
            setOnClickListener { toggleCollapse() }
        }
        bar.addView(minBtn)
        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF8A80"))
            textSize = 13f
            setPadding(dp(7), dp(2), dp(7), dp(2))
            setOnClickListener { stopSelf() }
        }
        bar.addView(closeBtn)
        bar.setOnTouchListener(DragListener())
        container.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)))

        // 内容区：ImageView（画面）+ 提示文字 + 右下角缩放手柄
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
        }
        iv.setOnTouchListener(ScreenTouchListener())
        frame.addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val tv = TextView(this).apply {
            text = "等待画面…"
            setTextColor(Color.parseColor("#80FFFFFF"))
            textSize = 11f
            gravity = Gravity.CENTER
        }
        frame.addView(tv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val corner = TextView(this).apply {
            text = "◢"
            setTextColor(Color.parseColor("#CCFFFFFF"))
            textSize = 14f
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnTouchListener(ResizeListener())
        }
        frame.addView(corner, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END))
        content = frame
        image = iv
        hint = tv
        container.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // 恢复上次通过长按标题栏设置的透明度（小窗遮挡手机内容时压淡一点）
        val savedAlpha = runCatching { getSharedPreferences("vd_prefs", MODE_PRIVATE).getFloat("float_alpha", 1f) }.getOrDefault(1f)
        if (savedAlpha in 0.3f..1f) container.alpha = savedAlpha
        root = container
        runCatching { wm0.addView(container, lp) }.onFailure { e ->
            AppLog.w("虚拟屏小窗", "添加悬浮窗失败: ${e.message}")
            stopSelf()
        }
    }

    // ──────────────── 实时帧循环 ────────────────

    /**
     * 帧源：优先接入 [VirtualDisplayStream] 设备侧推流（30~60fps，JPEG → 本地 socket，回调在主线程），
     * 起不来时回落到 liveFrame 单帧轮询（静止画面设备侧只算 md5，不整帧回传）。
     * 暂停时断开帧流省带宽/CPU，恢复后再重连。
     */
    private fun startFrameLoop() {
        val t = Thread({
            while (alive.get()) {
                try {
                    val app = applicationContext
                    if (!VirtualDisplay.isEnabled(app)) {
                        main.post { stopSelf() }
                        break
                    }
                    if (paused.get()) {
                        VirtualDisplayStream.stop(streamOwner)
                        // 暂停态也要看虚拟屏还在不在：屏被 stop / autoStop 后小窗不该永久挂着一帧冻结画面
                        val stillRunning = runCatching { VirtualDisplay.status(app).optBoolean("running", true) }
                            .getOrDefault(true)
                        if (!stillRunning) {
                            main.post { stopSelf() }
                            break
                        }
                        Thread.sleep(1500)
                        continue
                    }
                    val prof = VirtualDisplayStream.profile(app)
                    // 页面已在推流时不抢它（后 start 会把前一个 stop 掉）：本次走回落，下次循环再试
                    val streamed = !VirtualDisplayStream.ownedByOther(streamOwner) && VirtualDisplayStream.start(
                        app,
                        maxFps = prof.fps,
                        quality = prof.quality,
                        maxWidth = minOf(prof.width, 540),
                        owner = streamOwner,
                        onFrame = { bmp, dw, dh ->
                            if (!paused.get()) updateFrame(bmp, dw, dh)
                        },
                    )
                    if (streamed) {
                        while (alive.get() && !paused.get() && VirtualDisplayStream.isOwner(streamOwner)) {
                            Thread.sleep(250)
                        }
                        VirtualDisplayStream.stop(streamOwner)
                        if (!alive.get()) break
                        if (paused.get()) continue
                        // 流意外断了：稍等重来（会重新尝试帧流，失败则下一次走下面的回落）
                        Thread.sleep(300)
                        continue
                    }
                    if (!alive.get()) break
                    if (VirtualDisplayStream.ownedByOther(streamOwner)) {
                        // 另一个 owner（页面）正在推流：不抢也不轮询（省设备侧 shell 往返），等它腾出来
                        Thread.sleep(600)
                        continue
                    }
                    // 虚拟屏本身已经停了（关屏/停服务），小窗没有继续存在的意义 → 自关
                    val err = VirtualDisplayStream.lastError
                    if (err == "not_running" || err == "no_display" || err == "disabled") {
                        main.post { stopSelf() }
                        break
                    }
                    // 回落：liveFrame 单帧轮询（最多 ~15s 后回头再试一次帧流）
                    var polls = 0
                    var nullPolls = 0
                    var gone = false
                    while (alive.get() && !paused.get() && polls < 30) {
                        val f = VirtualDisplay.liveFrame(app, pkg, md5Key = "livef")
                        val s = f?.shot
                        if (f == null) {
                            nullPolls++
                            if (nullPolls >= 8) {
                                val aliveDisplay = runCatching {
                                    VirtualDisplay.status(app).optBoolean("running", true)
                                }.getOrDefault(true)
                                if (!aliveDisplay) {
                                    gone = true
                                    break
                                }
                                nullPolls = 0
                            }
                            Thread.sleep(320)
                        } else if (f.changed && s != null) {
                            nullPolls = 0
                            val bmp = runCatching { BitmapFactory.decodeFile(s.file.absolutePath) }.getOrNull()
                            if (bmp != null) main.post { if (!paused.get()) updateFrame(bmp) }
                        } else {
                            nullPolls = 0
                            Thread.sleep(320)
                        }
                        polls++
                    }
                    if (gone) {
                        main.post { stopSelf() }
                        break
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    runCatching { Thread.sleep(600) }
                }
            }
            VirtualDisplayStream.stop(streamOwner)
        }, "taffy-vd-float-frames").apply { isDaemon = true }
        frameThread = t
        t.start()
    }

    private fun updateFrame(bmp: Bitmap, dw: Int = 0, dh: Int = 0) {
        if (!alive.get()) return
        bmpW = bmp.width
        bmpH = bmp.height
        frameDw = dw
        frameDh = dh
        image?.setImageBitmap(bmp)
        hint?.visibility = View.GONE
        // 未手动调过尺寸时：按画面比例自动定高（像小窗一样贴合屏幕比例）
        val lp = params ?: return
        if (!userResized && contentVisible && bmpW > 0 && bmpH > 0) {
            val titleH = dp(32)
            val want = titleH + (lp.width.toLong() * bmpH / bmpW).toInt().coerceAtLeast(dp(120))
            val newH = want.coerceAtMost(screenH() - dp(40))
            if (kotlin.math.abs(newH - lp.height) > dp(4)) {
                lp.height = newH
                runCatching { wm?.updateViewLayout(root, lp) }
            }
        }
    }

    // ──────────────── 交互 ────────────────

    private inner class DragListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var lastDownAt = 0L
        private var lastDownRawX = 0f
        private var lastDownRawY = 0f
        /** 双击后本次手势剩下的事件直接吞掉，避免双击拖动又顺带把窗口挪走 */
        private var swallow = false
        /** 长按标题栏（550ms 不乱动）→ 循环透明度；移动/抬手取消 */
        private var longPressRunnable: Runnable? = null

        private fun cancelLongPress() {
            longPressRunnable?.let { main.removeCallbacks(it) }
            longPressRunnable = null
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val lp = params ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val now = System.currentTimeMillis()
                    val doubleTap = (now - lastDownAt) in 0L..320L &&
                        kotlin.math.abs(e.rawX - lastDownRawX) < dp(24) &&
                        kotlin.math.abs(e.rawY - lastDownRawY) < dp(24)
                    lastDownAt = if (doubleTap) 0L else now
                    lastDownRawX = e.rawX
                    lastDownRawY = e.rawY
                    downRawX = e.rawX
                    downRawY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    cancelLongPress()
                    if (doubleTap) {
                        swallow = true
                        toggleMaximize()
                    } else {
                        val r = Runnable {
                            longPressRunnable = null
                            if (!swallow) {
                                swallow = true
                                cycleAlpha()
                            }
                        }
                        longPressRunnable = r
                        main.postDelayed(r, 550L)
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (swallow) return true
                    if (kotlin.math.abs(e.rawX - downRawX) > dp(6) || kotlin.math.abs(e.rawY - downRawY) > dp(6)) cancelLongPress()
                    val nx = startX + (e.rawX - downRawX).toInt()
                    val ny = startY + (e.rawY - downRawY).toInt()
                    val w = root?.width ?: lp.width
                    lp.x = nx.coerceIn(-w + dp(48), screenW() - dp(48))
                    lp.y = ny.coerceIn(0, (screenH() - dp(48)).coerceAtLeast(0))
                    runCatching { wm?.updateViewLayout(root, lp) }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelLongPress()
                    val wasSwallow = swallow
                    swallow = false
                    if (!wasSwallow && e.actionMasked == MotionEvent.ACTION_UP) snapToEdge(lp)
                    return true
                }
            }
            return false
        }
    }

    /** 长按标题栏：循环不透明度 100 → 85 → 70 → 55 → 100%（小窗挡着屏幕时压淡一点看下面）。结果记进 vd_prefs。 */
    private fun cycleAlpha() {
        val v = root ?: return
        val next = when {
            v.alpha > 0.95f -> 0.85f
            v.alpha > 0.8f -> 0.70f
            v.alpha > 0.6f -> 0.55f
            else -> 1f
        }
        v.alpha = next
        runCatching { getSharedPreferences("vd_prefs", MODE_PRIVATE).edit().putFloat("float_alpha", next).apply() }
    }

    /** 松手时窗口已贴到屏幕左右边缘（≤ 24dp）→ 吸到最近的边。中间位置不动。 */
    private fun snapToEdge(lp: WindowManager.LayoutParams) {
        val v = root ?: return
        val w = v.width.takeIf { it > 0 } ?: lp.width
        val sw = screenW()
        val margin = dp(24)
        val nx = when {
            lp.x <= margin -> 0
            lp.x + w >= sw - margin -> (sw - w).coerceAtLeast(0)
            else -> return
        }
        if (nx == lp.x) return
        lp.x = nx
        runCatching { wm?.updateViewLayout(v, lp) }
    }

    private inner class ResizeListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startW = 0
        private var startH = 0

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val lp = params ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = e.rawX
                    downRawY = e.rawY
                    startW = lp.width
                    startH = lp.height
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    userResized = true
                    val nw = (startW + (e.rawX - downRawX).toInt()).coerceIn(dp(120), (screenW() * 0.92f).toInt())
                    val nh = (startH + (e.rawY - downRawY).toInt()).coerceIn(dp(160), (screenH() * 0.92f).toInt())
                    lp.width = nw
                    lp.height = nh
                    runCatching { wm?.updateViewLayout(root, lp) }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
            }
            return false
        }
    }

    /** 画面上点按/拖动 → 虚拟屏注入（坐标换算与页面共用 [VdView]，小窗内始终用 FIT 适配）。 */
    private inner class ScreenTouchListener : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var moved = false
        private var downAt = 0L

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            // 暂停 = 停流省 CPU（画面冻结）：暂停中点画面不应再向虚拟屏注入真实点击（盲点）
            if (paused.get()) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    lastX = e.x
                    lastY = e.y
                    moved = false
                    downAt = System.currentTimeMillis()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    lastX = e.x
                    lastY = e.y
                    if (Math.hypot((lastX - downX).toDouble(), (lastY - downY).toDouble()) > dp(5)) moved = true
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val bw = bmpW
                    val bh = bmpH
                    if (bw > 0 && bh > 0) {
                        val m = VdView.mapFor(VdViewMode.FIT, v.width.toFloat(), v.height.toFloat(), bw, bh)
                        val app = applicationContext
                        // 帧流位图是下采样的（maxWidth ≤ 540），触控坐标要按虚拟屏真实尺寸换算；
                        // 尺寸跟着「当前这张帧」走（frameDw/frameDh），不读全局静态量（停流会清零）
                        val dw = frameDw
                        val dh = frameDh
                        if (moved) {
                            val (x1, y1) = m.toDevice(downX, downY, bw, bh, dw, dh)
                            val (x2, y2) = m.toDevice(lastX, lastY, bw, bh, dw, dh)
                            val ms = (System.currentTimeMillis() - downAt).toInt().coerceIn(80, 3000)
                            io.execute { runCatching { VirtualDisplay.swipe(app, x1, y1, x2, y2, ms, pkg) } }
                        } else {
                            val (x, y) = m.toDevice(downX, downY, bw, bh, dw, dh)
                            io.execute { runCatching { VirtualDisplay.tap(app, x, y, pkg) } }
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> return true
            }
            return false
        }
    }

    private fun togglePause() {
        val p = !paused.get()
        paused.set(p)
        pauseBtn?.text = if (p) "▶" else "⏸"
    }

    /** 标题栏双击：最大化（占屏 94%×86% 居中）/ 还原（回到最大化前的宽高与位置）。 */
    private fun toggleMaximize() {
        val lp = params ?: return
        val r = root ?: return
        if (!maxed) {
            if (!contentVisible) {
                // 折叠态下双击：先按折叠前的高度展开，再最大化（否则保存下来的还原高度只有标题栏 32dp）
                contentVisible = true
                content?.visibility = View.VISIBLE
                lp.height = if (savedHeight > 0) savedHeight else dp(360)
                savedHeight = 0
            }
            savedX = lp.x
            savedY = lp.y
            savedW = lp.width
            savedH = lp.height
            maxed = true
            val w = (screenW() * 0.94f).toInt().coerceAtLeast(dp(120))
            val h = (screenH() * 0.86f).toInt().coerceAtLeast(dp(160))
            lp.width = w
            lp.height = h
            lp.x = ((screenW() - w) / 2).coerceAtLeast(0)
            lp.y = ((screenH() - h) / 2).coerceAtLeast(0)
            userResizedBeforeMax = userResized
            userResized = true
        } else {
            maxed = false
            lp.width = if (savedW > 0) savedW else dp(180)
            lp.height = if (savedH > 0) savedH else dp(360)
            lp.x = savedX
            lp.y = savedY
            // 还原后恢复「按画面比例自动定高」——之前手动拖过右下角的话保持手动（旧实现无条件置 false）
            userResized = userResizedBeforeMax
        }
        runCatching { wm?.updateViewLayout(r, lp) }
    }

    private fun toggleCollapse() {
        val lp = params ?: return
        contentVisible = !contentVisible
        content?.visibility = if (contentVisible) View.VISIBLE else View.GONE
        if (contentVisible) {
            if (savedHeight > 0) lp.height = savedHeight
        } else {
            savedHeight = lp.height
            lp.height = dp(32)
        }
        runCatching { wm?.updateViewLayout(root, lp) }
    }
}
