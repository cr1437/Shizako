package moe.shizuku.manager.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerIdentityTest {

    @Test
    fun systemUidIsNotReportedAsAdb() {
        assertEquals(ServerIdentity.ROOT, ServerIdentity.fromUid(0))
        assertEquals(ServerIdentity.SYSTEM, ServerIdentity.fromUid(1000))
        assertEquals(ServerIdentity.ADB, ServerIdentity.fromUid(2000))
        assertEquals(ServerIdentity.ADB, ServerIdentity.fromUid(10_123))
    }
}
