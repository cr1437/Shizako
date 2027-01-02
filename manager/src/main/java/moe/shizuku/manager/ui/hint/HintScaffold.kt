package moe.shizuku.manager.ui.hint

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.ui.style.UiStyle
import moe.shizuku.manager.ui.theme.Contrast
import moe.shizuku.manager.ui.glass.MiuixGlassBridge
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.utils.MiuixIndication

/** 记住一个可复用的交互源（玻璃按钮没有 M3 自带状态层，按下反馈得自己接）。 */
@androidx.compose.runtime.Composable
private fun rememberPressInteractionSource(): androidx.compose.foundation.interaction.MutableInteractionSource =
    androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

/** 玻璃按钮的三个视觉状态（updateTransition 的 targetState）。 */
private const val VISUAL_IDLE = 0
private const val VISUAL_PRESSED = 1
private const val VISUAL_DISABLED = 2

/**
 * 提示 / 教程页的基础风格：
 * - [MD3]：标准 Material 3 —— 不透明 tonal 卡片、M3 Card/Button 组件、主题圆角。
 * - [GLASS]：Liquid Glass —— 半透明玻璃卡片 + 左上→右下 0.8dp 折射描边 + 内部微光，
 *   主按钮是实心主题色胶囊 + 外发光（与底栏滑块同一套语言）。
 * Miuix 风格同样走 [HintStyle.GLASS]：isGlassPipeline() 对 Miuix 也为 true，
 * 只是它的 XML 主题带 16dp 圆角与 Miuix 中性配色，玻璃渲染本身完全复用。
 */
enum class HintStyle { MD3, GLASS }

/** 从运行时可观察状态读取当前风格（读 UiStyle 而不是偏好，切换后能正确触发重组）。 */
fun currentHintStyle(): HintStyle =
    if (UiStyle.isGlassPipeline) HintStyle.GLASS else HintStyle.MD3

@Immutable
data class HintPalette(
    val style: HintStyle = HintStyle.GLASS,
    val accent: Color = Color(0xFFFF9CA8),
    val onAccent: Color = Color.White,
    /** MD3：不透明 tonal 容器色；玻璃/ Miuix：按当前背景推算出的有效卡片底色 */
    val card: Color = Color(0xFF1E1E22),
    /**
     * 卡片文字实际压着的有效不透明底色（玻璃卡 = 半透明罩层叠在页面底上合成后的颜色）。
     * 所有文字/标签颜色都以它为基准做对比度兜底。
     */
    val cardSurface: Color = Color(0xFF1E1E22),
    val onCard: Color = Color(0xFFE6E1E5),
    val variant: Color = Color(0xFFCAC4D0),
    val outline: Color = Color(0xFF938F99),
    val error: Color = Color(0xFFFFB4AB),
    val errorContainer: Color = Color(0xFF8C1D18),
    val onErrorContainer: Color = Color(0xFFFFDAD6),
    /** GLASS：亚克力面板罩层（浅色淡黑 / 深色淡白）与中性细边 */
    val glassFillTop: Color = Color.Black.copy(alpha = 0.06f),
    val glassFillBottom: Color = Color.Black.copy(alpha = 0.09f),
    val glassEdge: Color = Color.Black.copy(alpha = 0.12f),
    val glassHighlight: Color = Color.White.copy(alpha = 0.06f),
    /** GLASS：亚克力面板底下的暗色 scrim（只有深色用） */
    val glassScrim: Color = Color.Transparent,
    /** 标签（「推荐」「Android 11+」这类小胶囊） */
    val tagBackground: Color = Color(0xFF4A4458),
    val onTagBackground: Color = Color(0xFFE8DEF8),
    /** 卡片圆角：MD3 跟随主题，玻璃用略小一点的 22dp 更利落 */
    val cardCorner: Dp = 28.dp,
    val glassCardCorner: Dp = 22.dp,
)

/**
 * 从 Android 主题解析提示页配色（跟随动态取色 / 色板 / 深浅色 / 当前风格）。
 * 所有提示页共用这一份，保证两套风格在各页面完全一致。
 */
/**
 * 提示页配色缓存。
 *
 * [resolveHintPalette] 每次要解析十几个主题属性 + 两三个 TypedArray（圆角 shapeAppearance），
 * 而每个页面组合时都会调一次 —— 换页、切风格、进二级页都在付这笔钱。
 * 颜色只跟「风格 / 深浅色 / 主题色 / 动态取色 / 背景图」有关，把这些组成 key 缓存住即可。
 */
private val paletteCache = HashMap<String, HintPalette>()

