package moe.shizuku.manager.receiver

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskerAutomationPolicyTest {

    @Test
    fun `accepts only absolute https download urls with a host`() {
        assertTrue(TaskerAutomationPolicy.isHttpsDownloadUrl("https://example.com/shizako.apk"))
        assertTrue(TaskerAutomationPolicy.isHttpsDownloadUrl("  https://mirror.example.com:8443/app.apk  "))

        for (bad in listOf(
            null,
            "",
            "   ",
            "http://example.com/shizako.apk",
            "httpfoo://example.com/shizako.apk",
            "https://",
            "https:///shizako.apk",
            "https:example.com/shizako.apk",
            "file:///sdcard/shizako.apk",
            "javascript:alert(1)",
        )) {
            assertFalse("expected rejected: $bad", TaskerAutomationPolicy.isHttpsDownloadUrl(bad))
        }
    }
}
