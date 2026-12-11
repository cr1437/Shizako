package moe.shizuku.manager.starter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.manager.AppConstants
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.AdbStarter
import moe.shizuku.manager.utils.EnvironmentUtils
import moe.shizuku.manager.utils.NetworkUtils
import rikka.shizuku.Shizuku

/**
 * One-shot boot start.
 *
 * It may wait briefly for Wi-Fi (or for a classic port kept by
 * persist.adb.tcp.port), runs exactly one start attempt, removes its foreground
 * notification, and stops. It does not poll or keep any watchdog process alive.
 */
class BootStartService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job?.isActive == true) return START_NOT_STICKY
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val method = intent?.getIntExtra(EXTRA_METHOD, ShizukuSettings.getLastLaunchMode())
            ?: ShizukuSettings.getLastLaunchMode()
        job = scope.launch { runAttempt(method) }
        return START_NOT_STICKY
    }

    private suspend fun runAttempt(method: Int) {
        try {
            if (Shizuku.pingBinder()) return
            when (method) {
                ShizukuSettings.LaunchMethod.ROOT -> startRoot()
                ShizukuSettings.LaunchMethod.ADB -> startAdb()
                ShizukuSettings.LaunchMethod.SYSTEM -> Log.i(
                    TAG,
                    "Samsung system-UID start needs a visible activation screen; boot left it stopped",
                )
                else -> Log.i(TAG, "No saved launch mode; boot start skipped")
            }
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun startRoot() {
        withTimeoutOrNull(ROOT_ATTEMPT_TIMEOUT_MS) {
            kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                ServiceStartHelper.startRoot { ok ->
                    Log.i(TAG, "Root boot start finished: success=$ok")
                    if (continuation.isActive) continuation.resumeWith(Result.success(Unit))
                }
            }
        }
    }

    private suspend fun startAdb() {
        val deadline = android.os.SystemClock.elapsedRealtime() + NETWORK_WAIT_TIMEOUT_MS
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val classicPortReady = ShizukuSettings.isTcpMode() &&
                EnvironmentUtils.isAdbPortLive(AdbStarter.TCP_MODE_PORT)
            if (classicPortReady || NetworkUtils.hasWifiNetwork(this)) break
            delay(NETWORK_POLL_MS)
        }

        withTimeoutOrNull(ADB_ATTEMPT_TIMEOUT_MS) {
            kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                ServiceStartHelper.startAdb(this@BootStartService) {
                    if (continuation.isActive) continuation.resumeWith(Result.success(Unit))
                }
            }
        }
    }

    private fun enterForeground(): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.boot_start_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setShowBadge(false)
                },
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification: Notification = builder
            .setSmallIcon(R.drawable.ic_system_icon)
            .setContentTitle(getString(R.string.boot_start_notification_title))
            .setContentText(getString(R.string.boot_start_notification_text))
            .setOngoing(true)
            .build()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            Log.w(TAG, "Could not enter foreground for one-shot boot start", it)
        }.isSuccess
    }

    override fun onTimeout(startId: Int) {
        job?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BootStartService"
        private const val CHANNEL_ID = "boot_start"
        private const val NOTIFICATION_ID = 1004
        private const val EXTRA_METHOD = "method"
        private const val NETWORK_WAIT_TIMEOUT_MS = 90_000L
        private const val NETWORK_POLL_MS = 2_000L
        private const val ROOT_ATTEMPT_TIMEOUT_MS = 60_000L
        private const val ADB_ATTEMPT_TIMEOUT_MS = 120_000L

        fun start(context: Context, method: Int) {
            val intent = Intent(context, BootStartService::class.java)
                .putExtra(EXTRA_METHOD, method)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                Log.w(AppConstants.TAG, "Could not start one-shot boot service", it)
            }
        }
    }
}
