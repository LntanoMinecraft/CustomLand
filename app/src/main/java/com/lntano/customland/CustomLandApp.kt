package com.lntano.customland

import android.app.Application
import com.lntano.customland.core.ai.CloudAiRecognizer
import com.lntano.customland.core.capture.AccessibilityCaptureEngine
import com.lntano.customland.core.capture.ImagePreprocessor
import com.lntano.customland.core.capture.RootScreencapEngine
import com.lntano.customland.core.capture.ScreenCaptureManager
import com.lntano.customland.core.notification.IslandNotificationManager
import com.lntano.customland.core.ocr.LocalOcrEngine
import com.lntano.customland.core.pipeline.ExtractionCoordinator
import com.lntano.customland.core.root.RootPermissionHelper
import com.lntano.customland.core.root.RootSessionManager
import com.lntano.customland.data.db.AppDatabase
import com.lntano.customland.data.prefs.SecureKeyStore
import com.lntano.customland.data.prefs.SettingsDataStore
import com.lntano.customland.data.repository.PickupRepository
import com.lntano.customland.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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
    }
}
