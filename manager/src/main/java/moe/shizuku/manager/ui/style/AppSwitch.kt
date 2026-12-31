package moe.shizuku.manager.ui.style

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.shizuku.manager.ui.glass.MiuixGlassBridge
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全应用统一的 Compose 开关入口。
 *
 * - Miuix 风格（[UiStyle.isMiuix]）：使用官方 miuix-glass `glassPanel` 材质绘制的 Miuix 玻璃开关
 *   （玻璃模糊轨道 + 边缘光描边 + 阴影圆点弹簧滑动；开启态轨道带主题色玻璃层，关闭态为中性玻璃）。
 * - MD3 / Liquid Glass：保持原有 Material3 `Switch` 与传入配色，完全不变。
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.SwitchColors = androidx.compose.material3.SwitchDefaults.colors(),
) {
    if (UiStyle.isMiuix) {
        val isDark = MiuixGlassBridge.isDarkGlassTheme()
        val accent = MiuixTheme.colorScheme.primary
        val backdrop = MiuixGlassBridge.LocalBackdrop.current
        val shaderOk = MiuixGlassBridge.shaderSupported()
        // Miuix rc08 把 smoothing 换成 extension（1 = 圆弧，1.1 = 默认超椭圆）；
        // 开关轨道要高 30dp 的半圆胶囊，所以显式取圆弧而不是默认超椭圆
        val shape = remember { GlassShape(15.dp, extension = 1f) }
        // 只读开关（onCheckedChange == null）与 disabled 一样按不可交互处理：
        // 不该给 TalkBack 一个点了没反应的 Switch，也不该画按下的反馈。
        val interactive = enabled && onCheckedChange != null
        // 滑块颜色固定为浅色（与 Miuix 官方风格一致），不随轨道明暗翻成黑色；
        // 轨道色按与白滑块的对比度下限微调，避免浅色主题主色上白滑块发虚。
        val thumbColor = if (interactive) Color(0xFFFAFAFA) else Color(0xFFD6D6D6)
        val thumbBorder = if (isDark) {
            Color.White.copy(alpha = 0.22f)
        } else {
            Color.Black.copy(alpha = 0.18f)
        }
        val activeAccent = moe.shizuku.manager.ui.theme.Contrast.ensureBackgroundContrast(
            thumbColor,
            accent,
            moe.shizuku.manager.ui.theme.Contrast.MIN_RATIO_LARGE,
        )

        val trackMaterial = if (checked && interactive) {
            MiuixGlassBridge.accentGlassMaterial(activeAccent, alphaScale = 1.6f)
        } else {
            MiuixGlassBridge.neutralTrackMaterial()
        }
        // 回退底（API<33 / 无 backdrop）：开启态用实心主色（不是 55% 淡薄纱），
        // 关闭态用足够深的中性灰，保证白滑块在浅色主题下也能看清
        val fallbackColor = when {
            checked && interactive -> activeAccent
            isDark -> Color.White.copy(alpha = 0.24f)
            else -> Color.Black.copy(alpha = 0.34f)
        }
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 23.dp else 4.dp,
            animationSpec = spring(dampingRatio = 0.75f, stiffness = 620f),
            label = "miuixGlassThumb",
        )

        Box(
            modifier = modifier
                .wrapContentSize(Alignment.Center)
                .size(50.dp, 30.dp)
                // 与 MD3/Glass 分支的 disabled 语义对齐：整体明显变淡，一眼能看出不可交互
                .alpha(if (interactive) 1f else 0.42f)
                .toggleable(
                    value = checked,
                    onValueChange = { v -> onCheckedChange?.invoke(v) },
                    enabled = interactive,
                    role = Role.Switch,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .glassPanel(
                        backdrop = backdrop,
                        shape = shape,
                        material = trackMaterial,
                        stroke = if (shaderOk) GlassEdgeStrokes.forTheme(isDark) else null,
                        shadow = GlassShadows.Low,
                        shading = true,
                        fallback = Modifier
                            .clip(CircleShape)
                            .background(fallbackColor),
                    ),
            )
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .shadow(elevation = 3.dp, shape = CircleShape, clip = false)
                    .background(thumbColor, CircleShape)
                    .border(BorderStroke(0.8.dp, thumbBorder), CircleShape),
            )
        }
    } else {
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
        )
    }
}
