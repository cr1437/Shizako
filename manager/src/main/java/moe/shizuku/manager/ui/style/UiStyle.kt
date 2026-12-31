package moe.shizuku.manager.ui.style

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import moe.shizuku.manager.app.ThemeHelper

/**
 * 界面风格的**运行时可观察状态**（MD3 / 玻璃材质 / Miuix）。
 *
 * Miuix 现在也走玻璃材质管线：`isGlass` 对 Liquid Glass 与 Miuix 都为 true，
 * Compose 侧因此复用同一套透明卡片 / Haze 底栏 / 玻璃按钮，`isMiuix` 只用于
 * 区分 Miuix 的 16dp 圆角与中性配色等额外身份。
 *
 * 以前风格切换靠 `Activity.recreate()`：整屏重建 → 硬闪、列表跳回顶部、
 * 转场无从谈起。现在改成运行时可观察状态：
 * - 底栏（玻璃胶囊 ↔ MD3 标准栏）交叉淡入切换，宿主尺寸/边距用动画过渡；
 * - 提示页的配色跟着状态重算，内容整体交叉淡入；
 * - 只有依赖主题 Overlay 的部分（对话框容器透明）需要下次重建才完全生效，
 *   但窗口模糊（GlassWindow）是运行时判断，切换后立刻就有效。
 */
object UiStyle {

    /** 当前风格值（"md3" / "glass" / "miuix"），Compose 侧直接读这个状态。 */
    var current: String by mutableStateOf(ThemeHelper.getUiStyle())
        private set

    /**
     * 是否走玻璃材质管线（Liquid Glass 与 Miuix 都为 true）。
     * 需要区分「仅 Liquid Glass」时请用 [isLiquidGlass]，不要拿这个属性硬比。
     */
    val isGlassPipeline: Boolean
        get() = current == ThemeHelper.UI_STYLE_GLASS || current == ThemeHelper.UI_STYLE_MIUIX

    /** 仅 Liquid Glass（悬浮胶囊底栏 + BlurView 实时磨砂）。 */
    val isLiquidGlass: Boolean
        get() = current == ThemeHelper.UI_STYLE_GLASS

    val isMiuix: Boolean get() = current == ThemeHelper.UI_STYLE_MIUIX

    /** 标准 Material 3（Material 3 Expressive）风格。 */
    val isMd3: Boolean get() = current == ThemeHelper.UI_STYLE_MD3

    /** 设置里改了风格：更新状态（不重建 Activity）。 */
    fun apply(value: String) {
        current = value
    }

    /** 从偏好设置重新读取（例如首次进入、或外部改了 prefs）。 */
    fun refresh() {
        current = ThemeHelper.getUiStyle()
    }
}