fun resolveHintPalette(context: android.content.Context): HintPalette {
    val key = try {
        val prefs = moe.shizuku.manager.ShizukuSettings.getPreferences()
        buildString {
            // Miuix 与 Liquid Glass 共用 HintStyle.GLASS，但 XML 主题里的圆角 /
            // 中性色不同，缓存 key 必须用真实 ui_style，不能只用 HintStyle。
            append(UiStyle.current).append('|')
            append(context.resources.configuration.uiMode).append('|')
            append(prefs.getString("theme_color", "")).append('|')
            append(prefs.getBoolean(moe.shizuku.manager.app.ThemeHelper.KEY_USE_SYSTEM_COLOR, false)).append('|')
            append(prefs.getBoolean(moe.shizuku.manager.app.ThemeHelper.KEY_BLACK_NIGHT_THEME, false)).append('|')
            append(moe.shizuku.manager.app.BackgroundHelper.isEnabled(context)).append('|')
            append(moe.shizuku.manager.app.BackgroundHelper.isBackgroundDark(context)).append('|')
            append(moe.shizuku.manager.app.BackgroundHelper.imageVersion(context))
        }
    } catch (e: Throwable) {
        "" // 取不到 key 就不缓存，行为退回原来
    }

    if (key.isNotEmpty()) {
        paletteCache[key]?.let { return it }
    }

    val palette = resolveHintPaletteUncached(context)
    if (key.isNotEmpty()) {
        if (paletteCache.size > 6) paletteCache.clear()
        paletteCache[key] = palette
    }
    return palette
}

