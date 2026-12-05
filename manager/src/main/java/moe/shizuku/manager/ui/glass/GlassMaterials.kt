package moe.shizuku.manager.ui.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import moe.shizuku.manager.ShizukuSettings

/**
 * 玻璃风格的运行时可观察配置。
 *
 * 卡片本身使用稳定的半透明面板 + 噪点；实时磨砂只控制顶栏 / 底栏的 BlurView。
 * 已停用且不可选择的 Haze 毛玻璃 / 亚克力 / 云母分支不再保留。
 */
object GlassMaterials {

    const val KEY_LIVE_BLUR = "live_blur_enabled"

    private var version by mutableIntStateOf(0)

    private fun prefs() = ShizukuSettings.getPreferences()

    /**
     * 顶栏 / 底栏的实时磨砂底（BlurView）。
     *
     * 默认关闭：这套实现每帧都要把整个内容层重新录制一遍再做 RenderEffect 模糊。
     */
    fun isLiveBlurEnabled(): Boolean {
        version
        return prefs().getBoolean(KEY_LIVE_BLUR, false)
    }

    fun setLiveBlurEnabled(enabled: Boolean) {
        prefs().edit().putBoolean(KEY_LIVE_BLUR, enabled).apply()
        version++
    }
}
