package com.lntano.customland.data.db

import kotlinx.serialization.Serializable

@Serializable
enum class RecordCategory {
    EXPRESS,
    FOOD,
    QUEUE,
    TICKET,
    OTHER
}

@Serializable
enum class RecordStatus {
    ACTIVE,
    PICKED_UP,
    ARCHIVED
}

@Serializable
enum class SourceType {
    SCREENSHOT,
    NOTIFICATION,
    SHARE,
    PICKER
}

@Serializable
enum class EngineType {
    LOCAL_OCR,
    LOCAL_NOTIFICATION,
    CLOUD_VISION,
    CLOUD_TEXT
}
