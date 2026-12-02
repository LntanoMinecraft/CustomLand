package com.lntano.customland.core.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.data.db.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/**
 * Zero-disk-write Root screenshot engine.
 * Primary path: reads raw uncompressed pixel buffer directly from `screencap` stdout pipe (50-120ms).
 * Fallback path: decodes PNG stream from `screencap -p` directly in memory if ROM header differs.
 */
class RootScreencapEngine {

    suspend fun capture(): Result<Bitmap> = withContext(Dispatchers.IO) {
        val rawStart = System.currentTimeMillis()
        val rawAttempt = captureRawPipe()
        if (rawAttempt.isSuccess) {
            val bmp = rawAttempt.getOrThrow()
            val elapsed = System.currentTimeMillis() - rawStart
            AppLogger.runtime(
                tag = "RootCapture",
                title = "Root 原始流截屏成功",
                summary = "${bmp.width}x${bmp.height} · $elapsed ms（零落盘）",
                durationMs = elapsed
            )
            return@withContext rawAttempt
        }

        val rawError = rawAttempt.exceptionOrNull()?.message ?: "unknown"
        Log.w(TAG, "Raw screencap pipe failed, falling back to in-memory PNG pipe", rawAttempt.exceptionOrNull())
        AppLogger.runtime(
            tag = "RootCapture",
            title = "原始流解码回退 PNG",
            summary = "原因：$rawError",
            level = LogLevel.WARN
        )

        val pngStart = System.currentTimeMillis()
        val pngAttempt = capturePngPipe()
        val pngElapsed = System.currentTimeMillis() - pngStart
        if (pngAttempt.isSuccess) {
            val bmp = pngAttempt.getOrThrow()
            AppLogger.runtime(
                tag = "RootCapture",
                title = "Root PNG 内存流截屏成功",
                summary = "${bmp.width}x${bmp.height} · $pngElapsed ms",
                durationMs = pngElapsed
            )
        } else {
            AppLogger.runtime(
                tag = "RootCapture",
                title = "Root 截屏失败",
                summary = pngAttempt.exceptionOrNull()?.message ?: "PNG decode failed",
                level = LogLevel.ERROR,
                detailPayload = pngAttempt.exceptionOrNull()?.stackTraceToString(),
                durationMs = pngElapsed
            )
        }
        pngAttempt
    }

    private fun captureRawPipe(): Result<Bitmap> = runCatching {
        val process = ProcessBuilder("su", "-c", "screencap").start()
        try {
            val bytes = BufferedInputStream(process.inputStream, 65536).use { input ->
                val out = ByteArrayOutputStream(8 * 1024 * 1024)
                val buf = ByteArray(65536)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished || process.exitValue() != 0) {
                error("screencap raw exited abnormally")
            }
            decodeRawScreencap(bytes)
        } finally {
            process.destroy()
        }
    }

    private fun decodeRawScreencap(bytes: ByteArray): Bitmap {
        if (bytes.size < 16) error("Raw screencap payload too small: ${bytes.size}")
        val header = ByteBuffer.wrap(bytes, 0, 16).order(ByteOrder.LITTLE_ENDIAN)
        val width = header.int
        val height = header.int
        val pixelFormat = header.int
        if (width <= 0 || height <= 0 || width > 8192 || height > 8192) {
            error("Invalid raw screencap dimensions: ${width}x${height}")
        }
        if (pixelFormat != 1) {
            error("Unsupported raw screencap pixel format: $pixelFormat")
        }
        val expectedPixels = width.toLong() * height.toLong() * 4L
        val headerOffset = when {
            bytes.size.toLong() == 16L + expectedPixels -> 16
            bytes.size.toLong() == 12L + expectedPixels -> 12
            bytes.size.toLong() > 16L + expectedPixels -> 16
            else -> error("Unexpected raw screencap size ${bytes.size} for ${width}x${height}")
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixelBuffer = ByteBuffer.wrap(bytes, headerOffset, expectedPixels.toInt())
        bitmap.copyPixelsFromBuffer(pixelBuffer)
        return bitmap
    }

    private fun capturePngPipe(): Result<Bitmap> = runCatching {
        val process = ProcessBuilder("su", "-c", "screencap -p").start()
        try {
            val bitmap = BufferedInputStream(process.inputStream, 65536).use { input ->
                BitmapFactory.decodeStream(input)
            }
            val finished = process.waitFor(8, TimeUnit.SECONDS)
            if (!finished || process.exitValue() != 0 || bitmap == null) {
                error("screencap -p failed to decode PNG stream")
            }
            bitmap
        } finally {
            process.destroy()
        }
    }

    companion object {
        private const val TAG = "RootScreencapEngine"
    }
}
