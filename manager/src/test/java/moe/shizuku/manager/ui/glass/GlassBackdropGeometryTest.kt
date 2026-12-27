package moe.shizuku.manager.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassBackdropGeometryTest {

    @Test
    fun portraitBitmapInPortraitWindow_fillsHeightCentersWidth() {
        val r = GlassBackdropGeometry.windowBackgroundRect(
            bitmapWidth = 800, bitmapHeight = 1600,
            windowWidth = 1080f, windowHeight = 2400f,
            targetOriginInWindowX = 0f, targetOriginInWindowY = 0f,
        )
        // scale = max(1080/800, 2400/1600) = 1.5 → drawW = 1200, drawH = 2400
        assertEquals(-60f, r.left, 0.001f)
        assertEquals(0f, r.top, 0.001f)
        assertEquals(1140f, r.right, 0.001f)
        assertEquals(2400f, r.bottom, 0.001f)
    }

    @Test
    fun landscapeBitmapInPortraitWindow_fillsWidthCentersHeight() {
        val r = GlassBackdropGeometry.windowBackgroundRect(
            bitmapWidth = 1920, bitmapHeight = 1080,
            windowWidth = 1080f, windowHeight = 2400f,
            targetOriginInWindowX = 0f, targetOriginInWindowY = 0f,
        )
        // scale = max(1080/1920, 2400/1080) = 2400/1080 → 高度铺满 2400，宽度放大到 4266.67 后居中裁两侧
        val expectedScale = 2400f / 1080f
        val expectedDrawW = 1920f * expectedScale
        assertEquals((1080f - expectedDrawW) / 2f, r.left, 0.01f)
        assertEquals(0f, r.top, 0.01f)
        assertEquals(expectedDrawW, r.right - r.left, 0.01f)
        assertEquals(2400f, r.bottom - r.top, 0.01f)
    }

    @Test
    fun targetBelowWindowTop_keepsWindowPixelsAligned() {
        // 例如设置页内容区从窗口 y=527 开始：窗口点 (wx, wy) 映射到目标局部坐标应为 (wx - x0, wy - y0)
        val targetX = 0f
        val targetY = 527f
        val r = GlassBackdropGeometry.windowBackgroundRect(
            bitmapWidth = 1080, bitmapHeight = 2400,
            windowWidth = 1080f, windowHeight = 2400f,
            targetOriginInWindowX = targetX, targetOriginInWindowY = targetY,
        )
        assertEquals(0f - targetX, r.left, 0.001f)
        assertEquals(0f - targetY, r.top, 0.001f)
        // 窗口内 y=1000 的位置在目标局部坐标中应位于 (1000 - 527)
        assertEquals(1000f - targetY, r.top + 1000f, 0.001f)
    }

    @Test
    fun windowFillRect_coversWindowPlusMargin() {
        val r = GlassBackdropGeometry.windowFillRect(
            windowWidth = 1080f, windowHeight = 2400f,
            targetOriginInWindowX = 0f, targetOriginInWindowY = 527f,
            marginPx = 128f,
        )
        assertEquals(-128f, r.left, 0.001f)
        assertEquals(-527f - 128f, r.top, 0.001f)
        assertEquals(1080f + 128f, r.right, 0.001f)
        assertEquals(2400f - 527f + 128f, r.bottom, 0.001f)
    }

    @Test
    fun degenerateSizes_returnEmptyRect() {
        val r = GlassBackdropGeometry.windowBackgroundRect(0, 100, 1080f, 2400f, 0f, 0f)
        assertEquals(0f, r.right, 0f)
        assertEquals(0f, r.bottom, 0f)
    }
}
