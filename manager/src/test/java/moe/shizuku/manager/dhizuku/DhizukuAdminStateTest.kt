package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class DhizukuAdminStateTest {

    @Test
    fun `no active admin is none`() {
        assertEquals(
            DhizukuAdminState.NONE,
            DhizukuAdminState.resolve(
                deviceAdminActive = false,
                profileOwner = false,
                deviceOwner = false,
            ),
        )
    }

    @Test
    fun `active admin without owner is ordinary admin`() {
        assertEquals(
            DhizukuAdminState.DEVICE_ADMIN,
            DhizukuAdminState.resolve(
                deviceAdminActive = true,
                profileOwner = false,
                deviceOwner = false,
            ),
        )
    }

    @Test
    fun `profile owner wins over active admin`() {
        assertEquals(
            DhizukuAdminState.PROFILE_OWNER,
            DhizukuAdminState.resolve(
                deviceAdminActive = true,
                profileOwner = true,
                deviceOwner = false,
            ),
        )
    }

    @Test
    fun `profile owner wins when active admin flag is false`() {
        assertEquals(
            DhizukuAdminState.PROFILE_OWNER,
            DhizukuAdminState.resolve(
                deviceAdminActive = false,
                profileOwner = true,
                deviceOwner = false,
            ),
        )
    }

    @Test
    fun `device owner always wins over active admin`() {
        assertEquals(
            DhizukuAdminState.DEVICE_OWNER,
            DhizukuAdminState.resolve(
                deviceAdminActive = true,
                profileOwner = false,
                deviceOwner = true,
            ),
        )
    }

    @Test
    fun `device owner wins over profile owner`() {
        assertEquals(
            DhizukuAdminState.DEVICE_OWNER,
            DhizukuAdminState.resolve(
                deviceAdminActive = true,
                profileOwner = true,
                deviceOwner = true,
            ),
        )
    }

    @Test
    fun `owner wins when active admin flag is false`() {
        assertEquals(
            DhizukuAdminState.DEVICE_OWNER,
            DhizukuAdminState.resolve(
                deviceAdminActive = false,
                profileOwner = false,
                deviceOwner = true,
            ),
        )
    }
}
