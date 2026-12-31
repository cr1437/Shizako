package moe.shizuku.manager.ui.glass

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import moe.shizuku.manager.app.BackgroundHelper
import moe.shizuku.manager.ui.style.UiStyle
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix 官方玻璃（miuix-glass / miuix-blur）桥接层。
 *
 * 官方约束（见 https://compose-miuix-ui.github.io/miuix/guide/glass）：
 * - `miuix-glass` 支持 minSdk 24，但模糊/折射依赖 Android 13+ 的 RuntimeShader；
 * - 所有材质与组件内部通过 `isRuntimeShaderSupported()` 守卫，不支持时回退到 fallback；
 * - 我们的页面采样层也只在该检查为 true（API 33+）时才挂 `.layerBackdrop(...)`，低版本完全不录层。
 */
object MiuixGlassBridge {

    /** 当前设备是否支持官方玻璃 shader（Android 13+）。 */
    fun shaderSupported(): Boolean = isRuntimeShaderSupported()

    /** 玻璃材质的明暗跟随当前 MiuixTheme 背景亮度（与官方 GlassMaterials 的 isDark 判定一致）。 */
    @Composable
    fun isDarkGlassTheme(): Boolean = MiuixTheme.colorScheme.background.luminance() < 0.5f

    /** 页面级玻璃控件共享的背景采样源（由 HintPage 注入）。 */
    val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

    /** 悬浮玻璃栏材质（官方预设）。 */
    @Composable
    fun barMaterial(): GlassMaterial = GlassMaterials.puredThinGlass(isDark = isDarkGlassTheme())

    /** 卡片玻璃材质（官方 20dp 模糊悬浮薄玻璃）。 */
    @Composable
    fun cardMaterial(): GlassMaterial = GlassMaterials.puredThinGlass(isDark = isDarkGlassTheme())

    /** 弹层/面板玻璃材质（官方 60dp 深模糊材质，供按钮等中小表面更柔和）。 */
    @Composable
    fun softGlassMaterial(): GlassMaterial = GlassMaterials.puredThinGlass(isDark = isDarkGlassTheme())

    /**
     * 带主题色着色的玻璃材质：把主题色玻璃层作为 first 紧贴模糊层，上方保留官方 SoftLight 柔光层，
     * 既能透出主色又保留玻璃高光（配色跟随 ShizakoTheme 映射到 MiuixTheme 的 primary）。
     */
    @Composable
    fun accentGlassMaterial(accent: Color, alphaScale: Float = 1f): GlassMaterial {
        val isDark = isDarkGlassTheme()
        return remember(isDark, accent, alphaScale) {
            val base = GlassMaterials.puredThinGlass(isDark)
            val accentAlpha = (if (isDark) 0.55f else 0.48f) * alphaScale
            GlassMaterial(
                blurRadius = base.blurRadius,
                first = GlassColorLayer(color = accent.copy(alpha = accentAlpha), mode = GlassColorBlendMode.SrcOver),
                second = base.first,
                third = base.second,
            )
        }
    }

    /**
     * 关闭态开关轨道的中性玻璃材质：在官方薄玻璃上加一层可见的中性罩，
     * 避免浅色主题下轨道接近纯白、白色滑块与轨道融成一片。
     */
    @Composable
    fun neutralTrackMaterial(): GlassMaterial {
        val isDark = isDarkGlassTheme()
        return remember(isDark) {
            val base = GlassMaterials.puredThinGlass(isDark)
            val tint = if (isDark) {
                Color.White.copy(alpha = 0.24f)
            } else {
                Color.Black.copy(alpha = 0.34f)
            }
            GlassMaterial(
                blurRadius = base.blurRadius,
                first = GlassColorLayer(color = tint, mode = GlassColorBlendMode.SrcOver),
                second = base.first,
                third = base.second,
            )
        }
    }

    /**
     * 创建并记住页面背景采样层（仅在 API 33+ 创建真实采样层；低版本返回 null）。
     * 由 [WindowPageBackdropSource] 挂接采样标记并绘制与窗口对齐的不透明底色/壁纸，不含玻璃控件，无自采样。
     */
    @Composable
    fun rememberPageBackdrop(): LayerBackdrop? {
        if (!shaderSupported()) return null
        return rememberLayerBackdrop()
    }

    /** 给底层背景节点挂上采样标记（仅当 backdrop 非 null 时挂 layerBackdrop）。 */
    @Composable
    fun Modifier.asPageBackdropSource(backdrop: LayerBackdrop?): Modifier {
        return if (backdrop != null) this.layerBackdrop(backdrop) else this
    }

