package moe.shizuku.manager.management

import android.content.pm.PackageInfo

/**
 * 应用列表的一行：同一个应用在 Shizako 与 Dhizuku 两条授权通道里的能力合并展示。
 *
 * [shizakoSupported] / [dhizukuSupported] 表示该应用声明了对应 API（见
 * `AuthorizationManager.getPackages()` 与 `loadDhizukuApps()`）。
 * 授权状态会随操作变化，不放在这里，由 [AppViewHolder] 绑定时实时查询
 * [moe.shizuku.manager.authorization.AuthorizationManager] 与
 * [moe.shizuku.manager.dhizuku.DhizukuSettings]。
 */
data class ManagedApp(
    val packageName: String,
    val uid: Int,
    val label: String,
    val packageInfo: PackageInfo,
    val shizakoSupported: Boolean,
    val dhizukuSupported: Boolean,
) {
    /** 列表内稳定唯一键（同包多用户安装时按 uid 区分）。 */
    val key: String get() = "$packageName@$uid"
}
