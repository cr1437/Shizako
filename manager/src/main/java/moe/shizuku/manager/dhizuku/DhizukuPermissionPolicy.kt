package moe.shizuku.manager.dhizuku

/**
 * DhizukuPermissionActivity 的调用方 UID 判定（纯 Kotlin，便于 JVM 回归）。
 *
 * Android 16（API 36）起，系统默认把未共享身份的 launchedFromUid 置为 INVALID_UID；
 * 旧版 Dhizuku-API 客户端不会主动调用 ActivityOptions.setShareIdentityEnabled(true)。
 * 此时如果系统仍给出 callingPackage（startActivityForResult 场景），用它解析 UID 做严格比对；
 * 两者都不可用时只允许旧客户端进入“仅弹窗确认”路径，不能静默回传既有授权状态。
 */
internal enum class DhizukuCallerCheck {
    VERIFIED,
    LEGACY_UNVERIFIED,
    REJECT,
}

internal object DhizukuPermissionPolicy {
    const val ANDROID_16_SDK = 36

    fun evaluateCaller(
        sdkInt: Int,
        launchedUid: Int,
        extraUid: Int,
        callingPackagePresent: Boolean,
        callingPackageUid: Int?,
    ): DhizukuCallerCheck {
        if (launchedUid > 0) {
            return if (extraUid == launchedUid) DhizukuCallerCheck.VERIFIED
            else DhizukuCallerCheck.REJECT
        }
        if (sdkInt < ANDROID_16_SDK) {
            return DhizukuCallerCheck.REJECT
        }
        if (callingPackagePresent) {
            return if (callingPackageUid != null && extraUid == callingPackageUid) {
                DhizukuCallerCheck.VERIFIED
            } else {
                DhizukuCallerCheck.REJECT
            }
        }
        return DhizukuCallerCheck.LEGACY_UNVERIFIED
    }
}
