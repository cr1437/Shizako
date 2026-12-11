package moe.shizuku.manager.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException

class StartupAdbPolicyTest {

    @Test
    fun persistentPortRequiresReadBack() {
        assertEquals(
            AdbPortPersistence.Outcome.APPLIED,
            AdbPortPersistence.classify(0, 5555, 5555),
        )
        assertEquals(
            AdbPortPersistence.Outcome.REFUSED,
            AdbPortPersistence.classify(1, null, 5555),
        )
        assertEquals(
            AdbPortPersistence.Outcome.REFUSED,
            AdbPortPersistence.classify(2, 0, 5555),
        )
        assertEquals(
            AdbPortPersistence.Outcome.UNKNOWN,
            AdbPortPersistence.classify(-1, null, 5555),
        )
    }

    @Test
    fun pairingParserAcceptsGroupedCodesAndAddress() {
        val dialog = PairingTextParser.parse(
            listOf(
                "Pair with device",
                "123 456",
                "192.168.1.2:37123",
            ),
        )
        assertEquals("123456", dialog?.code)
        assertEquals("192.168.1.2", dialog?.host)
        assertEquals(37123, dialog?.port)
    }

    @Test
    fun pairingParserRejectsTextWithoutSixDigitCode() {
        assertNull(PairingTextParser.parse(listOf("Wireless debugging", "12345")))
    }

    @Test
    fun onlyConnectionRefusalTriesAnotherPort() {
        assertTrue(AdbPairingRunner.shouldTryNextPort(ConnectException(), hasNext = true))
        assertFalse(AdbPairingRunner.shouldTryNextPort(IllegalStateException(), hasNext = true))
        assertFalse(AdbPairingRunner.shouldTryNextPort(ConnectException(), hasNext = false))
    }
}
