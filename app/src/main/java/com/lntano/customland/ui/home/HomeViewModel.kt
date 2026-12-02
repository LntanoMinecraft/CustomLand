package com.lntano.customland.ui.home

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.pipeline.ExtractionOutcome
import com.lntano.customland.core.root.PermissionStatusSnapshot
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordStatus
import com.lntano.customland.data.db.SourceType
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.RunMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RecordFilter {
    ACTIVE,
    PICKED_UP,
    ALL
}

data class HomeUiState(
    val settings: AppSettings = AppSettings(),
    val filter: RecordFilter = RecordFilter.ACTIVE,
    val records: List<PickupRecordEntity> = emptyList(),
    val activeCount: Int = 0,
    val pickedCount: Int = 0,
    val totalCount: Int = 0,
    val permissions: PermissionStatusSnapshot = PermissionStatusSnapshot(),
    val isRecognizing: Boolean = false
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CustomLandApp
    private val selectedFilter = MutableStateFlow(RecordFilter.ACTIVE)
    private val permissionsState = MutableStateFlow(PermissionStatusSnapshot())
    private val isRecognizingState = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        app.settingsRepository.settingsFlow,
        app.pickupRepository.allRecords,
        selectedFilter,
        permissionsState,
        isRecognizingState
    ) { settings, allRecords, filter, perms, recognizing ->
        val active = allRecords.filter { it.statusEnum == RecordStatus.ACTIVE }
        val picked = allRecords.filter { it.statusEnum == RecordStatus.PICKED_UP }
        val filtered = when (filter) {
            RecordFilter.ACTIVE -> active
            RecordFilter.PICKED_UP -> picked
            RecordFilter.ALL -> allRecords
        }
        HomeUiState(
            settings = settings,
            filter = filter,
            records = filtered,
            activeCount = active.size,
            pickedCount = picked.size,
            totalCount = allRecords.size,
            permissions = perms,
            isRecognizing = recognizing
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    init {
        refreshPermissions()
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            val snapshot = app.rootPermissionHelper.inspectStatus(checkRoot = false)
            permissionsState.value = snapshot
            val settings = app.settingsRepository.currentSettings()
            if (settings.runMode == RunMode.ROOT && snapshot.hasAnyMissingForRootMode) {
                app.rootPermissionHelper.ensureRootPermissionsIfNeeded("主界面恢复检测")
                permissionsState.value = app.rootPermissionHelper.inspectStatus(checkRoot = false)
            }
        }
    }

    fun selectFilter(filter: RecordFilter) {
        selectedFilter.value = filter
    }

    fun copyCode(code: String) {
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("pickup_code", code))
        viewModelScope.launch {
            _events.emit(app.getString(R.string.notif_copied_toast, code))
        }
    }

    fun markPickedUp(record: PickupRecordEntity) {
        viewModelScope.launch {
            app.pickupRepository.markPickedUp(record.id)
            if (record.notificationId > 0) {
                app.notificationManager.cancel(record.notificationId)
            }
            _events.emit(app.getString(R.string.notif_marked_picked_toast))
        }
    }

    fun repostToIsland(record: PickupRecordEntity) {
        viewModelScope.launch {
            val settings = app.settingsRepository.currentSettings()
            if (record.statusEnum != RecordStatus.ACTIVE) {
                app.pickupRepository.markActive(record.id)
            }
            val activeRecord = record.copy(status = RecordStatus.ACTIVE.name)
            val notifId = app.notificationManager.postPickupNotification(
                record = activeRecord,
                hyperOsCompatEnabled = settings.hyperOsFocusCompat
            )
            if (notifId != record.notificationId) {
                app.pickupRepository.updateNotificationId(record.id, notifId)
            }
            _events.emit(app.getString(R.string.home_card_reposted_toast))
        }
    }

    fun clearPickedUp() {
        viewModelScope.launch {
            app.pickupRepository.clearPickedUpRecords()
            _events.emit(app.getString(R.string.home_cleared_picked_toast))
        }
    }

    fun recognizePickedImage(uri: Uri) {
        viewModelScope.launch {
            isRecognizingState.value = true
            try {
                when (val outcome = app.extractionCoordinator.processImageUri(uri, SourceType.PICKER)) {
                    is ExtractionOutcome.Success -> {
                        _events.emit(app.getString(R.string.home_recognize_success, outcome.record.code))
                    }

                    is ExtractionOutcome.Failure -> {
                        _events.emit(app.getString(R.string.home_recognize_failed, outcome.reason))
                    }
                }
            } finally {
                isRecognizingState.value = false
            }
        }
    }

    fun runSilentRootFix() {
        viewModelScope.launch {
            val settings = app.settingsRepository.currentSettings()
            val result = app.rootPermissionHelper.configurePermissionsSilently()
            permissionsState.value = app.rootPermissionHelper.inspectStatus(checkRoot = false)
            val msg = if (result.rootGranted) {
                app.getString(R.string.settings_root_done_toast)
            } else {
                if (settings.runMode == RunMode.ROOT) {
                    app.settingsRepository.setRunMode(RunMode.ACCESSIBILITY)
                }
                app.getString(R.string.settings_root_denied_toast)
            }
            _events.emit(msg)
        }
    }
}