private fun resolveHintPaletteUncached(context: android.content.Context): HintPalette {
    val theme = context.theme
    fun color(attr: Int): Color = Color(rikka.core.util.ResourceUtils.resolveColor(theme, attr))

    val style = currentHintStyle()
    val night = (context.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    // 卡片圆角跟随主题 shapeAppearanceMediumComponent
    val appearance = theme.obtainStyledAttributes(
        intArrayOf(com.google.android.material.R.attr.shapeAppearanceMediumComponent)
    )
    val appearanceRes = appearance.getResourceId(0, 0)
    appearance.recycle()
    var cornerPx = 0f
    if (appearanceRes != 0) {
        val corner = theme.obtainStyledAttributes(
            appearanceRes,
            intArrayOf(com.google.android.material.R.attr.cornerSize)
        )
        cornerPx = corner.getDimension(0, 0f)
        corner.recycle()
    }

    // 主题里已经应用了「背景明暗翻转」Overlay（AppActivity），因此这里读到的
    // colorSurface / colorOnSurface / colorPrimary 等都已经是当前实际生效的明暗方向。
    val surface = color(com.google.android.material.R.attr.colorSurface)
    val surfaceContainerHighest = color(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    val rawOnSurface = color(com.google.android.material.R.attr.colorOnSurface)
    val rawOnSurfaceVariant = color(com.google.android.material.R.attr.colorOnSurfaceVariant)
    val rawAccent = color(androidx.appcompat.R.attr.colorPrimary)
    val rawOnAccent = color(com.google.android.material.R.attr.colorOnPrimary)
    val rawError = color(androidx.appcompat.R.attr.colorError)
    val errorContainer = color(com.google.android.material.R.attr.colorErrorContainer)
    val rawOnErrorContainer = color(com.google.android.material.R.attr.colorOnErrorContainer)
    val tagBackground = color(com.google.android.material.R.attr.colorSecondaryContainer)
    val rawOnTagBackground = color(com.google.android.material.R.attr.colorOnSecondaryContainer)
    val rawOutline = color(com.google.android.material.R.attr.colorOutline)

    val glass = style == HintStyle.GLASS
    val customBg = glass && moe.shizuku.manager.app.BackgroundHelper.isEnabled(context)
    val effectiveDark = Contrast.relativeLuminance(surface) < 0.5f

    // 卡片半透明罩层：自定义背景时按**实际生效**的明暗方向取（与 View 侧 Overlay 对齐），
    // 否则按主题夜/日资源取。
    val glassFillTop: Color
    val glassFillBottom: Color
    val cardSurface: Color
    if (glass) {
        val topRes = if (customBg) {
            if (effectiveDark) moe.shizuku.manager.R.color.glass_card_fill_top_dark_bg
            else moe.shizuku.manager.R.color.glass_card_fill_top_light_bg
        } else {
            moe.shizuku.manager.R.color.glass_card_fill_top
        }
        val bottomRes = if (customBg) {
            if (effectiveDark) moe.shizuku.manager.R.color.glass_card_fill_bottom_dark_bg
            else moe.shizuku.manager.R.color.glass_card_fill_bottom_light_bg
        } else {
            moe.shizuku.manager.R.color.glass_card_fill_bottom
        }
        glassFillTop = Color(context.getColor(topRes))
        glassFillBottom = Color(context.getColor(bottomRes))
        // 半透明罩层叠在页面底上之后真正显示出来的卡片颜色（不透明）
        cardSurface = Contrast.flatten(glassFillTop, surface)
    } else {
        glassFillTop = Color(context.getColor(moe.shizuku.manager.R.color.glass_card_fill_top))
        glassFillBottom = Color(context.getColor(moe.shizuku.manager.R.color.glass_card_fill_bottom))
        cardSurface = surfaceContainerHighest
    }

    // 对比度兜底：所有文字/强调色都至少达到 WCAG AA 以上（这里取 5:1，给半透明叠层留余量）。
    // 正常主题下这些颜色本来就达标，会原样返回、不改变观感；
    // 自定义背景 / 特殊色板导致撞色时会自动调亮或调暗到可读。
    val minText = 5.0f
    val accent = Contrast.ensureReadable(
        Contrast.ensureReadable(rawAccent, surface, minText),
        cardSurface,
        minText,
    )
    val onAccent = Contrast.ensureReadable(rawOnAccent, accent, minText)
    val onCard = Contrast.ensureReadable(rawOnSurface, cardSurface, minText)
    val variant = Contrast.ensureReadable(rawOnSurfaceVariant, cardSurface, minText)
    val error = Contrast.ensureReadable(
        Contrast.ensureReadable(rawError, surface, minText),
        cardSurface,
        minText,
    )
    val onErrorContainer = Contrast.ensureReadable(rawOnErrorContainer, errorContainer, minText)
    val onTagBackground = Contrast.ensureReadable(rawOnTagBackground, tagBackground, minText)
    val outline = Contrast.ensureReadable(rawOutline, cardSurface, Contrast.MIN_RATIO_LARGE)

    return HintPalette(
        style = style,
        accent = accent,
        onAccent = onAccent,
        card = if (glass) cardSurface else surfaceContainerHighest,
        cardSurface = cardSurface,
        onCard = onCard,
        variant = variant,
        outline = outline,
        error = error,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        glassFillTop = glassFillTop,
        glassFillBottom = glassFillBottom,
        glassScrim = Color(context.getColor(moe.shizuku.manager.R.color.glass_card_scrim)),
        glassEdge = Color(context.getColor(moe.shizuku.manager.R.color.glass_card_stroke)),
        tagBackground = tagBackground,
        onTagBackground = onTagBackground,
        cardCorner = if (cornerPx > 0f) {
            (cornerPx / context.resources.displayMetrics.density).dp
        } else {
            28.dp
        },
    )
}

/**
 * 页面级入场进度（0→1），放在 LazyColumn **外面**，避免项滚进滚出组合时重播动画。
 *
 * 传的是 `State` 而不是 `Float`：值在 `graphicsLayer`（绘制阶段）里读，
 * 整段动画不触发一次重组。
 */private val LocalPageEntrance =
    androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Float>> {
        androidx.compose.runtime.mutableStateOf(1f)
    }

/**
 * 卡片入场：不自己写时长曲线，直接用弹簧（Compose 的默认规范），
 * 而且值只在 `graphicsLayer`（绘制阶段）里读 —— 不触发重组、不改布局。
 *
 * 页面级进度由 [HintPage] 驱动（一次动画带动整页），阶梯感用 [index] 做相位偏移。
 *
 * 【性能】原来这里用 `Modifier.composed {}` 包了一层：**每个 item 都会多一个组合包装节点**，
 * 一页二十几张卡就是二十几次额外的组合开销。现在改成普通的 @Composable 扩展函数，
 * 只在组合期取一次进度状态和密度，绘制期照旧只读值 —— 效果一样，节点少一层。
 *
 * 另外：入场只做前 [ENTRANCE_MAX_ITEMS] 个 item，后面的直接给到终态。
 * 长列表（工具箱那种十几张卡的页面）没必要把相位一路排到 0.45 之后，白等一帧的动画。
 */
private const val ENTRANCE_MAX_ITEMS = 8

@Composable
fun Modifier.itemEntrance(index: Int): Modifier {
    val progress = LocalPageEntrance.current
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.toPx() }
    val shift = if (index >= ENTRANCE_MAX_ITEMS) 1f else (index * 0.08f).coerceAtMost(0.45f)
    if (shift >= 1f) return this
    return this.graphicsLayer {
        val local = ((progress.value - shift) / (1f - shift)).coerceIn(0f, 1f)
        alpha = local
        translationY = (1f - local) * rise
    }
}

/**
 * 底栏占用的高度（只有顶层 Tab 才有底栏，二级页为 0）。
 *
 * 底栏浮在内容之上：MD3 是贴底整条（80dp，背景把手势条一起铺掉），
 * 玻璃是悬浮胶囊（76dp + 4dp 外边距，再叠手势条）。Compose 页面拿不到它的尺寸，
 * 所以统一从这里取 —— 之前只在 RecyclerView 那边补了内边距，
 * 结果控制台最下面那排「宏」被 MD3 底栏盖住。
 */
@Composable
fun navBottomSpace(): Dp {
    if (!moe.shizuku.manager.ui.nav.NavUiState.visible) return 0.dp
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val px = moe.shizuku.manager.ui.nav.NavMetrics.bottomSpace(
        moe.shizuku.manager.ui.nav.NavBarLayout.dimens(resources),
        moe.shizuku.manager.ui.nav.NavBarLayout.styleOf(UiStyle.current),
        moe.shizuku.manager.ui.nav.NavUiState.bottomInsetPx,
    )
    return with(androidx.compose.ui.platform.LocalDensity.current) { px.toDp() }
}

/**
 * 提示页骨架：统一内边距 + 折叠大标题联动 + 卡片弹簧入场。
 *
 * 注意：**不要**再自己加 `?actionBarSize` 的上内边距 —— 宿主
 * `appbar_scrolling_view_behavior` 已经把内容放到大标题栏下方了，
 * 再加一次就会出现「标题与大标题之间空一大块」的双重偏移。
 */
@Composable
fun HintPage(
    listState: LazyListState,
    onCollapsedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** 页面下方是否要给悬浮底栏留白。没有底栏的宿主（引导 / 更新欢迎页）传 false。 */
    reserveNavSpace: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
            .distinctUntilChanged()
            .collect { collapsed -> onCollapsedChange(!collapsed) }
    }

    // 入场：一次动画（spring）驱动整页所有卡片，进度状态在 LazyColumn 之外
    val entrance = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(listState) {
        entrance.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = 0.85f,
                stiffness = 320f,
            ),
        )
    }

    // Miuix 官方玻璃背景采样由 PageBackdropHost 统一提供（创建采样层 + LocalBackdrop + 背景源）。
    // 非 HintPage 宿主需要玻璃控件时也复用同一个宿主，不再只有 HintPage 能拿到 backdrop。
    androidx.compose.runtime.CompositionLocalProvider(
        LocalPageEntrance provides entrance.asState(),
    ) {
        MiuixGlassBridge.PageBackdropHost(modifier = modifier) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    // 24dp 常规留白 + 底栏高度（顶层 Tab 才有）：最后一张卡 / 控制台的
                    // 「宏」列表要能完整滚到悬浮底栏上方，不能被盖住。
                    // 没有底栏的宿主（引导页 / 更新欢迎页）把 reserveNavSpace 传 false：
                    // NavUiState.visible 是全局状态，那边的值可能是上一个页面留下的 true。
                    bottom = 24.dp + if (reserveNavSpace) navBottomSpace() else 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/**
 * 亚克力噪点纹理：**全应用共享一份**。
 *
 * 原来这个 decode 写在每张 HintCard 自己的 remember 里 —— 一屏十几张卡片就会解码十几次，
 * 而内容是同一张小图、永远不会变，纯属浪费（解码本身 + 每份 16 KB 的位图）。
 * 只在主线程组合期首次调用时解码一次，之后所有卡片共用同一张。
 */
private var sharedNoiseBitmap: androidx.compose.ui.graphics.ImageBitmap? = null

private fun sharedNoiseImage(context: android.content.Context): androidx.compose.ui.graphics.ImageBitmap {
    sharedNoiseBitmap?.let { return it }
    val image = android.graphics.BitmapFactory.decodeResource(
        context.resources,
        moe.shizuku.manager.R.drawable.acrylic_noise,
    ).asImageBitmap()
    sharedNoiseBitmap = image
    return image
}

/** 错误色调卡片叠在卡片底色上之后的实际底色（用于保证其上的文字仍然可读）。 */
private fun errorToneSurface(palette: HintPalette): Color = Contrast.flatten(
    palette.error.copy(alpha = if (UiStyle.isMiuix) 0.25f else 0.45f),
    palette.cardSurface,
)

/**
 * 双风格卡片。
 * MD3 = M3 Card（filled，无阴影，theme 圆角）；
 * GLASS = 半透明玻璃 + 内部微光 + 对角折射描边。
 */
@Composable
fun HintCard(
    palette: HintPalette,
    modifier: Modifier = Modifier,
    errorTone: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val onColor = when {
        palette.style == HintStyle.MD3 -> if (errorTone) palette.onErrorContainer else palette.onCard
        errorTone -> Contrast.ensureReadable(palette.onCard, errorToneSurface(palette))
        else -> palette.onCard
    }

    if (palette.style == HintStyle.MD3) {
        // MD3：官方 M3 Expressive Card，形状 / 配色 / 动效全部走 MaterialExpressiveTheme 的 token
        Card(
            modifier = modifier.fillMaxWidth().animateContentSize(),
            shape = CardDefaults.shape,
            colors = if (errorTone) {
                CardDefaults.cardColors(
                    containerColor = palette.errorContainer,
                    contentColor = onColor,
                )
            } else {
                CardDefaults.cardColors()
            },
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
        return
    }

    if (UiStyle.isMiuix) {
        // Miuix 官方玻璃卡片：使用 miuix-glass 的 glassPanel（背景模糊 + 官方薄玻璃色彩层 + 边缘光描边）
        val isDark = MiuixGlassBridge.isDarkGlassTheme()
        val shaderOk = MiuixGlassBridge.shaderSupported()
        val glassShape = remember { GlassShape(16.dp) }
        val mat = MiuixGlassBridge.cardMaterial()
        // 无 shader / 无 backdrop 时保持 Miuix 的实色卡片（surfaceContainer），
        // 不退回玻璃管线的 8% 黑罩 —— 那在浅色页面是块灰底，不是 Miuix 卡片。
        val fallbackBase = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.surfaceContainer
        Box(
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize()
                .glassPanel(
                    backdrop = MiuixGlassBridge.LocalBackdrop.current,
                    shape = glassShape,
                    material = mat,
                    stroke = if (shaderOk) GlassEdgeStrokes.forTheme(isDark) else null,
                    shadow = GlassShadows.Low,
                    shading = false,
                    fallback = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(fallbackBase),
                ),
        ) {
            // errorTone 叠在玻璃之上：shader 路径不会走 fallback，只在 fallback 里着色的话，
            // Android 13+ 上错误卡片会完全看不出错误色。
            if (errorTone) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.error.copy(alpha = 0.25f)),
                )
            }
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides onColor,
                ) { content() }
            }
        }
        return
    }

    // 圆角与首页卡片一致（主题 shapeAppearanceMediumComponent，当前 28dp）
    val corner = palette.cardCorner
    val cardShape = RoundedCornerShape(corner)

    val noiseContext = androidx.compose.ui.platform.LocalContext.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            // 高度变化（状态文案、展开收起）走官方 animateContentSize（默认就是 spring）
            .animateContentSize()
            // 内部圆角保持（内容不被裁成方角）
            .clip(cardShape),
    ) {
        // 「固体底 + 噪点」合并成同一个绘制节点，避免每张卡片多画一层。
        val fallbackSurface =
            if (errorTone) palette.error.copy(alpha = 0.30f) else palette.glassFillTop
        val noise = remember(noiseContext) { sharedNoiseImage(noiseContext) }
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val shader = androidx.compose.ui.graphics.ImageShader(
                        image = noise,
                        tileModeX = androidx.compose.ui.graphics.TileMode.Repeated,
                        tileModeY = androidx.compose.ui.graphics.TileMode.Repeated,
                    )
                    val shaderBrush = androidx.compose.ui.graphics.ShaderBrush(shader)
                    onDrawBehind {
                        drawRect(color = fallbackSurface)
                        drawRect(brush = shaderBrush)
                    }
                },
        )
        if (errorTone) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(color = palette.error.copy(alpha = 0.22f), shape = cardShape),
            )
        }
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides onColor,
            ) { content() }
        }
    }
}

