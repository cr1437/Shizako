package moe.shizuku.manager.dhizuku

/**
 * Dhizuku 调用方授权规则。
 *
 * Dhizuku 与 Shizuku 是两套独立能力，调用方必须拥有各自的授权。这里只接收
 * Dhizuku 本地白名单结果，避免 Shizuku 授权被误当成 Dhizuku 授权。
 */
internal object DhizukuAuthorizationPolicy {

    fun isCallerAuthorized(
        callerUid: Int,
        managerUid: Int,
        callerHasResolvablePackage: Boolean,
        dhizukuGranted: Boolean,
    ): Boolean {
        if (callerUid == managerUid) return true
        return callerHasResolvablePackage && dhizukuGranted
    }
}
