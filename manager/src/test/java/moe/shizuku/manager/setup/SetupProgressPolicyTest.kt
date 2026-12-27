package moe.shizuku.manager.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupProgressPolicyTest {

    @Test
    fun persistedStepSurvivesForceStopWithoutSavedStateBundle() {
        // Issue #37 场景：用户强停 App 后重启，savedInstanceState == null，
        // 持久化 ordinal=1（DISCLAIMER）必须恢复到第 1 步而非 0（WELCOME）。
        assertEquals(
            1,
            SetupProgressPolicy.resolveInitialStepOrdinal(
                persistedOrdinal = 1,
                bundleOrdinal = null,
                stepCount = 8,
            ),
        )
    }

    @Test
    fun persistedStepWinsOverStaleBundle() {
        assertEquals(
            3,
            SetupProgressPolicy.resolveInitialStepOrdinal(
                persistedOrdinal = 3,
                bundleOrdinal = 1,
                stepCount = 8,
            ),
        )
    }

    @Test
    fun fallsBackToBundleOnlyWhenNeverPersisted() {
        assertEquals(
            2,
            SetupProgressPolicy.resolveInitialStepOrdinal(
                persistedOrdinal = null,
                bundleOrdinal = 2,
                stepCount = 8,
            ),
        )
    }

    @Test
    fun invalidOrMissingStepFallsBackToWelcome() {
        assertEquals(0, SetupProgressPolicy.resolveInitialStepOrdinal(null, null, 8))
        assertEquals(0, SetupProgressPolicy.resolveInitialStepOrdinal(99, null, 8))
        assertEquals(0, SetupProgressPolicy.resolveInitialStepOrdinal(-1, 2, 8))
        assertEquals(0, SetupProgressPolicy.resolveInitialStepOrdinal(1, 2, 0))
        assertEquals(7, SetupProgressPolicy.resolveInitialStepOrdinal(7, null, 8))
    }

    @Test
    fun agreedStateRespectsPersistedFalseAndFallsBackCleanly() {
        // 用户取消勾选后强停：持久化的 false 不能被 Bundle 里的旧 true 覆盖。
        assertFalse(SetupProgressPolicy.resolveInitialAgreed(persistedAgreed = false, bundleAgreed = true))
        assertTrue(SetupProgressPolicy.resolveInitialAgreed(persistedAgreed = true, bundleAgreed = false))
        assertTrue(SetupProgressPolicy.resolveInitialAgreed(persistedAgreed = null, bundleAgreed = true))
        assertFalse(SetupProgressPolicy.resolveInitialAgreed(persistedAgreed = null, bundleAgreed = null))
    }
}
