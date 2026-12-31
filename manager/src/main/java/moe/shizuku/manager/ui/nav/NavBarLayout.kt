package moe.shizuku.manager.ui.nav

import android.content.res.Resources
import moe.shizuku.manager.R
import moe.shizuku.manager.app.ThemeHelper

/**
 * Android 侧适配：从资源与 [ThemeHelper] 的 ui_style 常量构造 [NavMetrics] 的输入。
 *
 * 纯计算部分放在 [NavMetrics]，这里只负责读资源 / 映射字符串，便于 JVM 单测不依赖资源。
 */
object NavBarLayout {

    fun styleOf(uiStyle: String): NavBarStyle = when (uiStyle) {
        ThemeHelper.UI_STYLE_GLASS -> NavBarStyle.LIQUID_GLASS
        ThemeHelper.UI_STYLE_MIUIX -> NavBarStyle.MIUIX
        else -> NavBarStyle.MD3
    }

    fun dimens(resources: Resources): NavBarDimens = NavBarDimens(
        md3Height = resources.getDimensionPixelSize(R.dimen.ksu_nav_height_md3),
        liquidHeight = resources.getDimensionPixelSize(R.dimen.ksu_nav_height_outer),
        liquidMargin = resources.getDimensionPixelSize(R.dimen.ksu_nav_outer_margin),
        miuixHeight = resources.getDimensionPixelSize(R.dimen.ksu_nav_height_miuix),
        miuixMargin = resources.getDimensionPixelSize(R.dimen.ksu_nav_miuix_margin),
        miuixBottomMargin = resources.getDimensionPixelSize(R.dimen.ksu_nav_miuix_bottom_margin),
        glassComposeHeight = resources.getDimensionPixelSize(R.dimen.ksu_nav_compose_height_glass),
    )
}
