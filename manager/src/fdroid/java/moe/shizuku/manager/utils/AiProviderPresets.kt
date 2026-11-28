package moe.shizuku.manager.utils

/**
 * F-Droid 版不提供任何专有 AI 服务预设，避免触发 NonFreeNet 反特性。
 * UI 入口由 FdroidBuild.allowAiExplain 关闭；这里仍保留一个安全的空预设，
 * 防止误调用时访问 PROVIDERS.first() 崩溃。
 */
internal object AiProviderPresets {

    val PROVIDERS = listOf(
        AiExplainUtil.AiProvider(
            "disabled", "Disabled", AiExplainUtil.Protocol.OPENAI,
            "", "",
        ),
    )

    const val DEFAULT_MODEL = ""
}
