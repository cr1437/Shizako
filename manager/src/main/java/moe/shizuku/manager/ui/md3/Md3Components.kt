package moe.shizuku.manager.ui.md3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * MD3 风格的单选按钮组：官方 Material 3 Expressive `ButtonGroup` + `ToggleButton`。
 *
 * M3 Expressive 用「按钮组（ButtonGroup）」替代了旧版 `SegmentedButton`；
 * 这里只做一层单选语义封装，样式、形状变形、动效全部由官方组件与
 * `MaterialExpressiveTheme` 的 `MotionScheme.expressive()` 提供。
 */
@Composable
fun Md3SingleChoiceButtonGroup(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return
    ButtonGroup(
        overflowIndicator = { state -> ButtonGroupDefaults.OverflowIndicator(state) },
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        labels.forEachIndexed { index, label ->
            toggleableItem(
                checked = index == selectedIndex,
                label = label,
                onCheckedChange = { checked -> if (checked) onSelected(index) },
                weight = 1f,
            )
        }
    }
}
