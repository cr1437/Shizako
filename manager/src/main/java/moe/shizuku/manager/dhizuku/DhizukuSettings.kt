package moe.shizuku.manager.dhizuku

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.os.UserManager
import moe.shizuku.manager.BuildConfig
import moe.shizuku.manager.ShizukuSettings

/**
 * Dhizuku（Device Owner）模式的本地设置：
 * 激活状态检测 + 本地授权白名单（不依赖 shell server 的授权记录）。
 */
object DhizukuSettings {

    private const val NAME = "dhizuku"
    private const val KEY_GRANTED_UIDS = "granted_uids"
    private const val ADMIN_REMOVAL_TIMEOUT_MS = 15_000L
    private const val ADMIN_REMOVAL_POLL_INTERVAL_MS = 250L

    @Volatile
    private var preferences: SharedPreferences? = null

    @Volatile
    private var applicationContext: Context? = null

    /**
     * 白名单读写锁：授权弹窗（主线程）、批量授权与列表清理（后台线程）会并发修改
     * `granted_uids`，而 SharedPreferences 的 StringSet 是读-改-写，不加锁会互相覆盖、
     * 悄悄丢掉一次授权或撤销。
     */
    private val whitelistLock = Any()

    fun initialize(context: Context) {
        applicationContext = context.applicationContext ?: context
        preferencesIfAvailable()
    }

    private fun prefs(): SharedPreferences = preferences
        ?: preferencesIfAvailable()
        ?: throw IllegalStateException("DhizukuSettings unavailable until user unlock")

    private fun preferencesIfAvailable(): SharedPreferences? {
        preferences?.let { return it }
        val context = applicationContext ?: return null
        if (!isUserUnlocked(context)) return null
        return synchronized(this) {
            preferences ?: try {
                context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                    .also { preferences = it }
            } catch (_: IllegalStateException) {
                // 解锁切换瞬间系统仍可能拒绝 CE 存储；本次按不可用处理。
                null
            }
        }
    }

    private fun isUserUnlocked(context: Context): Boolean =
        context.getSystemService(UserManager::class.java)?.isUserUnlocked == true

    /** 凭据加密存储可用前，direct boot 调用必须 fail closed。 */
    fun isUserUnlocked(): Boolean =
        applicationContext?.let(::isUserUnlocked) == true

    /**
     * Device Admin 组件，作为 `dpm set-device-owner` / `setDelegatedScopes` 的目标。
     *
     * 必须用**真实类名**：applicationId 是 `com.churan.shizako`，Java 包名却是
     * `moe.shizuku.manager`（manifest 里的 `.dhizuku.DhizukuAdminReceiver` 是相对
     * namespace 解析的）。以前这里拼成 `com.churan.shizako.dhizuku.DhizukuAdminReceiver`，
     * 于是 `dpm set-device-owner` 报 "Unknown admin"、`setDelegatedScopes` 抛
     * SecurityException（授权应用拿不到设备所有者权限），用户只能用完整类名手动激活
     * —— 见 issue #13。
     */
    val adminComponent: ComponentName
        get() = ComponentName(BuildConfig.APPLICATION_ID, DhizukuAdminReceiver::class.java.name)

    /** `dpm` 命令里的 `包名/全限定类名` */
    private val adminComponentString: String
        get() = "${adminComponent.packageName}/${adminComponent.className}"

    /**
     * 一键设置 Device Owner 的**设备内**命令。
     *
     * 注意这里**不能**带 `adb shell ` 前缀：这条命令由 [moe.shizuku.manager.activation.ActivationRunner]
     * 用设备上的 `sh -c` 以服务身份直接执行，而设备上并没有 `adb` 可执行文件 ——
     * 带上前缀必然 `adb: not found` 失败（这正是「一键激活 Dhizuku 从来没成功过」的原因）。
     * 要给用户在电脑上跑的版本用 [pcSetDeviceOwnerCommand]。
     */
    val setDeviceOwnerCommand: String
        get() = "dpm set-device-owner $adminComponentString"

