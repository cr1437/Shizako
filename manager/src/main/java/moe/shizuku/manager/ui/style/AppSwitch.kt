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
        val shape = remember { GlassShape(15.dp, smoothing = 0f) }

        val trackMaterial = if (checked && enabled) {
            MiuixGlassBridge.accentGlassMaterial(accent, alphaScale = 1.05f)
        } else {
            GlassMaterials.puredThinGlass(isDark)
        }
        val fallbackColor = if (checked && enabled) {
            accent.copy(alpha = 0.55f)
        } else {
            Color.White.copy(alpha = if (isDark) 0.16f else 0.5f)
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
                .alpha(if (enabled) 1f else 0.42f)
                .toggleable(
                    value = checked,
                    onValueChange = { v -> onCheckedChange?.invoke(v) },
                    enabled = enabled,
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
                            !enabled -> Color(0xFFD6D6D6)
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
