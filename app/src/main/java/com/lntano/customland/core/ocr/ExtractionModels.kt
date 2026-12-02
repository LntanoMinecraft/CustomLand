package com.lntano.customland.core.ocr

import android.graphics.Rect
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.IconType
import com.lntano.customland.data.db.RecordCategory
import kotlinx.serialization.Serializable

@Serializable
data class ExtractionResult(
    val category: RecordCategory,
    val code: String,
    val merchant: String,
    val shortTitle: String,
    val detailInfo: String,
    val buttonText: String = "已取件",
    val confidence: Float,
    val engineUsed: EngineType,
    val iconType: String = IconType.RECEIPT.name
)

data class OcrTextBlock(
    val text: String,
    val boundingBox: Rect?
)

data class OcrOutput(
    val fullText: String,
    val blocks: List<OcrTextBlock>,
    val durationMs: Long
)

interface OcrEngine {
    suspend fun recognize(bitmap: android.graphics.Bitmap): Result<OcrOutput>
}
