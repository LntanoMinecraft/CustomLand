package com.lntano.customland.ui.settings

import android.app.Application
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.notification.HyperOsFocusAdapter
import com.lntano.customland.core.root.PermissionStatusSnapshot
import com.lntano.customland.core.root.RootSessionManager
import com.lntano.customland.data.prefs.AppLanguage
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.RunMode
import com.lntano.customland.data.prefs.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val permissions: PermissionStatusSnapshot = PermissionStatusSnapshot(),
    val hyperOsProtocolVersion: Int = 0,
    val cacheSizeBytes: Long = 0L,
    val logTotalCount: Int = 0,
    val logErrorCount: Int = 0,
    val isProbingRoot: Boolean = false,
    val isConfiguringPermissions: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CustomLandApp
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            hyperOsProtocolVersion = HyperOsFocusAdapter.getFocusProtocolVersion(application)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                app.settingsRepository.settingsFlow,
                app.database.appLogDao().observeTotalCount(),
                app.database.appLogDao().observeErrorCount()
            ) { settings, logCount, errorCount ->
                Triple(settings, logCount, errorCount)
            }.collect { (settings, logCount, errorCount) ->
                _uiState.update {
                    it.copy(
                        settings = settings,
                        logTotalCount = logCount,
                        logErrorCount = errorCount
                    )
                }
            }
        }
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            val perms = app.rootPermissionHelper.inspectStatus(checkRoot = false)
            val cacheBytes = app.pickupRepository.calculateCacheSizeBytes()
            _uiState.update {
                it.copy(
                    permissions = perms,
                    cacheSizeBytes = cacheBytes,
                    hyperOsProtocolVersion = HyperOsFocusAdapter.getFocusProtocolVersion(app)
                )
            }
        }
    }

    fun selectRunMode(targetMode: RunMode) {
        if (targetMode == _uiState.value.settings.runMode) return

        if (targetMode == RunMode.ACCESSIBILITY) {
            viewModelScope.launch {
                app.settingsRepository.setRunMode(RunMode.ACCESSIBILITY)
            }
            return
        }

        // Switching to Root mode probes libsu and immediately runs silent permission provisioning.
        viewModelScope.launch {
            _uiState.update { it.copy(isProbingRoot = true, isConfiguringPermissions = true) }
            try {
                val hasRoot = RootSessionManager.probeRoot()
                if (hasRoot) {
                    app.settingsRepository.setRunMode(RunMode.ROOT)
                    app.rootPermissionHelper.configurePermissionsSilently()
                    _events.emit(app.getString(R.string.settings_root_granted_toast))
                } else {
                    app.settingsRepository.setRunMode(RunMode.ACCESSIBILITY)
                    _events.emit(app.getString(R.string.settings_root_denied_toast))
                }
                refreshEnvironment()
            } finally {
                _uiState.update { it.copy(isProbingRoot = false, isConfiguringPermissions = false) }
            }
        }
    }

    fun runSilentRootPermissionSetup() {
        viewModelScope.launch {
            _uiState.update { it.copy(isConfiguringPermissions = true) }
            try {
                val result = app.rootPermissionHelper.configurePermissionsSilently()
                if (!result.rootGranted) {
                    app.settingsRepository.setRunMode(RunMode.ACCESSIBILITY)
                    _events.emit(app.getString(R.string.settings_root_denied_toast))
                } else {
                    _events.emit(app.getString(R.string.settings_root_done_toast))
                }
                refreshEnvironment()
            } finally {
                _uiState.update { it.copy(isConfiguringPermissions = false) }
            }
        }
    }

    fun setTileDelayMs(delayMs: Int) {
        viewModelScope.launch { app.settingsRepository.setTileCollapseDelayMs(delayMs) }
    }

    fun setCropSystemBars(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.setCropSystemBars(enabled) }
    }

    fun setHyperOsCompat(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.setHyperOsFocusCompat(enabled) }
    }

    fun setSaveDebugScreenshots(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.setSaveDebugScreenshots(enabled) }
    }

    fun clearCacheAndLogs() {
        viewModelScope.launch {
            app.pickupRepository.clearScreenshotsAndLogs()
            refreshEnvironment()
            _events.emit(app.getString(R.string.settings_cache_cleared_toast))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { app.settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { app.settingsRepository.setDynamicColor(enabled) }
    }

    fun setAccentPalette(index: Int) {
        viewModelScope.launch { app.settingsRepository.setAccentPaletteIndex(index) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            app.settingsRepository.setLanguage(language)
            applyAppLocale(language)
        }
    }

    private fun applyAppLocale(language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = app.getSystemService(LocaleManager::class.java)
            val locales = if (language.tag.isEmpty()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.tag)
            }
            localeManager?.applicationLocales = locales
        } else {
            val compat = if (language.tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.tag)
            }
            AppCompatDelegate.setApplicationLocales(compat)
        }
    }
}
