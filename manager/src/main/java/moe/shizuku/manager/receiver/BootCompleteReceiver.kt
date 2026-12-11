package moe.shizuku.manager.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import moe.shizuku.manager.AppConstants
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.starter.BootStartService
import moe.shizuku.manager.utils.UserHandleCompat
import moe.shizuku.manager.watchdog.WatchdogService
import rikka.shizuku.Shizuku

class BootCompleteReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (Intent.ACTION_LOCKED_BOOT_COMPLETED != intent.action
            && Intent.ACTION_BOOT_COMPLETED != intent.action) {
            return
        }

        // The watchdog is not direct-boot aware. Start it only after the user storage
        // is available, and independently of whether this one-shot boot start is on.
        if (BootLaunchPolicy.shouldStartWatchdog(intent.action, ShizukuSettings.isWatchdogEnabled())) {
            runCatching { WatchdogService.start(context) }
        }

        val userId = UserHandleCompat.myUserId()
        val binderRunning = Shizuku.pingBinder()
        val launchMode = ShizukuSettings.getLastLaunchMode()
        Log.i(
            AppConstants.TAG,
            "boot action=${intent.action} user=$userId mode=$launchMode binder=$binderRunning"
        )

        if (!BootLaunchPolicy.shouldStartOneShot(
                ShizukuSettings.isStartOnBootEnabled(),
                userId,
                binderRunning,
            )
        ) {
            Log.i(AppConstants.TAG, "One-shot boot start skipped by policy")
            return
        }

        when {
            BootLaunchPolicy.supportsOneShot(launchMode) ->
                BootStartService.start(context, launchMode)
            launchMode == ShizukuSettings.LaunchMethod.SYSTEM -> Log.i(
                AppConstants.TAG,
                "Samsung system-UID start needs the activation UI; boot start skipped",
            )
            else -> Log.w(AppConstants.TAG, "No support start on boot")
        }
    }
}
