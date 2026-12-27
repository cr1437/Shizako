package moe.shizuku.manager.setup

/**
 * 首次引导进度的持久化与恢复策略（纯逻辑，不依赖 Android 框架，便于 JVM 单测）。
 *
 * 修复 #37：`onSaveInstanceState` 的 Bundle 在强行停止（Force Stop）或从最近任务划掉后
 * 重开时不会被系统传回，若只依赖 Bundle 会退回 WELCOME。这里把最新步骤与免责声明勾选
 * 写入应用偏好实时落盘，恢复时优先读持久化值，再回退 Bundle，最后安全回到第 0 页。
 */
object SetupProgressPolicy {

    const val PREF_STEP = "setup_progress_step"
    const val PREF_AGREED = "setup_progress_disclaimer_agreed"

    /**
     * 恢复初始步骤 ordinal。
     * - 持久化值优先（每次切页实时写入，比切页后尚未触发 onSaveInstanceState 的 Bundle 更新）；
     * - 未持久化过时使用 Bundle 值；两者皆无或越界时返回 0（WELCOME）。
     */
    fun resolveInitialStepOrdinal(
        persistedOrdinal: Int?,
        bundleOrdinal: Int?,
        stepCount: Int,
    ): Int {
        if (stepCount <= 0) return 0
        val candidate = persistedOrdinal ?: bundleOrdinal ?: 0
        return if (candidate in 0 until stepCount) candidate else 0
    }

    /**
     * 恢复免责声明勾选状态：持久化值（含用户主动取消勾选的 false）优先于 Bundle，缺省 false。
     */
    fun resolveInitialAgreed(
        persistedAgreed: Boolean?,
        bundleAgreed: Boolean?,
    ): Boolean = persistedAgreed ?: bundleAgreed ?: false
}
