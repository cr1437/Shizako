package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class DhizukuAdminStateTest {

    @Test
    fun `no active admin is none`() {
        assertEquals(
            DhizukuAdminState.NONE,
            DhizukuAdminState.resolve(deviceAdminActive = false, deviceOwner = false),
        )
    }

    @Test
    fun `active admin without owner is ordinary admin`() {
        assertEquals(
            DhizukuAdminState.DEVICE_ADMIN,
            DhizukuAdminState.resolve(deviceAdminActive = true, deviceOwner = false),
        )
    }

    @Test
    fun `device owner always wins over active admin`() {
        assertEquals(
            DhizukuAdminState.DEVICE_OWNER,
            DhizukuAdminState.resolve(deviceAdminActive = true, deviceOwner = true),
        )
    }

    @Test
    fun `owner wins when active admin flag is false`() {
        assertEquals(
            DhizukuAdminState.DEVICE_OWNER,
            DhizukuAdminState.resolve(deviceAdminActive = false, deviceOwner = true),
        )
    }
}
