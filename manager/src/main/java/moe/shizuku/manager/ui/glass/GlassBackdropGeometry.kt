package moe.shizuku.manager.ui.glass

/**
 * 玻璃采样层与窗口背景对齐的纯几何计算（纯 JVM 逻辑，不依赖 Android 框架）。
 *
 * 窗口背景位图在窗口内以 centerCrop 方式铺满 `(0,0,windowW,windowH)`；
 * 采样源节点（View 或 Compose 节点）在窗口内有自己的左上角偏移时，绘制矩形要减去该偏移，
 * 才能保证采样层里每个位置的颜色就是用户屏幕上同一位置看到的背景。
 */
object GlassBackdropGeometry {

    data class DstRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    /**
     * 窗口背景位图在采样目标局部坐标系中的绘制矩形。
     *
     * @param targetOriginInWindowX 采样目标左上角相对窗口原点的 X 偏移（px）
     * @param targetOriginInWindowY 采样目标左上角相对窗口原点的 Y 偏移（px）
     */
    fun windowBackgroundRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        windowWidth: Float,
        windowHeight: Float,
        targetOriginInWindowX: Float,
        targetOriginInWindowY: Float,
    ): DstRect {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || windowWidth <= 0f || windowHeight <= 0f) {
            return DstRect(0f, 0f, 0f, 0f)
        }
        val scale = maxOf(windowWidth / bitmapWidth, windowHeight / bitmapHeight)
        val drawW = bitmapWidth * scale
        val drawH = bitmapHeight * scale
        val leftWin = (windowWidth - drawW) / 2f
        val topWin = (windowHeight - drawH) / 2f
        val left = leftWin - targetOriginInWindowX
        val top = topWin - targetOriginInWindowY
        return DstRect(left, top, left + drawW, top + drawH)
    }

    /** 覆盖窗口范围及模糊外扩区域的底色填充矩形（采样目标局部坐标系）。 */
    fun windowFillRect(
        windowWidth: Float,
        windowHeight: Float,
        targetOriginInWindowX: Float,
        targetOriginInWindowY: Float,
        marginPx: Float = 0f,
    ): DstRect {
        val left = -targetOriginInWindowX - marginPx
        val top = -targetOriginInWindowY - marginPx
        return DstRect(
            left,
            top,
            windowWidth - targetOriginInWindowX + marginPx,
            windowHeight - targetOriginInWindowY + marginPx,
        )
    }
}
