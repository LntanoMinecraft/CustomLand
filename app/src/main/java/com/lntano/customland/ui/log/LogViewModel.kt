package com.lntano.customland.ui.log

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.log.LogSanitizer
import com.lntano.customland.data.db.AppLogEntity
import com.lntano.customland.data.db.LogCategory
import com.lntano.customland.data.db.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogUiState(
    val searchQuery: String = "",
    val selectedCategory: LogCategory? = null,
    val errorsOnly: Boolean = false,
    val logs: List<AppLogEntity> = emptyList(),
    val totalCount: Int = 0,
    val errorCount: Int = 0
)

class LogViewModel(
    application: Application,
    initialCategoryName: String?
) : AndroidViewModel(application) {

    private val app = application as CustomLandApp
    private val logDao = app.database.appLogDao()

    private val searchQueryFlow = MutableStateFlow("")
    private val selectedCategoryFlow = MutableStateFlow(
        initialCategoryName?.let { raw -> runCatching { LogCategory.valueOf(raw) }.getOrNull() }
    )
    private val errorsOnlyFlow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<LogUiState> = combine(
        logDao.observeAll(),
        searchQueryFlow,
        selectedCategoryFlow,
        errorsOnlyFlow
    ) { allLogs, query, category, errorsOnly ->
        val q = query.trim().lowercase(Locale.getDefault())
        val filtered = allLogs.filter { entry ->
            val categoryMatch = category == null || entry.categoryEnum == category
            val levelMatch = !errorsOnly || entry.levelEnum == LogLevel.ERROR || entry.levelEnum == LogLevel.WARN
            val queryMatch = q.isEmpty() ||
                entry.title.lowercase(Locale.getDefault()).contains(q) ||
                entry.tag.lowercase(Locale.getDefault()).contains(q) ||
                entry.summary.lowercase(Locale.getDefault()).contains(q) ||
                (entry.detailPayload?.lowercase(Locale.getDefault())?.contains(q) == true)
            categoryMatch && levelMatch && queryMatch
        }
        LogUiState(
            searchQuery = query,
            selectedCategory = category,
            errorsOnly = errorsOnly,
            logs = filtered,
            totalCount = allLogs.size,
            errorCount = allLogs.count { it.levelEnum == LogLevel.ERROR }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LogUiState(selectedCategory = selectedCategoryFlow.value)
    )

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun selectCategory(category: LogCategory?) {
        selectedCategoryFlow.value = category
    }

    fun toggleErrorsOnly() {
        errorsOnlyFlow.value = !errorsOnlyFlow.value
    }

    fun copyAllSanitizedLogs() {
        viewModelScope.launch {
            val dump = buildSanitizedExportText(uiState.value.logs)
            copyToClipboard("customland_logs", dump)
            _events.emit(app.getString(R.string.logs_copied_toast))
        }
    }

    fun copySingleEntry(entry: AppLogEntity) {
        viewModelScope.launch {
            val apiKey = app.settingsRepository.getApiKey()
            val formatted = LogSanitizer.sanitize(formatSingleEntry(entry), apiKey)
            copyToClipboard("customland_log_${entry.id}", formatted)
            _events.emit(app.getString(R.string.logs_copied_toast))
        }
    }

    fun exportToUri(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val entries = uiState.value.logs.ifEmpty { logDao.getAllSnapshot() }
                    val content = buildSanitizedExportText(entries)
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Output stream unavailable")
                }.isSuccess
            }
            _events.emit(
                if (ok) app.getString(R.string.logs_exported_toast)
                else app.getString(R.string.logs_export_failed_toast)
            )
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                logDao.deleteAll()
            }
            _events.emit(app.getString(R.string.logs_cleared_toast))
        }
    }

    private suspend fun buildSanitizedExportText(entries: List<AppLogEntity>): String {
        val apiKey = app.settingsRepository.getApiKey()
        val raw = buildString {
            appendLine("=== CustomLand Runtime Logs (${entries.size}) ===")
            entries.forEach { entry ->
                appendLine()
                appendLine(formatSingleEntry(entry))
            }
        }
        return LogSanitizer.sanitize(raw, apiKey)
    }

    private fun formatSingleEntry(entry: AppLogEntity): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(entry.timestamp))
        return buildString {
            append("[$ts] [${entry.level}] [${entry.category}/${entry.tag}] ${entry.title}")
            entry.httpStatus?.let { append(" (HTTP $it)") }
            entry.durationMs?.let { append(" (${it}ms)") }
            appendLine()
            appendLine("Summary: ${entry.summary}")
            if (!entry.detailPayload.isNullOrBlank()) {
                appendLine("Detail:")
                appendLine(entry.detailPayload)
            }
        }.trimEnd()
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    class Factory(
        private val application: Application,
        private val initialCategoryName: String?
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LogViewModel(application, initialCategoryName) as T
        }
    }
}
