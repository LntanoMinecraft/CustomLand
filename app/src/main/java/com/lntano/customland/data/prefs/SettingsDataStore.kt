package com.lntano.customland.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "customland_settings_v2"
)

class SettingsDataStore(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val preset = AiProviderPreset.fromId(
                prefs[KEY_PROVIDER_PRESET] ?: AiProviderPreset.ALIYUN_QWEN.id
            )
            AppSettings(
                runMode = prefs[KEY_RUN_MODE]?.let { runCatching { RunMode.valueOf(it) }.getOrNull() }
                    ?: RunMode.ACCESSIBILITY,
                tileCollapseDelayMs = (prefs[KEY_TILE_DELAY_MS] ?: 280).coerceIn(150, 600),
                cropSystemBars = prefs[KEY_CROP_SYSTEM_BARS] ?: true,
                hyperOsFocusCompat = prefs[KEY_HYPEROS_COMPAT] ?: true,
                saveDebugScreenshots = prefs[KEY_SAVE_DEBUG_SCREENSHOTS] ?: false,
                strategy = prefs[KEY_STRATEGY]?.let {
                    runCatching { RecognitionStrategy.valueOf(it) }.getOrNull()
                } ?: RecognitionStrategy.HYBRID_LOCAL_FIRST,
                enableExpressRule = prefs[KEY_RULE_EXPRESS] ?: true,
                enableFoodRule = prefs[KEY_RULE_FOOD] ?: true,
                enableQueueTicketRule = prefs[KEY_RULE_QUEUE_TICKET] ?: true,
                customRegexRules = prefs[KEY_CUSTOM_REGEX] ?: "",
                notificationExtractionEnabled = prefs[KEY_NOTIF_EXTRACTION_ENABLED] ?: false,
                watchedPackages = prefs[KEY_WATCHED_PACKAGES] ?: AppSettings.DEFAULT_WATCHED_PACKAGES,
                providerPreset = preset,
                cloudEndpoint = prefs[KEY_CLOUD_ENDPOINT] ?: preset.endpoint,
                cloudModel = prefs[KEY_CLOUD_MODEL] ?: preset.defaultVisionModel,
                cloudRequestMode = prefs[KEY_CLOUD_REQUEST_MODE]?.let {
                    runCatching { CloudRequestMode.valueOf(it) }.getOrNull()
                } ?: if (preset.supportsVision) {
                    CloudRequestMode.VISION_DIRECT
                } else {
                    CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT
                },
                thinkingEffort = prefs[KEY_CLOUD_THINKING_EFFORT]?.let {
                    runCatching { ThinkingEffort.valueOf(it) }.getOrNull()
                } ?: ThinkingEffort.OFF,
                customPrompt = prefs[KEY_CUSTOM_PROMPT] ?: "",
                themeMode = prefs[KEY_THEME_MODE]?.let {
                    runCatching { ThemeMode.valueOf(it) }.getOrNull()
                } ?: ThemeMode.SYSTEM,
                dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: true,
                accentPaletteIndex = (prefs[KEY_ACCENT_PALETTE] ?: 0).coerceIn(0, 6),
                language = prefs[KEY_LANGUAGE]?.let {
                    runCatching { AppLanguage.valueOf(it) }.getOrNull()
                } ?: AppLanguage.SYSTEM
            )
        }

    suspend fun updateRunMode(mode: RunMode) = dataStore.edit { it[KEY_RUN_MODE] = mode.name }

    suspend fun updateTileCollapseDelayMs(delayMs: Int) = dataStore.edit {
        it[KEY_TILE_DELAY_MS] = delayMs.coerceIn(150, 600)
    }

    suspend fun updateCropSystemBars(enabled: Boolean) = dataStore.edit {
        it[KEY_CROP_SYSTEM_BARS] = enabled
    }

    suspend fun updateHyperOsFocusCompat(enabled: Boolean) = dataStore.edit {
        it[KEY_HYPEROS_COMPAT] = enabled
    }

    suspend fun updateSaveDebugScreenshots(enabled: Boolean) = dataStore.edit {
        it[KEY_SAVE_DEBUG_SCREENSHOTS] = enabled
    }

    suspend fun updateStrategy(strategy: RecognitionStrategy) = dataStore.edit {
        it[KEY_STRATEGY] = strategy.name
    }

    suspend fun updateLocalRules(
        express: Boolean,
        food: Boolean,
        queueTicket: Boolean,
        customRegex: String
    ) = dataStore.edit {
        it[KEY_RULE_EXPRESS] = express
        it[KEY_RULE_FOOD] = food
        it[KEY_RULE_QUEUE_TICKET] = queueTicket
        it[KEY_CUSTOM_REGEX] = customRegex
    }

    suspend fun updateNotificationExtractionEnabled(enabled: Boolean) = dataStore.edit {
        it[KEY_NOTIF_EXTRACTION_ENABLED] = enabled
    }

    suspend fun updateWatchedPackages(packages: Set<String>) = dataStore.edit {
        it[KEY_WATCHED_PACKAGES] = packages
    }

    suspend fun updateThinkingEffort(effort: ThinkingEffort) = dataStore.edit {
        it[KEY_CLOUD_THINKING_EFFORT] = effort.name
    }

    suspend fun updateCloudConfig(
        preset: AiProviderPreset,
        endpoint: String,
        model: String,
        requestMode: CloudRequestMode,
        thinkingEffort: ThinkingEffort,
        customPrompt: String
    ) = dataStore.edit {
        it[KEY_PROVIDER_PRESET] = preset.id
        it[KEY_CLOUD_ENDPOINT] = endpoint.trim()
        it[KEY_CLOUD_MODEL] = model.trim()
        it[KEY_CLOUD_REQUEST_MODE] = requestMode.name
        it[KEY_CLOUD_THINKING_EFFORT] = thinkingEffort.name
        it[KEY_CUSTOM_PROMPT] = customPrompt
    }

    suspend fun updateThemeMode(mode: ThemeMode) = dataStore.edit {
        it[KEY_THEME_MODE] = mode.name
    }

    suspend fun updateDynamicColor(enabled: Boolean) = dataStore.edit {
        it[KEY_DYNAMIC_COLOR] = enabled
    }

    suspend fun updateAccentPaletteIndex(index: Int) = dataStore.edit {
        it[KEY_ACCENT_PALETTE] = index.coerceIn(0, 6)
    }

    suspend fun updateLanguage(language: AppLanguage) = dataStore.edit {
        it[KEY_LANGUAGE] = language.name
    }

    private companion object {
        val KEY_RUN_MODE = stringPreferencesKey("run_mode")
        val KEY_TILE_DELAY_MS = intPreferencesKey("tile_delay_ms")
        val KEY_CROP_SYSTEM_BARS = booleanPreferencesKey("crop_system_bars")
        val KEY_HYPEROS_COMPAT = booleanPreferencesKey("hyperos_compat")
        val KEY_SAVE_DEBUG_SCREENSHOTS = booleanPreferencesKey("save_debug_screenshots")

        val KEY_STRATEGY = stringPreferencesKey("strategy")
        val KEY_RULE_EXPRESS = booleanPreferencesKey("rule_express")
        val KEY_RULE_FOOD = booleanPreferencesKey("rule_food")
        val KEY_RULE_QUEUE_TICKET = booleanPreferencesKey("rule_queue_ticket")
        val KEY_CUSTOM_REGEX = stringPreferencesKey("custom_regex")

        val KEY_NOTIF_EXTRACTION_ENABLED = booleanPreferencesKey("notif_extraction_enabled")
        val KEY_WATCHED_PACKAGES = stringSetPreferencesKey("watched_packages")

        val KEY_PROVIDER_PRESET = stringPreferencesKey("provider_preset")
        val KEY_CLOUD_ENDPOINT = stringPreferencesKey("cloud_endpoint")
        val KEY_CLOUD_MODEL = stringPreferencesKey("cloud_model")
        val KEY_CLOUD_REQUEST_MODE = stringPreferencesKey("cloud_request_mode")
        val KEY_CLOUD_THINKING_EFFORT = stringPreferencesKey("cloud_thinking_effort")
        val KEY_CUSTOM_PROMPT = stringPreferencesKey("custom_prompt")

        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_ACCENT_PALETTE = intPreferencesKey("accent_palette")
        val KEY_LANGUAGE = stringPreferencesKey("language")
    }
}
