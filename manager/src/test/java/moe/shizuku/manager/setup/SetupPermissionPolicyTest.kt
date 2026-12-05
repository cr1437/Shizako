package moe.shizuku.manager.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupPermissionPolicyTest {

    @Test
    fun bothPermissionsAreRequiredBeforeContinuing() {
        assertFalse(
            SetupPermissionPolicy.canContinue(
                SetupPermissionStatus(
                    notificationsAllowed = false,
                    batteryOptimizationIgnored = false,
                ),
            ),
        )
        assertFalse(
            SetupPermissionPolicy.canContinue(
                SetupPermissionStatus(
                    notificationsAllowed = true,
                    batteryOptimizationIgnored = false,
                ),
            ),
        )
        assertFalse(
            SetupPermissionPolicy.canContinue(
                SetupPermissionStatus(
                    notificationsAllowed = false,
                    batteryOptimizationIgnored = true,
                ),
            ),
        )
        assertTrue(
            SetupPermissionPolicy.canContinue(
                SetupPermissionStatus(
                    notificationsAllowed = true,
                    batteryOptimizationIgnored = true,
                ),
            ),
        )
    }

    @Test
    fun notificationIsRequestedBeforeBatteryOptimization() {
        assertEquals(
            SetupPermission.NOTIFICATIONS,
            SetupPermissionPolicy.nextMissing(
                SetupPermissionStatus(
                    notificationsAllowed = false,
                    batteryOptimizationIgnored = false,
                ),
            ),
        )
        assertEquals(
            SetupPermission.NOTIFICATIONS,
            SetupPermissionPolicy.nextMissing(
                SetupPermissionStatus(
                    notificationsAllowed = false,
                    batteryOptimizationIgnored = true,
                ),
            ),
        )
    }

    @Test
    fun batteryOptimizationIsRequestedOnlyAfterNotifications() {
        assertEquals(
            SetupPermission.BATTERY_OPTIMIZATION,
            SetupPermissionPolicy.nextMissing(
                SetupPermissionStatus(
                    notificationsAllowed = true,
                    batteryOptimizationIgnored = false,
                ),
            ),
        )
        assertNull(
            SetupPermissionPolicy.nextMissing(
                SetupPermissionStatus(
                    notificationsAllowed = true,
                    batteryOptimizationIgnored = true,
                ),
            ),
        )
    }
}
