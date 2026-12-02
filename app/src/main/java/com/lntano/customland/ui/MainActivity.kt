package com.lntano.customland.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lntano.customland.CustomLandApp
import com.lntano.customland.data.prefs.AppSettings
import com.lntano.customland.ui.navigation.CustomLandAppRoot
import com.lntano.customland.ui.theme.CustomLandTheme

class MainActivity : AppCompatActivity() {

    private val pendingRecordId = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val app = application as CustomLandApp

        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            CustomLandTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                accentPaletteIndex = settings.accentPaletteIndex
            ) {
                CustomLandAppRoot(
                    pendingRecordId = pendingRecordId.value,
                    onPendingRecordConsumed = { pendingRecordId.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val recordId = intent?.getLongExtra(EXTRA_OPEN_RECORD_ID, -1L) ?: -1L
        if (recordId > 0L) {
            pendingRecordId.value = recordId
        }
    }

    companion object {
        const val EXTRA_OPEN_RECORD_ID = "extra_open_record_id"
    }
}
