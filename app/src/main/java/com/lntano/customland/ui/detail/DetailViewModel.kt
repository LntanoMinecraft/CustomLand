package com.lntano.customland.ui.detail

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.data.db.ExtractionLogEntity
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordCategory
import com.lntano.customland.data.db.RecordStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class DetailUiState(
    val record: PickupRecordEntity? = null,
    val log: ExtractionLogEntity? = null,
    val screenshotFile: File? = null
)

class DetailViewModel(
    application: Application,
    private val recordId: Long
) : AndroidViewModel(application) {

    private val app = application as CustomLandApp

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<DetailUiState> = combine(
        app.pickupRepository.observeRecord(recordId),
        app.pickupRepository.observeLatestLogForRecord(recordId)
    ) { record, log ->
        DetailUiState(
            record = record,
            log = log,
            screenshotFile = app.pickupRepository.resolveScreenshotFile(record?.screenshotPath)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DetailUiState()
    )

    fun saveEdits(code: String, merchant: String, detailInfo: String) {
        val current = uiState.value.record ?: return
        val cleanCode = code.trim()
        if (cleanCode.isEmpty()) return

        val prefix = when (current.categoryEnum) {
            RecordCategory.EXPRESS -> "取件"
            RecordCategory.FOOD -> "取餐"
            RecordCategory.QUEUE -> "排号"
            RecordCategory.TICKET -> "票务"
            RecordCategory.OTHER -> "凭证"
        }

        val updated = current.copy(
            code = cleanCode,
            merchant = merchant.trim().ifEmpty { current.merchant },
            detailInfo = detailInfo.trim(),
            shortTitle = PickupRuleParser.buildShortTitle(prefix, cleanCode),
            updatedAt = System.currentTimeMillis()
        )

        viewModelScope.launch {
            app.pickupRepository.updateRecord(updated)
            if (updated.statusEnum == RecordStatus.ACTIVE) {
                val settings = app.settingsRepository.currentSettings()
                val notifId = app.notificationManager.postPickupNotification(
                    record = updated,
                    hyperOsCompatEnabled = settings.hyperOsFocusCompat
                )
                if (notifId != updated.notificationId) {
                    app.pickupRepository.updateNotificationId(updated.id, notifId)
                }
            }
            _events.emit(app.getString(R.string.detail_saved_toast))
        }
    }

    fun deleteRecord(onDeleted: () -> Unit) {
        val current = uiState.value.record
        viewModelScope.launch {
            if (current != null && current.notificationId > 0) {
                app.notificationManager.cancel(current.notificationId)
            }
            app.pickupRepository.deleteRecord(recordId)
            onDeleted()
        }
    }

    fun copyRedactedDiagnosticLog() {
        viewModelScope.launch {
            val state = uiState.value
            val record = state.record
            val log = state.log
            val apiKey = app.settingsRepository.getApiKey()

            val rawDump = buildString {
                appendLine("=== CustomLand Diagnostic Log ===")
                if (record != null) {
                    appendLine("RecordId: ${record.id}")
                    appendLine("Category: ${record.category}")
                    appendLine("Code: ${record.code}")
                    appendLine("Merchant: ${record.merchant}")
                    appendLine("Source: ${record.sourceType} (${record.sourcePackage ?: "N/A"})")
                    appendLine("Engine: ${record.engineUsed}")
                }
                if (log != null) {
                    appendLine("Duration: ${log.durationMs} ms")
                    appendLine("Success: ${log.isSuccess}")
                    log.errorMessage?.let { appendLine("Error: $it") }
                    log.ocrRawText?.let {
                        appendLine("\n--- Local OCR ---")
                        appendLine(it)
                    }
                    log.aiRequestSummary?.let {
                        appendLine("\n--- Cloud Request ---")
                        appendLine(it)
                    }
                    log.reasoningContent?.takeIf { it.isNotBlank() }?.let {
                        appendLine("\n--- Reasoning Content ---")
                        appendLine(it)
                    }
                    log.aiRawResponse?.let {
                        appendLine("\n--- Cloud Response ---")
                        appendLine(it)
                    }
                }
            }

            val redacted = LogSanitizer.sanitize(rawDump, apiKey)
            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("customland_log", redacted))
            _events.emit(app.getString(R.string.detail_log_copied))
        }
    }

    class Factory(
        private val application: Application,
        private val recordId: Long
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DetailViewModel(application, recordId) as T
        }
    }
}
