package com.lntano.customland.core.capture

import android.graphics.Bitmap
import com.lntano.customland.service.ScreenshotAccessibilityService

/**
 * Standard mode screen capture powered by Android 11+ AccessibilityService.takeScreenshot().
 */
class AccessibilityCaptureEngine {

    suspend fun capture(): Result<Bitmap> {
        val service = ScreenshotAccessibilityService.activeInstance
            ?: return Result.failure(IllegalStateException("Accessibility service is not connected"))
        return service.captureScreenshotBitmap()
    }
}
