package moe.shizuku.manager.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * 下拉刷新容器：沿用 SwipeRefreshLayout 的手势与边界判断，额外把下拉进度（0..1）
 * 回调给页面，用来驱动 Material 3 的 LoadingIndicator。
 *
 * SwipeRefreshLayout 自带的圆圈箭头由调用方设置成透明色隐藏，只保留它的刷新触发逻辑。
 */
class PullRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : SwipeRefreshLayout(context, attrs) {

    /** 0..1 的下拉进度；松手未触发刷新或回到顶部时为 0 */
    var onPullProgress: ((Float) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxPull = 72f * resources.displayMetrics.density
    private var downY = 0f
    private var tracking = false
    private var lastProgress = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                tracking = true
                lastProgress = 0f
            }
            MotionEvent.ACTION_MOVE -> updatePull(ev.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetPull()
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (tracking) updatePull(ev.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetPull()
        }
        return handled
    }

    private fun updatePull(y: Float) {
        if (!tracking || isRefreshing) return
        if (canChildScrollUp()) {
            emit(0f)
            return
        }
        val dy = y - downY
        val progress = if (dy <= touchSlop) {
            0f
        } else {
            ((dy - touchSlop) / maxPull).coerceIn(0f, 1f)
        }
        emit(progress)
    }

    private fun resetPull() {
        tracking = false
        emit(0f)
    }

    private fun emit(progress: Float) {
        if (progress == lastProgress) return
        lastProgress = progress
        onPullProgress?.invoke(progress)
    }
}