/** 图标 + 正文的说明卡（信息 / 警告）。 */
@Composable
fun HintNote(
    palette: HintPalette,
    iconRes: Int,
    text: String,
    modifier: Modifier = Modifier,
    errorTone: Boolean = false,
    secondary: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val contentColor = when {
        palette.style == HintStyle.MD3 ->
            if (errorTone) palette.onErrorContainer else palette.onCard
        errorTone -> Contrast.ensureReadable(palette.onCard, errorToneSurface(palette))
        else -> palette.onCard
    }
    HintCard(palette = palette, errorTone = errorTone, modifier = modifier) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (errorTone) {
                    if (palette.style == HintStyle.MD3) palette.onErrorContainer else palette.error
                } else {
                    palette.accent
                },
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = text, style = MaterialTheme.typography.bodyMedium, color = contentColor)
                if (secondary != null) {
                    Text(
                        text = secondary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = contentColor,
                    )
                }
                action?.invoke()
            }
        }
    }
}

/** 小节标题（「操作步骤」「注意事项」）。 */
@Composable
fun HintSectionTitle(palette: HintPalette, text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = palette.variant,
        modifier = modifier.padding(top = 4.dp),
    )
}

/**
 * 步骤时间线的一步：左侧圆形序号（可带向下连接线），右侧标题 + 正文（可带提示与按钮）。
 * 连接线让三步在视觉上连成一条流程。
 */
