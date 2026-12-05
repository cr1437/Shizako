package moe.shizuku.manager.dhizuku

/**
 * Shizako 当前持有的系统管理身份。
 *
 * Device Owner 与 Profile Owner 同时也是 active admin，因此必须先判两类 owner；
 * 否则普通管理员移除入口会被系统静默拒绝，或最终由系统抛出 SecurityException。
 */
enum class DhizukuAdminState {
    NONE,
    DEVICE_ADMIN,
    PROFILE_OWNER,
    DEVICE_OWNER;

    companion object {
        fun resolve(
            deviceAdminActive: Boolean,
            profileOwner: Boolean,
            deviceOwner: Boolean,
        ): DhizukuAdminState =
            when {
                deviceOwner -> DEVICE_OWNER
                profileOwner -> PROFILE_OWNER
                deviceAdminActive -> DEVICE_ADMIN
                else -> NONE
            }
    }
}
