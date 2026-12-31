package moe.shizuku.manager;

import android.app.ActivityThread;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

import java.lang.annotation.Retention;
import java.util.Locale;

import moe.shizuku.manager.utils.EmptySharedPreferencesImpl;
import moe.shizuku.manager.utils.EnvironmentUtils;
import moe.shizuku.manager.receiver.BootCompleteReceiver;

import static java.lang.annotation.RetentionPolicy.SOURCE;

public class ShizukuSettings {

    public static final String NAME = "settings";
    public static final String NIGHT_MODE = "night_mode";
    public static final String LANGUAGE = "language";
    public static final String KEEP_START_ON_BOOT = "start_on_boot";
    public static final String SETUP_COMPLETED = "setup_completed";
    public static final String PREFERRED_START_METHOD = "preferred_start_method";
    public static final String HIGH_REFRESH_RATE = "high_refresh_rate";
    public static final String WATCHDOG_ENABLED = "watchdog_enabled";
    public static final String AUTO_UPDATE = "auto_update";

    /** Keep adbd's classic TCP port in persist.adb.tcp.port so it survives a reboot. */
    public static final String PERSIST_ADB_PORT = "persist_adb_port";

    /** 开机后自动关掉 USB 调试（照搬 Shevery：ADB 启动过 Shizuku 之后把口子关上更安全） */
    public static final String AUTO_DISABLE_USB_DEBUGGING = "auto_disable_usb_debugging";

    /** 持久 TCP 模式：把 ADB 切到本机 5555，断网也能直接连回来（照搬 Shevery）。 */
    public static final String TCP_MODE = "tcp_mode";

    /** Dhizuku（Device Owner）模式总开关：关掉后不再对外提供 Dhizuku 特权，相关入口也不再显示。 */
    public static final String DHIZUKU_ENABLED = "dhizuku_enabled";

    /** 上次启动用的 ADB 端口（TCP 模式直连的候选）。 */
    public static final String LAST_ADB_PORT = "last_adb_port";

    /** 用户对“启用持久 TCP 模式？”提示选择了不再提醒。 */
    public static final String SUPPRESS_TCP_MODE_PROMPT = "suppress_tcp_mode_prompt";

    private static SharedPreferences sPreferences;

    public static SharedPreferences getPreferences() {
        return sPreferences;
    }

    @NonNull
    private static Context getSettingsStorageContext(@NonNull Context context) {
        Context storageContext;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            storageContext = context.createDeviceProtectedStorageContext();
        } else {
            storageContext = context;
        }

