package moe.shizuku.manager.dhizuku

/**
 * Dhizuku 所有权转移的纯协议规则。
 *
 * Android 9 才提供 DevicePolicyManager.transferOwnership()；官方 Dhizuku 和兼容实现
 * 使用不同的 Provider / 授权 action 名称。把这些映射独立出来，避免 UI 或 Binder
 * 实现各自拼字符串后产生不一致。
 */
internal object DhizukuTransferPolicy {

    const val MIN_API_LEVEL = 28
    const val OFFICIAL_PACKAGE = "com.rosan.dhizuku"

    fun canAttemptTransfer(
        apiLevel: Int,
        targetPackage: String,
        ownerPackage: String?,
    ): Boolean =
        apiLevel >= MIN_API_LEVEL &&
            !ownerPackage.isNullOrBlank() &&
            ownerPackage != targetPackage

    fun providerAuthority(ownerPackage: String): String =
        if (ownerPackage == OFFICIAL_PACKAGE) {
            "$ownerPackage.server.provider"
        } else {
            "$ownerPackage.dhizuku_server.provider"
        }

    fun permissionAction(ownerPackage: String): String =
        if (ownerPackage == OFFICIAL_PACKAGE) {
            "$ownerPackage.action.request.permission"
        } else {
            "$ownerPackage.action.REQUEST_DHIZUKU_PERMISSION"
        }
}