@Composable
fun HintStep(
    palette: HintPalette,
    index: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    showConnector: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    val glass = palette.style == HintStyle.GLASS
    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(
            modifier = Modifier.width(28.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .then(
                        if (glass) {
                            Modifier
                                .background(palette.accent.copy(alpha = 0.20f))
                                .drawBehind {
                                    drawCircle(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                palette.glassEdge.copy(alpha = 0.5f),
                                                Color.Transparent,
                                            ),
                                            start = Offset(0f, 0f),
                                            end = Offset(size.width, size.height),
                                        ),
                                        style = Stroke(width = 0.8.dp.toPx()),
                                    )
                                }
                        } else {
                            Modifier.background(palette.accent)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    // 自适应：序号压在「强调色 20% 薄纱叠在卡片底」上，按合成后的实际底色挑可读色
                    color = if (glass) {
                        ensureReadable(
                            palette.accent,
                            Contrast.flatten(palette.accent.copy(alpha = 0.20f), palette.cardSurface),
                        )
                    } else {
                        ensureReadable(palette.onAccent, palette.accent)
                    },
                )
            }
            if (showConnector) {
                Box(
                    modifier = Modifier
                        .width(if (glass) 1.5.dp else 2.dp)
                        .weight(1f)
                        .padding(top = 6.dp)
                        .background(
                            if (glass) palette.accent.copy(alpha = 0.35f) else palette.outline.copy(alpha = 0.6f),
                        ),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (showConnector) 12.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = palette.onCard,
            )
            Text(text = body, style = MaterialTheme.typography.bodyMedium, color = palette.variant)
            if (hint != null) {
                Text(text = hint, style = MaterialTheme.typography.bodySmall, color = palette.error)
            }
            content?.invoke()
        }
    }
}

