package com.lntano.customland.data.repository

import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.AppLanguage
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.data.prefs.RunMode
import com.lntano.customland.data.prefs.SecureKeyStore
import com.lntano.customland.data.prefs.SettingsDataStore
import com.lntano.customland.data.prefs.ThemeMode
import com.lntano.customland.data.prefs.ThinkingEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class SettingsRepository(
    private val dataStore: SettingsDataStore,
    private val secureKeyStore: SecureKeyStore
) {
    val settingsFlow: Flow<AppSettings> = dataStore.settingsFlow

    suspend fun currentSettings(): AppSettings = settingsFlow.first()

    suspend fun getApiKey(): String = withContext(Dispatchers.IO) {
        secureKeyStore.getApiKey()
    }

    fun getApiKeyBlocking(): String = secureKeyStore.getApiKey()

    suspend fun saveApiKey(apiKey: String) = withContext(Dispatchers.IO) {
        secureKeyStore.saveApiKey(apiKey)
    }

    suspend fun setRunMode(mode: RunMode) {
        dataStore.updateRunMode(mode)
        AppLogger.permission(
            tag = "Settings",
            title = "运行模式变更",
            summary = "已切换至 ${mode.name}"
        )
    }

    suspend fun setTileCollapseDelayMs(delayMs: Int) = dataStore.updateTileCollapseDelayMs(delayMs)

    suspend fun setCropSystemBars(enabled: Boolean) = dataStore.updateCropSystemBars(enabled)

    suspend fun setHyperOsFocusCompat(enabled: Boolean) =
        dataStore.updateHyperOsFocusCompat(enabled)

    suspend fun setSaveDebugScreenshots(enabled: Boolean) =
        dataStore.updateSaveDebugScreenshots(enabled)

    suspend fun setStrategy(strategy: RecognitionStrategy) {
        dataStore.updateStrategy(strategy)
        AppLogger.permission(
            tag = "Settings",
            title = "识别策略变更",
            summary = "当前策略：${strategy.name}"
        )
    }

    suspend fun setLocalRules(
        express: Boolean,
        food: Boolean,
        queueTicket: Boolean,
        customRegex: String
    ) = dataStore.updateLocalRules(express, food, queueTicket, customRegex)

    suspend fun setNotificationExtractionEnabled(enabled: Boolean) {
        dataStore.updateNotificationExtractionEnabled(enabled)
        AppLogger.permission(
            tag = "Settings",
            title = "通知直通开关",
            summary = if (enabled) "已开启通知直通提取" else "已关闭通知直通提取"
        )
    }

    suspend fun setWatchedPackages(packages: Set<String>) {
        dataStore.updateWatchedPackages(packages)
        AppLogger.permission(
            tag = "Settings",
            title = "监听应用更新",
            summary = "已选 ${packages.size} 个应用"
        )
    }

    suspend fun setThinkingEffort(effort: ThinkingEffort) {
        dataStore.updateThinkingEffort(effort)
        AppLogger.permission(
            tag = "Settings",
            title = "思考强度变更",
            summary = "当前档位：${effort.name}"
        )
    }

    suspend fun setCloudConfig(
        preset: AiProviderPreset,
        endpoint: String,
        model: String,
        requestMode: CloudRequestMode,
        thinkingEffort: ThinkingEffort,
        customPrompt: String,
        apiKey: String
    ) {
        dataStore.updateCloudConfig(preset, endpoint, model, requestMode, thinkingEffort, customPrompt)
        saveApiKey(apiKey)
        AppLogger.permission(
            tag = "Settings",
            title = "云端模型配置更新",
            summary = "${preset.id} · $model · ${requestMode.name} · 思考:${thinkingEffort.name}"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.updateThemeMode(mode)

    suspend fun setDynamicColor(enabled: Boolean) = dataStore.updateDynamicColor(enabled)

    suspend fun setAccentPaletteIndex(index: Int) = dataStore.updateAccentPaletteIndex(index)

    suspend fun setLanguage(language: AppLanguage) = dataStore.updateLanguage(language)
}
