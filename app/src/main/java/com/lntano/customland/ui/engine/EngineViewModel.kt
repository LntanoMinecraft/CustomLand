package com.lntano.customland.ui.engine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.ai.ConnectivityTestOutcome
import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EngineUiState(
    val settings: AppSettings = AppSettings(),
    val notificationListenerGranted: Boolean = false,
    val draftPreset: AiProviderPreset = AiProviderPreset.ALIYUN_QWEN,
    val draftEndpoint: String = AiProviderPreset.ALIYUN_QWEN.endpoint,
    val draftApiKey: String = "",
    val draftModel: String = AiProviderPreset.ALIYUN_QWEN.defaultVisionModel,
    val draftRequestMode: CloudRequestMode = CloudRequestMode.VISION_DIRECT,
    val draftCustomPrompt: String = "",
    val draftCustomRegex: String = "",
    val isTestingConnection: Boolean = false,
    val lastTestOutcome: ConnectivityTestOutcome? = null
)

class EngineViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CustomLandApp
    private val _uiState = MutableStateFlow(EngineUiState())
    val uiState: StateFlow<EngineUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var draftsInitialized = false

    init {
        refreshListenerPermission()
        viewModelScope.launch {
            val savedKey = app.settingsRepository.getApiKey()
            app.settingsRepository.settingsFlow.collect { settings ->
                _uiState.update { current ->
                    if (!draftsInitialized) {
                        draftsInitialized = true
                        current.copy(
                            settings = settings,
                            draftPreset = settings.providerPreset,
                            draftEndpoint = settings.cloudEndpoint,
                            draftApiKey = savedKey,
                            draftModel = settings.cloudModel,
                            draftRequestMode = settings.cloudRequestMode,
                            draftCustomPrompt = settings.customPrompt,
                            draftCustomRegex = settings.customRegexRules
                        )
                    } else {
                        current.copy(settings = settings)
                    }
                }
            }
        }
    }

    fun refreshListenerPermission() {
        val granted = app.rootPermissionHelper.isNotificationListenerEnabled()
        _uiState.update { it.copy(notificationListenerGranted = granted) }
    }

    fun selectStrategy(strategy: RecognitionStrategy) {
        viewModelScope.launch {
            app.settingsRepository.setStrategy(strategy)
        }
    }

    fun toggleNotificationExtraction(enabled: Boolean) {
        viewModelScope.launch {
            app.settingsRepository.setNotificationExtractionEnabled(enabled)
        }
    }

    fun addWatchedPackage(pkg: String) {
        val clean = pkg.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = _uiState.value.settings.watchedPackages + clean
            app.settingsRepository.setWatchedPackages(updated)
        }
    }

    fun removeWatchedPackage(pkg: String) {
        viewModelScope.launch {
            val updated = _uiState.value.settings.watchedPackages - pkg
            app.settingsRepository.setWatchedPackages(updated)
        }
    }

    fun updateRuleToggle(express: Boolean? = null, food: Boolean? = null, queueTicket: Boolean? = null) {
        val s = _uiState.value.settings
        viewModelScope.launch {
            app.settingsRepository.setLocalRules(
                express = express ?: s.enableExpressRule,
                food = food ?: s.enableFoodRule,
                queueTicket = queueTicket ?: s.enableQueueTicketRule,
                customRegex = _uiState.value.draftCustomRegex
            )
        }
    }

    fun updateDraftCustomRegex(regex: String) {
        _uiState.update { it.copy(draftCustomRegex = regex) }
    }

    fun selectProviderPreset(preset: AiProviderPreset) {
        _uiState.update { state ->
            val mode = if (preset.supportsVision) {
                state.draftRequestMode
            } else {
                CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT
            }
            val model = if (preset == AiProviderPreset.CUSTOM) {
                state.draftModel
            } else if (mode == CloudRequestMode.VISION_DIRECT) {
                preset.defaultVisionModel
            } else {
                preset.defaultTextModel
            }
            val endpoint = if (preset == AiProviderPreset.CUSTOM) {
                state.draftEndpoint
            } else {
                preset.endpoint
            }
            state.copy(
                draftPreset = preset,
                draftEndpoint = endpoint,
                draftModel = model,
                draftRequestMode = mode,
                lastTestOutcome = null
            )
        }
    }

    fun updateDraftEndpoint(value: String) = _uiState.update { it.copy(draftEndpoint = value) }
    fun updateDraftApiKey(value: String) = _uiState.update { it.copy(draftApiKey = value) }
    fun updateDraftModel(value: String) = _uiState.update { it.copy(draftModel = value) }
    fun updateDraftCustomPrompt(value: String) = _uiState.update { it.copy(draftCustomPrompt = value) }

    fun selectCloudRequestMode(mode: CloudRequestMode) {
        _uiState.update { state ->
            val effectiveMode = if (!state.draftPreset.supportsVision) {
                CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT
            } else {
                mode
            }
            val nextModel = if (state.draftPreset != AiProviderPreset.CUSTOM) {
                if (effectiveMode == CloudRequestMode.VISION_DIRECT) {
                    state.draftPreset.defaultVisionModel
                } else {
                    state.draftPreset.defaultTextModel
                }
            } else {
                state.draftModel
            }
            state.copy(draftRequestMode = effectiveMode, draftModel = nextModel)
        }
    }

    fun saveAllEngineDrafts() {
        val state = _uiState.value
        val s = state.settings
        viewModelScope.launch {
            app.settingsRepository.setLocalRules(
                express = s.enableExpressRule,
                food = s.enableFoodRule,
                queueTicket = s.enableQueueTicketRule,
                customRegex = state.draftCustomRegex
            )
            app.settingsRepository.setCloudConfig(
                preset = state.draftPreset,
                endpoint = state.draftEndpoint,
                model = state.draftModel,
                requestMode = state.draftRequestMode,
                customPrompt = state.draftCustomPrompt,
                apiKey = state.draftApiKey
            )
            _events.emit(app.getString(R.string.engine_saved_toast))
        }
    }

    fun testCloudConnectivity() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, lastTestOutcome = null) }
            try {
                val outcome = app.cloudAiRecognizer.testConnectivity(
                    endpoint = state.draftEndpoint,
                    apiKey = state.draftApiKey,
                    model = state.draftModel
                )
                _uiState.update { it.copy(lastTestOutcome = outcome) }
                val message = if (outcome.success) {
                    app.getString(R.string.engine_test_ok, outcome.latencyMs)
                } else {
                    app.getString(R.string.engine_test_fail, outcome.message)
                }
                _events.emit(message)
            } finally {
                _uiState.update { it.copy(isTestingConnection = false) }
            }
        }
    }
}
