package moe.shizuku.manager.dhizuku

/**
 * Shizako 当前持有的系统管理身份。
 *
 * Device Owner 同时也是 active admin，因此必须先判 Owner；否则普通管理员移除入口会把
 * Owner 误当成普通管理员，最终由系统抛出 SecurityException。
 */
enum class DhizukuAdminState {
    NONE,
    DEVICE_ADMIN,
    DEVICE_OWNER;

    companion object {
        fun resolve(deviceAdminActive: Boolean, deviceOwner: Boolean): DhizukuAdminState =
            when {
                deviceOwner -> DEVICE_OWNER
                deviceAdminActive -> DEVICE_ADMIN
                else -> NONE
            }
    }
}