    /**
     * 页面级玻璃采样宿主：创建采样层、向内容提供 [LocalBackdrop]，并在内容背后绘制
     * 与窗口对齐的不透明底色 / 壁纸（采样源本身不含玻璃控件，避免自采样）。
     *
     * [HintPage] 已内置本宿主；**不在 HintPage 内的 Compose 页面或对话框**如果要用
     * Miuix 玻璃控件（`glassPanel` / AppSwitch / GlassTabRow），需自行用本组件包一层，
     * 否则 `LocalBackdrop` 为 null，控件只能退化为纯色 fallback。
     */
    @Composable
    fun PageBackdropHost(
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) {
        val backdrop = if (UiStyle.isMiuix) rememberPageBackdrop() else null
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Box(modifier = modifier.fillMaxSize()) {
                WindowPageBackdropSource(backdrop)
                content()
            }
        }
    }

    /**
     * 页面级玻璃采样源（遵循官方 Glass Surfaces 约束：采样不透明背景、排除玻璃表面自身）。
     *
     * 与窗口背景逐像素对齐：有自定义壁纸时绘制真实的处理后壁纸（centerCrop 铺满窗口，按窗口坐标偏移对齐），
     * 无自定义壁纸时铺不透明的 Miuix 背景色（与 `android:windowBackground = ?colorSurface` 同色）。
     * 因此它画在屏幕上就是窗口背景本身（不会再用浅色渐变把壁纸盖住），在采样层里则是不透明（alpha=1）
     * 的真实壁纸/底色，玻璃卡片、按钮、开关模糊后都能透出背景图。
     */
    @Composable
    fun WindowPageBackdropSource(
        backdrop: LayerBackdrop?,
        modifier: Modifier = Modifier,
    ) {
        if (backdrop == null) return
        val context = LocalContext.current
        val hostView = LocalView.current
        val baseColor = MiuixTheme.colorScheme.background.copy(alpha = 1f)
        var boxPosInWindow by remember { mutableStateOf(Offset.Zero) }
        var bgBitmap by remember { mutableStateOf<Bitmap?>(null) }
        val bgPaint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG) }
        val dstRect = remember { RectF() }

        // 监听底图版本（换图 / 裁切 / 调模糊或压暗后 lastModified 改变），文件 stat 与解码全在 IO 线程。
        LaunchedEffect(context) {
            var lastVersion = Long.MIN_VALUE
            while (isActive) {
                val version = withContext(Dispatchers.IO) { BackgroundHelper.imageVersion(context) }
                if (version != lastVersion) {
                    lastVersion = version
                    bgBitmap = withContext(Dispatchers.IO) {
                        if (version == 0L) null else BackgroundHelper.loadWindowBitmap(context)
                    }
                }
                delay(600L)
            }
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { boxPosInWindow = it.positionInWindow() }
                .then(Modifier.layerBackdrop(backdrop))
                .drawBehind {
                    if (size.width <= 0f || size.height <= 0f) return@drawBehind
                    drawRect(color = baseColor)
                    val bmp = bgBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        val root = hostView.rootView
                        val winW = (if (root.width > 0) root.width else size.width.toInt()).toFloat()
                        val winH = (if (root.height > 0) root.height else size.height.toInt()).toFloat()
                        val r = GlassBackdropGeometry.windowBackgroundRect(
                            bmp.width,
                            bmp.height,
                            winW,
                            winH,
                            boxPosInWindow.x,
                            boxPosInWindow.y,
                        )
                        dstRect.set(r.left, r.top, r.right, r.bottom)
                        drawIntoCanvas { canvas -> canvas.nativeCanvas.drawBitmap(bmp, null, dstRect, bgPaint) }
                    }
                },
        )
    }
}

/**
 * 跨 ComposeView 的 View 树背景采样源（专供 MainActivity 的悬浮 GlassNavigationBar 使用）。
 *
 * 底栏在独立 ComposeView（nav_compose）里，不在被采样 View（blurTarget）的子树中，因此把
 * blurTarget 绘制进玻璃采样缓冲不会造成自采样；低版本（API < 33）由调用方传 backdrop=null 不触发本绘制。
 *
 * 注意：Miuix 官方玻璃材质（PlusDarker / SoftLight / HardLight / Luminosity / Overlay）作用在
 * 预乘采样的模糊层上，要求采样内容**不透明**。玻璃页背景是透明的（ksuPageBackground=transparent）、
 * 玻璃卡也只有 8%~12% alpha，若直接 `view.draw()` 到空采样层会得到「低 alpha + 预乘黑 RGB」，模糊着色后
 * 底栏就会变灰或变黑。因此先铺不透明窗口底色与真实壁纸，再画内容树，使采样像素 alpha 恒为 1。
 */
class ViewTreeBackdrop(
    private val source: () -> android.view.View?,
    private val fallbackColor: () -> Int,
    private val backgroundBitmap: () -> Bitmap?,
) : Backdrop {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val dst = RectF()
    private val loc = IntArray(2)

    override val isCoordinatesDependent: Boolean get() = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        val view = source() ?: return
        val coords = coordinates ?: return
        if (view.width <= 0 || view.height <= 0) return

        val gPos = coords.positionInWindow()
        view.getLocationInWindow(loc)
        val dx = loc[0].toFloat() - gPos.x
        val dy = loc[1].toFloat() - gPos.y
        val scale = if (downscaleFactor > 1f) 1f / downscaleFactor else 1f
        val root = view.rootView
        val winW = (if (root.width > 0) root.width else view.width).toFloat()
        val winH = (if (root.height > 0) root.height else view.height).toFloat()

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val checkpoint = native.save()
            native.scale(scale, scale)
            native.translate(dx, dy)

            // 1) 不透明窗口底色铺满（覆盖模糊外扩 padding 区域）
            paint.colorFilter = null
            paint.color = fallbackColor()
            paint.alpha = 255
            val fill = GlassBackdropGeometry.windowFillRect(
                winW, winH, loc[0].toFloat(), loc[1].toFloat(), marginPx = 128f,
            )
            dst.set(fill.left, fill.top, fill.right, fill.bottom)
            native.drawRect(dst, paint)

            // 2) 有自定义壁纸时铺真实壁纸（窗口 centerCrop，与窗口位置对齐）
            val bmp = backgroundBitmap()
            if (bmp != null && !bmp.isRecycled) {
                val r = GlassBackdropGeometry.windowBackgroundRect(
                    bmp.width, bmp.height, winW, winH, loc[0].toFloat(), loc[1].toFloat(),
                )
                dst.set(r.left, r.top, r.right, r.bottom)
                native.drawBitmap(bmp, null, dst, paint)
            }

            // 3) 内容树画在真实不透明背景之上
            view.draw(native)
            native.restoreToCount(checkpoint)
        }
    }
}
