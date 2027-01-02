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
 * 事件跟踪必须放在 [dispatchTouchEvent]：RecyclerView 接管手势后会
 * requestDisallowInterceptTouchEvent，父布局的 onInterceptTouchEvent / onTouchEvent
 * 收不到 UP / CANCEL，如果只在那些回调里复位，pullProgress 会永远停在 >0，
 * 顶部指示器松手后不消失。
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

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                tracking = true
                // 每次新手势都从 0 开始，避免上一轮残留的进度让指示器常驻
                emit(0f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (tracking) updatePull(ev.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetPull()
        }
        return super.dispatchTouchEvent(ev)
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
