package moe.shizuku.manager.setup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

/**
 * 厂商后台限制页。
 *
 * 自启动、关联启动、后台活动和应用速冻都是 ROM 私有扩展，没有稳定公开 API。
 * 这里只保存候选入口；真正展示和跳转前必须用 PackageManager 实测是否可解析。
 * 任何候选都不声明或申请厂商私有权限。
 */
internal data class VendorBackgroundTarget(
    val packageName: String? = null,
    val className: String? = null,
    val action: String? = null,
    val addAppPackageExtras: Boolean = false,
)

internal object VendorBackgroundSettings {

    fun isAvailable(context: Context): Boolean =
        launchableIntents(context).isNotEmpty()

    /**
     * 按优先级尝试启动。前面的入口可能“可解析但被 ROM 拒绝”，所以点击时也要继续
     * 向后尝试，而不是只依赖一次 resolveActivity。
     */
    fun open(context: Context): Boolean {
        for (intent in launchableIntents(context)) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Throwable) {
                // 某个 ROM 版本保留了组件但没有导出权限，继续尝试下一入口。
            }
        }
        return false
    }

    internal fun targetsFor(manufacturer: String, brand: String): List<VendorBackgroundTarget> {
        val tokens = setOf(manufacturer, brand)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }

        fun has(vararg names: String): Boolean = names.any { name ->
            tokens.any { token ->
                token == name || token.startsWith("$name ") || token.startsWith("$name-")
            }
        }

        return when {
            has("xiaomi", "redmi", "poco") -> XIAOMI
            has("oneplus") -> ONE_PLUS
            has("oppo", "realme") -> OPPO_REALME
            has("vivo", "iqoo") -> VIVO
            has("honor") -> HONOR
            has("huawei") -> HUAWEI
            has("samsung") -> SAMSUNG
            has("asus") -> ASUS
            has("meizu") -> MEIZU
            has("lenovo") -> LENOVO
            has("nokia", "hmd") -> NOKIA
            has("letv") -> LETV
            else -> emptyList()
        }
    }

    private fun launchableIntents(context: Context): List<Intent> {
        val packageManager = context.packageManager
        return targetsFor(Build.MANUFACTURER, Build.BRAND)
            .map { it.toIntent(context) }
            .filter { intent ->
                runCatching {
                    packageManager.queryIntentActivities(
                        intent,
                        PackageManager.MATCH_DEFAULT_ONLY,
                    ).isNotEmpty()
                }.getOrDefault(false)
            }
    }

    private fun VendorBackgroundTarget.toIntent(context: Context): Intent =
        Intent().apply {
            if (packageName != null && className != null) {
                component = ComponentName(packageName, className)
            } else if (action != null) {
                this.action = action
            }
            if (addAppPackageExtras) {
                putExtra("package_name", context.packageName)
                putExtra(
                    "package_label",
                    context.applicationInfo.loadLabel(context.packageManager).toString(),
                )
            }
        }

    private fun target(
        packageName: String,
        className: String,
        addAppPackageExtras: Boolean = false,
    ) = VendorBackgroundTarget(
        packageName = packageName,
        className = className,
        addAppPackageExtras = addAppPackageExtras,
    )

    private val XIAOMI = listOf(
        target(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        ),
        target(
            "com.miui.powerkeeper",
            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
            addAppPackageExtras = true,
        ),
        target(
            "com.miui.powerkeeper",
            "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity",
        ),
        target("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
    )

    private val OPPO_REALME = listOf(
        target(
            "com.oplus.battery",
            "com.oplus.startupapp.view.StartupAppListActivity",
        ),
        target(
            "com.oplus.battery",
            "com.oplus.startupapp.view.OptimizationAutoStartActivity",
        ),
        target(
            "com.coloros.safecenter",
            "com.coloros.safecenter.startupapp.StartupAppListActivity",
        ),
        target(
            "com.coloros.safecenter",
            "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        ),
        target(
            "com.oppo.safe",
            "com.oppo.safe.permission.startup.StartupAppListActivity",
        ),
        target(
            "com.coloros.oppoguardelf",
            "com.coloros.powermanager.fuelgaurd.PowerUsageModelActivity",
        ),
    )

    private val VIVO = listOf(
        target(
            "com.vivo.permissionmanager",
            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        ),
        target(
            "com.iqoo.secure",
            "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        ),
        target(
            "com.iqoo.secure",
            "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
        ),
        target(
            "com.vivo.abe",
            "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity",
        ),
    )

    private val HUAWEI = listOf(
        target(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        ),
        target(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        ),
        target(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.optimize.process.ProtectActivity",
        ),
    )

    private val HONOR = listOf(
        target(
            "com.hihonor.systemmanager",
            "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        ),
        target(
            "com.hihonor.systemmanager",
            "com.hihonor.systemmanager.optimize.process.ProtectActivity",
        ),
    ) + HUAWEI

    private val SAMSUNG = listOf(
        target(
            "com.samsung.android.lool",
            "com.samsung.android.sm.ui.battery.BatteryActivity",
        ),
        target(
            "com.samsung.android.lool",
            "com.samsung.android.sm.battery.ui.usage.CheckableAppListActivity",
        ),
        target(
            "com.samsung.android.sm",
            "com.samsung.android.sm.ui.battery.BatteryActivity",
        ),
    )

    private val ONE_PLUS = listOf(
        target(
            "com.oneplus.security",
            "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        ),
        VendorBackgroundTarget(action = "com.android.settings.action.BACKGROUND_OPTIMIZE"),
    ) + OPPO_REALME

    private val ASUS = listOf(
        target(
            "com.asus.mobilemanager",
            "com.asus.mobilemanager.autostart.AutoStartActivity",
        ),
        target(
            "com.asus.mobilemanager",
            "com.asus.mobilemanager.entry.FunctionActivity",
        ),
        target(
            "com.asus.mobilemanager",
            "com.asus.mobilemanager.powersaver.PowerSaverSettings",
        ),
    )

    private val MEIZU = listOf(
        target(
            "com.meizu.safe",
            "com.meizu.safe.powerui.PowerAppPermissionActivity",
        ),
    )

    private val LENOVO = listOf(
        target(
            "com.lenovo.security",
            "com.lenovo.security.purebackground.PureBackgroundActivity",
        ),
    )

    private val NOKIA = listOf(
        target(
            "com.evenwell.powersaving.g3",
            "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity",
        ),
    )

    private val LETV = listOf(
        target(
            "com.letv.android.letvsafe",
            "com.letv.android.letvsafe.AutobootManageActivity",
        ),
    )
}
