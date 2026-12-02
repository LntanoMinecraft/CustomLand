package com.lntano.customland.data.repository

import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.AppLanguage
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.data.prefs.RunMode
import com.lntano.customland.data.prefs.SecureKeyStore
import com.lntano.customland.data.prefs.SettingsDataStore
import com.lntano.customland.data.prefs.ThemeMode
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

    suspend fun saveApiKey(apiKey: String) = withContext(Dispatchers.IO) {
        secureKeyStore.saveApiKey(apiKey)
    }

    suspend fun setRunMode(mode: RunMode) = dataStore.updateRunMode(mode)

    suspend fun setTileCollapseDelayMs(delayMs: Int) = dataStore.updateTileCollapseDelayMs(delayMs)

    suspend fun setCropSystemBars(enabled: Boolean) = dataStore.updateCropSystemBars(enabled)

    suspend fun setHyperOsFocusCompat(enabled: Boolean) =
        dataStore.updateHyperOsFocusCompat(enabled)

    suspend fun setSaveDebugScreenshots(enabled: Boolean) =
        dataStore.updateSaveDebugScreenshots(enabled)

    suspend fun setStrategy(strategy: RecognitionStrategy) = dataStore.updateStrategy(strategy)

    suspend fun setLocalRules(
        express: Boolean,
        food: Boolean,
        queueTicket: Boolean,
        customRegex: String
    ) = dataStore.updateLocalRules(express, food, queueTicket, customRegex)

    suspend fun setNotificationExtractionEnabled(enabled: Boolean) =
        dataStore.updateNotificationExtractionEnabled(enabled)

    suspend fun setWatchedPackages(packages: Set<String>) =
        dataStore.updateWatchedPackages(packages)

    suspend fun setCloudConfig(
        preset: AiProviderPreset,
        endpoint: String,
        model: String,
        requestMode: CloudRequestMode,
        customPrompt: String,
        apiKey: String
    ) {
        dataStore.updateCloudConfig(preset, endpoint, model, requestMode, customPrompt)
        saveApiKey(apiKey)
    }

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.updateThemeMode(mode)

    suspend fun setDynamicColor(enabled: Boolean) = dataStore.updateDynamicColor(enabled)

    suspend fun setAccentPaletteIndex(index: Int) = dataStore.updateAccentPaletteIndex(index)

    suspend fun setLanguage(language: AppLanguage) = dataStore.updateLanguage(language)
}
