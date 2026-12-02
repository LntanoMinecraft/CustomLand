package com.lntano.customland.core.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Unbundled Play Services ML Kit Chinese OCR engine.
 * Adds <100KB to APK while running fully offline once downloaded by Play Services.
 */
class LocalOcrEngine : OcrEngine {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    override suspend fun recognize(bitmap: Bitmap): Result<OcrOutput> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = recognizer.process(image).await()
            val blocks = visionText.textBlocks.map { block ->
                OcrTextBlock(
                    text = block.text.trim(),
                    boundingBox = block.boundingBox
                )
            }
            OcrOutput(
                fullText = visionText.text.trim(),
                blocks = blocks,
                durationMs = System.currentTimeMillis() - start
            )
        }
    }
}
