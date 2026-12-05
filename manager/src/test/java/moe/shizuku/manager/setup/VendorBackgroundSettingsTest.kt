package moe.shizuku.manager.setup

import org.junit.Assert.assertTrue
import org.junit.Test

class VendorBackgroundSettingsTest {

    @Test
    fun xiaomiFamilyIncludesRedmiAndPoco() {
        listOf("Xiaomi", "Redmi", "POCO").forEach { manufacturer ->
            val targets = VendorBackgroundSettings.targetsFor(manufacturer, manufacturer)
            assertTrue(targets.any { it.packageName == "com.miui.securitycenter" })
        }
    }

    @Test
    fun colorOsFamilyIncludesOppoAndRealme() {
        listOf("OPPO", "realme").forEach { manufacturer ->
            val targets = VendorBackgroundSettings.targetsFor(manufacturer, manufacturer)
            assertTrue(targets.any { it.packageName == "com.coloros.safecenter" })
        }
    }

    @Test
    fun honorTriesNewPackageBeforeLegacyHuaweiPackage() {
        val targets = VendorBackgroundSettings.targetsFor("HONOR", "HONOR")
        assertTrue(targets.first().packageName == "com.hihonor.systemmanager")
        assertTrue(targets.any { it.packageName == "com.huawei.systemmanager" })
    }

    @Test
    fun vivoFamilyIncludesIqooCandidates() {
        val targets = VendorBackgroundSettings.targetsFor("vivo", "iQOO")
        assertTrue(targets.any { it.packageName == "com.iqoo.secure" })
        assertTrue(targets.any { it.packageName == "com.vivo.permissionmanager" })
    }

    @Test
    fun onePlusAlsoKeepsColorOsFallbacks() {
        val targets = VendorBackgroundSettings.targetsFor("OnePlus", "OnePlus")
        assertTrue(targets.any { it.packageName == "com.oneplus.security" })
        assertTrue(targets.any { it.packageName == "com.coloros.safecenter" })
    }

    @Test
    fun hmdGlobalUsesNokiaCandidate() {
        val targets = VendorBackgroundSettings.targetsFor("HMD Global", "Nokia")
        assertTrue(targets.any { it.packageName == "com.evenwell.powersaving.g3" })
    }

    @Test
    fun stockDevicesHaveNoVendorCandidates() {
        assertTrue(VendorBackgroundSettings.targetsFor("Google", "google").isEmpty())
    }
}
