package com.lntano.customland

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.lntano.customland.data.db.SourceType
import kotlinx.coroutines.launch

/**
 * Transparent no-history trampoline activity handling:
 * 1. `com.lntano.customland.TRIGGER_SCREENSHOT` (Tile, back-tap, gesture, Tasker)
 * 2. `Intent.ACTION_SEND` (image MIME types) from system Share Sheet
 */
class TriggerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CustomLandApp
        val incoming = intent

        when (incoming?.action) {
            Intent.ACTION_SEND -> {
                val imageUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (imageUri != null) {
                    app.applicationScope.launch {
                        app.extractionCoordinator.processImageUri(imageUri, SourceType.SHARE)
                    }
                }
            }

            else -> {
                val fromTile = incoming?.getBooleanExtra(EXTRA_FROM_TILE, false) == true
                app.applicationScope.launch {
                    app.extractionCoordinator.triggerScreenCapture(fromTile = fromTile)
                }
            }
        }

        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val ACTION_TRIGGER_SCREENSHOT = "com.lntano.customland.TRIGGER_SCREENSHOT"
        const val EXTRA_FROM_TILE = "extra_from_tile"
    }
}
