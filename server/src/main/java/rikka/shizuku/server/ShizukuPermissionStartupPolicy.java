package rikka.shizuku.server;

/**
 * 服务启动扫描只能补全缺失的授权状态，不能把用户已经作出的选择覆盖成「未授权」。
 *
 * 使用官方 Shizuku-API 的应用只声明上游权限名；官方 Shizuku 卸载后，该权限名在
 * Shizako 这一侧没有定义，checkPermission() 会返回 DENIED。此前的启动扫描因此把
 * shizuku.json 里的 FLAG_ALLOWED 清掉，表现为每次重启服务都要重新授权。
 */
final class ShizukuPermissionStartupPolicy {

    private ShizukuPermissionStartupPolicy() {
    }

    static int permissionFlagsForStartup(int persistedFlags, boolean runtimePermissionGranted) {
        int persistedPermission = persistedFlags & ConfigManager.MASK_PERMISSION;
        if (persistedPermission == ConfigManager.FLAG_ALLOWED) {
            return ConfigManager.FLAG_ALLOWED;
        }
        if (persistedPermission != 0) {
            // DENIED，以及损坏文件里同时出现 ALLOWED|DENIED 的状态，统一 fail closed。
            return ConfigManager.FLAG_DENIED;
        }
        // 没有持久化选择时，才用 Android 运行时权限迁移旧版/官方 Shizuku 留下的授权。
        return runtimePermissionGranted ? ConfigManager.FLAG_ALLOWED : 0;
    }
}
