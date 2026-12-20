package com.soreverse.mcp.core

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class VirtualDisplayScrollTest {

    @Test fun upSwipeMovesFingerFromBottomToTop() {
        // up = 手指向上滑（看下面的内容）：起点在下半屏、终点在上半屏
        assertArrayEquals(intArrayOf(540, 1800, 540, 600), VirtualDisplay.scrollEndpoints("up", 1080, 2400, 0.5))
    }

    @Test fun downSwipeIsTheReverseOfUp() {
        assertArrayEquals(intArrayOf(540, 600, 540, 1800), VirtualDisplay.scrollEndpoints("down", 1080, 2400, 0.5))
    }

    @Test fun horizontalSwipesUseWidthAndCenterY() {
        assertArrayEquals(intArrayOf(810, 1200, 270, 1200), VirtualDisplay.scrollEndpoints("left", 1080, 2400, 0.5))
        assertArrayEquals(intArrayOf(270, 1200, 810, 1200), VirtualDisplay.scrollEndpoints("right", 1080, 2400, 0.5))
    }

    @Test fun amountIsClampedAndNanFallsBackToHalf() {
        // 0.05 下限：2400 * 0.525 = 1260 / 1140
        assertArrayEquals(intArrayOf(540, 1260, 540, 1140), VirtualDisplay.scrollEndpoints("up", 1080, 2400, 0.001))
        // 0.9 上限：2400 * 0.95 = 2280 / 120
        assertArrayEquals(intArrayOf(540, 2280, 540, 120), VirtualDisplay.scrollEndpoints("up", 1080, 2400, 5.0))
        // NaN 不能把坐标算成 0（原来会变成 (0,0)）
        assertArrayEquals(intArrayOf(540, 1800, 540, 600), VirtualDisplay.scrollEndpoints("up", 1080, 2400, Double.NaN))
    }

    @Test fun unknownDirectionDoesNotMove() {
        assertArrayEquals(intArrayOf(540, 1200, 540, 1200), VirtualDisplay.scrollEndpoints("diagonal", 1080, 2400, 0.5))
    }
}
