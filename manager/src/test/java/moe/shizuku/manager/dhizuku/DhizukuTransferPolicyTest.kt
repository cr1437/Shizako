package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhizukuTransferPolicyTest {

    @Test
    fun officialDhizukuUsesOfficialWireNames() {
        assertEquals(
            "com.rosan.dhizuku.server.provider",
            DhizukuTransferPolicy.providerAuthority("com.rosan.dhizuku"),
        )
        assertEquals(
            "com.rosan.dhizuku.action.request.permission",
            DhizukuTransferPolicy.permissionAction("com.rosan.dhizuku"),
        )
    }

    @Test
    fun compatibleForkUsesDerivedWireNames() {
        assertEquals(
            "example.dhizuku.fork.dhizuku_server.provider",
            DhizukuTransferPolicy.providerAuthority("example.dhizuku.fork"),
        )
        assertEquals(
            "example.dhizuku.fork.action.REQUEST_DHIZUKU_PERMISSION",
            DhizukuTransferPolicy.permissionAction("example.dhizuku.fork"),
        )
    }

    @Test
    fun transferRequiresAndroidNineAndAnotherOwner() {
        assertTrue(
            DhizukuTransferPolicy.canAttemptTransfer(
                apiLevel = 28,
                targetPackage = "com.churan.shizako",
                ownerPackage = "com.rosan.dhizuku",
            ),
        )
        assertFalse(
            DhizukuTransferPolicy.canAttemptTransfer(
                apiLevel = 27,
                targetPackage = "com.churan.shizako",
                ownerPackage = "com.rosan.dhizuku",
            ),
        )
        assertFalse(
            DhizukuTransferPolicy.canAttemptTransfer(
                apiLevel = 28,
                targetPackage = "com.churan.shizako",
                ownerPackage = "com.churan.shizako",
            ),
        )
        assertFalse(
            DhizukuTransferPolicy.canAttemptTransfer(
                apiLevel = 28,
                targetPackage = "com.churan.shizako",
                ownerPackage = null,
            ),
        )
    }
}
