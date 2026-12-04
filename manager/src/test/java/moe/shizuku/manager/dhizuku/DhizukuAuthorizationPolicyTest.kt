package moe.shizuku.manager.dhizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhizukuAuthorizationPolicyTest {

    @Test
    fun externalCallerRequiresIndependentDhizukuGrant() {
        assertFalse(
            DhizukuAuthorizationPolicy.isCallerAuthorized(
                callerUid = 10123,
                managerUid = 10999,
                callerHasResolvablePackage = true,
                dhizukuGranted = false,
            )
        )
        assertTrue(
            DhizukuAuthorizationPolicy.isCallerAuthorized(
                callerUid = 10123,
                managerUid = 10999,
                callerHasResolvablePackage = true,
                dhizukuGranted = true,
            )
        )
    }

    @Test
    fun managerUidDoesNotNeedExternalGrant() {
        assertTrue(
            DhizukuAuthorizationPolicy.isCallerAuthorized(
                callerUid = 10999,
                managerUid = 10999,
                callerHasResolvablePackage = false,
                dhizukuGranted = false,
            )
        )
    }

    @Test
    fun unknownPackageFailsClosed() {
        assertFalse(
            DhizukuAuthorizationPolicy.isCallerAuthorized(
                callerUid = 10123,
                managerUid = 10999,
                callerHasResolvablePackage = false,
                dhizukuGranted = true,
            )
        )
    }
}
