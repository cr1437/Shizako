package moe.shizuku.manager.home

import androidx.annotation.StringRes
import moe.shizuku.manager.R

/**
 * 首页「一站式激活」卡的状态轴：服务运行状态 × Dhizuku（Device Owner）激活状态。
 *
 * 首页只负责把真实状态讲清楚并保留进入激活页的入口；具体教程、切换和撤销都在
 * activation_fragment 里。两者都激活时不能再说「开始激活」。
 */
enum class ActivationHubStatus {
    ALL_ACTIVE,
    SERVICE_ONLY,
    DHIZUKU_ONLY,
    NONE,
}

data class ActivationHubState(
    val serviceRunning: Boolean,
    val dhizukuActive: Boolean,
) {
    val status: ActivationHubStatus
        get() = when {
            serviceRunning && dhizukuActive -> ActivationHubStatus.ALL_ACTIVE
            serviceRunning -> ActivationHubStatus.SERVICE_ONLY
            dhizukuActive -> ActivationHubStatus.DHIZUKU_ONLY
            else -> ActivationHubStatus.NONE
        }
}

/** 首页激活卡说明文案。 */
@StringRes
fun ActivationHubState.descriptionRes(): Int = when (status) {
    ActivationHubStatus.ALL_ACTIVE -> R.string.activation_hub_desc_all_active
    ActivationHubStatus.SERVICE_ONLY -> R.string.activation_hub_desc_service_only
    ActivationHubStatus.DHIZUKU_ONLY -> R.string.activation_hub_desc_dhizuku_only
    ActivationHubStatus.NONE -> R.string.activation_hub_desc_not_running
}

/** 首页激活卡按钮文案；所有状态都仍进入同一个激活页，按钮只描述当前该做什么。 */
@StringRes
fun ActivationHubState.actionRes(): Int = when (status) {
    ActivationHubStatus.ALL_ACTIVE -> R.string.activation_hub_action_manage
    ActivationHubStatus.SERVICE_ONLY -> R.string.activation_hub_action_options
    ActivationHubStatus.DHIZUKU_ONLY -> R.string.activation_hub_action_start_service
    ActivationHubStatus.NONE -> R.string.activation_hub_action_open
}
