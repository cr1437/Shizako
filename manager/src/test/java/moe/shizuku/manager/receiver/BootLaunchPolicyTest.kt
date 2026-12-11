package moe.shizuku.manager.receiver

import android.content.Intent
import moe.shizuku.manager.ShizukuSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootLaunchPolicyTest {

    @Test
    fun watchdogStartsAfterBootEvenWhenOneShotIsOff() {
        assertTrue(BootLaunchPolicy.shouldStartWatchdog(Intent.ACTION_BOOT_COMPLETED, true))
        assertFalse(BootLaunchPolicy.shouldStartWatchdog(Intent.ACTION_LOCKED_BOOT_COMPLETED, true))
        assertFalse(BootLaunchPolicy.shouldStartWatchdog(Intent.ACTION_BOOT_COMPLETED, false))
    }

    @Test
    fun oneShotIsIndependentAndRunsOnceWhenEligible() {
        assertTrue(BootLaunchPolicy.shouldStartOneShot(true, userId = 0, binderRunning = false))
        assertFalse(BootLaunchPolicy.shouldStartOneShot(false, userId = 0, binderRunning = false))
        assertFalse(BootLaunchPolicy.shouldStartOneShot(true, userId = 10, binderRunning = false))
        assertFalse(BootLaunchPolicy.shouldStartOneShot(true, userId = 0, binderRunning = true))
    }

    @Test
    fun samsungSystemStartIsForegroundOnly() {
        assertTrue(BootLaunchPolicy.supportsOneShot(ShizukuSettings.LaunchMethod.ROOT))
        assertTrue(BootLaunchPolicy.supportsOneShot(ShizukuSettings.LaunchMethod.ADB))
        assertFalse(BootLaunchPolicy.supportsOneShot(ShizukuSettings.LaunchMethod.SYSTEM))
    }
}
