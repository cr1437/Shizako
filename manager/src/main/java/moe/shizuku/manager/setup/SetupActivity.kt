package moe.shizuku.manager.setup

import android.Manifest
import android.app.AppOpsManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.shizuku.manager.AppConstants
import moe.shizuku.manager.MainActivity
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.activation.ActivationRunner
import moe.shizuku.manager.adb.AdbPairingService
import moe.shizuku.manager.adb.AdbPairingState
import moe.shizuku.manager.app.AppActivity
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.dhizuku.DhizukuOwnershipTransfer
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.dhizuku.DhizukuTransferResult
import moe.shizuku.manager.starter.ServiceStartHelper
import moe.shizuku.manager.starter.Starter
import moe.shizuku.manager.ui.glass.GlassWindow
import moe.shizuku.manager.ui.style.UiStyle
import moe.shizuku.manager.ui.theme.setShizakoContent
import moe.shizuku.manager.utils.EnvironmentUtils
import rikka.core.util.ResourceUtils
import rikka.material.app.LocaleDelegate
import rikka.shizuku.Shizuku
import java.util.Locale

/**
 * 首次启动引导（**全面重构 · Compose 版**）。
 *
 * 八页 / 六步：欢迎 → 免责声明 → 语言 → 外观（MD3 / 玻璃 / Miuix + 深色模式）
 * → 权限准备 → 激活方式 → 叫醒她（真激活）→ 完成。
 * 权限准备必须实际生效后才能继续，但允许用户明确跳过；其余步骤仍不允许跳过。
 * 界面全部在 [SetupScreen] 里（Compose + 多种界面风格）。
 *
 * 本类只干四件事：
 * 1. 持有全部页面状态（Compose 侧直接读，改了立刻重组）；
 * 2. 把设置写进和「调教设置」同一套偏好（语言 / 风格 / 深色 / 启动方式，两边永远一致）；
 * 3. 干真活：Root / 无线调试（含现场配对）/ 电脑 ADB / Dhizuku 设备所有者；
 * 4. 负责重建（语言 / 深色 / 黑色夜间 / 系统取色）时把当前步骤保住。
 */
class SetupActivity : AppActivity() {

    companion object {
        private const val KEY_STEP = "setup_step"
        private const val KEY_DISCLAIMER_AGREED = "setup_disclaimer_agreed"
        private const val KEY_NOTIFICATION_REQUEST_ATTEMPTED =
            "setup_notification_request_attempted"
        private const val KEY_PENDING_NOTIFICATION_REQUEST =
            "setup_pending_notification_request"

        /** 连点保护窗口：一次切页动画内不再接受新的切页请求（和底栏切页的合并窗口同一思路）。 */
        private const val NAV_LOCK_MS = 360L

        /**
         * Dhizuku 激活是否正在进行。
         *
         * 必须是**进程级**的：旋转屏幕会重建 Activity，页面状态 `activatingDhizuku` 会复位，
         * 只靠它就会出现「转个屏按钮又能点了」→ 同一条 `dpm set-device-owner` 并发跑两次。
         */
        @Volatile
        private var dhizukuActivationInFlight = false

        private enum class NotificationRequestOrigin {
            NONE,
            PAIRING,
            SETUP_PERMISSIONS,
        }
    }

    // ---------- 页面状态（Compose 直接读这些可变状态） ----------

