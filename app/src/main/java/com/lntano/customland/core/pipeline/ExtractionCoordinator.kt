package com.lntano.customland.core.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.lntano.customland.R
import com.lntano.customland.core.ai.CloudAiRecognizer
import com.lntano.customland.core.ai.CloudRecognitionOutcome
import com.lntano.customland.core.capture.ImagePreprocessor
import com.lntano.customland.core.capture.RootUnavailableException
import com.lntano.customland.core.capture.ScreenCaptureManager
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.notification.IslandNotificationManager
import com.lntano.customland.core.ocr.ExtractionResult
import com.lntano.customland.core.ocr.OcrEngine
import com.lntano.customland.core.ocr.PickupRuleParser
import com.lntano.customland.core.ocr.RuleConfig
import com.lntano.customland.data.db.EngineType
import com.lntano.customland.data.db.ExtractionLogEntity
import com.lntano.customland.data.db.LogLevel
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordStatus
import com.lntano.customland.data.db.SourceType
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.data.prefs.CloudRequestMode
import com.lntano.customland.data.prefs.RecognitionStrategy
import com.lntano.customland.data.repository.PickupRepository
import com.lntano.customland.data.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface ExtractionOutcome {
    data class Success(val record: PickupRecordEntity) : ExtractionOutcome
    data class Failure(val reason: String) : ExtractionOutcome
}

/**
 * Central extraction pipeline orchestrator:
 * Screen/Image -> Preprocess -> Local OCR fast-path / Cloud fallback -> Room -> Live Update Island.
 */