/** 紧凑提示行（放在「注意事项」卡里）：图标 + 短标题 + 说明。 */
@Composable
fun HintNoteRow(
    palette: HintPalette,
    iconRes: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    errorTone: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val titleColor = when {
        errorTone && palette.style == HintStyle.MD3 -> palette.onErrorContainer
        errorTone -> palette.error
        else -> palette.onCard
    }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (errorTone) palette.error else palette.accent,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = titleColor,
            )
            Text(text = body, style = MaterialTheme.typography.bodySmall, color = palette.variant)
            action?.invoke()
        }
    }
}

/** 深色模式按钮配色 token（禁用/启用对比、描边、文字色都从这里取，避免各处写死）。 */
private object ButtonTokens {
    /** 启用态首选文字色：接近纯白（深色底上对比最高） */
    val TextLight = Color(0xFFFFFFFF)

    /** 启用态次级文字色：浅灰（压在中等亮度的底上更柔和，仍然清晰） */
    val TextSoftLight = Color(0xFFE0E0E0)

    /** 禁用态：M3 标准做法 —— 底 12% 前景色、字 38% 前景色，一眼看出不能点 */
    const val DISABLED_CONTAINER_ALPHA = 0.12f
    const val DISABLED_CONTENT_ALPHA = 0.38f

    /** 次按钮的底与描边（让它和卡片背景明显区分） */
    const val OUTLINED_CONTAINER_ALPHA = 0.08f
    const val OUTLINED_STROKE_ALPHA = 0.30f
}

/**
 * 自适应文字色：同一段文字要压在什么颜色的底上，就按对比度挑一个看得清的颜色。
 *
 * 为什么需要它：主按钮的底是主题强调色、次按钮的字直接压在卡片上，
 * 而强调色会随动态取色 / 色板 / 深浅色变化 —— 写死 onPrimary / accent 总有读不清的组合。
 * 这里按 WCAG 相对亮度算对比度，候选色里挑对比更高的那个（都不够就再拉黑/白）。
 */
internal fun readableTextOn(background: Color, preferred: Color? = null): Color =
    Contrast.readableTextOn(background, preferred)

/** 在给定的底上把颜色调到"至少能看清"的程度（先按实际合成色校验，不够再调亮/调暗）。 */
internal fun ensureReadable(foreground: Color, background: Color, minRatio: Float = 4.5f): Color =
    Contrast.ensureReadable(foreground, background, minRatio)

