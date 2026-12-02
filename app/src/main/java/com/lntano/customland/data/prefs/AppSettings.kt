package com.lntano.customland.data.prefs

import kotlinx.serialization.Serializable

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

@Serializable
enum class ThinkingEffort {
    AUTO,
    OFF,
    LOW,
    MEDIUM,
    HIGH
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
    val presetModels: List<String>,
    val supportsVision: Boolean
) {
    ALIYUN_QWEN(
        id = "aliyun_qwen",
        endpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        defaultVisionModel = "qwen-vl-plus",
        defaultTextModel = "qwen-plus",
        presetModels = listOf(
            "qwen-vl-plus",
            "qwen-vl-max",
            "qwen3-vl-plus",
            "qwen-plus",
            "qwen-turbo"
        ),
        supportsVision = true
    ),
    DEEPSEEK(
        id = "deepseek",
        endpoint = "https://api.deepseek.com/chat/completions",
        defaultVisionModel = "deepseek-chat",
        defaultTextModel = "deepseek-chat",
        presetModels = listOf(
            "deepseek-chat",
            "deepseek-reasoner"
        ),
        supportsVision = false
    ),
    ZHIPU(
        id = "zhipu",
        endpoint = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
        defaultVisionModel = "glm-4v-flash",
        defaultTextModel = "glm-4-flash",
        presetModels = listOf(
            "glm-4v-flash",
            "glm-4.5v",
            "glm-4-flash",
            "glm-4.5-air"
        ),
        supportsVision = true
    ),
    SILICONFLOW(
        id = "siliconflow",
        endpoint = "https://api.siliconflow.cn/v1/chat/completions",
        defaultVisionModel = "Qwen/Qwen2.5-VL-7B-Instruct",
        defaultTextModel = "Qwen/Qwen2.5-7B-Instruct",
        presetModels = listOf(
            "Qwen/Qwen2.5-VL-7B-Instruct",
            "Qwen/Qwen2.5-VL-72B-Instruct",
            "Qwen/Qwen2.5-7B-Instruct",
            "deepseek-ai/DeepSeek-V3"
        ),
        supportsVision = true
    ),
    GEMINI(
        id = "gemini",
        endpoint = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        defaultVisionModel = "gemini-2.5-flash",
        defaultTextModel = "gemini-2.5-flash",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.5-pro"
        ),
        supportsVision = true
    ),
    CUSTOM(
        id = "custom",
        endpoint = "",
        defaultVisionModel = "",
        defaultTextModel = "",
        presetModels = emptyList(),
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
    val thinkingEffort: ThinkingEffort = ThinkingEffort.OFF,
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

        /**
         * Fallback localized display names for preset packages when not installed on device.
         */
        val KNOWN_PACKAGE_LABELS: Map<String, String> = mapOf(
            "com.google.android.apps.messaging" to "Google 信息",
            "com.android.mms" to "系统短信",
            "com.samsung.android.messaging" to "三星信息",
            "com.cainiao.wireless" to "菜鸟",
            "com.fcbox.hivebox" to "丰巢",
            "com.sf.activity" to "顺丰速运",
            "com.tencent.mm" to "微信",
            "com.eg.android.AlipayGphone" to "支付宝",
            "com.sankuai.meituan" to "美团",
            "com.sankuai.meituan.takeoutnew" to "美团外卖",
            "com.taobao.taobao" to "淘宝",
            "com.jingdong.app.mall" to "京东",
            "me.ele" to "饿了么",
            "com.lucky.luckyclient" to "瑞幸咖啡"
        )
    }
}
