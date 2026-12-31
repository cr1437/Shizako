package moe.shizuku.manager.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import com.google.android.material.R as MaterialR
import moe.shizuku.manager.ui.style.UiStyle
import rikka.core.util.ResourceUtils
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

/**
 * 全应用唯一的 M3 配色提供方。
 *
 * 为什么必须有它：Compose Material3 的组件（`OutlinedTextField`、`Dialog`……）在没有
 * `MaterialTheme` 提供方时会**静默退回默认浅色方案**（`lightColorScheme()`），和系统 /
 * 应用正在用的深浅色完全无关。项目里绝大多数文字没事，是因为作者到处显式传了
 * `palette.onCard` 之类的颜色；但没传 `colors` 的组件（例如控制台输入框）就会拿默认
 * 浅色方案的 `onSurface`（近黑 `#1C1B1F`）去压深色玻璃卡片 → 黑字黑底。
 *
 * 取色**只从 Android XML 主题**（`context.theme`）解析 —— 深浅色 / 动态取色 / 主题色 /
 * 黑夜间模式全都已经落在 XML 主题里了（`Theme.Material3.Light|Dark.Rikka` + 各色
 * `ThemeOverlay`，由 materialthemebuilder 生成），从这同一处取色，Compose 侧才会和
 * View 侧界面完全一致；自己另编一套颜色迟早两边对不上。
 *
 * MD3 风格使用 Material 3 1.5 的官方 `MaterialExpressiveTheme`（M3 Expressive 稳定版：
 * 官方的形状系统、Expressive 动效方案与强调字体排印）；颜色仍由 [resolveShizakoColorScheme]
 * 从 XML 主题解析，不改用户主题色 / 动态取色。玻璃与 Miuix 风格保持 `MaterialTheme`，
 * `ui_style=miuix` 时再包一层 MiuixTheme（它自己的组件读 Miuix 的颜色与文字 token）。
 */
@Composable
fun ShizakoTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val night = isNightMode(context)
    // 风格也是配色解析的输入：运行期切风格（如引导页）时不能沿用旧的 scheme
    val uiStyle = UiStyle.current
    val miuix = UiStyle.isMiuix
    val md3 = UiStyle.isMd3

    // 解析要刷二十来个 TypedArray，只在 context / 深浅色 / 风格变了时重算一次
    val colorScheme = remember(context, night, uiStyle) { resolveShizakoColorScheme(context, night) }

    if (md3) {
        // 官方 Material 3 Expressive 主题：默认启用 Expressive shapes / MotionScheme.expressive()
        // 与最新排版，组件全部读取官方 token，不再手写"仿 MD3"参数。
        MaterialExpressiveTheme(colorScheme = colorScheme) {
            content()
        }
        return
    }

    MaterialTheme(colorScheme = colorScheme) {
        if (miuix) {
            // Miuix 组件（Card / Button / 文字样式）读自己的 CompositionLocal；
            // 颜色仍从刚解析的 XML 主题映射过来，保证和 View 侧卡片 / 页面一致。
            val miuixColors = remember(colorScheme, night) {
                resolveMiuixColors(colorScheme, night)
            }
            MiuixTheme(colors = miuixColors, content = content)
        } else {
            content()
        }
    }
}

/** ComposeView 的统一入口：先套主题再 setContent —— 全应用只需在这里保证一次。 */
fun ComposeView.setShizakoContent(content: @Composable () -> Unit) =
    setContent { ShizakoTheme(content) }