/**
 * 主操作：MD3 Filled Button / 玻璃实心胶囊（带外发光）。
 *
 * 文字色不写死：按按钮底色算对比度自适应（MD3 下强调色可能偏亮/偏暗，
 * 写死的 onPrimary 会出现"看不清"的组合）。
 */
@Composable
fun HintPrimaryButton(
    palette: HintPalette,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (UiStyle.isMiuix) {
        // Miuix 玻璃主按钮：官方 glassPanel + 主题色玻璃着色材质（模糊 + 主色玻璃层 + 边缘光）
        val isDark = MiuixGlassBridge.isDarkGlassTheme()
        val shaderOk = MiuixGlassBridge.shaderSupported()
        val backdrop = MiuixGlassBridge.LocalBackdrop.current
        val shape = remember { GlassShape(16.dp) }
        // 禁用态换中性薄玻璃（保持强调色材质会看起来仍然可点），整体玻璃透明度也降低
        val mat = if (enabled) {
            MiuixGlassBridge.accentGlassMaterial(palette.accent, alphaScale = 0.95f)
        } else {
            MiuixGlassBridge.softGlassMaterial()
        }
        // 无 shader / 无 backdrop 的实色回退：启用态用实心强调色（Miuix 主按钮观感），
        // 禁用态用低对比中性底；文字按真正生效的那块底校验对比度。
        val fallbackColor = if (enabled) {
            palette.accent
        } else {
            palette.onCard.copy(alpha = 0.10f)
        }
        val buttonBg = if (shaderOk && backdrop != null) {
            Contrast.flatten(palette.accent.copy(alpha = 0.55f), palette.cardSurface)
        } else {
            Contrast.flatten(fallbackColor, palette.cardSurface)
        }
        Box(
            modifier = modifier
                .heightIn(min = 46.dp)
                .glassPanel(
                    backdrop = backdrop,
                    shape = shape,
                    material = mat,
                    alpha = if (enabled) 1f else 0.6f,
                    stroke = if (shaderOk) GlassEdgeStrokes.forTheme(isDark) else null,
                    shadow = GlassShadows.Regular,
                    shading = true,
                    fallback = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(fallbackColor),
                )
                // 点击反馈（MiuixIndication 画的是整块矩形）必须在 clickable 之前裁成 16dp 圆角，
                // 否则按下的方块会盖出圆角外。裁剪放在 glassPanel 之后，不会切掉玻璃投影 / 描边。
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = MiuixIndication(
                        color = palette.accent,
                        pressAlpha = 0.24f,
                        hoverAlpha = 0.08f,
                        focusAlpha = 0.12f,
                    ),
                    enabled = enabled,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 22.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = if (enabled) {
                    readableTextOn(buttonBg, preferred = palette.onAccent)
                } else {
                    ensureReadable(palette.onCard.copy(alpha = 0.62f), buttonBg)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
        }
        return
    }
    if (palette.style == HintStyle.MD3) {
        // MD3：官方 M3 Expressive Button（形状、状态层、禁用态、对比度全部由主题 token 决定）
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
        ) {
            Text(text = text)
        }
        return
    }
    val shape = RoundedCornerShape(24.dp)
    // 按下 / 禁用：颜色 + 投影 + 缩放三个属性必须"同时"起止 →
    // 文档里的 updateTransition 分支（多个属性、需要同时开始）。
    val interaction = rememberPressInteractionSource()
    val pressed by interaction.collectIsPressedAsState()
    val visual = when {
        !enabled -> VISUAL_DISABLED
        pressed -> VISUAL_PRESSED
        else -> VISUAL_IDLE
    }
    val transition = updateTransition(visual, label = "glassPrimaryButton")
    // 颜色单独用 animateColorAsState（Transition 没有 animateColor 扩展），
    // 投影 / 缩放走上面的 updateTransition：三个属性都在同一状态下起止
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = when (visual) {
            VISUAL_DISABLED -> palette.glassFillTop.copy(alpha = 0.06f)
            VISUAL_PRESSED -> palette.accent.copy(alpha = 0.30f)
            else -> palette.accent.copy(alpha = 0.20f)
        },
        label = "container",
    )
    val containerSurface = Contrast.flatten(container, palette.cardSurface)
    // 投影用 animateDp 驱动、在 graphicsLayer 里读（文档：给阴影做动画用 graphicsLayer 更省）
    val elevation by transition.animateDp(label = "elevation") { s ->
        when (s) {
            VISUAL_DISABLED -> 0.dp
            VISUAL_PRESSED -> 3.dp
            else -> 6.dp
        }
    }
    val scale by transition.animateFloat(label = "scale") { s ->
        if (s == VISUAL_PRESSED) 0.97f else 1f
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                shadowElevation = elevation.toPx()
                this.shape = shape
                clip = true
                scaleX = scale
                scaleY = scale
            }
            .background(container)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = if (enabled) {
                            listOf(palette.accent.copy(alpha = 0.55f), Color.Transparent)
                        } else {
                            listOf(palette.glassEdge, Color.Transparent)
                        },
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    style = Stroke(width = 0.8.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = palette.accent),
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            // 强调色玻璃底上的文字按实际合成底色保证对比度，不再依赖实心强调色块。
            color = if (enabled) ensureReadable(palette.accent, containerSurface) else palette.variant.copy(alpha = 0.38f),
            // 玻璃胶囊没有 M3 Button 那套默认内边距，自己补上，
            // 否则 wrap_content 时按钮只有一个字那么大
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        )
    }
}

