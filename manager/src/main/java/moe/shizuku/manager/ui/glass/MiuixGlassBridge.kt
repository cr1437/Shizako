package moe.shizuku.manager.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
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
     * 创建并记住页面背景采样层（仅在 API 33+ 创建真实采样层；低版本返回 null）。
     * 底层只绘制纯色/柔和渐变底色，绝不包含任何玻璃控件，因此不会发生自采样。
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

    /** 给玻璃背景画一层柔和的主色光晕渐变，让玻璃模糊与色彩层更有液态感（仅在采样层里画）。 */
    @Composable
    fun pageBackdropBrush(): Brush {
        val surface = MiuixTheme.colorScheme.surface
        val tint = MiuixTheme.colorScheme.primary
        val isDark = isDarkGlassTheme()
        return Brush.linearGradient(
            colors = listOf(
                surface,
                androidx.compose.ui.graphics.lerp(surface, tint, if (isDark) 0.22f else 0.14f),
                surface,
            ),
        )
    }
}

/**
 * 跨 ComposeView 的 View 树背景采样源（专供 MainActivity 的悬浮 GlassNavigationBar 使用）。
 *
 * 底栏在独立 ComposeView（nav_compose）里，不在被采样 View（blurTarget）的子树中，因此把
 * blurTarget 绘制进玻璃采样缓冲不会造成自采样；低版本（API < 33）由调用方传 backdrop=null 不触发本绘制。
 */
class ViewTreeBackdrop(
    private val source: () -> android.view.View?,
) : Backdrop {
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
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        val dx = loc[0].toFloat() - gPos.x
        val dy = loc[1].toFloat() - gPos.y
        val scale = if (downscaleFactor > 1f) 1f / downscaleFactor else 1f

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val checkpoint = native.save()
            native.scale(scale, scale)
            native.translate(dx, dy)
            view.draw(native)
            native.restoreToCount(checkpoint)
        }
    }
}
