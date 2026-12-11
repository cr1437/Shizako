package moe.shizuku.manager.starter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcAdbCommandTest {

    private val internalCommand = "/data/app/com.churan.shizako/lib/x86_64/libshizuku.so --apk=/data/app/base.apk"

    @Test
    fun usbOnlyModeUsesSingleOriginalCommand() {
        assertEquals(
            "adb shell $internalCommand",
            PcAdbCommand.build(internalCommand, tcpMode = false, tcpPort = 5555),
        )
    }

    @Test
    fun tcpModeSwitchesAdbdBeforeStartingServer() {
        val command = PcAdbCommand.build(internalCommand, tcpMode = true, tcpPort = 5555)

        assertEquals(
            "adb tcpip 5555\nadb wait-for-device\nadb shell $internalCommand",
            command,
        )
        assertTrue(command.indexOf("adb tcpip") < command.indexOf("adb shell"))
    }
}
