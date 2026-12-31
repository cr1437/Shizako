package moe.shizuku.manager.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

/**
 * 文字可读性（WCAG 对比度）工具：纯计算、不依赖 Android，可在 JVM 单测里直接验证。
 *
 * 所有「文字/图标压在某个底色上」的组合都应该至少达到：
 * - 正文 4.5:1（[MIN_RATIO_BODY]）
 * - 大字号 / 图标 / 边框 3:1（[MIN_RATIO_LARGE]）
 *
 * 约定：[ratio] / [ensureReadable] 的背景必须是**不透明**颜色；半透明底先调用
 * [compositeOver] 叠到底层不透明色上再传入，否则算出来的对比度没有意义。
 */
object Contrast {

    const val MIN_RATIO_BODY = 4.5f
    const val MIN_RATIO_LARGE = 3.0f

    /** sRGB 通道线性化后的相对亮度 0..1。 */
    fun relativeLuminance(color: Color): Float {
        fun channel(c: Float): Float =
            if (c <= 0.03928f) c / 12.92f
            else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()

        return 0.2126f * channel(color.red) +
            0.7152f * channel(color.green) +
            0.0722f * channel(color.blue)
    }

    /** WCAG 对比度（1..21）。两个参数都应为不透明颜色。 */
    fun ratio(a: Color, b: Color): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /**
     * 标准 source-over 合成：把可能带透明度的 [foreground] 叠到 [background] 上。
     * [background] 通常是不透明色；若它也半透明则按 source-over 正确合成 alpha。
     */
    fun compositeOver(foreground: Color, background: Color): Color {
        val fa = foreground.alpha.coerceIn(0f, 1f)
        if (fa >= 0.999f) return foreground
        if (fa <= 0.001f) return background
        val ba = background.alpha.coerceIn(0f, 1f)
        val outA = fa + ba * (1f - fa)
        if (outA <= 0.001f) return Color.Transparent
        val r = (foreground.red * fa + background.red * ba * (1f - fa)) / outA
        val g = (foreground.green * fa + background.green * ba * (1f - fa)) / outA
        val b = (foreground.blue * fa + background.blue * ba * (1f - fa)) / outA
        return Color(r, g, b, outA)
    }

    /** 把半透明前景压到不透明底上后返回实际显示颜色。 */
    fun flatten(foreground: Color, background: Color): Color =
        if (foreground.alpha >= 0.999f) foreground
        else compositeOver(foreground, background).copy(alpha = 1f)

    /**
     * 在 [background] 上选一个最清楚的文字色：
     * 优先保留 [preferred]（如果它本身就够清楚），否则在白/黑及 preferred 中选对比度最高的。
     */
    fun readableTextOn(background: Color, preferred: Color? = null): Color {
        val bg = background.copy(alpha = 1f)
        val pref = preferred?.let { flatten(it, bg) }
        if (pref != null && ratio(pref, bg) >= MIN_RATIO_BODY) return pref
        val candidates = buildList {
            if (pref != null) add(pref)
            add(Color.White)
            add(Color.Black)
        }
        return candidates.maxByOrNull { ratio(bg, it) } ?: Color.White
    }

    /**
     * 保证 [foreground] 压在 [background] 上至少达到 [minRatio]：
     * - 已经够清楚：原样返回（半透明前景会先压成不透明实际颜色，避免二次叠底变淡）；
     * - 不够：保持色相向白 / 黑逐步混合，取第一个达标且改动最小的颜色；
     * - 都不行：退回黑白里对比度最高的那个。
     */
    fun ensureReadable(
        foreground: Color,
        background: Color,
        minRatio: Float = MIN_RATIO_BODY,
    ): Color {
        val bg = background.copy(alpha = 1f)
        val fg = flatten(foreground, bg)
        if (ratio(fg, bg) >= minRatio) return fg

        var best: Color = readableTextOn(bg)
        var bestRatio = ratio(best, bg)
        for (step in 1..20) {
            val t = step / 20f
            for (target in arrayOf(Color.White, Color.Black)) {
                val candidate = lerp(fg, target, t)
                val r = ratio(candidate, bg)
                if (r >= minRatio) return candidate
                if (r > bestRatio) {
                    best = candidate
                    bestRatio = r
                }
            }
        }
        return if (bestRatio >= minRatio) best else readableTextOn(bg)
    }

    /** 把 [foreground] 叠到 [underlay] 上后的底色，再计算 [foreground] 在其上的可读色。 */
    fun ensureReadableOnBlend(
        foreground: Color,
        underlay: Color,
        overlay: Color,
        minRatio: Float = MIN_RATIO_BODY,
    ): Color = ensureReadable(foreground, compositeOver(overlay, underlay), minRatio)

    /**
     * 保持 [foreground] 不变，把 [background] 向与前景相反的方向混合，直到两者对比度达到 [minRatio]。
     *
     * 用于「前景色必须固定」的场景（例如 Miuix 开关统一用白色滑块）：
     * 此时不能靠把滑块改成黑色来提对比，而要微调轨道底色。
     */
    fun ensureBackgroundContrast(
        foreground: Color,
        background: Color,
        minRatio: Float = MIN_RATIO_LARGE,
    ): Color {
        val fg = foreground.copy(alpha = 1f)
        val bg = background.copy(alpha = 1f)
        if (ratio(fg, bg) >= minRatio) return bg
        // 浅前景（如白色滑块）把底往黑调，深前景把底往白调；
        // 不能用「前景亮度 > 背景亮度」判断，否则纯白底上白滑块会被判成往白调而原地不动。
        val target = if (relativeLuminance(fg) >= 0.5f) Color.Black else Color.White
        var best = bg
        var bestRatio = ratio(fg, bg)
        for (step in 1..20) {
            val candidate = lerp(bg, target, step / 20f)
            val r = ratio(fg, candidate)
            if (r >= minRatio) return candidate
            if (r > bestRatio) {
                best = candidate
                bestRatio = r
            }
        }
        return best
    }
}
