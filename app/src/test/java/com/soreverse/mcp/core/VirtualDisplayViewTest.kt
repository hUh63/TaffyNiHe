package com.soreverse.mcp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自适应视图 / 自定义视图的坐标映射回归测试（界面与悬浮小窗共用这份公式）。 */
class VirtualDisplayViewTest {

    @Test
    fun modeOfFallsBackToFit() {
        assertEquals(VdViewMode.FIT, VdViewMode.of(null))
        assertEquals(VdViewMode.FIT, VdViewMode.of("nope"))
        assertEquals(VdViewMode.FILL, VdViewMode.of("fill"))
        assertEquals(VdViewMode.CUSTOM, VdViewMode.of("custom"))
    }

    @Test
    fun fitCentersAndMapsCorners() {
        // 1080x2400 的画面放进 360x470 的框（等比后高度受限：scale = 470/2400）
        val m = VdView.mapFor(VdViewMode.FIT, 360f, 470f, 1080, 2400)
        val s = 470f / 2400f
        assertEquals(s, m.sx, 1e-4f)
        assertEquals(s, m.sy, 1e-4f)
        assertEquals((360f - 1080 * s) / 2f, m.offX, 1e-3f)
        assertEquals(0f, m.offY, 1e-3f)
        // 框中心 → 画面中心
        val (cx, cy) = m.toDevice(180f, 235f, 1080, 2400)
        assertEquals(540, cx)
        assertEquals(1200, cy)
    }

    @Test
    fun fillCropsSymmetrically() {
        // 同样画面放进更宽的框：横向铺满，纵向被裁掉一部分
        val m = VdView.mapFor(VdViewMode.FILL, 800f, 400f, 1080, 2400)
        val s = 800f / 1080f
        assertEquals(s, m.sx, 1e-4f)
        assertTrue(m.offY < 0f)
        // 框中心仍是画面中心
        val (cx, cy) = m.toDevice(400f, 200f, 1080, 2400)
        assertEquals(540, cx)
        assertEquals(1200, cy)
        // 框左上角映射到的 y 落在画面内（被裁掉的是中部以外的部分）
        val (_, ty) = m.toDevice(0f, 0f, 1080, 2400)
        assertTrue(ty in 0 until 2400)
    }

    @Test
    fun stretchUsesIndependentScales() {
        val m = VdView.mapFor(VdViewMode.STRETCH, 360f, 470f, 1080, 2400)
        assertEquals(360f / 1080f, m.sx, 1e-4f)
        assertEquals(470f / 2400f, m.sy, 1e-4f)
        val (x, y) = m.toDevice(180f, 235f, 1080, 2400)
        assertEquals(540, x)
        assertEquals(1200, y)
    }

    @Test
    fun customZoomAndPanKeepCenterMath() {
        val base = VdView.mapFor(VdViewMode.FIT, 360f, 470f, 1080, 2400)
        val m = VdView.mapFor(VdViewMode.CUSTOM, 360f, 470f, 1080, 2400, zoom = 2f, panX = 40f, panY = -30f)
        assertEquals(base.sx * 2f, m.sx, 1e-4f)
        // 视图中心点：比 FIT 时多出 pan 的位移
        val (x, y) = m.toDevice(180f + 40f, 235f - 30f, 1080, 2400)
        assertEquals(540, x)
        assertEquals(1200, y)
    }

    @Test
    fun toDeviceClampsOutOfBounds() {
        val m = VdView.mapFor(VdViewMode.FIT, 360f, 470f, 1080, 2400)
        assertEquals(0 to 0, m.toDevice(-9999f, -9999f, 1080, 2400))
        assertEquals(1079 to 2399, m.toDevice(9999f, 9999f, 1080, 2400))
    }

    @Test
    fun zeroInputsAreSafe() {
        val m = VdView.mapFor(VdViewMode.FIT, 0f, 0f, 1080, 2400)
        assertEquals(1f, m.sx, 1e-6f)
        assertEquals(0 to 0, m.toDevice(10f, 10f, 0, 0))
    }
}
