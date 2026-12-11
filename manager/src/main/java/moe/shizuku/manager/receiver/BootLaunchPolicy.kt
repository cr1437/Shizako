package moe.shizuku.manager.receiver

import android.content.Intent
import moe.shizuku.manager.ShizukuSettings

/** Pure decisions for the two independent boot consumers. */
internal object BootLaunchPolicy {

    fun shouldStartWatchdog(action: String?, enabled: Boolean): Boolean =
        enabled && action == Intent.ACTION_BOOT_COMPLETED

    fun shouldStartOneShot(
        startOnBoot: Boolean,
        userId: Int,
        binderRunning: Boolean,
    ): Boolean = startOnBoot && userId == 0 && !binderRunning

    fun supportsOneShot(method: Int): Boolean =
        method == ShizukuSettings.LaunchMethod.ROOT ||
            method == ShizukuSettings.LaunchMethod.ADB
}