    private var step by mutableStateOf(SetupStep.WELCOME)
    private var disclaimerAgreed by mutableStateOf(false)
    private var shizukuRunning by mutableStateOf(false)
    private var dhizukuActive by mutableStateOf(false)
    /** 设置里的「Dhizuku 模式」总开关：关掉后本页的 Dhizuku 按钮要置灰，而不是点了没反应。 */
    private var dhizukuModeEnabled by mutableStateOf(true)
    private var dhizukuExternalOwnerLabel by mutableStateOf<String?>(null)
    private var dhizukuTransferSupported by mutableStateOf(false)
    private var activatingDhizuku by mutableStateOf(false)
    /** 缺了这个 mutableStateOf，方法卡点了 UI 不刷新（表现为「点不了」）——已修。 */
    private var preferredMethod by mutableStateOf(ShizukuSettings.StartMethod.UNSET)
    private var paired by mutableStateOf(false)
    private var canAutoAdb by mutableStateOf(false)
    private var notificationsAllowed by mutableStateOf(true)
    private var batteryOptimizationIgnored by mutableStateOf(false)
    /** ROM 私有后台页只用于人工检查，不参与可自动检测权限的放行判定。 */
    private val vendorBackgroundSettingsAvailable by lazy {
        VendorBackgroundSettings.isAvailable(this)
    }
    private var nightMode by mutableIntStateOf(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    private var blackNight by mutableStateOf(false)
    private var systemColor by mutableStateOf(true)

    /** 切页锁：防止连点把转场叠成一团 */
    private var navLockUntil = 0L

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { refreshStates() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { refreshStates() }
    }

    /** 通知权限结果回来后要继续的动作。只能有一个，避免配对和权限页互相抢回调。 */
    private var pendingNotificationRequest = NotificationRequestOrigin.NONE

    /** 本次引导是否已弹过 Android 13+ 的运行时通知授权。被永久拒绝后改走系统设置。 */
    private var notificationRequestAttempted = false

    /**
     * Android 13+ 的 POST_NOTIFICATIONS 运行时授权。
     *
     * 配对流程要靠一条**带输入框的通知**把配对码送进来，所以没有这个权限就配不成。
     * 配对页与首次引导权限页共用。授权后按 [pendingNotificationRequest] 继续原动作：
     * 配对就地继续；权限页则继续申请电池优化白名单。
     */
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsAllowed = granted || isNotificationEnabled()
        val origin = pendingNotificationRequest
        pendingNotificationRequest = NotificationRequestOrigin.NONE
        when (origin) {
            NotificationRequestOrigin.PAIRING -> if (granted) {
                startWirelessPairing()
            } else if (!notificationsAllowed) {
                Toast.makeText(this, R.string.setup_wadb_need_notification, Toast.LENGTH_LONG).show()
                openNotificationSettings()
            }
            NotificationRequestOrigin.SETUP_PERMISSIONS -> {
                refreshStates()
                if (!isFinishing && !isDestroyed && !batteryOptimizationIgnored) {
                    requestBatteryOptimizationExemption()
                }
            }
            NotificationRequestOrigin.NONE -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = ShizukuSettings.getPreferences()
        val restoredOrdinal = SetupProgressPolicy.resolveInitialStepOrdinal(
            persistedOrdinal = if (prefs.contains(SetupProgressPolicy.PREF_STEP)) {
                prefs.getInt(SetupProgressPolicy.PREF_STEP, 0)
            } else {
                null
            },
            bundleOrdinal = savedInstanceState?.getInt(KEY_STEP),
            stepCount = SetupStep.entries.size,
        )
        step = SetupStep.entries[restoredOrdinal]
        disclaimerAgreed = SetupProgressPolicy.resolveInitialAgreed(
            persistedAgreed = if (prefs.contains(SetupProgressPolicy.PREF_AGREED)) {
                prefs.getBoolean(SetupProgressPolicy.PREF_AGREED, false)
            } else {
                null
            },
            bundleAgreed = savedInstanceState?.getBoolean(KEY_DISCLAIMER_AGREED),
        )
        notificationRequestAttempted = savedInstanceState?.getBoolean(
            KEY_NOTIFICATION_REQUEST_ATTEMPTED,
            false,
        ) ?: false
        pendingNotificationRequest = NotificationRequestOrigin.entries.getOrNull(
            savedInstanceState?.getInt(KEY_PENDING_NOTIFICATION_REQUEST, 0) ?: 0,
        ) ?: NotificationRequestOrigin.NONE

        refreshStates()
        detectDefaultMethodIfNeeded()

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)

        // 返回键 = 上一步；已经在第一页就退出（下次进来还在引导）
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (step != SetupStep.WELCOME) navigateBack() else finish()
            }
        })

        // 用 ComposeView + setContentView（本项目没有引入 activity-compose，ComposeView 是零依赖做法）
        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        setContentView(composeView)

        composeView.setShizakoContent {
            SetupFlow(
                state = SetupUiState(
                    step = step,
                    disclaimerAgreed = disclaimerAgreed,
                    shizukuRunning = shizukuRunning,
                    dhizukuActive = dhizukuActive,
                    dhizukuModeEnabled = dhizukuModeEnabled,
                    externalDhizukuOwnerLabel = dhizukuExternalOwnerLabel,
                    dhizukuTransferSupported = dhizukuTransferSupported,
                    activatingDhizuku = activatingDhizuku,
                    preferredMethod = preferredMethod,
                    paired = paired,
                    canAutoAdb = canAutoAdb,
                    notificationsAllowed = notificationsAllowed,
                    batteryOptimizationIgnored = batteryOptimizationIgnored,
                    vendorBackgroundSettingsAvailable = vendorBackgroundSettingsAvailable,
                    nightMode = nightMode,
                    blackNight = blackNight,
                    systemColor = systemColor,
                ),
                onBack = { navigateBack() },
                onNext = { navigateNext() },
                onAgreeChange = { agreed -> updateDisclaimerAgreed(agreed) },
                onSelectLanguage = { tag -> applyLanguage(tag) },
                onSelectUiStyle = { style -> applyUiStyle(style) },
                onSelectNightMode = { mode -> applyNightMode(mode) },
                onToggleBlackNight = { enabled -> applyBlackNight(enabled) },
                onToggleSystemColor = { enabled -> applySystemColor(enabled) },
                onSelectMethod = { method ->
                    ShizukuSettings.setPreferredStartMethod(method)
                    preferredMethod = method
                },
                onStartRoot = { startWithRoot() },
                onStartWireless = { startWithWireless() },
                onStartPairing = { startWirelessPairing() },
                onOpenDeveloperOptions = { openDeveloperOptions() },
                onOpenNotificationSettings = { openNotificationSettings() },
                onOpenBatteryOptimizationSettings = { openBatteryOptimizationSettings() },
                onOpenVendorBackgroundSettings = { openVendorBackgroundSettings() },
                onRequestPermissions = { requestMissingSetupPermissions() },
                onSkipPermissions = { skipPermissions() },
                onViewCommand = { showAdbCommand() },
                onActivateDhizuku = { activateDhizuku() },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP, step.ordinal)
        outState.putBoolean(KEY_DISCLAIMER_AGREED, disclaimerAgreed)
        outState.putBoolean(KEY_NOTIFICATION_REQUEST_ATTEMPTED, notificationRequestAttempted)
        outState.putInt(KEY_PENDING_NOTIFICATION_REQUEST, pendingNotificationRequest.ordinal)
    }

    override fun onResume() {
        super.onResume()
        // 从系统设置 / 配对流程回来时，状态可能已经变了
        refreshStates()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
    }

    // ---------- 状态刷新 ----------

    private fun refreshStates() {
        shizukuRunning = Shizuku.pingBinder()
        dhizukuActive = DhizukuSettings.isActive(this)
        dhizukuModeEnabled = DhizukuSettings.isModeEnabled()
        dhizukuExternalOwnerLabel =
            DhizukuOwnershipTransfer.findExternalDeviceOwner(this)?.label
        dhizukuTransferSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        // 激活可能在旋转前就开始了：重建后要把转圈状态接回来，否则按钮会「复活」
        activatingDhizuku = dhizukuActivationInFlight
        preferredMethod = ShizukuSettings.getPreferredStartMethod()
        // 认「配对成功」的记录，而不是「本地有没有密钥」：密钥在配对一开始就会生成，
        // 用它判断会让一次失败的配对也显示成「已配对」
        paired = runCatching {
            AdbPairingState.isPaired(ShizukuSettings.getPreferences())
        }.getOrDefault(false)
        canAutoAdb = ServiceStartHelper.canAdbAutoStart(this)
        notificationsAllowed = isNotificationEnabled()
        batteryOptimizationIgnored =
            (getSystemService(POWER_SERVICE) as? PowerManager)
                ?.isIgnoringBatteryOptimizations(packageName) == true
        nightMode = ShizukuSettings.getNightMode()
        blackNight = ThemeHelper.isBlackNightTheme(this)
        systemColor = ThemeHelper.isUsingSystemColor()
    }

    /** 启动方式的默认值：有 root 就 root，Android 11+ 默认无线调试，否则电脑 ADB。 */
    private fun detectDefaultMethodIfNeeded() {
        if (preferredMethod != ShizukuSettings.StartMethod.UNSET) return
        val detected = when {
            EnvironmentUtils.isRooted() -> ShizukuSettings.StartMethod.ROOT
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> ShizukuSettings.StartMethod.WIRELESS_ADB
            else -> ShizukuSettings.StartMethod.COMPUTER_ADB
        }
        ShizukuSettings.setPreferredStartMethod(detected)
        preferredMethod = detected
    }

    // ---------- 步骤导航 ----------

    private fun markNav() {
        navLockUntil = SystemClock.uptimeMillis() + NAV_LOCK_MS
    }

    private fun canNav(): Boolean = SystemClock.uptimeMillis() >= navLockUntil

    private fun navigateBack() {
        if (step == SetupStep.WELCOME) return
        // 注意：返回**不受**导航锁限制 —— 锁是为了防止连点把切页动画叠成一团，
        // 但用户按返回键时被锁吞掉会显得「按了没反应」。这里只置锁、不查锁。
        markNav()
        updateStep(SetupStep.entries[step.ordinal - 1])
    }

    private fun navigateNext() {
        if (!canNav()) return
        when (step) {
            SetupStep.DISCLAIMER -> if (!disclaimerAgreed) return else advance()
            SetupStep.PERMISSIONS -> {
                refreshStates()
                if (!SetupPermissionPolicy.canContinue(currentPermissionStatus())) {
                    Toast.makeText(
                        this,
                        R.string.setup_permissions_incomplete,
                        Toast.LENGTH_LONG,
                    ).show()
                    return
                }
                advance()
            }
            SetupStep.FINISH -> finishSetup()
            else -> advance()
        }
    }

    /** 权限页的“跳过”只跳过当前两项权限，不绕过免责声明或后续激活步骤。 */
    private fun skipPermissions() {
        if (step != SetupStep.PERMISSIONS || !canNav()) return
        markNav()
        updateStep(SetupStep.entries[step.ordinal + 1])
        refreshStates()
    }

    private fun advance() {
        markNav()
        updateStep(SetupStep.entries[step.ordinal + 1])
        refreshStates()
    }

    /** 实时持久化当前步骤：保证强停或最近任务划掉重开后不丢失进度（#37）。 */
    private fun updateStep(target: SetupStep) {
        step = target
        ShizukuSettings.getPreferences().edit()
            .putInt(SetupProgressPolicy.PREF_STEP, target.ordinal)
            .apply()
    }

    private fun updateDisclaimerAgreed(agreed: Boolean) {
        disclaimerAgreed = agreed
        ShizukuSettings.getPreferences().edit()
            .putBoolean(SetupProgressPolicy.PREF_AGREED, agreed)
            .apply()
    }

    private fun finishSetup() {
        ShizukuSettings.getPreferences().edit()
            .remove(SetupProgressPolicy.PREF_STEP)
            .remove(SetupProgressPolicy.PREF_AGREED)
            .apply()
        ShizukuSettings.setSetupCompleted(true)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    // ---------- 各步设置项的写入（和「调教设置」同一套偏好） ----------

    private fun applyUiStyle(style: String) {
        if (ThemeHelper.getUiStyle() == style) return
        ShizukuSettings.getPreferences().edit()
            .putString(ThemeHelper.KEY_UI_STYLE, style)
            .apply()
        // 运行时状态：Compose 页面 / 调色板按新风格重组
        UiStyle.apply(style)
        // Miuix 的 16dp 形状 / 中性色、Glass 的透明页面与卡片样式全都写在 XML 主题 Overlay 里，
        // 只在 Activity 创建时解析 —— 不重建的话引导页会停留在旧主题配色与旧 View 样式，
        // 和完成引导后进入主界面的样子不一致。和设置页切换风格一样重建一次。
        recreate()
    }

    private fun applyLanguage(tag: String) {
        // 点当前已选的语言不该重建：白闪一下，还会把本页动画与倒计时重来一遍
        if (ShizukuSettings.getPreferences()
                .getString(ShizukuSettings.LANGUAGE, "SYSTEM") == tag
        ) {
            return
        }
        ShizukuSettings.getPreferences().edit()
            .putString(ShizukuSettings.LANGUAGE, tag)
            .apply()
        LocaleDelegate.defaultLocale = if ("SYSTEM" == tag) {
            LocaleDelegate.systemLocale
        } else {
            Locale.forLanguageTag(tag)
        }
        recreate()
    }

    private fun applyNightMode(mode: Int) {
        ShizukuSettings.getPreferences().edit()
            .putInt(ShizukuSettings.NIGHT_MODE, mode)
            .apply()
        nightMode = mode
        // 真的发生变化时系统会重建本 Activity；勾选状态从状态字段恢复
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun applyBlackNight(enabled: Boolean) {
        ShizukuSettings.getPreferences().edit()
            .putBoolean(ThemeHelper.KEY_BLACK_NIGHT_THEME, enabled)
            .apply()
        blackNight = enabled
        if (ResourceUtils.isNightMode(resources.configuration)) recreate()
    }

    private fun applySystemColor(enabled: Boolean) {
        ShizukuSettings.getPreferences().edit()
            .putBoolean(ThemeHelper.KEY_USE_SYSTEM_COLOR, enabled)
            .apply()
        systemColor = enabled
        recreate()
    }

    // ---------- 首次引导权限 ----------

    private fun currentPermissionStatus() = SetupPermissionStatus(
        notificationsAllowed = notificationsAllowed,
        batteryOptimizationIgnored = batteryOptimizationIgnored,
    )

    private fun requestMissingSetupPermissions() {
        if (step != SetupStep.PERMISSIONS) return
        refreshStates()
        when (SetupPermissionPolicy.nextMissing(currentPermissionStatus())) {
            SetupPermission.NOTIFICATIONS -> requestSetupNotificationPermission()
            SetupPermission.BATTERY_OPTIMIZATION -> requestBatteryOptimizationExemption()
            null -> Unit
        }
    }

    private fun requestSetupNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (!notificationRequestAttempted) {
                notificationRequestAttempted = true
                pendingNotificationRequest =
                    NotificationRequestOrigin.SETUP_PERMISSIONS
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                // 已拒绝或选择“不再询问”：重复 launch 不会再弹，直接给系统设置入口。
                openNotificationSettings()
            }
            return
        }

        // 低于 Android 13，或运行时权限已给但应用/配对通知渠道被关闭。
        openNotificationSettings()
    }

    private fun requestBatteryOptimizationExemption() {
        val powerManager = getSystemService(POWER_SERVICE) as? PowerManager
        if (powerManager == null) {
            Toast.makeText(
                this,
                R.string.setup_permissions_battery_unavailable,
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            batteryOptimizationIgnored = true
            return
        }

        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        try {
            startActivity(direct)
        } catch (_: Throwable) {
            // 部分 ROM 不允许直接按包名申请，退回到白名单列表让用户手动选择。
            openBatteryOptimizationSettings()
        }
    }

    /** 权限行的点击入口：打开系统的电池优化白名单设置页。 */
    private fun openBatteryOptimizationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Throwable) {
            Log.e(AppConstants.TAG, "open battery optimization settings", e)
            openAppDetailsSettingsOrWarn()
        }
    }

    /**
     * ROM 后台限制通常是自启动/后台活动，不属于标准电池优化，也无法可靠读取状态。
     * 只有能够解析到厂商入口时才展示；跳转失败则退回应用信息页。
     */
    private fun openVendorBackgroundSettings() {
        if (VendorBackgroundSettings.open(this)) return
        Toast.makeText(
            this,
            R.string.setup_permissions_vendor_fallback,
            Toast.LENGTH_LONG,
        ).show()
        openAppDetailsSettingsOrWarn()
    }

    private fun openAppDetailsSettingsOrWarn() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            data = Uri.parse("package:$packageName")
        }
        try {
            startActivity(intent)
        } catch (e: Throwable) {
            Log.e(AppConstants.TAG, "open app details settings", e)
            openGeneralSettingsOrWarn()
        }
    }

    private fun openGeneralSettingsOrWarn() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (e: Throwable) {
            Log.e(AppConstants.TAG, "open general settings", e)
            Toast.makeText(
                this,
                R.string.setup_permissions_settings_unavailable,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // ---------- 激活动作（真做事） ----------

    private fun startWithRoot() {
        if (Shizuku.pingBinder()) {
            refreshStates()
            return
        }
        ServiceStartHelper.startRoot { ok ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(
                    this,
                    if (ok) R.string.setup_activate_started else R.string.setup_activate_failed,
                    Toast.LENGTH_SHORT,
                ).show()
                refreshStates()
            }
        }
    }

    private fun startWithWireless() {
        if (Shizuku.pingBinder()) {
            refreshStates()
            return
        }
        if (!canAutoAdb && !paired) {
            // 还没配对：直接进入配对流程，而不是弹一个死路提示
            startWirelessPairing()
            return
        }
        // 已配对、但无线调试没开、又没能力自动开（Android 13 以下拿不到 WRITE_SECURE_SETTINGS）：
        // 这种情况下 startAdb 是真的连不上，不能先弹一个「已启动」骗人（旧版就是这么做的，
        // 结果 11/12 上用户点了完全没反应）。TCP 模式例外 —— 那条路不依赖无线调试。
        if (!canAutoAdb && !ShizukuSettings.isTcpMode() && !isWirelessDebuggingOn()) {
            Toast.makeText(this, R.string.setup_wadb_need_wireless, Toast.LENGTH_LONG).show()
            openDeveloperOptions()
            return
        }
        // 只说「正在启动…」，不要提前报成功：真正的成功判据是 binder 回来（状态行会刷新）。
        // 旧文案是「已启动」，失败时就会出现「已启动」+ 状态行「未运行」的自相矛盾。
        Toast.makeText(this, R.string.activation_toast_starting, Toast.LENGTH_SHORT).show()
        ServiceStartHelper.startAdb(this) {
            runOnUiThread { if (!isFinishing && !isDestroyed) refreshStates() }
        }
    }

    /** 无线调试开关当前是否打开。`Settings.Global` 任何应用都可读，失败按「没开」处理。 */
    private fun isWirelessDebuggingOn(): Boolean = runCatching {
        Settings.Global.getInt(contentResolver, "adb_wifi_enabled", 0) == 1
    }.getOrDefault(false)

    /**
     * 进入 ADB 配对流程：和「配对教程」页同一套做法 ——
     * 通知可用就启动 [AdbPairingService]（前台服务 + 带 RemoteInput 的通知），
     * 用户在系统配对对话框拿到配对码后从通知栏输入，配对成功后服务会自动启动。
     */
    private fun startWirelessPairing() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        // 13+ 通知要运行时授权：就地申请，授权后回调里会自动接着往下走
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationRequest = NotificationRequestOrigin.PAIRING
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        if (!notificationsAllowed) {
            Toast.makeText(this, R.string.setup_wadb_need_notification, Toast.LENGTH_LONG).show()
            openNotificationSettings()
            return
        }

        val intent = AdbPairingService.startIntent(this)
        try {
            startForegroundService(intent)
            Toast.makeText(this, R.string.setup_wadb_pairing_started, Toast.LENGTH_LONG).show()
        } catch (e: Throwable) {
            Log.e(AppConstants.TAG, "startForegroundService", e)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                val mode = getSystemService(AppOpsManager::class.java)
                    .noteOpNoThrow(
                        "android:start_foreground",
                        android.os.Process.myUid(),
                        packageName,
                        null,
                        null,
                    )
                if (mode == AppOpsManager.MODE_ERRORED) {
                    // 原来这里是一句硬编码英文（还带情绪），既没翻译也不给用户出路
                    Toast.makeText(
                        this,
                        R.string.setup_wadb_fgs_denied,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                startService(intent)
            }
        }
    }

    private fun openDeveloperOptions() {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // 部分厂商 ROM（ColorOS / MIUI / OriginOS）会抛 SecurityException
            e.printStackTrace()
        }
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        try {
            startActivity(intent)
        } catch (e: Throwable) {
            Log.e(AppConstants.TAG, "open notification settings", e)
            openAppDetailsSettingsOrWarn()
        }
    }

    private fun showAdbCommand() {
        val command = Starter.adbCommand
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.setup_activate_view_command)
            .setMessage(
                rikka.html.text.HtmlCompat.fromHtml(
                    getString(R.string.home_adb_dialog_view_command_message, command),
                ),
            )
            .setPositiveButton(R.string.home_adb_dialog_view_command_copy_button) { _, _ ->
                if (rikka.core.util.ClipboardUtils.put(this, command)) {
                    Toast.makeText(
                        this,
                        getString(R.string.toast_copied_to_clipboard, command),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { GlassWindow.applyIfGlass(it) }
    }

    private fun activateDhizuku() {
        // 「Dhizuku 模式」在设置里被关掉时，引导页也不该再放行激活
        if (!DhizukuSettings.isModeEnabled()) {
            Toast.makeText(this, R.string.dhizuku_mode_off_toast, Toast.LENGTH_SHORT).show()
            return
        }
        if (activatingDhizuku || dhizukuActivationInFlight) return
        val externalOwner = DhizukuOwnershipTransfer.findExternalDeviceOwner(this)
        if (externalOwner != null) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                Toast.makeText(
                    this,
                    R.string.dhizuku_transfer_unsupported,
                    Toast.LENGTH_LONG,
                ).show()
                return
            }
            dhizukuActivationInFlight = true
            activatingDhizuku = true
            Thread {
                val result = DhizukuOwnershipTransfer.transfer(this, externalOwner)
                runOnUiThread {
                    if (isFinishing || isDestroyed) {
                        dhizukuActivationInFlight = false
                        return@runOnUiThread
                    }
                    dhizukuActivationInFlight = false
                    activatingDhizuku = false
                    refreshStates()
                    when (result) {
                        DhizukuTransferResult.Success -> Toast.makeText(
                            this,
                            R.string.dhizuku_transfer_success,
                            Toast.LENGTH_LONG,
                        ).show()
                        is DhizukuTransferResult.Failure -> Toast.makeText(
                            this,
                            getString(
                                R.string.home_dhizuku_activate_failed,
                                getString(DhizukuOwnershipTransfer.messageRes(result)),
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }.start()
            return
        }
        if (!Shizuku.pingBinder()) {
            Toast.makeText(this, R.string.setup_activate_dhizuku_not_running, Toast.LENGTH_LONG).show()
            return
        }
        dhizukuActivationInFlight = true
        activatingDhizuku = true

        Thread {
            val result = ActivationRunner.run(DhizukuSettings.setDeviceOwnerCommand)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    dhizukuActivationInFlight = false
                    return@runOnUiThread
                }
                dhizukuActivationInFlight = false
                activatingDhizuku = false
                refreshStates()
                val active = DhizukuSettings.isActive(this)
                if (result.success || active) {
                    Toast.makeText(this, R.string.setup_activate_dhizuku_success, Toast.LENGTH_LONG).show()
                } else {
                    // 带上失败原因的首行 —— 只报「激活失败」等于让人干瞪眼（激活页那边就是这么做的）
                    val reason = result.output.lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        .orEmpty()
                        .ifBlank { getString(R.string.setup_activate_dhizuku_failed) }
                    Toast.makeText(
                        this,
                        getString(R.string.home_dhizuku_activate_failed, reason),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    // ---------- 通知可用性（和配对教程页同一判断） ----------

    private fun isNotificationEnabled(): Boolean {
        val nm = getSystemService(NotificationManager::class.java) ?: return true
        if (!nm.areNotificationsEnabled()) return false
        // getNotificationChannel 是 **API 26+** 的方法，而本模块 minSdk = 24：
        // 在 Android 7.x 上通知渠道还不存在，无条件调用会直接 NoSuchMethodError。
        // 这里又是 onCreate 的必经路径 —— 不挡的话，7.x 一进引导页就闪退，
        // 而没走完引导就永远被 MainActivity 重定向回来，等于整个 App 打不开。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val channel = nm.getNotificationChannel(AdbPairingService.notificationChannel)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }
}
