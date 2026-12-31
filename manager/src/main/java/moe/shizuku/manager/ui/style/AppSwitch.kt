package moe.shizuku.manager.ui.style

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import top.yukonga.miuix.kmp.material.GlassMaterials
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

        val trackMaterial = if (checked && interactive) {
            MiuixGlassBridge.accentGlassMaterial(accent, alphaScale = 1.05f)
        } else {
            GlassMaterials.puredThinGlass(isDark)
        }
        // 回退底（API<33 / 无 backdrop）：开启态用实心主色（不是 55% 淡薄纱），
        // 关闭态用中性灰（白色 50% 在浅色页几乎看不见轨道）
        val fallbackColor = when {
            checked && interactive -> accent
            isDark -> Color.White.copy(alpha = 0.20f)
            else -> Color.Black.copy(alpha = 0.16f)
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
                    .clip(CircleShape)
                    .background(
                        when {
                            !interactive -> Color(0xFFD6D6D6)
                            // 开启态圆点压在强调色轨道上：按轨道明暗挑深/浅圆点，避免浅色轨道上白圆点看不见
                            checked -> moe.shizuku.manager.ui.theme.Contrast.readableTextOn(
                                accent,
                                preferred = Color(0xFFFAFAFA),
                            )
                            else -> Color(0xFFFAFAFA)
                        },
                    ),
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
