package com.soreverse.mcp.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
            Thread({
                try {
                    val inp = sock.getInputStream()
                    while (inp.read() >= 0) Unit
                } catch (_: Throwable) {
                } finally {
                    Runtime.getRuntime().halt(0)
                }
            }, "vd-stream-watch").apply { isDaemon = true }.start()
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 1 shl 16))
            val why = StringBuilder()
            if (tryMirror(displayId, maxFps, quality, maxWidth, out, why)) return
            tryPng(displayId, maxFps, quality, maxWidth, out, port, why.toString())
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

    /** 下采样到 maxWidth 以内并压成 JPEG，然后 [4字节长度][JPEG] 写出。返回 false = 对端已断开。 */
    private fun encodeAndSend(out: DataOutputStream, src: Bitmap, maxWidth: Int, quality: Int): Boolean {
        var bmp = src
        try {
            if (src.width > maxWidth && src.width > 0) {
                val nh = (src.height.toLong() * maxWidth / src.width).toInt().coerceAtLeast(1)
                val scaled = runCatching { Bitmap.createScaledBitmap(src, maxWidth, nh, true) }.getOrNull()
                if (scaled != null) bmp = scaled
            }
            val baos = ByteArrayOutputStream(192 * 1024)
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)) return false
            val bytes = baos.toByteArray()
            out.writeInt(bytes.size)
            out.write(bytes)
            out.flush()
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            if (bmp !== src) runCatching { bmp.recycle() }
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
    ): Boolean {
        var reader: ImageReader? = null
        var mirror: Any? = null
        var scClass: Class<*>? = null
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
            var cur: Image? = first
            while (true) {
                if (cur == null) {
                    cur = r.acquireLatestImage()
                    if (cur == null) {
                        Thread.sleep(4)
                        continue
                    }
                }
                val img: Image = cur ?: continue
                cur = null
                val frame = imageToBitmap(img, w, h)
                runCatching { img.close() }
                if (frame == null) continue
                val f = frame
                try {
                    pacer.pace()
                    if (!encodeAndSend(out, f, maxWidth, quality)) return true
                } finally {
                    runCatching { f.recycle() }
                }
            }
        } catch (e: Throwable) {
            // 握手已发出说明对端已在按帧协议读：不能再回落 png 重发握手，直接收尾
            if (hsSent) return true
            reason.append(e.javaClass.simpleName)
            val msg = e.message
            if (!msg.isNullOrBlank()) reason.append(' ').append(msg)
            return false
        } finally {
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

    /** Image(RGBA_8888) → ARGB_8888 Bitmap（ARGB int 在内存里就是 R,G,B,A 字节序）。 */
    private fun imageToBitmap(img: Image, w: Int, h: Int): Bitmap? {
        return try {
            val plane = img.planes[0]
            val buf = plane.buffer
            val rowStride = plane.rowStride
            val rowBytes = w * 4
            val packed: ByteBuffer
            if (plane.pixelStride == 4 && rowStride == rowBytes) {
                packed = buf
            } else {
                val tight = ByteBuffer.allocateDirect(rowBytes * h)
                val row = ByteArray(rowBytes)
                for (y in 0 until h) {
                    buf.position(y * rowStride)
                    val n = minOf(rowBytes, buf.remaining())
                    if (n > 0) buf.get(row, 0, n)
                    tight.put(row, 0, rowBytes)
                }
                tight.rewind()
                packed = tight
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            packed.rewind()
            bmp.copyPixelsFromBuffer(packed)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    // ──────────────── 路 2：screencap PNG → Bitmap → JPEG（稳，约 4~8fps） ────────────────

    private fun tryPng(
        displayId: Int,
        maxFps: Int,
        quality: Int,
        maxWidth: Int,
        out: DataOutputStream,
        port: Int,
        reason: String,
    ): Boolean {
        try {
            val clean = reason.replace('|', ' ').trim().take(200)
            sendHandshake(out, if (clean.isEmpty()) "png" else "png|$clean")
            val path = "/data/local/tmp/.taffy-vd-stream-$port.png"
            val cmd = if (displayId == 0) {
                listOf("screencap", "-p", path)
            } else {
                listOf("screencap", "-d", displayId.toString(), "-p", path)
            }
            val pacer = Pacer(maxFps)
            var fails = 0
            while (true) {
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                runCatching {
                    proc.inputStream.use { inp ->
                        val buf = ByteArray(1024)
                        while (inp.read(buf) >= 0) Unit
                    }
                }
                runCatching { proc.waitFor() }
                val bmp = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                if (bmp == null) {
                    fails++
                    if (fails > 200) return false
                    Thread.sleep(80)
                    continue
                }
                fails = 0
                try {
                    pacer.pace()
                    if (!encodeAndSend(out, bmp, maxWidth, quality)) return true
                } finally {
                    runCatching { bmp.recycle() }
                }
            }
        } catch (_: Throwable) {
            return false
        } finally {
            runCatching { File("/data/local/tmp/.taffy-vd-stream.png").delete() }
        }
    }
}
