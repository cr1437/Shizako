package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class DhizukuPermissionPolicyTest {

    @Test
    fun `pre android 16 requires launched uid to match extra uid`() {
        assertEquals(
            DhizukuCallerCheck.VERIFIED,
            DhizukuPermissionPolicy.evaluateCaller(31, 10106, 10106, false, null),
        )
        assertEquals(
            DhizukuCallerCheck.REJECT,
            DhizukuPermissionPolicy.evaluateCaller(31, 10106, 10105, false, null),
        )
        assertEquals(
            DhizukuCallerCheck.REJECT,
            DhizukuPermissionPolicy.evaluateCaller(35, -1, 10106, true, 10106),
        )
    }

    @Test
    fun `android 16 still rejects a mismatched launched uid`() {
        assertEquals(
            DhizukuCallerCheck.VERIFIED,
            DhizukuPermissionPolicy.evaluateCaller(36, 10106, 10106, false, null),
        )
        assertEquals(
            DhizukuCallerCheck.REJECT,
            DhizukuPermissionPolicy.evaluateCaller(36, 10106, 10105, false, null),
        )
    }

    @Test
    fun `android 16 validates calling package uid when launched uid is hidden`() {
        assertEquals(
            DhizukuCallerCheck.VERIFIED,
            DhizukuPermissionPolicy.evaluateCaller(36, -1, 10106, true, 10106),
        )
        assertEquals(
            DhizukuCallerCheck.REJECT,
            DhizukuPermissionPolicy.evaluateCaller(36, -1, 10105, true, 10106),
        )
        assertEquals(
            DhizukuCallerCheck.REJECT,
            DhizukuPermissionPolicy.evaluateCaller(36, -1, 10106, true, null),
        )
    }

    @Test
    fun `android 16 without any system identity falls back to dialog only`() {
        assertEquals(
            DhizukuCallerCheck.LEGACY_UNVERIFIED,
            DhizukuPermissionPolicy.evaluateCaller(36, -1, 10106, false, null),
        )
    }
}
