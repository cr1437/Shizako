package moe.shizuku.manager.setup

/**
 * 首次引导必须准备的两项权限。
 *
 * 通知用于无线配对、下载和常驻状态；电池优化白名单用于服务被系统回收后的
 * 后台恢复。其余能力（安装未知应用、无障碍、存储等）与具体功能绑定，
 * 只在用户使用对应功能时申请，不能混进首次启动。
 */
enum class SetupPermission {
    NOTIFICATIONS,
    BATTERY_OPTIMIZATION,
}

data class SetupPermissionStatus(
    val notificationsAllowed: Boolean,
    val batteryOptimizationIgnored: Boolean,
)

object SetupPermissionPolicy {

    /** 只有两项都已实际生效才允许普通“下一步”。 */
    fun canContinue(status: SetupPermissionStatus): Boolean =
        status.notificationsAllowed && status.batteryOptimizationIgnored

    /**
     * 返回下一次应申请的权限。通知排在前：无线调试配对本身依赖通知，
     * 而且 Android 13+ 的运行时授权必须先完成才能继续。
     */
    fun nextMissing(status: SetupPermissionStatus): SetupPermission? = when {
        !status.notificationsAllowed -> SetupPermission.NOTIFICATIONS
        !status.batteryOptimizationIgnored -> SetupPermission.BATTERY_OPTIMIZATION
        else -> null
    }
}
