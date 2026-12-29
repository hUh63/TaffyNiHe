package com.soreverse.mcp.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.Image
import android.media.ImageReader
import androidx.annotation.Keep
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer

/**
 * 设备侧帧流助手（app_process，shell/root uid）—— 由 [VirtualDisplayStream] 拉起：
 *
 * ```
 * CLASSPATH=<apk> app_process -Djava.class.path=<apk> /system/bin com.soreverse.mcp.core.VdStreamMain <port> <displayId> <maxFps> <quality> <maxWidth>
 * ```
 *
 * 本进程连回 App 在 127.0.0.1 上监听的 socket，按「4 字节大端长度 + JPEG」连续吐帧。
 * 抓帧有两条路（自动降级，先快后稳）：
 *  1. **mirror**：反射调用 `SurfaceControl.createDisplay` + `setDisplayLayerStack` 把虚拟屏的
 *     layer stack 镜像到本进程的 `ImageReader`（RGBA_8888）→ 屏幕一有更新就能拿到新帧（理论到刷新率）；
 *  2. **png**：失败时退回每帧 `screencap -d <id> -p <tmp.png>`（约 4~8fps，仍远快于旧的 base64 分块回传）。
 *
 * 以文字模式握手（先回 长度+`mode[|note[|WxH]]`）让 App 能显示当前走的是哪条路与失败原因，
 * 并拿到「虚拟屏真实尺寸」用于把下采样帧的触控坐标换算回设备坐标。退出条件：socket 写失败（App 断开/stop）或进程被杀。
 */
@Keep
object VdStreamMain {

