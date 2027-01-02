package moe.shizuku.manager.dhizuku

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process

/** 一个（候选）Dhizuku 客户端应用。[granted] 表示当前是否在本地授权白名单里。 */
data class DhizukuApp(
    val uid: Int,
    val packageName: String,
    val label: String,
    val info: ApplicationInfo?,
    /** 当前是否已授权：true = 在白名单里，false = 支持但还没授权 */
    val granted: Boolean = true,
)

/**
 * 某个权限前缀（`<owner包名>.permission.API` 的 owner 包名）是否指向一个真实存在的
 * Dhizuku 服务端：官方 Dhizuku、Shizako 自己，或任何解析得出 `*.dhizuku_server.provider`
 * 的包（Dhizuku-API 客户端库就是按这个规则拼 authority 的）。
 *
 * 只看「`.permission.API` 结尾」会把无关应用自定义的权限误认进来，所以必须再核对
 * 前缀确实是一个 Dhizuku 服务端 —— 与 Shizako 应用页「声明了 Shizuku API 权限」同一思路，
 * 只是 Dhizuku 客户端的标记来自 dhizuku-api 库合并进 manifest 的
 * `<uses-permission>${dhizuku}.permission.API />`。
 */
private fun isDhizukuServerPackage(prefix: String, packageManager: PackageManager): Boolean {
    if (prefix == moe.shizuku.manager.BuildConfig.APPLICATION_ID) return true
    if (prefix == DhizukuTransferPolicy.OFFICIAL_PACKAGE) return true
    // 兼容实现（含 Shizako）的 provider authority：`<owner包名>.dhizuku_server.provider`
    return runCatching {
        packageManager.resolveContentProvider("$prefix.dhizuku_server.provider", 0) != null
    }.getOrDefault(false)
}

/**
 * 列出设备上**所有支持 Dhizuku 的应用**及各自授权状态（纯查询，不修改任何状态）。
 *
 * 与 Shizako 页「列出所有声明了 Shizuku API 权限的应用」对齐：
 * - 识别依据：manifest 里声明了 `<某包名>.permission.API`，且「某包名」核对为
 *   一个真实存在的 Dhizuku 服务端（见 [isDhizukuServerPackage]）；
 * - 白名单里存在、但静态没识别出来的 uid 也补进去（老式客户端 / 自行集成），
 *   它们必然是已授权状态；
 * - 未授权的应用同样显示，让主人可以在这里主动授权，而不必等应用自己发起弹窗。
 *
 * 列表里已卸载的授权 uid 由 [pruneUninstalledDhizukuGrants] 在刷新前清掉。
 */
@SuppressLint("PackageManagerGetInstalledPackages")
fun loadDhizukuApps(packageManager: PackageManager): List<DhizukuApp> {
    val grantedUids = DhizukuSettings.grantedUids().toHashSet()
    val out = ArrayList<DhizukuApp>()
    val seen = HashSet<Int>()

    val installed = runCatching {
        packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)
    }.getOrNull().orEmpty()
    for (pi in installed) {
        val info = pi.applicationInfo ?: continue
        if (info.uid < Process.FIRST_APPLICATION_UID) continue // 系统进程没有客户端身份
        val pkg = pi.packageName ?: continue
        if (pkg == moe.shizuku.manager.BuildConfig.APPLICATION_ID) continue
        if (seen.contains(info.uid)) continue // 共享 uid 的包只列一次
        val perms = pi.requestedPermissions ?: continue
        val supported = perms.any { perm ->
            if (!perm.endsWith(".permission.API")) return@any false
            val prefix = perm.removeSuffix(".permission.API")
            prefix.contains('.') && isDhizukuServerPackage(prefix, packageManager)
        }
        if (!supported) continue
        seen.add(info.uid)
        val label = runCatching {
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
        out.add(
            DhizukuApp(
                uid = info.uid,
                packageName = pkg,
                label = label,
                info = info,
                granted = info.uid in grantedUids,
            )
        )
    }

    // 白名单兜底：静态识别不到但确实已授权的 uid 也要出现（撤销入口不能丢）
    for (uid in DhizukuSettings.grantedUids()) {
        if (seen.contains(uid)) continue
        val pkg = runCatching { packageManager.getPackagesForUid(uid)?.firstOrNull() }
            .getOrNull() ?: continue
        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
        val label = info?.let {
            runCatching { packageManager.getApplicationLabel(it).toString() }.getOrNull()
        } ?: pkg
        out.add(DhizukuApp(uid, pkg, label, info, granted = true))
    }

    return out.sortedWith(
        compareByDescending<DhizukuApp> { it.granted }
            .thenBy { it.label.lowercase() }
            .thenBy { it.packageName }
    )
}

/**
 * 清理本地白名单里已没有可解析包的 uid（应用已卸载）。
 *
 * 只在 PackageManager 明确返回空/无包时清理；查询本身抛异常（服务暂时不可用）时保持
 * 原样，避免误删仍有效的授权。清理合并为一次写回，减少并发覆盖窗口。
 *
 * @return 被清理的 uid 列表
 */
fun pruneUninstalledDhizukuGrants(packageManager: PackageManager): List<Int> {
    val stale = DhizukuSettings.grantedUids().filter { uid ->
        try {
            packageManager.getPackagesForUid(uid).isNullOrEmpty()
        } catch (_: Throwable) {
            false
        }
    }
    if (stale.isNotEmpty()) {
        DhizukuSettings.revokeMany(stale)
    }
    return stale
}
