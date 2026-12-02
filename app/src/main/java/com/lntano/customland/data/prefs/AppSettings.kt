package com.lntano.customland.data.prefs

enum class RunMode {
    ACCESSIBILITY,
    ROOT
}

enum class RecognitionStrategy {
    HYBRID_LOCAL_FIRST,
    LOCAL_ONLY,
    CLOUD_VISION
}

enum class CloudRequestMode {
    VISION_DIRECT,
    LOCAL_OCR_THEN_CLOUD_TEXT
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ZH_CN("zh-CN"),
    EN("en")
}

enum class AiProviderPreset(
    val id: String,
    val endpoint: String,
    val defaultVisionModel: String,
    val defaultTextModel: String,
    val supportsVision: Boolean
) {
    ALIYUN_QWEN(
        id = "aliyun_qwen",
        endpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        defaultVisionModel = "qwen-vl-plus",
        defaultTextModel = "qwen-plus",
        supportsVision = true
    ),
    DEEPSEEK(
        id = "deepseek",
        endpoint = "https://api.deepseek.com/chat/completions",
        defaultVisionModel = "deepseek-chat",
        defaultTextModel = "deepseek-chat",
        supportsVision = false
    ),
    ZHIPU(
        id = "zhipu",
        endpoint = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
        defaultVisionModel = "glm-4v-flash",
        defaultTextModel = "glm-4-flash",
        supportsVision = true
    ),
    SILICONFLOW(
        id = "siliconflow",
        endpoint = "https://api.siliconflow.cn/v1/chat/completions",
        defaultVisionModel = "Qwen/Qwen2.5-VL-7B-Instruct",
        defaultTextModel = "Qwen/Qwen2.5-7B-Instruct",
        supportsVision = true
    ),
    GEMINI(
        id = "gemini",
        endpoint = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        defaultVisionModel = "gemini-2.5-flash",
        defaultTextModel = "gemini-2.5-flash",
        supportsVision = true
    ),
    CUSTOM(
        id = "custom",
        endpoint = "",
        defaultVisionModel = "",
        defaultTextModel = "",
        supportsVision = true
    );

    companion object {
        fun fromId(id: String): AiProviderPreset =
            entries.firstOrNull { it.id == id } ?: ALIYUN_QWEN
    }
}

data class AppSettings(
    // Runtime & capture
    val runMode: RunMode = RunMode.ACCESSIBILITY,
    val tileCollapseDelayMs: Int = 280,
    val cropSystemBars: Boolean = true,
    val hyperOsFocusCompat: Boolean = true,
    val saveDebugScreenshots: Boolean = false,

    // Recognition strategy & local rules
    val strategy: RecognitionStrategy = RecognitionStrategy.HYBRID_LOCAL_FIRST,
    val enableExpressRule: Boolean = true,
    val enableFoodRule: Boolean = true,
    val enableQueueTicketRule: Boolean = true,
    val customRegexRules: String = "",

    // Direct notification extraction
    val notificationExtractionEnabled: Boolean = false,
    val watchedPackages: Set<String> = DEFAULT_WATCHED_PACKAGES,

    // Cloud model settings (API key stored encrypted in SecureKeyStore)
    val providerPreset: AiProviderPreset = AiProviderPreset.ALIYUN_QWEN,
    val cloudEndpoint: String = AiProviderPreset.ALIYUN_QWEN.endpoint,
    val cloudModel: String = AiProviderPreset.ALIYUN_QWEN.defaultVisionModel,
    val cloudRequestMode: CloudRequestMode = CloudRequestMode.VISION_DIRECT,
    val customPrompt: String = "",

    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accentPaletteIndex: Int = 0,
    val language: AppLanguage = AppLanguage.SYSTEM
) {
    companion object {
        val DEFAULT_WATCHED_PACKAGES: Set<String> = linkedSetOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.cainiao.wireless",
            "com.fcbox.hivebox",
            "com.sf.activity",
            "com.tencent.mm",
            "com.eg.android.AlipayGphone",
            "com.sankuai.meituan",
            "com.sankuai.meituan.takeoutnew",
            "com.taobao.taobao",
            "com.jingdong.app.mall",
            "me.ele"
        )
    }
}
