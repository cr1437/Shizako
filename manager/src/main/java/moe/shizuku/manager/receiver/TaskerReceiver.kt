package moe.shizuku.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import moe.shizuku.manager.AppConstants
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.activation.ActivationRunner
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.fdroid.FdroidBuild
import moe.shizuku.manager.starter.ServiceStartHelper
import rikka.shizuku.Shizuku

/**
 * Broadcast receiver for automation apps (Tasker, MacroDroid, etc.).
 *
 * Supported actions:
 *   com.churan.shizako.action.START            — start with the last-used launch mode
 *   com.churan.shizako.action.STOP             — stop the Shizuku service
 *   com.churan.shizako.action.START_ROOT       — start with root
 *   com.churan.shizako.action.START_ADB        — start with ADB (wireless debugging)
 *   com.churan.shizako.action.ACTIVATE_DHIZUKU — activate Device Owner mode
 *   com.churan.shizako.action.QUERY_STATUS     — reply with extras running/dhizuku
 *   com.churan.shizako.action.NOTIFY_INSTALL   — post a notification that opens
 *                                                the latest APK in Download/ when
 *                                                tapped (one tap → installer)
 *
 * The receiver stays exported for shell/root automation, but is protected by
 * INTERACT_ACROSS_USERS_FULL in the manifest: ordinary third-party apps (including
 * unprivileged Tasker/MacroDroid) are rejected by the system before onReceive.
 */
class TaskerReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_START = "com.churan.shizako.action.START"
        const val ACTION_STOP = "com.churan.shizako.action.STOP"
        const val ACTION_START_ROOT = "com.churan.shizako.action.START_ROOT"
        const val ACTION_START_ADB = "com.churan.shizako.action.START_ADB"
        const val ACTION_ACTIVATE_DHIZUKU = "com.churan.shizako.action.ACTIVATE_DHIZUKU"
        const val ACTION_QUERY_STATUS = "com.churan.shizako.action.QUERY_STATUS"
        const val ACTION_NOTIFY_INSTALL = "com.churan.shizako.action.NOTIFY_INSTALL"
        const val ACTION_DOWNLOAD_UPDATE = "com.churan.shizako.action.DOWNLOAD_UPDATE"

        private val mainHandler = Handler(Looper.getMainLooper())
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            when (intent.action) {
                ACTION_START -> {
                    if (Shizuku.pingBinder()) {
                        showToast(context, R.string.tasker_already_running)
                        return
                    }
                    when (ShizukuSettings.getLastLaunchMode()) {
                        ShizukuSettings.LaunchMethod.ROOT -> {
                            ServiceStartHelper.startRoot { ok ->
                                if (ok) showToast(context, R.string.tasker_started_root)
                                else showToast(context, R.string.tasker_start_failed)
                            }
                        }
                        ShizukuSettings.LaunchMethod.ADB -> {
                            ServiceStartHelper.startAdb(context)
                            showToast(context, R.string.tasker_started_adb)
                        }
                        else -> showToast(context, R.string.tasker_no_launch_mode)
                    }
                }
                ACTION_STOP -> {
                    if (!Shizuku.pingBinder()) {
                        showToast(context, R.string.tasker_not_running)
                        return
                    }
                    try {
                        // 手动停止：通知看门狗这是主人的明确操作，别 3 秒后又拉起来
                        moe.shizuku.manager.watchdog.WatchdogService.noteIntentionalStop()
                        Shizuku.exit()
                        showToast(context, R.string.tasker_stopped)
                    } catch (e: Exception) {
                        showToast(context, R.string.tasker_stop_failed)
                    }
                }
                ACTION_START_ROOT -> {
                    if (Shizuku.pingBinder()) {
                        showToast(context, R.string.tasker_already_running)
                        return
                    }
                    ServiceStartHelper.startRoot { ok ->
                        if (ok) showToast(context, R.string.tasker_started_root)
                        else showToast(context, R.string.tasker_start_failed)
                    }
                }
                ACTION_START_ADB -> {
                    if (Shizuku.pingBinder()) {
                        showToast(context, R.string.tasker_already_running)
                        return
                    }
                    ServiceStartHelper.startAdb(context)
                    showToast(context, R.string.tasker_started_adb)
                }
                ACTION_ACTIVATE_DHIZUKU -> {
                    // 模式开关关掉后不允许再由外部自动化激活，否则「关闭」只是 UI 假象
                    if (!DhizukuSettings.isModeEnabled()) {
                        showToast(context, R.string.dhizuku_mode_off_toast)
                        return
                    }
                    val active = DhizukuSettings.isActive(context)
                    if (active) {
                        showToast(context, R.string.tasker_dhizuku_already)
                        return
                    }
                    if (!Shizuku.pingBinder()) {
                        showToast(context, R.string.tasker_dhizuku_not_running)
                        return
                    }
                    val appContext = context.applicationContext
                    val pending = goAsync()
                    try {
                        Thread {
                            val activated = runCatching {
                                ActivationRunner.run(DhizukuSettings.setDeviceOwnerCommand).success ||
                                    DhizukuSettings.isActive(appContext)
                            }.onFailure {
                                Log.w(AppConstants.TAG, "TaskerReceiver: activate failed: ${it.message}", it)
                            }.getOrDefault(false)
                            val posted = mainHandler.post {
                                showToastNow(
                                    appContext,
                                    if (activated) R.string.tasker_dhizuku_success
                                    else R.string.tasker_dhizuku_failed
                                )
                                pending.finish()
                            }
                            if (!posted) pending.finish()
                        }.start()
                    } catch (t: Throwable) {
                        pending.finish()
                        throw t
                    }
                }
                ACTION_QUERY_STATUS -> {
                    val result = Bundle().apply {
                        putBoolean("running", Shizuku.pingBinder())
                        putBoolean("dhizuku", DhizukuSettings.isActive(context))
                    }
                    resultCode = if (Shizuku.pingBinder()) 1 else 0
                    setResultExtras(result)
                }
                ACTION_NOTIFY_INSTALL -> {
                    notifyInstall(context)
                }
                ACTION_DOWNLOAD_UPDATE -> {
                    val url = intent.getStringExtra("url")?.trim().orEmpty()
                    if (!TaskerAutomationPolicy.isHttpsDownloadUrl(url)) {
                        showToast(context, R.string.tasker_download_bad_url)
                        return
                    }
                    if (!FdroidBuild.allowOneClickInject) {
                        Log.w(AppConstants.TAG, "TaskerReceiver: DOWNLOAD_UPDATE unavailable in this build")
                        showToast(context, R.string.tasker_download_bad_url)
                        return
                    }
                    moe.shizuku.manager.update.UpdateChecker.downloadFromUrl(
                        context, url, "shizako-update.apk"
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(AppConstants.TAG, "TaskerReceiver: ${e.message}", e)
        }
    }

    /**
     * 弹 Toast —— **必须切到主线程**。
     *
     * [ServiceStartHelper.startRoot] 的回调跑在 `Dispatchers.IO` 上，而 `Toast.makeText`
     * 在「没有 Looper 的线程」上会抛：
     *   `NullPointerException: Can't toast on a thread that has not called Looper.prepare()`
     * 这是**未捕获异常，会直接杀掉进程**（`onReceive` 里的 try/catch 兜不住 —— 回调是稍后
     * 异步执行的）。真机实测：在已 root 的设备上发 `START_ROOT` 广播，App 必崩，
     * 而 root 激活恰恰是这类设备最常用的路径。
     *
     * 顺带一提：崩溃发生在 starter 已经跑起来之后，所以服务其实起来了，死的是 App 自己 ——
     * 用户看到的是「点了启动，App 没了」。
     */
    private fun showToast(context: Context, resId: Int) {
        if (!mainHandler.post { showToastNow(context, resId) }) {
            Log.w(AppConstants.TAG, "showToast: main looper unavailable")
        }
    }

    /** 已在主线程时直接调用，避免异步收尾再次 post 导致 PendingResult 迟迟不 finish。 */
    private fun showToastNow(context: Context, resId: Int) {
        try {
            Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Log.w(AppConstants.TAG, "showToast: ${t.message}", t)
        }
    }

    /**
     * 发一条可点击的通知：点击直接用系统安装器打开 Download/ 里最新的 APK。
     * 推送流程的 adb 侧只需 am broadcast 本 action。
     */
    private fun notifyInstall(context: Context) {
        val dir = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS
        )
        val apk = dir.listFiles { f ->
            f.isFile && f.name.startsWith("shizako-") && f.name.endsWith(".apk")
        }?.maxByOrNull { it.lastModified() }

        if (apk == null) {
            showToast(context, R.string.tasker_install_apk_missing)
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "shizako_update"
        // NotificationChannel / 带 channel 的 Builder 都是 API 26 才有的，
        // Android 7.x 上直接调用会 NoSuchMethodError（lint NewApi）。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                context.getString(R.string.notify_install_channel),
                android.app.NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }

        // 通知点击 → 中转 Activity（前台拉起安装器，授权更可靠）
        val installIntent = android.content.Intent(context, moe.shizuku.manager.update.InstallApkActivity::class.java)
            .putExtra("apk_path", apk.absolutePath)
        val pending = android.app.PendingIntent.getActivity(
            context,
            2002,
            installIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.notify_install_title))
            .setContentText(context.getString(R.string.notify_install_text, apk.name))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        try {
            nm.notify(2002, notification)
        } catch (t: Throwable) {
            Log.w(AppConstants.TAG, "notifyInstall: ${t.message}", t)
            showToast(context, R.string.tasker_install_apk_missing)
        }
    }
}
