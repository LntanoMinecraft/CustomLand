package com.lntano.customland.core.capture

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.lntano.customland.data.repository.PickupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Prepares screenshots for fast OCR & cloud inference:
 * 1. Optional edge cropping (~5% status bar, ~4% gesture bar) to remove clock/battery digits.
 * 2. Aspect-ratio preserving downscale to long edge <= 1280px.
 * 3. Privacy-first optional debug WebP archival (max 20 files, 7-day expiry).
 */
class ImagePreprocessor(private val context: Context) {

    fun preprocess(
        source: Bitmap,
        cropSystemBars: Boolean,
        maxLongEdgePx: Int = MAX_LONG_EDGE_PX
    ): Bitmap {
        val cropped = if (cropSystemBars && source.height >= 400) {
            val topCrop = (source.height * TOP_CROP_RATIO).roundToInt()
            val bottomCrop = (source.height * BOTTOM_CROP_RATIO).roundToInt()
            val croppedHeight = (source.height - topCrop - bottomCrop).coerceAtLeast(100)
            Bitmap.createBitmap(source, 0, topCrop, source.width, croppedHeight)
        } else {
            source
        }

        val longEdge = max(cropped.width, cropped.height)
        val scaled = if (longEdge > maxLongEdgePx) {
            val ratio = maxLongEdgePx.toFloat() / longEdge.toFloat()
            val targetW = (cropped.width * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (cropped.height * ratio).roundToInt().coerceAtLeast(1)
            val resized = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
            if (cropped !== source && resized !== cropped) {
                cropped.recycle()
            }
            resized
        } else {
            cropped
        }

        return if (scaled === source) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            scaled
        }
    }

    suspend fun saveDebugScreenshotIfEnabled(
        bitmap: Bitmap,
        saveEnabled: Boolean
    ): String? = withContext(Dispatchers.IO) {
        if (!saveEnabled) return@withContext null
        runCatching {
            val dir = File(context.filesDir, PickupRepository.SCREENSHOT_DIR)
            if (!dir.exists()) dir.mkdirs()

            val filename = "cap_${System.currentTimeMillis()}.webp"
            val file = File(dir, filename)
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            file.outputStream().use { out ->
                bitmap.compress(format, 80, out)
            }
            pruneOldScreenshots(dir)
            "${PickupRepository.SCREENSHOT_DIR}/$filename"
        }.getOrNull()
    }

    private fun pruneOldScreenshots(dir: File) {
        val cutoff = System.currentTimeMillis() - SEVEN_DAYS_MS
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.forEachIndexed { index, file ->
            if (index >= MAX_SAVED_SCREENSHOTS || file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    companion object {
        private const val TOP_CROP_RATIO = 0.05f
        private const val BOTTOM_CROP_RATIO = 0.04f
        private const val MAX_LONG_EDGE_PX = 1280
        private const val MAX_SAVED_SCREENSHOTS = 20
        private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
