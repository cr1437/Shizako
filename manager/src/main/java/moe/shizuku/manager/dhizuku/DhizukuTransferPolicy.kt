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

    /**
     * 某个包可能使用的全部 Dhizuku Provider authority。
     * 官方与兼容 fork 的命名有两种，并且官方 APK 同时声明了两者，所以都要认。
     */
    fun providerAuthorities(packageName: String): List<String> = listOf(
        providerAuthority(packageName),
        "$packageName.server.provider",
        "$packageName.dhizuku_server.provider",
    ).distinct()

    /** 该应用的 ContentProvider authority 列表里是否声明了 Dhizuku 服务（即它是一款 Dhizuku 管理器）。 */
    fun isDhizukuManager(packageName: String, declaredAuthorities: Collection<String>): Boolean {
        if (packageName.isBlank()) return false
        val expected = providerAuthorities(packageName)
        return declaredAuthorities.any { it in expected }
    }

    fun permissionAction(ownerPackage: String): String =
        if (ownerPackage == OFFICIAL_PACKAGE) {
            "$ownerPackage.action.request.permission"
        } else {
            "$ownerPackage.action.REQUEST_DHIZUKU_PERMISSION"
        }
}