class ExtractionCoordinator(
    private val context: Context,
    private val captureManager: ScreenCaptureManager,
    private val preprocessor: ImagePreprocessor,
    private val ocrEngine: OcrEngine,
    private val cloudAiRecognizer: CloudAiRecognizer,
    private val pickupRepository: PickupRepository,
    private val settingsRepository: SettingsRepository,
    private val notificationManager: IslandNotificationManager
) {

    private val appContext = context.applicationContext

    suspend fun triggerScreenCapture(fromTile: Boolean): ExtractionOutcome =
        withContext(Dispatchers.IO) {
            val settings = settingsRepository.currentSettings()
            if (fromTile && settings.tileCollapseDelayMs > 0) {
                delay(settings.tileCollapseDelayMs.toLong())
            }

            val progressNotifId = notificationManager.postRecognizingNotification()
            val captureResult = captureManager.capture(settings.runMode)

            if (captureResult.isFailure) {
                notificationManager.cancel(progressNotifId)
                val err = captureResult.exceptionOrNull()
                val message = when (err) {
                    is RootUnavailableException -> {
                        showToast(appContext.getString(R.string.root_runtime_lost_toast))
                        err.message ?: "Root unavailable"
                    }

                    else -> {
                        showToast(appContext.getString(R.string.accessibility_not_enabled_toast))
                        err?.message ?: "Capture failed"
                    }
                }
                pickupRepository.insertLog(
                    ExtractionLogEntity(
                        triggerSource = SourceType.SCREENSHOT.name,
                        engineUsed = EngineType.LOCAL_OCR.name,
                        durationMs = 0L,
                        isSuccess = false,
                        errorMessage = message
                    )
                )
                return@withContext ExtractionOutcome.Failure(message)
            }

            val captured = captureResult.getOrThrow()
            try {
                processBitmapInternal(
                    rawBitmap = captured.bitmap,
                    sourceType = SourceType.SCREENSHOT,
                    sourcePackage = captured.sourcePackage,
                    settings = settings,
                    existingProgressNotifId = progressNotifId,
                    allowEdgeCrop = settings.cropSystemBars
                )
            } finally {
                if (!captured.bitmap.isRecycled) {
                    captured.bitmap.recycle()
                }
            }
        }

    suspend fun processImageUri(uri: Uri, sourceType: SourceType): ExtractionOutcome =
        withContext(Dispatchers.IO) {
            val settings = settingsRepository.currentSettings()
            val progressNotifId = notificationManager.postRecognizingNotification()
            val bitmap = decodeUriBitmap(uri)
            if (bitmap == null) {
                notificationManager.cancel(progressNotifId)
                AppLogger.runtime(
                    tag = "Pipeline",
                    title = "图片解码失败",
                    summary = "来源：${sourceType.name}",
                    level = LogLevel.ERROR
                )
                return@withContext ExtractionOutcome.Failure("Unable to decode selected image")
            }
            try {
                processBitmapInternal(
                    rawBitmap = bitmap,
                    sourceType = sourceType,
                    sourcePackage = null,
                    settings = settings,
                    existingProgressNotifId = progressNotifId,
                    allowEdgeCrop = false
                )
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

    /**
     * Strictly offline extraction path for system notifications (never sends text to cloud).
     */
    suspend fun processDirectNotification(
        sourcePackage: String,
        combinedText: String
    ): ExtractionOutcome? = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val settings = settingsRepository.currentSettings()
        if (!settings.notificationExtractionEnabled) return@withContext null

        val ruleConfig = RuleConfig(
            enableExpress = settings.enableExpressRule,
            enableFood = settings.enableFoodRule,
            enableQueueTicket = settings.enableQueueTicketRule,
            customRegexLines = settings.customRegexRules
        )

        val parsed = PickupRuleParser.parse(
            rawText = combinedText,
            config = ruleConfig,
            engineType = EngineType.LOCAL_NOTIFICATION
        ) ?: return@withContext null

        if (pickupRepository.isDuplicateActiveCode(parsed.code, DEDUP_WINDOW_MS)) {
            AppLogger.runtime(
                tag = "NotifDirect",
                title = "通知防抖跳过重复码",
                summary = "${parsed.code}（$sourcePackage · 30 分钟内已存在）",
                level = LogLevel.DEBUG
            )
            return@withContext null
        }

        val duration = System.currentTimeMillis() - start
        val saved = persistAndNotify(
            extraction = parsed,
            sourceType = SourceType.NOTIFICATION,
            sourcePackage = sourcePackage,
            screenshotPath = null,
            hyperOsCompat = settings.hyperOsFocusCompat,
            reuseNotifId = null
        )

        AppLogger.runtime(
            tag = "NotifDirect",
            title = "通知直通提取命中",
            summary = "${parsed.merchant} · ${parsed.code} · $duration ms",
            detailPayload = "Package: $sourcePackage\nText:\n${combinedText.take(1000)}",
            durationMs = duration
        )

        pickupRepository.insertLog(
            ExtractionLogEntity(
                recordId = saved.id,
                triggerSource = SourceType.NOTIFICATION.name,
                engineUsed = EngineType.LOCAL_NOTIFICATION.name,
                durationMs = duration,
                ocrRawText = combinedText.take(1500),
                isSuccess = true
            )
        )
        ExtractionOutcome.Success(saved)
    }

    private suspend fun processBitmapInternal(
        rawBitmap: Bitmap,
        sourceType: SourceType,
        sourcePackage: String?,
        settings: AppSettings,
        existingProgressNotifId: Int,
        allowEdgeCrop: Boolean
    ): ExtractionOutcome {
        val totalStart = System.currentTimeMillis()
        val processedBitmap = preprocessor.preprocess(
            source = rawBitmap,
            cropSystemBars = allowEdgeCrop
        )

        try {
            val screenshotPath = preprocessor.saveDebugScreenshotIfEnabled(
                bitmap = processedBitmap,
                saveEnabled = settings.saveDebugScreenshots
            )

            val ruleConfig = RuleConfig(
                enableExpress = settings.enableExpressRule,
                enableFood = settings.enableFoodRule,
                enableQueueTicket = settings.enableQueueTicketRule,
                customRegexLines = settings.customRegexRules
            )

            var ocrRawText: String? = null
            var cloudOutcome: CloudRecognitionOutcome? = null
            var finalExtraction: ExtractionResult? = null
            var lastError: String? = null

            when (settings.strategy) {
                RecognitionStrategy.LOCAL_ONLY -> {
                    val ocrRes = ocrEngine.recognize(processedBitmap)
                    val ocrOut = ocrRes.getOrNull()
                    ocrRawText = ocrOut?.fullText
                    if (ocrRes.isFailure) {
                        lastError = ocrRes.exceptionOrNull()?.message ?: "Local OCR failed"
                        AppLogger.runtime(
                            tag = "LocalOcr",
                            title = "本地 OCR 执行失败",
                            summary = lastError,
                            level = LogLevel.ERROR
                        )
                    } else if (!ocrRawText.isNullOrBlank()) {
                        finalExtraction = PickupRuleParser.parse(ocrRawText, ruleConfig)
                        if (finalExtraction != null) {
                            AppLogger.runtime(
                                tag = "LocalOcr",
                                title = "本地 OCR 命中",
                                summary = "${finalExtraction.code}（置信度 ${(finalExtraction.confidence * 100).toInt()}%）· ${ocrOut.durationMs} ms",
                                durationMs = ocrOut.durationMs
                            )
                        } else {
                            lastError = "No pickup code matched local rules"
                            AppLogger.runtime(
                                tag = "LocalOcr",
                                title = "本地规则未命中",
                                summary = "纯本地模式结束 · OCR ${ocrOut.durationMs} ms",
                                level = LogLevel.WARN,
                                durationMs = ocrOut.durationMs
                            )
                        }
                    } else {
                        lastError = "No text detected on screen"
                    }
                }

                RecognitionStrategy.HYBRID_LOCAL_FIRST -> {
                    val ocrRes = ocrEngine.recognize(processedBitmap)
                    val ocrOut = ocrRes.getOrNull()
                    ocrRawText = ocrOut?.fullText
                    val localMatch = ocrRawText?.let { PickupRuleParser.parse(it, ruleConfig) }

                    if (localMatch != null && localMatch.confidence >= LOCAL_FAST_PATH_THRESHOLD) {
                        finalExtraction = localMatch
                        AppLogger.runtime(
                            tag = "LocalOcr",
                            title = "本地快路径命中",
                            summary = "${localMatch.code}（零网络）· ${ocrOut?.durationMs ?: 0} ms",
                            durationMs = ocrOut?.durationMs
                        )
                    } else {
                        val fallbackReason = when {
                            ocrRes.isFailure -> "本地 OCR 异常"
                            ocrRawText.isNullOrBlank() -> "未检测到文本"
                            localMatch == null -> "规则未命中"
                            else -> "置信度不足(${(localMatch.confidence * 100).toInt()}%)"
                        }
                        val apiKey = settingsRepository.getApiKey()
                        if (apiKey.isNotBlank() && settings.cloudEndpoint.isNotBlank()) {
                            AppLogger.runtime(
                                tag = "Pipeline",
                                title = "回退云端模型识别",
                                summary = "原因：$fallbackReason -> ${settings.cloudModel}",
                                durationMs = ocrOut?.durationMs
                            )
                            cloudOutcome = invokeCloud(
                                settings = settings,
                                apiKey = apiKey,
                                bitmap = processedBitmap,
                                ocrText = ocrRawText
                            )
                            finalExtraction = cloudOutcome.result ?: localMatch
                            lastError = cloudOutcome.errorMessage
                        } else {
                            finalExtraction = localMatch
                            if (finalExtraction == null) {
                                lastError = "Local OCR found no match and cloud API key is empty"
                                AppLogger.runtime(
                                    tag = "Pipeline",
                                    title = "本地未命中且未配置云端",
                                    summary = fallbackReason,
                                    level = LogLevel.WARN
                                )
                            }
                        }
                    }
                }

                RecognitionStrategy.CLOUD_VISION -> {
                    val apiKey = settingsRepository.getApiKey()
                    if (settings.cloudRequestMode == CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT ||
                        !settings.providerPreset.supportsVision
                    ) {
                        val ocrRes = ocrEngine.recognize(processedBitmap)
                        ocrRawText = ocrRes.getOrNull()?.fullText.orEmpty()
                        cloudOutcome = cloudAiRecognizer.recognizeFromOcrText(
                            endpoint = settings.cloudEndpoint,
                            apiKey = apiKey,
                            model = settings.cloudModel,
                            ocrText = ocrRawText,
                            thinkingEffort = settings.thinkingEffort,
                            customPrompt = settings.customPrompt
                        )
                    } else {
                        cloudOutcome = cloudAiRecognizer.recognizeVision(
                            endpoint = settings.cloudEndpoint,
                            apiKey = apiKey,
                            model = settings.cloudModel,
                            bitmap = processedBitmap,
                            thinkingEffort = settings.thinkingEffort,
                            customPrompt = settings.customPrompt
                        )
                    }
                    finalExtraction = cloudOutcome.result
                    lastError = cloudOutcome.errorMessage
                }
            }

            val totalDuration = System.currentTimeMillis() - totalStart

            return if (finalExtraction != null) {
                val savedRecord = persistAndNotify(
                    extraction = finalExtraction,
                    sourceType = sourceType,
                    sourcePackage = sourcePackage,
                    screenshotPath = screenshotPath,
                    hyperOsCompat = settings.hyperOsFocusCompat,
                    reuseNotifId = existingProgressNotifId
                )
                pickupRepository.insertLog(
                    ExtractionLogEntity(
                        recordId = savedRecord.id,
                        triggerSource = sourceType.name,
                        engineUsed = finalExtraction.engineUsed.name,
                        durationMs = totalDuration,
                        ocrRawText = ocrRawText,
                        aiRequestSummary = cloudOutcome?.requestSummary,
                        aiRawResponse = cloudOutcome?.rawResponse,
                        reasoningContent = cloudOutcome?.reasoningContent,
                        isSuccess = true
                    )
                )
                ExtractionOutcome.Success(savedRecord)
            } else {
                notificationManager.cancel(existingProgressNotifId)
                val reason = lastError ?: "No valid pickup code detected"
                pickupRepository.insertLog(
                    ExtractionLogEntity(
                        recordId = null,
                        triggerSource = sourceType.name,
                        engineUsed = if (cloudOutcome != null) {
                            EngineType.CLOUD_VISION.name
                        } else {
                            EngineType.LOCAL_OCR.name
                        },
                        durationMs = totalDuration,
                        ocrRawText = ocrRawText,
                        aiRequestSummary = cloudOutcome?.requestSummary,
                        aiRawResponse = cloudOutcome?.rawResponse,
                        reasoningContent = cloudOutcome?.reasoningContent,
                        isSuccess = false,
                        errorMessage = reason
                    )
                )
                notificationManager.postStatusNotice(
                    title = appContext.getString(R.string.app_name),
                    detail = appContext.getString(R.string.home_recognize_failed, reason)
                )
                ExtractionOutcome.Failure(reason)
            }
        } finally {
            if (!processedBitmap.isRecycled) {
                processedBitmap.recycle()
            }
        }
    }

    private suspend fun invokeCloud(
        settings: AppSettings,
        apiKey: String,
        bitmap: Bitmap,
        ocrText: String?
    ): CloudRecognitionOutcome {
        val useTextMode = settings.cloudRequestMode == CloudRequestMode.LOCAL_OCR_THEN_CLOUD_TEXT ||
            !settings.providerPreset.supportsVision
        return if (useTextMode && !ocrText.isNullOrBlank()) {
            cloudAiRecognizer.recognizeFromOcrText(
                endpoint = settings.cloudEndpoint,
                apiKey = apiKey,
                model = settings.cloudModel,
                ocrText = ocrText,
                thinkingEffort = settings.thinkingEffort,
                customPrompt = settings.customPrompt
            )
        } else {
            cloudAiRecognizer.recognizeVision(
                endpoint = settings.cloudEndpoint,
                apiKey = apiKey,
                model = settings.cloudModel,
                bitmap = bitmap,
                thinkingEffort = settings.thinkingEffort,
                customPrompt = settings.customPrompt
            )
        }
    }

    private suspend fun persistAndNotify(
        extraction: ExtractionResult,
        sourceType: SourceType,
        sourcePackage: String?,
        screenshotPath: String?,
        hyperOsCompat: Boolean,
        reuseNotifId: Int?
    ): PickupRecordEntity {
        val now = System.currentTimeMillis()
        val resolvedIconType = com.lntano.customland.data.db.IconType.resolve(
            rawIconType = extraction.iconType,
            category = extraction.category,
            merchant = extraction.merchant,
            detailInfo = extraction.detailInfo
        )
        val initial = PickupRecordEntity(
            category = extraction.category.name,
            code = extraction.code,
            merchant = extraction.merchant,
            shortTitle = extraction.shortTitle,
            detailInfo = extraction.detailInfo,
            buttonText = extraction.buttonText,
            iconType = resolvedIconType.name,
            status = RecordStatus.ACTIVE.name,
            sourceType = sourceType.name,
            sourcePackage = sourcePackage,
            engineUsed = extraction.engineUsed.name,
            screenshotPath = screenshotPath,
            notificationId = reuseNotifId ?: 0,
            createdAt = now,
            updatedAt = now
        )
        val insertedId = pickupRepository.insertRecord(initial)
        val persisted = initial.copy(id = insertedId)
        val postedNotifId = notificationManager.postPickupNotification(
            record = persisted,
            hyperOsCompatEnabled = hyperOsCompat,
            reuseNotificationId = reuseNotifId
        )
        if (postedNotifId != persisted.notificationId) {
            pickupRepository.updateNotificationId(insertedId, postedNotifId)
        }
        return persisted.copy(notificationId = postedNotifId)
    }

    private fun decodeUriBitmap(uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(appContext.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        } else {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }
    }.getOrNull()

    private fun showToast(text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val LOCAL_FAST_PATH_THRESHOLD = 0.80f
        private const val DEDUP_WINDOW_MS = 30L * 60L * 1000L
    }
}
