package com.soreverse.mcp.core

/**
 * 虚拟屏画面的「视图适配模式」。
 *
 * FIT 是自适应（等比完整显示、留黑边，界面默认）；FILL 是等比裁切填满；STRETCH 是非等比拉伸；
 * CUSTOM 在 FIT 的基础上叠加用户缩放（[VdView.mapFor] 的 zoom >= 1 时放大）与平移。
 */
internal enum class VdViewMode(val key: String, val zh: String, val en: String) {
    FIT("fit", "适应", "Fit"),
    FILL("fill", "填满", "Fill"),
    STRETCH("stretch", "拉伸", "Stretch"),
    CUSTOM("custom", "自定义", "Custom"),
    ;

    companion object {
        fun of(key: String?): VdViewMode = entries.firstOrNull { it.key == key } ?: FIT
    }
}

/**
 * 视图框坐标 → 设备画面像素坐标 的仿射映射（x' = (x - offX) / sx）。
 *
 * sx / sy 分开存是为了 STRETCH 这种非等比缩放；其余模式两者相等。
 */
internal class VdViewMap(
    val offX: Float,
    val offY: Float,
    val sx: Float,
    val sy: Float,
) {
    /**
     * 把视图框内的触点（px）换算为**设备画面像素**坐标，并夹在画面范围内（不会越界注入）。
     *
     * [bw]/[bh] 是当前位图尺寸（可能已被帧流下采样，如 540x1200），[dw]/[dh] 是虚拟屏真实显示
     * 尺寸（1080x2400）。带实时帧流时两者不同：不按真实尺寸缩放的话，点击只会落在屏幕左上角
     * 那一小块（半个屏都点不到）。[dw]/[dh] <= 0 表示未知（截图/轮询帧本身就是全尺寸）→ 按位图尺寸。
     */
    fun toDevice(x: Float, y: Float, bw: Int, bh: Int, dw: Int = 0, dh: Int = 0): Pair<Int, Int> {
        if (bw <= 0 || bh <= 0) return 0 to 0
        val tw = if (dw > 0) dw else bw
        val th = if (dh > 0) dh else bh
        val rx = tw.toFloat() / bw
        val ry = th.toFloat() / bh
        val dx = (((x - offX) / sx) * rx).toInt().coerceIn(0, tw - 1)
        val dy = (((y - offY) / sy) * ry).toInt().coerceIn(0, th - 1)
        return dx to dy
    }
}

/**
 * 自适应视图与自定义视图的映射计算 —— 独立成纯函数：
 * 界面（Compose 画面区）与悬浮小窗（原生 View）共用同一份公式，点击/滑动落点才不会在某一处偏掉。
 */
internal object VdView {

    /**
     * @param boxW/boxH 视图框尺寸（px）
     * @param bw/bh 画面位图尺寸（px）
     * @param zoom CUSTOM 的缩放倍数（以 FIT 为 1x）
     * @param panX/panY CUSTOM 的平移（px，视图框坐标）
     */
    fun mapFor(
        mode: VdViewMode,
        boxW: Float,
        boxH: Float,
        bw: Int,
        bh: Int,
        zoom: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
    ): VdViewMap {
        if (boxW <= 0f || boxH <= 0f || bw <= 0 || bh <= 0) return VdViewMap(0f, 0f, 1f, 1f)
        val w = bw.toFloat()
        val h = bh.toFloat()
        val fit = minOf(boxW / w, boxH / h)
        return when (mode) {
            VdViewMode.FIT -> VdViewMap((boxW - w * fit) / 2f, (boxH - h * fit) / 2f, fit, fit)
            VdViewMode.FILL -> {
                val s = maxOf(boxW / w, boxH / h)
                VdViewMap((boxW - w * s) / 2f, (boxH - h * s) / 2f, s, s)
            }
            VdViewMode.STRETCH -> VdViewMap(0f, 0f, boxW / w, boxH / h)
            VdViewMode.CUSTOM -> {
                val z = zoom.coerceIn(0.5f, 8f)
                val sx = fit * z
                val sy = fit * z
                VdViewMap((boxW - w * sx) / 2f + panX, (boxH - h * sy) / 2f + panY, sx, sy)
            }
        }
    }
}
