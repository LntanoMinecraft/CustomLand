package com.lntano.customland.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_logs",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["category", "timestamp"]),
        Index(value = ["level", "timestamp"])
    ]
)
data class AppLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val category: String,
    val level: String,
    val tag: String,
    val title: String,
    val summary: String,
    val detailPayload: String? = null,
    val durationMs: Long? = null,
    val httpStatus: Int? = null
) {
    val categoryEnum: LogCategory
        get() = runCatching { LogCategory.valueOf(category) }.getOrDefault(LogCategory.APP_RUNTIME)

    val levelEnum: LogLevel
        get() = runCatching { LogLevel.valueOf(level) }.getOrDefault(LogLevel.INFO)
}
