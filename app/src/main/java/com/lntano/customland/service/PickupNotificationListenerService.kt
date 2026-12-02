package com.lntano.customland.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.lntano.customland.CustomLandApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Opt-in offline notification extractor.
 * Skips self and ongoing notifications, respects watched package allowlist,
 * and parses strictly through local PickupRuleParser (zero network uploads).
 */
class PickupNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        val combined = listOf(title, bigText.ifBlank { text })
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
        if (combined.length < 4) return

        val app = applicationContext as? CustomLandApp ?: return
        val pkg = sbn.packageName
        app.applicationScope.launch(Dispatchers.IO) {
            val settings = app.settingsRepository.currentSettings()
            if (!settings.notificationExtractionEnabled) return@launch
            if (settings.watchedPackages.isNotEmpty() && pkg !in settings.watchedPackages) {
                return@launch
            }
            app.extractionCoordinator.processDirectNotification(
                sourcePackage = pkg,
                combinedText = combined
            )
        }
    }
}
