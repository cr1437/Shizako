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
    /** 选中 / 未选中项颜色；默认取 MiuixTheme，调用方可按实际背景明暗传入可读色。 */
    selectedColor: androidx.compose.ui.graphics.Color? = null,
    unselectedColor: androidx.compose.ui.graphics.Color? = null,
    /** 选中指示器填充色（默认由官方按 MiuixTheme 取中性黑白；传入主题色即跟随应用强调色）。 */
    indicatorColor: androidx.compose.ui.graphics.Color? = null,
    indicatorPressedColor: androidx.compose.ui.graphics.Color? = null,
) {
    // 官方组件以 GlassNavigationItem 列表为输入：选中态只影响「选中 / 未选中」两个图标变体。
    // 这里按内容缓存两组 item 并在切换选中时复用对象，避免每次重组 / 选中都把整组
    // GlassNavigationItem 重新创建（官方指示器过渡会因此重置闪动）。
    val itemKeys = items.map { listOf(it.id, it.label, it.icon, it.selectedIcon, it.badgeCount) }
    val normalItems = remember(itemKeys, showLabel) {
        items.map { item ->
            GlassNavigationItem(
                icon = item.icon,
                label = if (showLabel) item.label else null,
                contentDescription = item.label,
                badge = badgeOf(item),
            )
        }
    }
    val selectedItems = remember(itemKeys, showLabel) {
        items.map { item ->
            GlassNavigationItem(
                icon = item.selectedIcon ?: item.icon,
                label = if (showLabel) item.label else null,
                contentDescription = item.label,
                badge = badgeOf(item),
            )
        }
    }
    val navItems = remember(normalItems, selectedItems, selectedIndex) {
        List(normalItems.size) { index ->
            if (index == selectedIndex) selectedItems[index] else normalItems[index]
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
                selectedColor = selectedColor ?: MiuixTheme.colorScheme.primary,
                unselectedColor = unselectedColor ?: MiuixTheme.colorScheme.onSurface,
                indicatorColor = indicatorColor
                    ?: OfficialGlassNavigationBarDefaults.indicatorColor(),
                indicatorPressedColor = indicatorPressedColor
                    ?: OfficialGlassNavigationBarDefaults.indicatorPressedColor(),
            )
        }
    }
}

private fun badgeOf(item: LiquidGlassNavItem): (@Composable () -> Unit)? =
    if (item.badgeCount > 0) {
        { Badge { Text(text = item.badgeCount.toString(), maxLines = 1) } }
    } else {
        null
    }
