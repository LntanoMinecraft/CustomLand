package com.lntano.customland.ui.engine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.ai.CloudModelFetcher
import com.lntano.customland.core.ai.ConnectivityTestOutcome
import com.lntano.customland.core.ai.ModelFetchErrorCode
import com.lntano.customland.data.prefs.AiProviderPreset
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.data.prefs.ThinkingEffort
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
    val draftThinkingEffort: ThinkingEffort = ThinkingEffort.OFF,
    val draftCustomPrompt: String = "",
    val draftCustomRegex: String = "",
    val remoteModels: List<String> = emptyList(),
    val isFetchingModels: Boolean = false,
    val modelFetchError: String? = null,
    val hasFetchedCurrentEndpoint: Boolean = false,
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
                        val cached = app.cloudModelFetcher.getCachedModels(settings.cloudEndpoint)
                        current.copy(
                            settings = settings,
                            draftPreset = settings.providerPreset,
                            draftEndpoint = settings.cloudEndpoint,
                            draftApiKey = savedKey,
                            draftModel = settings.cloudModel,
                            draftRequestMode = settings.cloudRequestMode,
                            draftThinkingEffort = settings.thinkingEffort,
                            draftCustomPrompt = settings.customPrompt,
                            draftCustomRegex = settings.customRegexRules,
                            remoteModels = cached.orEmpty(),
                            hasFetchedCurrentEndpoint = cached != null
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

    fun toggleWatchedPackage(pkg: String, enabled: Boolean) {
        val clean = pkg.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value.settings.watchedPackages
            val updated = if (enabled) current + clean else current - clean
            app.settingsRepository.setWatchedPackages(updated)
        }
    }

    fun addWatchedPackage(pkg: String) {
        toggleWatchedPackage(pkg, true)
    }

    fun removeWatchedPackage(pkg: String) {
        toggleWatchedPackage(pkg, false)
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
            val cached = app.cloudModelFetcher.getCachedModels(endpoint)
            state.copy(
                draftPreset = preset,
                draftEndpoint = endpoint,
                draftModel = model,
                draftRequestMode = mode,
                remoteModels = cached.orEmpty(),
                hasFetchedCurrentEndpoint = cached != null,
                modelFetchError = null,
                lastTestOutcome = null
            )
        }
    }

    fun updateDraftEndpoint(value: String) {
        val cached = app.cloudModelFetcher.getCachedModels(value)
        _uiState.update {
            it.copy(
                draftEndpoint = value,
                remoteModels = cached.orEmpty(),
                hasFetchedCurrentEndpoint = cached != null,
                modelFetchError = null
            )
        }
    }

    fun updateDraftApiKey(value: String) = _uiState.update {
        it.copy(draftApiKey = value, modelFetchError = null)
    }

    fun updateDraftModel(value: String) = _uiState.update { it.copy(draftModel = value) }
    fun updateDraftCustomPrompt(value: String) = _uiState.update { it.copy(draftCustomPrompt = value) }

    fun onOpenModelPicker() {
        val state = _uiState.value
        val cached = app.cloudModelFetcher.getCachedModels(state.draftEndpoint)
        if (cached != null) {
            _uiState.update {
                it.copy(
                    remoteModels = cached,
                    hasFetchedCurrentEndpoint = true,
                    modelFetchError = null
                )
            }
            return
        }
        if (state.draftApiKey.isNotBlank() && !state.isFetchingModels) {
            fetchRemoteModels(forceRefresh = false)
        }
    }

    fun fetchRemoteModels(forceRefresh: Boolean) {
        val state = _uiState.value
        if (state.isFetchingModels) return

        val requestEndpoint = state.draftEndpoint
        val requestKey = state.draftApiKey
        val expectedUrl = CloudModelFetcher.deriveModelsUrl(requestEndpoint)

        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, modelFetchError = null) }
            try {
                val outcome = app.cloudModelFetcher.fetchModels(
                    endpoint = requestEndpoint,
                    apiKey = requestKey,
                    forceRefresh = forceRefresh
                )
                // Ignore stale responses if the user changed endpoint while request was in flight
                val currentUrl = CloudModelFetcher.deriveModelsUrl(_uiState.value.draftEndpoint)
                if (expectedUrl != null && currentUrl != expectedUrl) return@launch

                if (outcome.success) {
                    _uiState.update {
                        it.copy(
                            remoteModels = outcome.models,
                            hasFetchedCurrentEndpoint = true,
                            modelFetchError = null
                        )
                    }
                } else {
                    val friendlyError = when (outcome.errorCode) {
                        ModelFetchErrorCode.MISSING_API_KEY ->
                            app.getString(R.string.engine_model_error_missing_key)

                        ModelFetchErrorCode.INVALID_ENDPOINT ->
                            app.getString(R.string.engine_model_error_invalid_url)

                        ModelFetchErrorCode.EMPTY_OR_UNSUPPORTED ->
                            app.getString(R.string.engine_model_error_unsupported)

                        else ->
                            app.getString(
                                R.string.engine_model_error_failed,
                                outcome.errorDetail ?: "Error"
                            )
                    }
                    _uiState.update {
                        it.copy(modelFetchError = friendlyError)
                    }
                }
            } finally {
                _uiState.update { it.copy(isFetchingModels = false) }
            }
        }
    }

    fun selectThinkingEffort(effort: ThinkingEffort) {
        _uiState.update { it.copy(draftThinkingEffort = effort) }
        viewModelScope.launch {
            app.settingsRepository.setThinkingEffort(effort)
        }
    }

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
                thinkingEffort = state.draftThinkingEffort,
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
                    model = state.draftModel,
                    thinkingEffort = state.draftThinkingEffort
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