/** 次操作：MD3 Outlined Button / 玻璃半透明胶囊（同样 48dp 高）。 */
@Composable
fun HintSecondaryButton(
    palette: HintPalette,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (UiStyle.isMiuix) {
        // Miuix 玻璃次按钮：官方玻璃材质（中性薄玻璃）+ 边缘光描边，16dp 圆角
        val isDark = MiuixGlassBridge.isDarkGlassTheme()
        val shaderOk = MiuixGlassBridge.shaderSupported()
        val backdrop = MiuixGlassBridge.LocalBackdrop.current
        val shape = remember { GlassShape(16.dp) }
        val mat = MiuixGlassBridge.softGlassMaterial()
        // 回退底用 Miuix 的 surfaceContainer（白 / #242424），不写死白色半透明
        val fallbackColor = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.surfaceContainer
        val textBg = if (shaderOk && backdrop != null) {
            palette.cardSurface
        } else {
            Contrast.flatten(fallbackColor, palette.cardSurface)
        }
        Box(
            modifier = modifier
                .heightIn(min = 46.dp)
                .glassPanel(
                    backdrop = backdrop,
                    shape = shape,
                    material = mat,
                    alpha = if (enabled) 1f else 0.55f,
                    stroke = if (shaderOk) GlassEdgeStrokes.forTheme(isDark) else null,
                    shadow = GlassShadows.Low,
                    shading = true,
                    fallback = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(fallbackColor),
                )
                .clip(RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = MiuixIndication(
                        color = palette.onCard,
                        pressAlpha = 0.18f,
                        hoverAlpha = 0.08f,
                        focusAlpha = 0.12f,
                    ),
                    enabled = enabled,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 22.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = if (enabled) {
                    ensureReadable(palette.onCard, textBg)
                } else {
                    // 禁用态：文字压暗，同时保留对比度下限（不能直接叠 38% 透明度）
                    ensureReadable(palette.onCard.copy(alpha = 0.6f), textBg)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
        }
        return
    }
    if (palette.style == HintStyle.MD3) {
        // MD3：官方 M3 Expressive OutlinedButton（描边、状态层、禁用态、对比度全部走主题 token）
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
        ) {
            Text(text = text)
        }
        return
    }
    val shape = RoundedCornerShape(24.dp)
    val interaction = rememberPressInteractionSource()
    val pressed by interaction.collectIsPressedAsState()
    // 次按钮也走 updateTransition：底色 + 缩放同时起止
    val transition = updateTransition(
        when {
            !enabled -> VISUAL_DISABLED
            pressed -> VISUAL_PRESSED
            else -> VISUAL_IDLE
        },
        label = "glassSecondaryButton",
    )
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            !enabled -> palette.glassFillTop.copy(alpha = 0.04f)
            pressed -> palette.accent.copy(alpha = 0.14f)
            else -> Color.Transparent
        },
        label = "container",
    )
    val scale by transition.animateFloat(label = "scale") { s ->
        if (s == VISUAL_PRESSED) 0.97f else 1f
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                this.shape = shape
                clip = true
                scaleX = scale
                scaleY = scale
            }
            .background(container)
            .drawBehind {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            if (enabled) palette.outline.copy(alpha = 0.55f)
                            else palette.glassEdge.copy(alpha = 0.5f),
                            Color.Transparent,
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    ),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                    style = Stroke(width = 0.8.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = palette.accent),
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            // 透明玻璃次按钮同样使用调色板的高对比文字色。
            color = if (enabled) {
                palette.onCard
            } else {
                palette.onCard.copy(alpha = ButtonTokens.DISABLED_CONTENT_ALPHA)
            },
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        )
    }
}