        storageContext = new ContextWrapper(storageContext) {
            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                try {
                    return super.getSharedPreferences(name, mode);
                } catch (IllegalStateException e) {
                    // SharedPreferences in credential encrypted storage are not available until after user is unlocked
                    return new EmptySharedPreferencesImpl();
                }
            }
        };

        return storageContext;
    }

    public static void initialize(Context context) {
        if (sPreferences == null) {
            sPreferences = getSettingsStorageContext(context)
                    .getSharedPreferences(NAME, Context.MODE_PRIVATE);
        }
    }

    @IntDef({
            LaunchMethod.UNKNOWN,
            LaunchMethod.ROOT,
            LaunchMethod.ADB,
            LaunchMethod.SYSTEM,
    })
    @Retention(SOURCE)
    public @interface LaunchMethod {
        int UNKNOWN = -1;
        int ROOT = 0;
        int ADB = 1;
        int SYSTEM = 2;
    }

    @LaunchMethod
    public static int getLastLaunchMode() {
        return getPreferences().getInt("mode", LaunchMethod.UNKNOWN);
    }

    public static void setLastLaunchMode(@LaunchMethod int method) {
        getPreferences().edit().putInt("mode", method).apply();
    }

    /**
     * Whether the user asked for a one-shot service start after boot.
     *
     * This is deliberately independent of the watchdog. The preference is the source
     * of truth; the receiver enabled state is only its manifest-level projection.
     */
    public static boolean isStartOnBootEnabled() {
        return getPreferences().getBoolean(KEEP_START_ON_BOOT, true);
    }

    /**
     * Older builds stored this toggle only in the manifest component state. Carry
     * that choice into the preference once, so upgrading does not silently turn a
     * receiver the user disabled back on.
     */
    public static void migrateStartOnBoot(@NonNull Context context) {
        if (getPreferences().contains(KEEP_START_ON_BOOT)) return;
        ComponentName receiver = new ComponentName(context.getPackageName(), BootCompleteReceiver.class.getName());
        boolean enabled = context.getPackageManager().getComponentEnabledSetting(receiver)
                != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        getPreferences().edit().putBoolean(KEEP_START_ON_BOOT, enabled).apply();
    }

    public static void setStartOnBootEnabled(boolean enabled) {
        getPreferences().edit().putBoolean(KEEP_START_ON_BOOT, enabled).apply();
    }

    /**
     * Keep the boot receiver registered regardless of the one-shot start preference.
     *
     * The same broadcast is how an independently enabled watchdog returns after a
     * reboot; disabling the component with the start-on-boot switch coupled the two
     * features and left the watchdog unable to start.
     */
    public static void updateBootReceiver(@NonNull Context context) {
        ComponentName receiver = new ComponentName(context.getPackageName(), BootCompleteReceiver.class.getName());
        context.getPackageManager().setComponentEnabledSetting(
                receiver,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
    }

    public static boolean isPersistAdbPortEnabled() {
        return getPreferences().getBoolean(PERSIST_ADB_PORT, false);
    }

    public static void setPersistAdbPortEnabled(boolean enabled) {
        getPreferences().edit().putBoolean(PERSIST_ADB_PORT, enabled).apply();
    }

    /** 默认开启（2026-09-14 起）：激活完自动把 ADB 切到本机 TCP 5555，免网络也能直连回来。 */
    public static boolean isTcpMode() {
        return getPreferences().getBoolean(TCP_MODE, true);
    }

    public static void setTcpMode(boolean enabled) {
        getPreferences().edit().putBoolean(TCP_MODE, enabled).apply();
    }

    public static boolean isTcpModePromptSuppressed() {
        return getPreferences().getBoolean(SUPPRESS_TCP_MODE_PROMPT, false);
    }

    public static void setTcpModePromptSuppressed(boolean suppressed) {
        getPreferences().edit().putBoolean(SUPPRESS_TCP_MODE_PROMPT, suppressed).apply();
    }

    public static int getLastAdbPort() {
        return getPreferences().getInt(LAST_ADB_PORT, -1);
    }

    public static void setLastAdbPort(int port) {
        getPreferences().edit().putInt(LAST_ADB_PORT, port).apply();
    }

    /**
     * Whether activities should request the display's highest refresh rate.
     * Defaults to true (the historical behavior).
     */
    public static boolean isHighRefreshRateEnabled() {
        return getPreferences().getBoolean(HIGH_REFRESH_RATE, true);
    }

    public static boolean isWatchdogEnabled() {
        // 默认开启（2026-09-14 起）：后台保活 + 崩溃/被杀自动拉回，通知上有「杀后台」按钮
        return getPreferences().getBoolean(WATCHDOG_ENABLED, true);
    }

    /**
     * Dhizuku 模式是否启用，默认开启（保持既有行为）。
     *
     * 注意这是**软开关**：它只让 Dhizuku 不再对外提供特权、入口不再显示，
     * **不会**撤销 Device Owner 身份 —— 撤销走 DhizukuSettings.clearDeviceOwner()
     * （App 以设备所有者身份调 clearDeviceOwnerApp；adb 的 remove-active-admin
     * 对非 testOnly 的 admin 无效，见 issue #12/#13）。
     */
    public static boolean isDhizukuEnabled() {
        return getPreferences().getBoolean(DHIZUKU_ENABLED, true);
    }

    public static void setDhizukuEnabled(boolean enabled) {
        getPreferences().edit().putBoolean(DHIZUKU_ENABLED, enabled).apply();
    }

    public static boolean isAutoUpdateEnabled() {
        return getPreferences().getBoolean(AUTO_UPDATE, true);
    }

    @AppCompatDelegate.NightMode
    public static int getNightMode() {
        int defValue = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (EnvironmentUtils.isWatch(ActivityThread.currentActivityThread().getApplication())) {
            defValue = AppCompatDelegate.MODE_NIGHT_YES;
        }
        int value = getPreferences().getInt(NIGHT_MODE, defValue);
        if (value == AppCompatDelegate.MODE_NIGHT_NO
                || value == AppCompatDelegate.MODE_NIGHT_YES
                || value == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
            return value;
        }
        // 损坏 / 旧版本写入的未知值（如 0 = MODE_NIGHT_UNSPECIFIED）按默认处理：
        // 否则设置页的分段控件找不到匹配项，会错误地高亮第一项。
        return defValue;
    }

    /**
     * 保存深浅色模式。
     *
     * 设置页以前只调 {@link AppCompatDelegate#setDefaultNightMode(int)}，**没写偏好** ——
     * 那个调用只影响当前进程，重建之后 {@link #getNightMode()} 还是旧值，
     * 外观页的滑块就"弹回跟随系统"。写偏好这一步不能省（和设置向导里一致）。
     */
    public static void setNightMode(@AppCompatDelegate.NightMode int mode) {
        getPreferences().edit().putInt(NIGHT_MODE, mode).apply();
    }

    /** 开机自动关闭 USB 调试 */
    public static boolean getAutoDisableUsbDebugging() {
        return getPreferences().getBoolean(AUTO_DISABLE_USB_DEBUGGING, false);
    }

    public static void setAutoDisableUsbDebugging(boolean enabled) {
        getPreferences().edit().putBoolean(AUTO_DISABLE_USB_DEBUGGING, enabled).apply();
    }

    public static Locale getLocale() {
        String tag = getPreferences().getString(LANGUAGE, null);
        if (TextUtils.isEmpty(tag) || "SYSTEM".equals(tag)) {
            return Locale.getDefault();
        }
        // 中文按文字分：老版本存的 zh-CN / zh-TW 迁到 zh-Hans / zh-Hant 后写回，
        // 免得设置里那个单选列表选中项对不上（列表用的是新标签）
        String normalized = moe.shizuku.manager.utils.LanguageNames.normalize(tag);
        if (!normalized.equals(tag)) {
            getPreferences().edit().putString(LANGUAGE, normalized).apply();
        }
        return Locale.forLanguageTag(normalized);
    }

    /**
     * Whether the user has finished (or skipped) the first-launch setup wizard.
     */
    public static boolean isSetupCompleted() {
        return getPreferences().getBoolean(SETUP_COMPLETED, false);
    }

    public static void setSetupCompleted(boolean completed) {
        getPreferences().edit().putBoolean(SETUP_COMPLETED, completed).apply();
    }

    /**
     * Start method picked in the setup wizard. The home page orders its
     * "start" cards accordingly so the preferred one comes first.
     */
    @StartMethod
    public static int getPreferredStartMethod() {
        return getPreferences().getInt(PREFERRED_START_METHOD, StartMethod.UNSET);
    }

    public static void setPreferredStartMethod(@StartMethod int method) {
        getPreferences().edit().putInt(PREFERRED_START_METHOD, method).apply();
    }

    @IntDef({
            StartMethod.UNSET,
            StartMethod.WIRELESS_ADB,
            StartMethod.ROOT,
            StartMethod.COMPUTER_ADB,
    })
    @Retention(SOURCE)
    public @interface StartMethod {
        int UNSET = 0;
        int WIRELESS_ADB = 1;
        int ROOT = 2;
        int COMPUTER_ADB = 3;
    }
}
