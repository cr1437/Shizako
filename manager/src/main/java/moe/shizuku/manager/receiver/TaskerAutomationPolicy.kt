package moe.shizuku.manager.receiver

import java.net.URL

/**
 * 旧版 Tasker 广播的纯策略。
 *
 * 调用方权限由 Manifest 上的 INTERACT_ACROSS_USERS_FULL 强制；这里只保留可在 JVM
 * 单测中覆盖的 URL 校验，避免把明文 HTTP 或非 HTTP scheme 交给下载器。
 */
internal object TaskerAutomationPolicy {
    fun isHttpsDownloadUrl(rawUrl: String?): Boolean {
        val candidate = rawUrl?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        val parsed = runCatching { URL(candidate) }.getOrNull() ?: return false
        return parsed.protocol.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
    }
}
