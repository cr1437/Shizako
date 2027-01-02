package moe.shizuku.manager.management

import android.content.Context
import android.content.pm.PackageInfo
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.authorization.AuthorizedAppsCount
import moe.shizuku.manager.authorization.AuthorizedAppsSnapshot
import rikka.lifecycle.Resource
import rikka.lifecycle.activityViewModels
import rikka.lifecycle.viewModels
import java.util.concurrent.atomic.AtomicLong

@MainThread
fun ComponentActivity.appsViewModel() = viewModels { AppsViewModel(this) }

@MainThread
fun Fragment.appsViewModel() = activityViewModels { AppsViewModel(requireContext()) }

class AppsViewModel(context: Context) : ViewModel() {

    private val _packages = MutableLiveData<Resource<List<PackageInfo>>>()
    val packages = _packages as LiveData<Resource<List<PackageInfo>>>

    private val _grantedCount = MutableLiveData<Resource<AuthorizedAppsCount>>()
    val grantedCount = _grantedCount as LiveData<Resource<AuthorizedAppsCount>>

    /**
     * 首页 onResume、binder 回调和授权变更可能同时触发多次 load。
     * 只允许最后一次请求写缓存 / 发结果，避免较早的慢查询把刚变化后的数量覆盖回去。
     */
    private val loadSequence = AtomicLong()

    /** 完整列表加载的序号（onlyCount 请求不参与），避免“只数”请求把首页预加载的列表作废。 */
    private val packageSequence = AtomicLong()

    fun load(onlyCount: Boolean = false) {
        val request = loadSequence.incrementAndGet()
        val packageRequest = if (onlyCount) 0L else packageSequence.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // 服务离线时拿不到 binder 列表（getPackages() 会返回空）。此时读上次在线
                // 保存的快照，绝不把「读不到列表」当成 0 个授权。
                if (!AuthorizationManager.isServiceAvailable()) {
                    postOffline(request, packageRequest, onlyCount)
                    return@launch
                }

                val list: MutableList<PackageInfo> = ArrayList()
                var count = 0
                for (pi in AuthorizationManager.getPackages()) {
                    list.add(pi)
                    if (AuthorizationManager.granted(pi.packageName, pi.applicationInfo!!.uid)) count++
                }

                // 加载过程中服务掉线：本轮数字不可信，不写缓存，回退到上次快照。
                if (!AuthorizationManager.isServiceAvailable()) {
                    postOffline(request, packageRequest, onlyCount)
                    return@launch
                }

                // 服务在线：以 binder 实算结果为准，并同步更新离线快照。
                // 数量 / 快照只允许最新的 load 发布；完整列表只和完整列表比新旧，
                // 这样首页预加载的列表不会因为随后一次只数请求而被丢弃。
                if (request == loadSequence.get()) {
                    AuthorizedAppsSnapshot.save(count)
                    _grantedCount.postValue(Resource.success(AuthorizedAppsCount(count, fromCache = false)))
                }
                if (!onlyCount && packageRequest == packageSequence.get()) {
                    _packages.postValue(Resource.success(list))
                }
            } catch (e: CancellationException) {

            } catch (e: Throwable) {
                val countStillLatest = request == loadSequence.get()
                val packagesStillLatest = !onlyCount && packageRequest == packageSequence.get()
                if (!countStillLatest && !packagesStillLatest) return@launch
                // 与 binder 掉线竞争失败的异常同样回退到快照；服务仍在时保留原有错误语义。
                if (!AuthorizationManager.isServiceAvailable()) {
                    if (countStillLatest || packagesStillLatest) {
                        postOffline(request, packageRequest, onlyCount)
                    }
                } else {
                    if (packagesStillLatest) _packages.postValue(Resource.error(e, null))
                    if (countStillLatest) {
                        _grantedCount.postValue(Resource.error(e, AuthorizedAppsCount(0, fromCache = false)))
                    }
                }
            }
        }
    }

    /**
     * 离线分支：有快照就显示「上次记录」；从未缓存过则按 0 兜底（不崩溃）。
     *
     * 完整列表请求（[onlyCount] 为 false）在离线时必须发出一个结果：统一应用列表页
     * 只展示 Dhizuku 应用并清掉旧的 Shizuku 条目；否则下拉刷新触发的 load() 在
     * binder 掉线时永远不回调，刷新手势会一直停在 Loading 状态。
     */
    private fun postOffline(request: Long, packageRequest: Long, onlyCount: Boolean) {
        if (request == loadSequence.get()) {
            val cached = AuthorizedAppsSnapshot.getCount()
            _grantedCount.postValue(
                Resource.success(
                    if (cached != null) {
                        AuthorizedAppsCount(cached, fromCache = true)
                    } else {
                        AuthorizedAppsCount(0, fromCache = false)
                    }
                )
            )
        }
        if (!onlyCount && packageRequest == packageSequence.get()) {
            _packages.postValue(Resource.success(emptyList()))
        }
    }
}