    @JvmStatic
    fun main(args: Array<String>) {
        var port = 0
        var displayId = 0
        var maxFps = 30
        var quality = 75
        var maxWidth = 540
        try {
            if (args.size < 2) return
            port = args[0].toInt()
            displayId = args[1].toInt()
            if (args.size > 2) maxFps = args[2].toInt().coerceIn(1, 120)
            if (args.size > 3) quality = args[3].toInt().coerceIn(30, 100)
            if (args.size > 4) maxWidth = args[4].toInt().coerceIn(160, 2400)
        } catch (_: Throwable) {
            return
        }
        if (port <= 0) return
        val sock = Socket()
        try {
            sock.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 5000)
            sock.tcpNoDelay = true
            // 看门狗：App 关闭 socket（stop/退出）→ 读端立刻 EOF/异常 → halt 退出。
            // 没有它的话：画面静止（镜像不再出帧）或 screencap 失败循环时，写端永远不会发现对端已走，助手会变僵尸。
            // 客户端 → 助手的背压信号（1 字节）：'T'=客户端消费不过来，先别抓帧/编码；'R'=恢复。
            val throttled = java.util.concurrent.atomic.AtomicBoolean(false)
            Thread({
                try {
                    val inp = sock.getInputStream()
                    var b = inp.read()
                    while (b >= 0) {
                        if (b == 'T'.code) throttled.set(true)
                        else if (b == 'R'.code) throttled.set(false)
                        b = inp.read()
                    }
                } catch (_: Throwable) {
                } finally {
                    Runtime.getRuntime().halt(0)
                }
            }, "vd-stream-watch").apply { isDaemon = true }.start()
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 1 shl 16))
            val why = StringBuilder()
            if (tryMirror(displayId, maxFps, quality, maxWidth, out, why, throttled)) return
            tryPng(displayId, maxFps, quality, maxWidth, out, port, why.toString(), throttled)
        } catch (_: Throwable) {
            // 连接失败 / 被 App 关闭：直接退出
        } finally {
            runCatching { sock.close() }
        }
    }

    // ──────────────── 协议 ────────────────

    private fun sendHandshake(out: DataOutputStream, mode: String) {
        val b = mode.toByteArray(Charsets.UTF_8)
        out.writeInt(b.size)
        out.write(b)
        out.flush()
    }

    /**
     * 逐帧编码器：**复用**缩放位图 / Canvas / ByteArrayOutputStream。
     *
     * 原来每帧都 createScaledBitmap（540x1200 ARGB ≈ 2.6MB）+ new ByteArrayOutputStream + toByteArray
     * 拷贝：30~60fps 下每秒上百 MB 分配全丢给 GC，助手进程又卡又费电。现在缩放画进固定的那块位图，
     * 压缩进固定的缓冲，writeTo 直接写 socket（不再多拷一遍）。返回 false = 对端已断开。
     */
    private class FrameEncoder(private val maxWidth: Int, private val quality: Int) {
        private val baos = ByteArrayOutputStream(192 * 1024)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private var scaled: Bitmap? = null
        private var canvas: Canvas? = null
        private var scaledW = 0
        private var scaledH = 0

        fun encode(out: DataOutputStream, src: Bitmap): Boolean {
            var bmp = src
            try {
                if (src.width > maxWidth && src.width > 0) {
                    val nh = (src.height.toLong() * maxWidth / src.width).toInt().coerceAtLeast(1)
                    val old = scaled
                    if (old == null || scaledW != maxWidth || scaledH != nh) {
                        runCatching { old?.recycle() }
                        val made = Bitmap.createBitmap(maxWidth, nh, Bitmap.Config.ARGB_8888)
                        scaled = made
                        scaledW = maxWidth
                        scaledH = nh
                        canvas = Canvas(made)
                    }
                    val sc = scaled
                    val c = canvas
                    if (sc != null && c != null) {
                        c.drawBitmap(src, null, Rect(0, 0, maxWidth, nh), paint)
                        bmp = sc
                    } else {
                        val fresh = runCatching { Bitmap.createScaledBitmap(src, maxWidth, nh, true) }.getOrNull()
                        if (fresh != null) bmp = fresh
                    }
                }
                baos.reset()
                if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)) return false
                out.writeInt(baos.size())
                baos.writeTo(out)
                out.flush()
                if (bmp !== src && bmp !== scaled) runCatching { bmp.recycle() }
                return true
            } catch (_: Throwable) {
                return false
            }
        }

        fun close() {
            runCatching { scaled?.recycle() }
            scaled = null
            canvas = null
        }
    }

    private class Pacer(maxFps: Int) {
        private val interval = if (maxFps > 0) (1000L / maxFps).coerceAtLeast(4L) else 0L
        private var last = 0L

        fun pace() {
            if (interval <= 0L) return
            val wait = last + interval - System.currentTimeMillis()
            if (wait > 0) {
                try {
                    Thread.sleep(wait)
                } catch (_: InterruptedException) {
                    throw RuntimeException("interrupted")
                }
            }
            last = System.currentTimeMillis()
        }
    }

    // ──────────────── 路 1：SurfaceControl 镜像 + ImageReader（高帧率） ────────────────

    private fun tryMirror(
        displayId: Int,
        maxFps: Int,
        quality: Int,
        maxWidth: Int,
        out: DataOutputStream,
        reason: StringBuilder,
        throttled: java.util.concurrent.atomic.AtomicBoolean,
    ): Boolean {
        var reader: ImageReader? = null
        var mirror: Any? = null
        var scClass: Class<*>? = null
        var enc: FrameEncoder? = null
        var fr: FrameReader? = null
        var hsSent = false
        try {
            val dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
            val dmg = dmgClass.getMethod("getInstance").invoke(null)
            val info = dmgClass.getMethod("getDisplayInfo", Int::class.javaPrimitiveType).invoke(dmg, displayId)
                ?: run { reason.append("no_display_info"); return false }
            val w = info.javaClass.getField("logicalWidth").getInt(info)
            val h = info.javaClass.getField("logicalHeight").getInt(info)
            val layerStack = info.javaClass.getField("layerStack").getInt(info)
            if (w <= 0 || h <= 0 || w > 4320 || h > 7680) {
                reason.append("bad_size ")
                return false
            }
            val sc = Class.forName("android.view.SurfaceControl")
            scClass = sc
            val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 4)
            reader = r
            val created = sc.getDeclaredMethod("createDisplay", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(null, "taffy-vd-stream", false)
            mirror = created
            sc.getDeclaredMethod("setDisplaySurface", sc, android.view.Surface::class.java)
                .invoke(null, created, r.surface)
            val rect = Rect(0, 0, w, h)
            sc.getDeclaredMethod(
                "setDisplayProjection",
                sc,
                Int::class.javaPrimitiveType,
                Rect::class.java,
                Rect::class.java,
            ).invoke(null, created, 0, rect, rect)
            sc.getDeclaredMethod("setDisplayLayerStack", sc, Int::class.javaPrimitiveType)
                .invoke(null, created, layerStack)

            // 等第一帧（≤1.5s）：拿不到说明这条 ROM 上镜像不通，交给 png 兜底
            var first: Image? = null
            val deadline = System.currentTimeMillis() + 1500
            while (System.currentTimeMillis() < deadline) {
                first = r.acquireLatestImage()
                if (first != null) break
                Thread.sleep(15)
            }
            if (first == null) {
                reason.append("no_first_frame")
                return false
            }

            sendHandshake(out, "mirror||${w}x${h}")
            hsSent = true
            val pacer = Pacer(maxFps)
            val fe = FrameEncoder(maxWidth, quality)
            enc = fe
            val freader = FrameReader(w, h)
            fr = freader
            var cur: Image? = first
            var badFrames = 0
            while (true) {
                // 背压：客户端主线程忙 → 暂停抓帧（不做 read/拷贝/缩放/JPEG 编码），等它恢复再继续
                if (throttled.get()) {
                    Thread.sleep(12)
                    continue
                }
                if (cur == null) {
                    cur = r.acquireLatestImage()
                    if (cur == null) {
                        Thread.sleep(4)
                        continue
                    }
                }
                val img: Image = cur ?: continue
                cur = null
                val frame = freader.read(img)
                runCatching { img.close() }
                if (frame == null) {
                    // 读帧失败（plane 布局异常等）不能原地 continue：既没 pace 也没 sleep，
                    // acquire → 失败 → acquire 会把助手进程一个核跑满。连续失败就收工，让客户端重连/回落。
                    badFrames++
                    if (badFrames > 30) return true
                    Thread.sleep(4)
                    continue
                }
                badFrames = 0
                pacer.pace()
                if (!fe.encode(out, frame)) return true
            }
        } catch (e: Throwable) {
            // 握手已发出说明对端已在按帧协议读：不能再回落 png 重发握手，直接收尾
            if (hsSent) return true
            reason.append(e.javaClass.simpleName)
            val msg = e.message
            if (!msg.isNullOrBlank()) reason.append(' ').append(msg)
            return false
        } finally {
            runCatching { enc?.close() }
            runCatching { fr?.close() }
            destroyMirror(scClass, mirror)
            runCatching { reader?.close() }
        }
    }

    private fun destroyMirror(scClass: Class<*>?, mirror: Any?) {
        if (scClass == null || mirror == null) return
        runCatching {
            scClass.getDeclaredMethod("destroyDisplay", scClass).invoke(null, mirror)
        }
    }

    /**
     * Image(RGBA_8888) → ARGB_8888 Bitmap（ARGB int 在内存里就是 R,G,B,A 字节序）。
     *
     * 位图 / 紧排缓冲 / 行缓冲全部复用：原来每帧新建一张 w×h 位图（1080x2400 ≈ 10MB）+
     * 一份同大小的直接缓冲，60fps 时一秒就 1.2GB 分配 —— 高帧率下助手进程 GC 吃满。
     */
    private class FrameReader(private val w: Int, private val h: Int) {
        private val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        private val rowBytes = w * 4
        private var tight: ByteBuffer? = null
        private var row: ByteArray? = null

        fun read(img: Image): Bitmap? {
            return try {
                val plane = img.planes[0]
                val buf = plane.buffer
                val rowStride = plane.rowStride
                if (plane.pixelStride == 4 && rowStride == rowBytes) {
                    buf.rewind()
                    bmp.copyPixelsFromBuffer(buf)
                } else {
                    val t = tight ?: ByteBuffer.allocateDirect(rowBytes * h).also { tight = it }
                    val r = row ?: ByteArray(rowBytes).also { row = it }
                    t.rewind()
                    for (y in 0 until h) {
                        buf.position(y * rowStride)
                        val n = minOf(rowBytes, buf.remaining())
                        if (n > 0) buf.get(r, 0, n)
                        // buffer 比 rowStride*h 短时最后一行取不满 → r 的尾部是上一行残留，必须清零
                        if (n < rowBytes) java.util.Arrays.fill(r, n, rowBytes, 0)
                        t.put(r, 0, rowBytes)
                    }
                    t.rewind()
                    bmp.copyPixelsFromBuffer(t)
                }
                bmp
            } catch (_: Throwable) {
                null
            }
        }

        fun close() {
            runCatching { bmp.recycle() }
        }
    }

    // ──────────────── 路 2：screencap PNG → Bitmap → JPEG（稳，约 4~8fps） ────────────────

    /** 按 UTF-8 字节数截断（握手长度 App 侧按字节限制）：不切断多字节字符。 */
    private fun byteLimited(s: String, maxBytes: Int): String {
        val sb = StringBuilder(minOf(s.length, maxBytes))
        var n = 0
        for (c in s) {
            val b = when {
                c.code < 0x80 -> 1
                c.code < 0x800 -> 2
                else -> 3
            }
            if (n + b > maxBytes) break
            sb.append(c)
            n += b
        }
        return sb.toString()
    }

    private fun tryPng(
        displayId: Int,
        maxFps: Int,
        quality: Int,
        maxWidth: Int,
        out: DataOutputStream,
        port: Int,
        reason: String,
        throttled: java.util.concurrent.atomic.AtomicBoolean,
    ): Boolean {
        val path = "/data/local/tmp/.taffy-vd-stream-$port.png"
        // take(200) 是「字符数」：中文异常消息 1 字 3 字节 → 握手体可达 600+ 字节，App 侧
        // 按字节限长会判 bad handshake 把整条流打死。这里按字节截到 ≤180 并清掉竖线/换行。
        val clean = byteLimited(reason.replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim(), 180)
        val enc = FrameEncoder(maxWidth, quality)
        try {
            val cmd = if (displayId == 0) {
                listOf("screencap", "-p", path)
            } else {
                listOf("screencap", "-d", displayId.toString(), "-p", path)
            }
            // 复用同一份缓冲读 screencap 的 stdout（原来每次失败/每帧都 new 1KB，且没共用）
            val drainBuf = ByteArray(1024)
            val pacer = Pacer(maxFps)
            var fails = 0
            var hsSent = false
            while (true) {
                // 背压：客户端主线程忙 → 暂停 screencap（别白跑子进程），等它恢复再继续
                if (throttled.get()) {
                    Thread.sleep(20)
                    continue
                }
                // 先删旧文件再截屏：screencap 失败时 decodeFile 会解出上一帧留下的旧 PNG，
                // fails 归零 → 以 maxFps 无限重发同一张过期画面（流看着「健康」实际冻结）。
                runCatching { File(path).delete() }
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                runCatching {
                    proc.inputStream.use { inp ->
                        while (inp.read(drainBuf) >= 0) Unit
                    }
                }
                val exit = runCatching { proc.waitFor() }.getOrNull() ?: -1
                val bmp = if (exit == 0) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null
                if (bmp == null) {
                    fails++
                    if (fails > 200) return false
                    Thread.sleep(80)
                    continue
                }
                fails = 0
                try {
                    // 第一帧解出来后才握手：把位图（= 虚拟屏真实）尺寸带上，App 侧据此换算触控坐标
                    if (!hsSent) {
                        hsSent = true
                        sendHandshake(out, "png|$clean|${bmp.width}x${bmp.height}")
                    }
                    pacer.pace()
                    if (!enc.encode(out, bmp)) return true
                } finally {
                    runCatching { bmp.recycle() }
                }
            }
        } catch (_: Throwable) {
            return false
        } finally {
            enc.close()
            runCatching { File(path).delete() }
        }
    }
}
