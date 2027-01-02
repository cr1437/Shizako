package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhizukuTransferPolicyTest {

    @Test
    fun managerAuthoritiesCoverOfficialAndForkNaming() {
        assertEquals(
            listOf(
                "com.rosan.dhizuku.server.provider",
                "com.rosan.dhizuku.dhizuku_server.provider",
            ),
            DhizukuTransferPolicy.providerAuthorities("com.rosan.dhizuku"),
        )
        assertEquals(
            listOf(
                "example.dhizuku.fork.dhizuku_server.provider",
                "example.dhizuku.fork.server.provider",
            ),
            DhizukuTransferPolicy.providerAuthorities("example.dhizuku.fork"),
        )
    }

    @Test
    fun dhizukuManagerDetectionRequiresDeclaredProviderAuthority() {
        assertTrue(
            DhizukuTransferPolicy.isDhizukuManager(
                "com.rosan.dhizuku",
                listOf("com.rosan.dhizuku.server.provider", "com.rosan.dhizuku.fileprovider"),
            ),
        )
        assertTrue(
            DhizukuTransferPolicy.isDhizukuManager(
                "example.dhizuku.fork",
                listOf("example.dhizuku.fork.dhizuku_server.provider"),
            ),
        )
        assertFalse(
            DhizukuTransferPolicy.isDhizukuManager(
                "com.example.otheradmin",
                listOf("com.example.otheradmin.fileprovider"),
            ),
        )
        assertFalse(
            DhizukuTransferPolicy.isDhizukuManager("", listOf("com.rosan.dhizuku.server.provider")),
        )
    }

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
