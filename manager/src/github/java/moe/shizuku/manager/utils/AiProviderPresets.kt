package moe.shizuku.manager.utils

/**
 * GitHub 版内置的 AI 服务预设。
 *
 * F-Droid 构建会在 manager/build.gradle 中排除本文件并改用
 * src/fdroid/java 下的空预设；不要把服务商 URL 再挪回 AiExplainUtil。
 */
internal object AiProviderPresets {

    val PROVIDERS = listOf(
        AiExplainUtil.AiProvider(
            "gemini", "Google Gemini", AiExplainUtil.Protocol.GEMINI,
            "https://generativelanguage.googleapis.com/v1beta",
            "gemini-2.5-flash",
            "aistudio.google.com/apikey",
        ),
        AiExplainUtil.AiProvider(
            "openai", "OpenAI", AiExplainUtil.Protocol.OPENAI,
            "https://api.openai.com/v1", "gpt-4o-mini",
            "platform.openai.com/api-keys",
        ),
        AiExplainUtil.AiProvider(
            "deepseek", "DeepSeek", AiExplainUtil.Protocol.OPENAI,
            "https://api.deepseek.com/v1", "deepseek-chat",
            "platform.deepseek.com",
        ),
        AiExplainUtil.AiProvider(
            "moonshot", "Moonshot (Kimi)", AiExplainUtil.Protocol.OPENAI,
            "https://api.moonshot.cn/v1", "moonshot-v1-8k",
            "platform.moonshot.cn",
        ),
        AiExplainUtil.AiProvider(
            "zhipu", "智谱 GLM", AiExplainUtil.Protocol.OPENAI,
            "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash",
            "open.bigmodel.cn",
        ),
        AiExplainUtil.AiProvider(
            "dashscope", "通义千问 (DashScope)", AiExplainUtil.Protocol.OPENAI,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus",
            "dashscope.console.aliyun.com",
        ),
        AiExplainUtil.AiProvider(
            "openrouter", "OpenRouter", AiExplainUtil.Protocol.OPENAI,
            "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
            "openrouter.ai/keys",
        ),
        AiExplainUtil.AiProvider(
            "siliconflow", "SiliconFlow 硅基流动", AiExplainUtil.Protocol.OPENAI,
            "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct",
            "cloud.siliconflow.cn",
        ),
        AiExplainUtil.AiProvider(
            "custom", "自定义 (OpenAI 兼容)", AiExplainUtil.Protocol.OPENAI,
            "", "",
            "填 base URL（例如 http://192.168.1.2:8000/v1）+ 模型名",
        ),
    )

    const val DEFAULT_MODEL = "gemini-2.5-flash"
}
