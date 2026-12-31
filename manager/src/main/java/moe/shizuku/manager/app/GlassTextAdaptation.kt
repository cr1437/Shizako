package moe.shizuku.manager.app

/**
 * 玻璃材质下「自定义背景图明暗与主题深浅相反」时叠加哪一层文字自适应 Overlay。
 *
 * 纯逻辑，方便单测；[AppActivity] 负责把结果应用到主题，[GlassWindow] 负责让弹窗底色一起翻转。
 */
object GlassTextAdaptation {

    const val MODE_NONE = 0
    /** 浅色主题 + 深色背景图：亮字 + 淡白卡片罩 */
    const val MODE_ON_DARK_BACKGROUND = 1
    /** 深色主题 + 浅色背景图：暗字 + 淡黑卡片罩 */
    const val MODE_ON_LIGHT_BACKGROUND = 2

    fun mode(
        glassPipeline: Boolean,
        hasCustomBackground: Boolean,
        backgroundDark: Boolean,
        nightMode: Boolean,
    ): Int {
        if (!glassPipeline || !hasCustomBackground) return MODE_NONE
        return when {
            backgroundDark && !nightMode -> MODE_ON_DARK_BACKGROUND
            !backgroundDark && nightMode -> MODE_ON_LIGHT_BACKGROUND
            else -> MODE_NONE
        }
    }
}
