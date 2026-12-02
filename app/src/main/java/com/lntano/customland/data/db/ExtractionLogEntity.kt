package com.lntano.customland.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "extraction_logs",
    indices = [
        Index(value = ["recordId"]),
        Index(value = ["createdAt"])
    ]
)
data class ExtractionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val recordId: Long? = null,
    val triggerSource: String,
    val engineUsed: String,
    val durationMs: Long,
    val ocrRawText: String? = null,
    val aiRequestSummary: String? = null,
    val aiRawResponse: String? = null,
    val reasoningContent: String? = null,
    val isSuccess: Boolean,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
