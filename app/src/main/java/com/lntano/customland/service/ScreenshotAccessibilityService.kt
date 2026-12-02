package com.lntano.customland.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * Standard-mode Accessibility screenshot provider using Android 11+ takeScreenshot API.
 * Strictly releases HardwareBuffer immediately after copying into a software ARGB_8888 Bitmap.
 */
class ScreenshotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally unused: this service is strictly triggered on-demand for screenshots.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    suspend fun captureScreenshotBitmap(): Result<Bitmap> = suspendCancellableCoroutine { cont ->
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val hardwareBuffer = screenshot.hardwareBuffer
                    var wrapped: Bitmap? = null
                    try {
                        wrapped = Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
                        val softwareCopy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                        if (softwareCopy != null) {
                            if (cont.isActive) cont.resume(Result.success(softwareCopy))
                        } else {
                            if (cont.isActive) {
                                cont.resume(Result.failure(IllegalStateException("Failed to wrap screenshot buffer")))
                            }
                        }
                    } catch (ex: Throwable) {
                        if (cont.isActive) cont.resume(Result.failure(ex))
                    } finally {
                        wrapped?.recycle()
                        hardwareBuffer.close()
                    }
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) {
                        cont.resume(
                            Result.failure(
                                IllegalStateException("Accessibility takeScreenshot failed (code=$errorCode)")
                            )
                        )
                    }
                }
            }
        )
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<ScreenshotAccessibilityService>? = null

        val activeInstance: ScreenshotAccessibilityService?
            get() = instanceRef?.get()
    }
}
