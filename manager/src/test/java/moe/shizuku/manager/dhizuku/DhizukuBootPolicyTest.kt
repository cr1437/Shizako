package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhizukuBootPolicyTest {

    @Test
    fun lockedUserCannotExposeDeviceOwnerBinder() {
        assertFalse(
            DhizukuBootPolicy.canExposeDeviceOwner(
                userUnlocked = false,
                modeEnabled = true,
                deviceOwner = true,
            )
        )
    }

    @Test
    fun unlockedActiveDeviceOwnerCanExposeBinder() {
        assertTrue(
            DhizukuBootPolicy.canExposeDeviceOwner(
                userUnlocked = true,
                modeEnabled = true,
                deviceOwner = true,
            )
        )
    }

    @Test
    fun missingPrerequisitesKeepBinderUnavailable() {
        assertFalse(
            DhizukuBootPolicy.canExposeDeviceOwner(
                userUnlocked = true,
                modeEnabled = false,
                deviceOwner = true,
            )
        )
        assertFalse(
            DhizukuBootPolicy.canExposeDeviceOwner(
                userUnlocked = true,
                modeEnabled = true,
                deviceOwner = false,
            )
        )
    }
}
