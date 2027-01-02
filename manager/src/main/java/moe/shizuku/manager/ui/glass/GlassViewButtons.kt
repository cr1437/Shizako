package moe.shizuku.manager.ui.glass

import android.content.Context
import android.content.res.ColorStateList
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.ui.hint.resolveHintPalette
import moe.shizuku.manager.ui.theme.Contrast

/**
 * View 侧（XML 布局）按钮 / 提示条的玻璃风格着色，与 Compose 的 HintPrimaryButton
 * 保持同一套视觉语言：
 * - 主操作按钮：淡强调色玻璃底（accent 20%）+ 强调色描边（accent 55%）+ 胶囊圆角；
 * - 离线提示条：淡强调色玻璃底 + 细描边，替代大块平铺灰底。
 *
 * 只在 Liquid Glass 下生效；MD3 / Miuix 保留各自的 XML 样式，不在这里覆盖。
 */
object GlassViewButtons {

    private const val PRIMARY_FILL_ALPHA = 0.20f
    private const val PRIMARY_STROKE_ALPHA = 0.55f
    private const val BANNER_FILL_ALPHA = 0.10f
    private const val BANNER_STROKE_ALPHA = 0.28f

    /** 把 [button] 渲染成强调色玻璃胶囊主按钮（与 Compose HintPrimaryButton 对齐）。 */
    @JvmStatic
    fun stylePrimary(context: Context, button: MaterialButton) {
        if (!ThemeHelper.isLiquidGlass()) return
        val palette = resolveHintPalette(context)
        val fill = palette.accent.copy(alpha = PRIMARY_FILL_ALPHA)
        val surface = Contrast.flatten(fill, palette.cardSurface)
        val text = Contrast.ensureReadable(palette.accent, surface)
        val density = context.resources.displayMetrics.density

        button.backgroundTintList = ColorStateList.valueOf(fill.toArgb())
        button.strokeColor = ColorStateList.valueOf(
            palette.accent.copy(alpha = PRIMARY_STROKE_ALPHA).toArgb()
        )
        button.strokeWidth = (0.8f * density).toInt().coerceAtLeast(1)
        button.cornerRadius = (20f * density).toInt()
        button.setTextColor(text.toArgb())
        button.iconTint = ColorStateList.valueOf(text.toArgb())
    }

    /** 离线提示条：淡强调色玻璃 + 细描边，文字按卡片底色取可读色。 */
    @JvmStatic
    fun styleBanner(card: MaterialCardView, text: TextView, context: Context) {
        if (!ThemeHelper.isLiquidGlass()) return
        val palette = resolveHintPalette(context)
        val density = context.resources.displayMetrics.density

        card.setCardBackgroundColor(palette.accent.copy(alpha = BANNER_FILL_ALPHA).toArgb())
        card.strokeColor = palette.accent.copy(alpha = BANNER_STROKE_ALPHA).toArgb()
        card.strokeWidth = (0.8f * density).toInt().coerceAtLeast(1)
        card.radius = 16f * density
        card.cardElevation = 0f
        text.setTextColor(palette.onCard.toArgb())
    }
}
