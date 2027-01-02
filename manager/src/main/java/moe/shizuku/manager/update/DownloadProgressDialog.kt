package moe.shizuku.manager.update

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import android.widget.TextView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.shizuku.manager.R
import moe.shizuku.manager.ui.glass.GlassWindow
import moe.shizuku.manager.ui.theme.setShizakoContent
import java.util.Locale

/**
 * In-app download progress dialog.
 *
 * ProgressDialog is deprecated since API 26; the recommended replacement is a
 * regular AlertDialog with a determinate horizontal ProgressBar. See
 * https://developer.android.com/reference/android/app/ProgressDialog
 *
 * All [update] / [setState] calls must be made from the main thread.
 */
class DownloadProgressDialog private constructor(
    private val context: Context,
    private val dialog: Dialog
) {

    private val versionText: TextView = dialog.findViewById(R.id.download_version)!!
    private val progressView: ComposeView = dialog.findViewById(R.id.download_progress_bar)!!
    private val detailText: TextView = dialog.findViewById(R.id.download_detail)!!
    private val speedText: TextView = dialog.findViewById(R.id.download_speed)!!

    /** 0..1 的确定进度；连接/重试阶段用 [indeterminate] 的波浪扫过动画。 */
    private var progress by mutableFloatStateOf(0f)
    private var indeterminate by mutableStateOf(true)

    var isShowing: Boolean = dialog.isShowing
        private set

    init {
        // AlertDialog 的 window 没有 Activity 的 ViewTree owner。Compose 的 WindowRecomposer
        // 会从对话框根视图（decorView / AlertDialogLayout）向上找 ViewTreeLifecycleOwner，
        // 只挂在 ComposeView 上不够，首帧就会抛 IllegalStateException 闪退。
        // 因此宿主 Activity 的三个 owner 必须同时挂到 decorView（对话框根）与 ComposeView。
        context.findComponentActivity()?.let { owner ->
            dialog.window?.decorView?.let { root ->
                root.setViewTreeLifecycleOwner(owner)
                root.setViewTreeViewModelStoreOwner(owner)
                root.setViewTreeSavedStateRegistryOwner(owner)
            }
            progressView.setViewTreeLifecycleOwner(owner)
            progressView.setViewTreeViewModelStoreOwner(owner)
            progressView.setViewTreeSavedStateRegistryOwner(owner)
        }
        progressView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        progressView.setShizakoContent {
            WavyDownloadProgress(
                progress = { progress },
                indeterminate = indeterminate,
            )
        }
    }

    fun interface OnCancelListener {
        fun onCancel()
    }

    companion object {
        fun show(
            context: Context,
            title: String,
            version: String,
            onCancel: OnCancelListener
        ): DownloadProgressDialog {
            val view = LayoutInflater.from(context).inflate(R.layout.dialog_download_progress, null)
            view.findViewById<TextView>(R.id.download_version).text = version

            val dialog = MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setView(view)
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel) { d, _ ->
                    d.dismiss()
                    onCancel.onCancel()
                }
                .show()
                    .also { GlassWindow.applyIfGlass(it) }
            return DownloadProgressDialog(context, dialog)
        }
    }

    /** Determinate progress: [downloaded] and [total] in bytes, [speedBps] bytes per second (<= 0 to hide). */
    fun update(downloaded: Long, total: Long, speedBps: Long) {
        if (!dialog.isShowing) return

        val safeTotal = if (total > 0) total else downloaded
        val pct = if (safeTotal > 0) (downloaded * 100 / safeTotal).toInt() else 0

        indeterminate = false
        progress = if (safeTotal > 0) (downloaded.toFloat() / safeTotal).coerceIn(0f, 1f) else 0f

        detailText.text = context.getString(
            R.string.update_downloading_detail,
            formatSize(downloaded), formatSize(safeTotal), pct.coerceIn(0, 100)
        )
        speedText.text = if (speedBps > 0) {
            context.getString(R.string.update_speed, formatSize(speedBps))
        } else {
            ""
        }
    }

    /** Indeterminate state: connecting / retrying. */
    fun setState(text: String) {
        if (!dialog.isShowing) return

        indeterminate = true
        detailText.text = text
        speedText.text = ""
    }

    fun dismiss() {
        try {
            dialog.dismiss()
        } catch (_: Exception) {
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1 shl 20 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        bytes >= 1 shl 10 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

/**
 * 下载进度条：MD3 Expressive 的波浪进度指示器。
 *
 * 确定进度直接传 0..1；连接 / 重试的未知进度没有单独的 indeterminate 重载可依赖，
 * 用无限循环的 0→1 扫描驱动同一条波浪，保持视觉语言一致。
 */
@Composable
private fun WavyDownloadProgress(
    progress: () -> Float,
    indeterminate: Boolean,
) {
    val value = if (indeterminate) {
        val transition = rememberInfiniteTransition(label = "downloadProgress")
        val sweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "downloadSweep",
        )
        sweep
    } else {
        progress().coerceIn(0f, 1f)
    }
    LinearWavyProgressIndicator(
        progress = { value },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        current = current.baseContext
    }
    return if (current is ComponentActivity) current else null
}
