package moe.shizuku.manager.authorization

/**
 * 首页 / 底栏展示的「已授权应用数」。
 *
 * - [count] 是最近一次可信数量；服务离线且从未缓存过时调用方按 0 兜底。
 * - [fromCache] 表示这个数字来自上次在线保存的快照，而不是本次 binder 实算。
 *   首页据此标注「上次记录」；服务在线时仍以 binder 返回的数量为准。
 */
data class AuthorizedAppsCount(
    val count: Int,
    val fromCache: Boolean,
)
