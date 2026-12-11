package moe.shizuku.manager.starter

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FotaAgentTest {

    @Test
    fun payloadUsesBundledStarterAndTargetedForceStop() {
        val info = ApplicationInfo().apply {
            nativeLibraryDir = "/data/app/pkg/lib/arm64"
            sourceDir = "/data/app/pkg/base.apk"
        }

        val payload = FotaAgent.buildPayload(info)

        assertTrue(payload.contains("libshizuku.so"))
        assertTrue(payload.contains("--apk='/data/app/pkg/base.apk'"))
        assertTrue(payload.endsWith("; am force-stop ${FotaAgent.PACKAGE}"))
    }

    @Test
    fun shellQuoteKeepsSingleQuoteInsideOneArgument() {
        assertEquals("'a'\\''b'", FotaAgent.shellQuote("a'b"))
    }
}
