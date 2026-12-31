package moe.shizuku.manager.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.shizuku.manager.ui.liquidglass.LiquidGlassNavItem

/** MD3 底栏配色（全部从 Android 主题解析，已保证与底色的对比度）。 */
@Immutable
data class Md3NavColors(
    val container: Color = Color(0xFF1E1E22),
    val indicator: Color = Color(0xFF4A4458),
    val selectedIcon: Color = Color(0xFFE8DEF8),
    val selectedText: Color = Color(0xFFE8DEF8),
    val unselectedIcon: Color = Color(0xFFCAC4D0),
    val unselectedText: Color = Color(0xFFCAC4D0),
    val badgeContainer: Color = Color(0xFFFF9CA8),
    val badgeText: Color = Color.White,
)

/**
 * MD3 底栏：使用 Material 3 Expressive 官方的 `ShortNavigationBar` + `ShortNavigationBarItem`。
 *
 * 容器、指示器形状、选中动画、标签位置与无障碍语义全部由官方组件按当前
 * `MaterialExpressiveTheme` 的 shapes / motionScheme 渲染；这里只传入本应用的
 * 主题色与徽标。官方默认高度为 64dp（`NavigationBarTokens.ContainerHeight`）。
 */
@Composable
fun Md3NavBar(
    items: List<LiquidGlassNavItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    colors: Md3NavColors,
    modifier: Modifier = Modifier,
    barHeight: Dp = 64.dp,
    bottomInset: Dp = 0.dp,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight + bottomInset),
    ) {
        ShortNavigationBar(
            // 不能传 fillMaxSize / fillMaxWidth：Material 3 1.5.0 的 EqualWeight 测量在
            // 「minWidth 紧约束」下会用 constraints.constrain(Constraints.fixed(itemWidth))，
            // 把每个 item 都撑成整条宽度，最后只有第一个可见（上游已知问题）。
            // 只固定高度、不固定宽度，让内部 Layout 收到 minWidth=0，再按 maxWidth 均分四项。
            modifier = Modifier.height(barHeight + bottomInset),
            containerColor = colors.container,
            contentColor = colors.unselectedText,
            windowInsets = WindowInsets(bottom = bottomInset),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                ShortNavigationBarItem(
                    selected = selected,
                    onClick = { if (!selected) onSelected(index) },
                    icon = {
                        val icon: @Composable () -> Unit = {
                            Icon(
                                imageVector = if (selected) item.selectedIcon ?: item.icon else item.icon,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        if (item.badgeCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = colors.badgeContainer,
                                        contentColor = colors.badgeText,
                                    ) {
                                        Text(
                                            text = item.badgeCount.toString(),
                                            maxLines = 1,
                                        )
                                    }
                                },
                            ) { icon() }
                        } else {
                            icon()
                        }
                    },
                    label = {
                        Text(
                            text = item.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = ShortNavigationBarItemDefaults.colors(
                        selectedIconColor = colors.selectedIcon,
                        selectedTextColorTopIconPosition = colors.selectedText,
                        selectedTextColorStartIconPosition = colors.selectedText,
                        selectedIndicatorColor = colors.indicator,
                        unselectedIconColor = colors.unselectedIcon,
                        unselectedTextColor = colors.unselectedText,
                    ),
                )
            }
        }
    }
}
