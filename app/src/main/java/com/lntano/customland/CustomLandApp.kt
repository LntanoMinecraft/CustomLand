package com.lntano.customland

import android.app.Application
import com.lntano.customland.core.ai.CloudAiRecognizer
import com.lntano.customland.core.ai.CloudModelFetcher
import com.lntano.customland.core.capture.AccessibilityCaptureEngine
import com.lntano.customland.core.capture.ImagePreprocessor
import com.lntano.customland.core.capture.RootScreencapEngine
import com.lntano.customland.core.capture.ScreenCaptureManager
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.core.notification.IslandNotificationManager
import com.lntano.customland.core.ocr.LocalOcrEngine
import com.lntano.customland.core.pipeline.ExtractionCoordinator
import com.lntano.customland.core.root.RootPermissionHelper
import com.lntano.customland.core.root.RootSessionManager
import com.lntano.customland.data.db.AppDatabase
import com.lntano.customland.data.prefs.RunMode
import com.lntano.customland.data.prefs.SecureKeyStore
import com.lntano.customland.data.prefs.SettingsDataStore
import com.lntano.customland.data.repository.PickupRepository
import com.lntano.customland.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CustomLandApp : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var database: AppDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var pickupRepository: PickupRepository
        private set
    lateinit var notificationManager: IslandNotificationManager
        private set
    lateinit var rootPermissionHelper: RootPermissionHelper
        private set
    lateinit var cloudAiRecognizer: CloudAiRecognizer
        private set
    lateinit var cloudModelFetcher: CloudModelFetcher
        private set
    lateinit var extractionCoordinator: ExtractionCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        RootSessionManager.init()

        database = AppDatabase.getInstance(this)
        settingsRepository = SettingsRepository(
            dataStore = SettingsDataStore(this),
            secureKeyStore = SecureKeyStore(this)
        )
        AppLogger.init(
            logDao = database.appLogDao(),
            activeApiKeyProvider = { settingsRepository.getApiKeyBlocking() }
        )

        pickupRepository = PickupRepository(
            context = this,
            recordDao = database.pickupRecordDao(),
            logDao = database.extractionLogDao()
        )
        notificationManager = IslandNotificationManager(this).apply {
            ensureChannels()
        }
        rootPermissionHelper = RootPermissionHelper(this)
        cloudAiRecognizer = CloudAiRecognizer()
        cloudModelFetcher = CloudModelFetcher(cloudAiRecognizer.httpClient)

        val captureManager = ScreenCaptureManager(
            rootEngine = RootScreencapEngine(),
            accessibilityEngine = AccessibilityCaptureEngine()
        )

        extractionCoordinator = ExtractionCoordinator(
            context = this,
            captureManager = captureManager,
            preprocessor = ImagePreprocessor(this),
            ocrEngine = LocalOcrEngine(),
            cloudAiRecognizer = cloudAiRecognizer,
            pickupRepository = pickupRepository,
            settingsRepository = settingsRepository,
            notificationManager = notificationManager
        )

        applicationScope.launch(Dispatchers.IO) {
            val settings = settingsRepository.currentSettings()
            AppLogger.runtime(
                tag = "AppInit",
                title = "应用初始化完成",
                summary = "v${BuildConfig.VERSION_NAME} · 模式:${settings.runMode.name} · 策略:${settings.strategy.name}"
            )
            if (settings.runMode == RunMode.ROOT) {
                rootPermissionHelper.ensureRootPermissionsIfNeeded(reason = "冷启动自动检查")
            }
        }
    }
}
