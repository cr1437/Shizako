package moe.shizuku.manager.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar as OfficialGlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults as OfficialGlassNavigationBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import moe.shizuku.manager.ui.liquidglass.LiquidGlassNavItem

/**
 * Miuix 官方玻璃底栏：直接使用 miuix-glass 的 `GlassNavigationBar`。
 *
 * 悬浮玻璃胶囊 + 玻璃材质（背景模糊 + 色彩层 + 边缘光描边 + 悬浮阴影）+ 液态玻璃滑动指示器；
 * 配色跟随 MiuixTheme（主色选中、中性未选中、浅深自动玻璃材质）。
 *
 * @param backdrop 背景采样源（仅 API 33+ 传入非空 ViewTreeBackdrop，低版本传 null 自动回退为纯色填充）
 * @param bottomInset 手势条高度，胶囊抬升到手势条上方
 * @param showLabel 是否在图标下方显示文字标签；false 时传 null 给官方组件走纯图标布局，
 *                  contentDescription 始终保留原标签用于无障碍朗读
 */
@Composable
fun MiuixNavBar(
    items: List<LiquidGlassNavItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    showLabel: Boolean = true,
) {
    val navItems = remember(items, selectedIndex, showLabel) {
        items.mapIndexed { index, item ->
            val selected = index == selectedIndex
            GlassNavigationItem(
                icon = if (selected) (item.selectedIcon ?: item.icon) else item.icon,
                label = if (showLabel) item.label else null,
                contentDescription = item.label,
                badge = if (item.badgeCount > 0) {
                    { Badge { Text(text = item.badgeCount.toString(), maxLines = 1) } }
                } else {
                    null
                },
            )
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomInset),
            contentAlignment = Alignment.Center,
        ) {
            OfficialGlassNavigationBar(
                items = navItems,
                selectedIndex = selectedIndex,
                onSelect = { index -> if (index != selectedIndex) onSelected(index) },
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth(),
                defaultWindowInsetsPadding = false,
                stroke = OfficialGlassNavigationBarDefaults.stroke(),
                material = OfficialGlassNavigationBarDefaults.material(),
                selectedColor = MiuixTheme.colorScheme.primary,
                unselectedColor = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}
