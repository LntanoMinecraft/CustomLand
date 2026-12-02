package com.lntano.customland.data.db

import androidx.annotation.DrawableRes
import com.lntano.customland.R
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
enum class IconType(@param:DrawableRes val drawableRes: Int) {
    PACKAGE(R.drawable.ic_package),
    RECEIPT(R.drawable.ic_receipt),
    MILK_TEA(R.drawable.ic_milk_tea),
    COFFEE(R.drawable.ic_coffee),
    BURGER(R.drawable.ic_burger),
    FRIED_CHICKEN(R.drawable.ic_fried_chicken),
    RICE_BOWL(R.drawable.ic_rice_bowl),
    NOODLES(R.drawable.ic_noodles),
    PIZZA(R.drawable.ic_pizza),
    DESSERT(R.drawable.ic_dessert),
    CAKE(R.drawable.ic_cake),
    FRUIT(R.drawable.ic_fruit),
    TAKEOUT_BAG(R.drawable.ic_takeout_bag),
    SHOPPING_BAG(R.drawable.ic_shopping_bag);

    companion object {
        fun fromName(raw: String?, fallbackCategory: RecordCategory? = null): IconType {
            val normalized = raw
                ?.trim()
                ?.uppercase()
                ?.replace('-', '_')
                ?.replace(' ', '_')
            if (!normalized.isNullOrEmpty()) {
                entries.firstOrNull { it.name == normalized }?.let { return it }
            }
            return when (fallbackCategory) {
                RecordCategory.EXPRESS -> PACKAGE
                RecordCategory.FOOD -> TAKEOUT_BAG
                RecordCategory.QUEUE, RecordCategory.TICKET, RecordCategory.OTHER, null -> RECEIPT
            }
        }
    }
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

@Serializable
enum class LogCategory {
    APP_RUNTIME,
    PERMISSION_SETTINGS,
    CLOUD_API
}

@Serializable
enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR
}
