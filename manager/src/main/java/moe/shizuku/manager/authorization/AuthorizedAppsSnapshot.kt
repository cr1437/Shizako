package moe.shizuku.manager.authorization

import moe.shizuku.manager.ShizukuSettings

/**
 * 最近一次在线计算出的「已授权应用数」快照。
 *
 * 授权记录由 server 持久化（#17），但服务离线 / 重启后 manager 读不到 binder 列表；
 * 这里用 DE 的 [ShizukuSettings.getPreferences] 记下最后一次可信数量，供首页离线时
 * 显示「上次记录」，避免把「读不到列表」误报成 0 个授权。
 *
 * 只做只读展示，不参与授权编辑；服务在线时始终以 binder 实算结果为准并覆盖快照。
 */
object AuthorizedAppsSnapshot {

    private const val KEY_AUTHORIZED_APPS_COUNT = "authorized_apps_count"

    /**
     * 在线加载完成且服务仍可用时写入。
     * 数量没变就不落盘，避免每次 onResume 都多一次磁盘写入。
     * 调用方应位于 IO 线程（当前唯一调用点是 AppsViewModel 的 IO 协程）。
     */
    fun save(count: Int) {
        if (count < 0) return
        val prefs = ShizukuSettings.getPreferences() ?: return
        if (prefs.getInt(KEY_AUTHORIZED_APPS_COUNT, -1) == count) return
        // commit 而非 apply：缓存要能撑过紧接着的进程重启 / 冷启动离线读取。
        prefs.edit().putInt(KEY_AUTHORIZED_APPS_COUNT, count).commit()
    }

    /** 上次在线记录的数量；从未记录过时返回 null（与「上次记录为 0」区分）。 */
    fun getCount(): Int? {
        val prefs = ShizukuSettings.getPreferences() ?: return null
        if (!prefs.contains(KEY_AUTHORIZED_APPS_COUNT)) return null
        return prefs.getInt(KEY_AUTHORIZED_APPS_COUNT, -1).takeIf { it >= 0 }
    }
}
