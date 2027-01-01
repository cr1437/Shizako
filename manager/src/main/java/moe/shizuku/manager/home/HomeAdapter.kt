package moe.shizuku.manager.home

import moe.shizuku.manager.R
import moe.shizuku.manager.authorization.AuthorizedAppsCount
import moe.shizuku.manager.authorization.AuthorizedAppsSnapshot
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.management.AppsViewModel
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.recyclerview.IdBasedRecyclerViewAdapter
import rikka.recyclerview.IndexCreatorPool

class HomeAdapter(
    private val context: android.content.Context,
    private val homeModel: HomeViewModel,
    private val appsModel: AppsViewModel,
) :
    IdBasedRecyclerViewAdapter(ArrayList()) {

    init {
        updateData()
        setHasStableIds(true)
    }

    companion object {

        private const val ID_STATUS = 0L
        private const val ID_LEARN_MORE = 6L
        private const val ID_ADB_PERMISSION_LIMITED = 7L
        private const val ID_ACTIVATION = 8L
        private const val ID_INFO = 10L
        private const val ID_USAGE_MODE = 11L
    }

    override fun onCreateCreatorPool(): IndexCreatorPool {
        return IndexCreatorPool()
    }

    /** 上一次列表的"指纹"：内容没变就不重建列表（下面解释了为什么） */
    private var lastSignature: String? = null

    fun updateData() {
        val status = homeModel.serviceStatus.value?.data ?: return
        val grantedCount = appsModel.grantedCount.value?.data
            ?: initialGrantedCount()
        val adbPermission = status.permission
        val running = status.isRunning
        // 统一判定：Dhizuku 模式开关打开且确实是 Device Owner（与信息卡一致）。
        // 从激活页/设置返回首页时，即使 serviceStatus 没变，也要靠指纹里的这一位触发重绑。
        val dhizukuActive = DhizukuSettings.isActive(context)
        val isPrimaryUser = UserHandleCompat.myUserId() == 0

        // 【性能】首页会收到很多次状态更新（服务状态、授权数量……），
        // 以前每次都 clear() + notifyDataSetChanged()，等于把所有卡片重新绑定一遍
        // （含应用图标异步加载）。先比一下指纹：内容没变就直接返回。
        val signature = buildString {
            append(running).append('|').append(adbPermission).append('|')
            append(grantedCount.count).append('|').append(grantedCount.fromCache).append('|')
            append(dhizukuActive).append('|').append(isPrimaryUser).append('|')
            append(status.uid).append('|').append(status.apiVersion).append('|')
            // patchVersion 也要进指纹：状态卡会显示 apiVersion.patchVersion，只补丁号变化时同样要重绑
            append(status.patchVersion).append('|').append(status.seContext)
        }
        if (signature == lastSignature) return
        lastSignature = signature

        clear()
        addItem(ServerStatusViewHolder.CREATOR, status, ID_STATUS)

        // 使用模式开关已挪到「设置 → 使用模式」（2026-11-22 按主人要求）。
        // 首页是「看状态」的地方，改东西的开关放设置里更顺；首页也少一张卡，第一屏更干净。
        // 代码**没删**（UsageModeViewHolder / home_usage_mode.xml / 文案都还在），想放回来就把下面这行恢复：
        // addItem(UsageModeViewHolder.CREATOR, null, ID_USAGE_MODE)

        addItem(InfoCardViewHolder.CREATOR, status to grantedCount, ID_INFO)

        // 注：「管理应用」「终端」两张卡片已移除 ——
        // 应用管理交给底栏的 Tab，终端入口挪进「一站式激活」页。

        // 一站式激活卡片：状态总览 + 四种激活方式（Root / 无线调试 / 电脑 ADB / Dhizuku）
        if (isPrimaryUser) {
            addItem(
                ActivationViewHolder.CREATOR,
                ActivationHubState(serviceRunning = running, dhizukuActive = dhizukuActive),
                ID_ACTIVATION,
            )
        }

        if (running && !adbPermission) {
            addItem(AdbPermissionLimitedViewHolder.CREATOR, status, ID_ADB_PERMISSION_LIMITED)
        }

        // 「深入了解 Shizako酱」那张卡按主人要求从首页去掉。
        // 代码**没删**（LearnMoreViewHolder / home_learn_more.xml / 文案都还在），
        // 想恢复就把下面这行加回来：
        // addItem(LearnMoreViewHolder.CREATOR, null, ID_LEARN_MORE)

        notifyDataSetChanged()
    }

    /**
     * 首帧可能早于 AppsViewModel 的 IO 结果：先用上次在线快照占位，
     * 等 ViewModel 发布实算 / 离线快照结果后再按指纹覆盖，避免冷启动离线首帧先闪 0。
     * 从未缓存过时仍按 0 兜底（不崩溃）。
     */
    private fun initialGrantedCount(): AuthorizedAppsCount {
        val cached = AuthorizedAppsSnapshot.getCount()
        return if (cached != null) {
            AuthorizedAppsCount(cached, fromCache = true)
        } else {
            AuthorizedAppsCount(count = 0, fromCache = false)
        }
    }
}
