package com.lntano.customland.core.capture

import android.graphics.Bitmap
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.root.ForegroundAppResolver
import com.lntano.customland.core.root.RootSessionManager
import com.lntano.customland.data.db.LogLevel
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
                    AppLogger.permission(
                        tag = "RootCapture",
                        title = "截屏时 Root 权限失效",
                        summary = "uid=0 检测未通过",
                        level = LogLevel.ERROR
                    )
                    return Result.failure(RootUnavailableException("Root access is no longer available"))
                }
                val fgPackage = ForegroundAppResolver.resolveForegroundPackage()
                rootEngine.capture().map { bitmap ->
                    CapturedScreen(bitmap = bitmap, sourcePackage = fgPackage)
                }
            }

            RunMode.ACCESSIBILITY -> {
                val start = System.currentTimeMillis()
                val res = accessibilityEngine.capture()
                val elapsed = System.currentTimeMillis() - start
                if (res.isSuccess) {
                    val bmp = res.getOrThrow()
                    AppLogger.runtime(
                        tag = "A11yCapture",
                        title = "无障碍截屏成功",
                        summary = "${bmp.width}x${bmp.height} · $elapsed ms",
                        durationMs = elapsed
                    )
                } else {
                    AppLogger.runtime(
                        tag = "A11yCapture",
                        title = "无障碍截屏失败",
                        summary = res.exceptionOrNull()?.message ?: "Accessibility capture failed",
                        level = LogLevel.ERROR,
                        durationMs = elapsed
                    )
                }
                res.map { bitmap ->
                    CapturedScreen(bitmap = bitmap, sourcePackage = null)
                }
            }
        }
    }
}

class RootUnavailableException(message: String) : IllegalStateException(message)
