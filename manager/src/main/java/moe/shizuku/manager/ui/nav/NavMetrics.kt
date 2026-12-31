package moe.shizuku.manager.ui.nav

/**
 * 底栏风格（纯数据枚举，不依赖 Android 类型，方便 JVM 单测直接验证）。
 *
 * 三种风格各有自己的尺寸 token，但**宿主尺寸**、**手势条避让**、**页面上浮留白**
 * 必须由同一套计算得出，否则很容易出现「底栏盖住最后一张卡」或「底部多出一截空白」。
 */
enum class NavBarStyle {
    MD3,
    LIQUID_GLASS,
    MIUIX,
}

/** 底栏尺寸 token（像素），从资源里读取后传入 [NavMetrics]。 */
data class NavBarDimens(
    val md3Height: Int,
    val liquidHeight: Int,
    val liquidMargin: Int,
    val miuixHeight: Int,
    val miuixMargin: Int,
    val miuixBottomMargin: Int,
    val glassComposeHeight: Int,
)

/** 宿主 `navCapsule` 的最终尺寸。 */
data class NavHostMetrics(
    val height: Int,
    val marginStart: Int,
    val marginEnd: Int,
    val bottomMargin: Int,
    /** ComposeView 高度；null 表示 MATCH_PARENT（非 Liquid Glass）。 */
    val composeHeight: Int?,
)

/**
 * 底栏布局的统一计算：唯一事实来源。
 *
 * 之前 `MainActivity.applyNavBarStyle()`、`MainActivity.setupNavInsets()`、
 * `HintScaffold.navBottomSpace()` 各自手算一遍，改任意一个 dimen 漏改一处就会错位。
 */
object NavMetrics {

    fun hostMetrics(d: NavBarDimens, style: NavBarStyle, bottomInset: Int): NavHostMetrics =
        when (style) {
            NavBarStyle.LIQUID_GLASS -> NavHostMetrics(
                height = d.liquidHeight,
                marginStart = d.liquidMargin,
                marginEnd = d.liquidMargin,
                bottomMargin = d.liquidMargin + bottomInset,
                composeHeight = d.glassComposeHeight,
            )

            NavBarStyle.MIUIX -> NavHostMetrics(
                height = d.miuixHeight,
                marginStart = d.miuixMargin,
                marginEnd = d.miuixMargin,
                bottomMargin = d.miuixBottomMargin + bottomInset,
                composeHeight = null,
            )

            NavBarStyle.MD3 -> NavHostMetrics(
                // MD3 贴底整条：高度里直接含手势条内边距，左右与底边都没有外边距
                height = d.md3Height + bottomInset,
                marginStart = 0,
                marginEnd = 0,
                bottomMargin = 0,
                composeHeight = null,
            )
        }

    /** 页面底部需要给悬浮底栏预留的高度（宿主高度 + 底边距）。 */
    fun bottomSpace(d: NavBarDimens, style: NavBarStyle, bottomInset: Int): Int =
        hostMetrics(d, style, bottomInset).let { it.height + it.bottomMargin }
}
