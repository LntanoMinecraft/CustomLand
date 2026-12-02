package com.lntano.customland.core.capture

import android.graphics.Bitmap
import com.lntano.customland.core.root.ForegroundAppResolver
import com.lntano.customland.core.root.RootSessionManager
import com.lntano.customland.data.prefs.RunMode

data class CapturedScreen(
    val bitmap: Bitmap,
    val sourcePackage: String?
)

class ScreenCaptureManager(
    private val rootEngine: RootScreencapEngine,
    private val accessibilityEngine: AccessibilityCaptureEngine
) {
    suspend fun capture(runMode: RunMode): Result<CapturedScreen> {
        return when (runMode) {
            RunMode.ROOT -> {
                if (!RootSessionManager.probeRoot()) {
                    return Result.failure(RootUnavailableException("Root access is no longer available"))
                }
                val fgPackage = ForegroundAppResolver.resolveForegroundPackage()
                rootEngine.capture().map { bitmap ->
                    CapturedScreen(bitmap = bitmap, sourcePackage = fgPackage)
                }
            }

            RunMode.ACCESSIBILITY -> {
                accessibilityEngine.capture().map { bitmap ->
                    CapturedScreen(bitmap = bitmap, sourcePackage = null)
                }
            }
        }
    }
}

class RootUnavailableException(message: String) : IllegalStateException(message)
