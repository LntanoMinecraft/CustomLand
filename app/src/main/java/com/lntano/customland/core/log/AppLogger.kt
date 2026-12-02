package com.lntano.customland.core.log

import com.lntano.customland.data.db.AppLogDao
import com.lntano.customland.data.db.AppLogEntity
import com.lntano.customland.data.db.LogCategory
import com.lntano.customland.data.db.LogLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Thread-safe global application logger persisting sanitized runtime, permission,
 * and cloud API telemetry asynchronously into Room (rolling retention of 500 rows).
 */
object AppLogger {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var dao: AppLogDao? = null

    @Volatile
    private var apiKeyProvider: () -> String = { "" }

    fun init(logDao: AppLogDao, activeApiKeyProvider: () -> String) {
        dao = logDao
        apiKeyProvider = activeApiKeyProvider
    }

    fun log(
        category: LogCategory,
        level: LogLevel,
        tag: String,
        title: String,
        summary: String,
        detailPayload: String? = null,
        durationMs: Long? = null,
        httpStatus: Int? = null
    ) {
        val targetDao = dao ?: return
        val timestamp = System.currentTimeMillis()
        scope.launch {
            runCatching {
                val activeKey = runCatching { apiKeyProvider() }.getOrDefault("")
                val entity = AppLogEntity(
                    timestamp = timestamp,
                    category = category.name,
                    level = level.name,
                    tag = tag.take(24),
                    title = LogSanitizer.sanitize(title, activeKey).take(40),
                    summary = LogSanitizer.sanitize(summary, activeKey).take(220),
                    detailPayload = LogSanitizer.sanitizeNullable(detailPayload, activeKey)?.take(8000),
                    durationMs = durationMs,
                    httpStatus = httpStatus
                )
                targetDao.insert(entity)
                targetDao.pruneToLatest(MAX_RETAINED_LOGS)
            }
        }
    }

    fun runtime(
        tag: String,
        title: String,
        summary: String,
        level: LogLevel = LogLevel.INFO,
        detailPayload: String? = null,
        durationMs: Long? = null
    ) = log(
        category = LogCategory.APP_RUNTIME,
        level = level,
        tag = tag,
        title = title,
        summary = summary,
        detailPayload = detailPayload,
        durationMs = durationMs
    )

    fun permission(
        tag: String,
        title: String,
        summary: String,
        level: LogLevel = LogLevel.INFO,
        detailPayload: String? = null,
        durationMs: Long? = null
    ) = log(
        category = LogCategory.PERMISSION_SETTINGS,
        level = level,
        tag = tag,
        title = title,
        summary = summary,
        detailPayload = detailPayload,
        durationMs = durationMs
    )

    fun cloudApi(
        title: String,
        summary: String,
        level: LogLevel = LogLevel.INFO,
        detailPayload: String? = null,
        durationMs: Long? = null,
        httpStatus: Int? = null
    ) = log(
        category = LogCategory.CLOUD_API,
        level = level,
        tag = "CloudApi",
        title = title,
        summary = summary,
        detailPayload = detailPayload,
        durationMs = durationMs,
        httpStatus = httpStatus
    )

    private const val MAX_RETAINED_LOGS = 500
}
