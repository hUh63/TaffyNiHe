package com.soreverse.mcp.core

import android.graphics.Bitmap

/**
 * 画面亮度与颜色判定。
 *
 * 两处都要用同一套判据：
 *  - 界面层：截图「看起来全黑」时提示「视频/游戏/DRM 在虚拟屏上渲染不出来」；
 *  - 脚本层：`assert type=notBlack` 与 `assert type=pixel`，用来验证「点进去之后
 *    页面真的变了」，而不是只验证「这一步没报错」。
 *
 * 之前这两套逻辑分别写在 UI 的私有函数里，改阈值要改两处、还容易判据不一致 ——
 * 现在统一到这里，纯计算部分（[colorMatches] / [parseHexColor]）可单测。
 */
internal object ScreenLuma {

    data class Stats(val mean: Double, val variance: Double, val samples: Int)

    /** 按网格采样（默认 32×32）算亮度均值与方差；全量遍历 1080p 要几十毫秒，采样够用。 */
    fun stats(bmp: Bitmap, grid: Int = 32): Stats {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return Stats(0.0, 0.0, 0)
        val stepX = maxOf(1, w / grid)
        val stepY = maxOf(1, h / grid)
        var sum = 0.0
        var sum2 = 0.0
        var n = 0
        // 整行 getPixels（一次 JNI 拿一行）再按 stepX 抽点：原来每个采样点一次 getPixel，
        // 32×32 网格 = 1024 次 JNI 往返；现在最多 32 次。
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val c = row[x]
                val lum = (c shr 16 and 0xFF) * 0.299 + (c shr 8 and 0xFF) * 0.587 + (c and 0xFF) * 0.114
                sum += lum
                sum2 += lum * lum
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return Stats(0.0, 0.0, 0)
        val mean = sum / n
        return Stats(mean, (sum2 / n - mean * mean).coerceAtLeast(0.0), n)
    }

    /** 几乎全黑：均值 < 10 且方差 < 40（纯黑 + 几乎没有内容）。 */
    fun looksBlack(bmp: Bitmap): Boolean {
        val s = stats(bmp)
        return s.samples > 0 && s.mean < 10.0 && s.variance < 40.0
    }

    /** 逐通道比较（含 alpha 忽略），容差按最大通道差判定。 */
    fun colorMatches(actual: Int, expected: Int, tolerance: Int = 24): Boolean {
        val dr = kotlin.math.abs((actual shr 16 and 0xFF) - (expected shr 16 and 0xFF))
        val dg = kotlin.math.abs((actual shr 8 and 0xFF) - (expected shr 8 and 0xFF))
        val db = kotlin.math.abs((actual and 0xFF) - (expected and 0xFF))
        return maxOf(dr, dg, db) <= tolerance.coerceIn(0, 255)
    }

    /** `RRGGBB` / `#RRGGBB` / `AARRGGBB` → 颜色值；解析不了返回 null。 */
    fun parseHexColor(raw: String): Int? {
        val s = raw.trim().removePrefix("#")
        if (s.length != 6 && s.length != 8) return null
        if (!s.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return runCatching { s.toLong(16).toInt() }.getOrNull()?.let {
            if (s.length == 6) it or (0xFF shl 24) else it
        }
    }

    /** 取某点颜色（越界返回 null）。 */
    fun pixelAt(bmp: Bitmap, x: Int, y: Int): Int? {
        if (x < 0 || y < 0 || x >= bmp.width || y >= bmp.height) return null
        return runCatching { bmp.getPixel(x, y) }.getOrNull()
    }
}