/** 深色判定：和 `ThemeHelper` / `ResourceUtils.isNightMode` 同一套位运算。 */
private fun isNightMode(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

/**
 * 把 XML 主题里的颜色读出来覆盖到基底 [ColorScheme] 上。
 *
 * 基底按 `night` 选 `darkColorScheme()` / `lightColorScheme()`：这样即使某个属性在当前
 * ROM 的主题里取不到，退回的也是**方向正确**的颜色（深色下退回浅色方案的 surface，
 * 那才是真的又出一次黑字黑底），而不是方向相反的一套。
 *
 * 每项都走 [resolve] 兜底：`Theme.obtainStyledAttributes` 在一个属性都匹配不到时会抛
 * `Resources.NotFoundException`，个别 ROM / 定制主题缺某个 `colorSurfaceContainer*` 时
 * 不能让整个 Compose 界面崩掉 —— 取不到就保留基底同名字段。
 */
private fun resolveShizakoColorScheme(context: Context, night: Boolean): ColorScheme {
    val theme = context.theme

    fun resolve(attr: Int): Color? =
        runCatching { ResourceUtils.resolveColor(theme, attr) }.getOrNull()?.let { Color(it) }

    val base = if (night) darkColorScheme() else lightColorScheme()

    return base.copy(
        // 强调色 / 主色
        primary = resolve(androidx.appcompat.R.attr.colorPrimary) ?: base.primary,
        onPrimary = resolve(MaterialR.attr.colorOnPrimary) ?: base.onPrimary,
        primaryContainer = resolve(MaterialR.attr.colorPrimaryContainer) ?: base.primaryContainer,
        onPrimaryContainer = resolve(MaterialR.attr.colorOnPrimaryContainer) ?: base.onPrimaryContainer,
        // 次色 / 容器（标签胶囊等用到的就是这一对）
        secondary = resolve(MaterialR.attr.colorSecondary) ?: base.secondary,
        onSecondary = resolve(MaterialR.attr.colorOnSecondary) ?: base.onSecondary,
        secondaryContainer = resolve(MaterialR.attr.colorSecondaryContainer) ?: base.secondaryContainer,
        onSecondaryContainer = resolve(MaterialR.attr.colorOnSecondaryContainer) ?: base.onSecondaryContainer,
        // 表面 / 前景
        surface = resolve(MaterialR.attr.colorSurface) ?: base.surface,
        onSurface = resolve(MaterialR.attr.colorOnSurface) ?: base.onSurface,
        surfaceVariant = resolve(MaterialR.attr.colorSurfaceVariant) ?: base.surfaceVariant,
        onSurfaceVariant = resolve(MaterialR.attr.colorOnSurfaceVariant) ?: base.onSurfaceVariant,
        // 表面层级：卡片 / 对话框底（surfaceContainerHigh 是 M3 对话框的默认底色）
        surfaceContainerLowest = resolve(MaterialR.attr.colorSurfaceContainerLowest) ?: base.surfaceContainerLowest,
        surfaceContainerLow = resolve(MaterialR.attr.colorSurfaceContainerLow) ?: base.surfaceContainerLow,
        surfaceContainer = resolve(MaterialR.attr.colorSurfaceContainer) ?: base.surfaceContainer,
        surfaceContainerHigh = resolve(MaterialR.attr.colorSurfaceContainerHigh) ?: base.surfaceContainerHigh,
        surfaceContainerHighest = resolve(MaterialR.attr.colorSurfaceContainerHighest) ?: base.surfaceContainerHighest,
        // 描边
        outline = resolve(MaterialR.attr.colorOutline) ?: base.outline,
        outlineVariant = resolve(MaterialR.attr.colorOutlineVariant) ?: base.outlineVariant,
        // 错误态
        error = resolve(androidx.appcompat.R.attr.colorError) ?: base.error,
        onError = resolve(MaterialR.attr.colorOnError) ?: base.onError,
        errorContainer = resolve(MaterialR.attr.colorErrorContainer) ?: base.errorContainer,
        onErrorContainer = resolve(MaterialR.attr.colorOnErrorContainer) ?: base.onErrorContainer,
    )
}

/**
 * 把已经解析好的 M3 配色映射成 Miuix 的 [MiuixColors]。
 *
 * 主色 / 错误色 / 各层表面全部来自 XML 主题，因此用户选择的主题色、Android 12+
 * 动态取色、浅深色与纯黑夜间都会自动一致；不在这里另写一套颜色常量。
 * 只有 Miuix 自己语义里额外的 disabled / slider 色按当前主色派生。
 */
private fun resolveMiuixColors(scheme: ColorScheme, night: Boolean): MiuixColors {
    val base = if (night) miuixDarkColorScheme() else miuixLightColorScheme()
    val disabledContent = scheme.onSurface.copy(alpha = 0.38f)

    return base.copy(
        primary = scheme.primary,
        onPrimary = scheme.onPrimary,
        primaryVariant = scheme.primary,
        onPrimaryVariant = scheme.onPrimaryContainer,
        error = scheme.error,
        onError = scheme.onError,
        errorContainer = scheme.errorContainer,
        onErrorContainer = scheme.onErrorContainer,
        disabledPrimary = scheme.primary.copy(alpha = 0.38f),
        disabledOnPrimary = scheme.onPrimary.copy(alpha = 0.85f),
        disabledPrimaryButton = scheme.primary.copy(alpha = 0.30f),
        disabledOnPrimaryButton = scheme.onPrimary.copy(alpha = 0.85f),
        disabledPrimarySlider = scheme.primary.copy(alpha = 0.30f),
        primaryContainer = scheme.primaryContainer,
        onPrimaryContainer = scheme.onPrimaryContainer,
        secondary = scheme.secondaryContainer,
        onSecondary = scheme.onSecondaryContainer,
        secondaryVariant = scheme.surfaceContainerHighest,
        onSecondaryVariant = scheme.onSurface,
        disabledSecondary = scheme.surfaceContainerHigh.copy(alpha = 0.38f),
        disabledOnSecondary = disabledContent,
        disabledSecondaryVariant = scheme.surfaceContainerHigh.copy(alpha = 0.38f),
        disabledOnSecondaryVariant = disabledContent,
        secondaryContainer = scheme.secondaryContainer,
        onSecondaryContainer = scheme.onSecondaryContainer,
        secondaryContainerVariant = scheme.secondaryContainer,
        onSecondaryContainerVariant = scheme.onSecondaryContainer,
        tertiaryContainer = scheme.tertiaryContainer,
        onTertiaryContainer = scheme.onTertiaryContainer,
        tertiaryContainerVariant = scheme.tertiaryContainer,
        background = scheme.surface,
        onBackground = scheme.onSurface,
        onBackgroundVariant = scheme.onSurfaceVariant,
        surface = scheme.surface,
        onSurface = scheme.onSurface,
        surfaceVariant = scheme.surfaceVariant,
        onSurfaceSecondary = scheme.onSurface.copy(alpha = 0.82f),
        onSurfaceVariantSummary = scheme.onSurfaceVariant,
        onSurfaceVariantActions = scheme.onSurfaceVariant.copy(alpha = 0.66f),
        disabledOnSurface = disabledContent,
        surfaceContainer = scheme.surfaceContainer,
        onSurfaceContainer = scheme.onSurface,
        onSurfaceContainerVariant = scheme.onSurfaceVariant,
        surfaceContainerHigh = scheme.surfaceContainerHigh,
        onSurfaceContainerHigh = scheme.onSurface,
        surfaceContainerHighest = scheme.surfaceContainerHighest,
        onSurfaceContainerHighest = scheme.onSurface,
        outline = scheme.outline,
        dividerLine = scheme.outlineVariant,
        windowDimming = Color.Black.copy(alpha = if (night) 0.6f else 0.3f),
        sliderKeyPoint = scheme.primary.copy(alpha = 0.30f),
        sliderKeyPointForeground = scheme.primary,
        // Miuix 默认方案里浅色是 6% 黑、深色是 15% 白；沿用它但跟随当前 onSurface
        sliderBackground = scheme.onSurface.copy(alpha = if (night) 0.15f else 0.06f),
    )
}