    /** 给用户在**电脑**上执行的版本（「查看命令」对话框、复制/发送用） */
    val pcSetDeviceOwnerCommand: String
        get() = "adb shell $setDeviceOwnerCommand"

    /**
     * 清除 Device Owner 状态的设备内命令（降级/卸载前用）。
     *
     * 注意：`dpm remove-active-admin` 只对 **testOnly / debuggable** 的 admin 生效，
     * 正式包执行会抛 `SecurityException: Attempt to remove non-test admin`
     * （issue #13 里那条堆栈就是它）。正式包请走 [clearDeviceOwner]。
     */
    val clearDeviceOwnerCommand: String
        get() = "dpm remove-active-admin $adminComponentString"

    /** 清除 Device Owner 状态的电脑端命令 */
    val pcClearDeviceOwnerCommand: String
        get() = "adb shell $clearDeviceOwnerCommand"

    /** Shizako 是否为当前设备的 Device Owner */
    fun isDeviceOwner(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)
    }

    /** Shizako 的 [adminComponent] 是否在当前用户中处于 active admin 状态。 */
    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return dpm.isAdminActive(adminComponent)
    }

    /**
     * 读取用于 UI 分支的真实系统状态。
     *
     * Owner 与 active admin 分开查询：Owner 的退出路径始终只能走 [clearDeviceOwner]，
     * 即使某次 active admin 查询结果与预期不一致，也不能误入普通管理员分支。
     */
    fun adminState(context: Context): DhizukuAdminState {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return DhizukuAdminState.NONE
        return DhizukuAdminState.resolve(
            deviceAdminActive = dpm.isAdminActive(adminComponent),
            profileOwner = dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID),
            deviceOwner = dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID),
        )
    }

    /**
     * Dhizuku 模式总开关（设置页「Dhizuku 模式」那个开关）。
     *
     * 这是**软开关**：关掉后不再对外提供 Dhizuku 特权、相关入口不再显示，但
     * **不会撤销 Device Owner 身份**。撤销走 [clearDeviceOwner]：只有 Device Owner
     * 自己能清掉自己；`adb shell dpm remove-active-admin` 对非 testOnly 的 admin
     * 一律抛 SecurityException，靠它救不回来（issue #12）。
     */
    fun isModeEnabled(): Boolean = ShizukuSettings.isDhizukuEnabled()

    /**
     * 撤销 Device Owner 身份（issue #12：成为 Device Owner 后无路可退）。
     *
     * 走 [DevicePolicyManager.clearDeviceOwnerApp]（API 21+；虽被标记 deprecated，
     * 但它是 App 主动退出 Device Owner 的**唯一**途径 —— "Only the device owner
     * will be able to clear itself"）。别指望 adb 兜底：`dpm remove-active-admin`
     * 对非 testOnly 的 admin 一律抛 SecurityException（issue #13 的堆栈即此）。
     *
     * 撤销是 best-effort：Android 只清掉部分策略，其余设置可能残留；最干净的仍是
     * 恢复出厂。拿回控制权后可以直接卸载 Shizako。
     *
     * @return null 表示已经不是 Device Owner；否则返回错误信息，交给 UI 提示
     */
    @Suppress("DEPRECATION")
    fun clearDeviceOwner(context: Context): String? {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return "DevicePolicyManager unavailable"
        if (!dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) return null
        return try {
            // 退出 Device Owner 后 Shizako 就没有任何特权了，能清理的残留必须在这之前清
            cleanupDeviceOwnerResidue(context, dpm)
            dpm.clearDeviceOwnerApp(BuildConfig.APPLICATION_ID)
            // 软开关与本地白名单一起复位，否则 UI 还显示「已激活」、授权列表还留着旧 uid
            ShizukuSettings.setDhizukuEnabled(false)
            // 与其他读改写共用同一把白名单锁，避免清空操作被并发的 grant/revoke 覆盖
            synchronized(whitelistLock) {
                runCatching { prefs().edit().remove(KEY_GRANTED_UIDS).commit() }
            }
            // 部分 ROM 上 clearDeviceOwnerApp 只清掉 Owner 身份，设备管理员组件还挂着：
            // 继续撤销 active admin，避免系统设置里残留「设备管理员」。
            if (!dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID) &&
                !dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID) &&
                dpm.isAdminActive(adminComponent)
            ) {
                runCatching { dpm.removeActiveAdmin(adminComponent) }
                val removalError = awaitAdminRemoved(dpm)
                if (removalError != null) return removalError
            }
            if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) "still device owner" else null
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    /**
     * Device Owner 退出前清理可撤销的策略残留（best-effort）。
     *
     * Android 退出 Device Owner 不会自动回滚此前施加的策略：委派 scope、锁任务、
     * 禁相机/截屏/状态栏、锁屏禁用特性等都可能留在系统里。退出前仍持有 DO 权限，
     * 先逐项恢复默认，再调用 [DevicePolicyManager.clearDeviceOwnerApp]。
     */
    private fun cleanupDeviceOwnerResidue(context: Context, dpm: DevicePolicyManager) {
        // 1) 给应用写的委派 scopes（授权面板 / 批量模板 / 转发调用写入的）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val candidates = LinkedHashSet<String>()
            runCatching {
                context.packageManager.getInstalledApplications(0)
                    .forEach { candidates.add(it.packageName) }
            }
            synchronized(whitelistLock) {
                runCatching {
                    val uids = (preferencesIfAvailable()
                        ?.getStringSet(KEY_GRANTED_UIDS, emptySet()) ?: emptySet())
                        .mapNotNull { it.toIntOrNull() }
                    uids.forEach { uid ->
                        context.packageManager.getPackagesForUid(uid)
                            ?.let { candidates.addAll(it) }
                    }
                }
            }
            for (packageName in candidates) {
                runCatching {
                    val scopes = dpm.getDelegatedScopes(adminComponent, packageName)
                    if (!scopes.isNullOrEmpty()) {
                        dpm.setDelegatedScopes(adminComponent, packageName, emptyList())
                    }
                }
            }
        }
        // 2) 可安全复位的其他 Owner 策略
        runCatching { dpm.setLockTaskPackages(adminComponent, emptyArray()) }
        runCatching { dpm.setCameraDisabled(adminComponent, false) }
        runCatching { dpm.setScreenCaptureDisabled(adminComponent, false) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { dpm.setStatusBarDisabled(adminComponent, false) }
        }
        runCatching { dpm.setKeyguardDisabledFeatures(adminComponent, 0) }
    }

    /**
     * 撤销普通 Device Admin（非 Device Owner）。
     *
     * 该方法只允许处理 [DhizukuAdminState.DEVICE_ADMIN]；如果调用期间状态变成 Owner，
     * 必须在调用系统接口前拒绝，避免用错 API。`removeActiveAdmin()` 可能异步完成，所以
     * 返回前要做有上限的复查，不能刚发出请求就告诉用户已经成功。
     *
     * @return null 表示确认已不再持有普通管理员身份；否则返回错误信息交给 UI 提示
     */
    fun clearDeviceAdmin(context: Context): String? {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return "DevicePolicyManager unavailable"
        if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
            return "still device owner; use clearDeviceOwner"
        }
        if (dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID)) {
            return "still profile owner; use clearProfileOwner"
        }
        if (!dpm.isAdminActive(adminComponent)) return null
        return try {
            dpm.removeActiveAdmin(adminComponent)
            awaitAdminRemoved(dpm)
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    /**
     * 撤销普通 Profile Owner（非 Device Owner）。
     *
     * `removeActiveAdmin()` 对 Profile Owner 会被系统静默忽略，因为 owner 必须保持为
     * active admin。正确入口是 `clearProfileOwner()`；API 24 起可用，与 minSdk 相同。
     * 托管工作资料内的 owner 不允许自行清除，此时把系统异常原样交给 UI。
     */
    @Suppress("DEPRECATION")
    fun clearProfileOwner(context: Context): String? {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return "DevicePolicyManager unavailable"
        if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
            return "still device owner; use clearDeviceOwner"
        }
        if (!dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID)) {
            return if (dpm.isAdminActive(adminComponent)) {
                "not profile owner; use clearDeviceAdmin"
            } else {
                null
            }
        }
        return try {
            dpm.clearProfileOwner(adminComponent)
            if (
                !dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID) &&
                !dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID) &&
                dpm.isAdminActive(adminComponent)
            ) {
                dpm.removeActiveAdmin(adminComponent)
            }
            awaitAdminRemoved(dpm)
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    private fun awaitAdminRemoved(dpm: DevicePolicyManager): String? {
        val deadline = SystemClock.elapsedRealtime() + ADMIN_REMOVAL_TIMEOUT_MS
        while (true) {
            if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
                return "still device owner; use clearDeviceOwner"
            }
            if (dpm.isProfileOwnerApp(BuildConfig.APPLICATION_ID)) {
                return "still profile owner; use clearProfileOwner"
            }
            if (!dpm.isAdminActive(adminComponent)) return null

            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0L) return "still active admin"
            SystemClock.sleep(minOf(ADMIN_REMOVAL_POLL_INTERVAL_MS, remaining))
        }
    }

    /**
     * Dhizuku 特权是否**真正可用**：开关打开 **且** 确实是 Device Owner。
     *
     * UI 判定一律用这个，不要再用裸的 [isDeviceOwner] —— 否则开关关掉后
     * 首页显示「未激活」而激活页显示「已激活」，状态会打架。
     */
    fun isActive(context: Context): Boolean = isModeEnabled() && isDeviceOwner(context)

    /** 本地授权白名单（uid 维度） */
    fun isGranted(uid: Int): Boolean = synchronized(whitelistLock) {
        preferencesIfAvailable()
            ?.getStringSet(KEY_GRANTED_UIDS, emptySet())
            ?.contains(uid.toString()) == true
    }

    fun grant(uid: Int) {
        synchronized(whitelistLock) {
            val prefs = prefs()
            val set = HashSet(prefs.getStringSet(KEY_GRANTED_UIDS, emptySet()) ?: emptySet())
            set.add(uid.toString())
            prefs.edit().putStringSet(KEY_GRANTED_UIDS, set).commit()
        }
    }

    fun revoke(uid: Int) {
        synchronized(whitelistLock) {
            val prefs = prefs()
            val set = HashSet(prefs.getStringSet(KEY_GRANTED_UIDS, emptySet()) ?: emptySet())
            set.remove(uid.toString())
            prefs.edit().putStringSet(KEY_GRANTED_UIDS, set).commit()
        }
    }

    /**
     * 一次写回移除多个 uid（只做一次 commit）。给批量清理已卸载应用的授权用，
     * 避免 N 次读-改-写放大并发覆盖窗口。
     */
    fun revokeMany(uids: Collection<Int>) {
        if (uids.isEmpty()) return
        synchronized(whitelistLock) {
            val prefs = prefs()
            val set = HashSet(prefs.getStringSet(KEY_GRANTED_UIDS, emptySet()) ?: emptySet())
            val before = set.size
            for (uid in uids) {
                set.remove(uid.toString())
            }
            if (set.size == before) return
            prefs.edit().putStringSet(KEY_GRANTED_UIDS, set).commit()
        }
    }

    /** 清空本地授权白名单（转移设备所有者后调用，与 clearDeviceOwner 的收尾一致）。 */
    fun clearGrants() {
        synchronized(whitelistLock) {
            runCatching { prefs().edit().remove(KEY_GRANTED_UIDS).commit() }
        }
    }

    fun grantedUids(): List<Int> = synchronized(whitelistLock) {
        (preferencesIfAvailable()?.getStringSet(KEY_GRANTED_UIDS, emptySet()) ?: emptySet())
            .mapNotNull { it.toIntOrNull() }
            .sorted()
    }
}
