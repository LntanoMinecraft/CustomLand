package com.lntano.customland.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pickup_records",
    indices = [
        Index(value = ["status", "createdAt"]),
        Index(value = ["code", "status"])
    ]
)
data class PickupRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val code: String,
    val merchant: String,
    val shortTitle: String,
    val detailInfo: String,
    val buttonText: String = "已取件",
    val iconType: String = IconType.RECEIPT.name,
    val status: String = RecordStatus.ACTIVE.name,
    val sourceType: String = SourceType.SCREENSHOT.name,
    val sourcePackage: String? = null,
    val engineUsed: String = EngineType.LOCAL_OCR.name,
    val screenshotPath: String? = null,
    val notificationId: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val categoryEnum: RecordCategory
        get() = runCatching { RecordCategory.valueOf(category) }.getOrDefault(RecordCategory.OTHER)

    val iconTypeEnum: IconType
        get() = IconType.resolve(
            rawIconType = iconType,
            category = categoryEnum,
            merchant = merchant,
            detailInfo = detailInfo
        )

    val statusEnum: RecordStatus
        get() = runCatching { RecordStatus.valueOf(status) }.getOrDefault(RecordStatus.ACTIVE)

    val sourceTypeEnum: SourceType
        get() = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.SCREENSHOT)

    val engineUsedEnum: EngineType
        get() = runCatching { EngineType.valueOf(engineUsed) }.getOrDefault(EngineType.LOCAL_OCR)
}
