package moe.shizuku.manager.dhizuku

/**
 * Device Owner 访问依赖 CE 授权数据；DPM 已报告 Owner 时，解锁前仍必须不可用。
 */
internal object DhizukuBootPolicy {
    fun canExposeDeviceOwner(
        userUnlocked: Boolean,
        modeEnabled: Boolean,
        deviceOwner: Boolean,
    ): Boolean = userUnlocked && modeEnabled && deviceOwner
}
