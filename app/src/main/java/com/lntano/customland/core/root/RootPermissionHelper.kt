package com.lntano.customland.core.root

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.lntano.customland.service.PickupNotificationListenerService
import com.lntano.customland.service.ScreenshotAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PermissionStatusSnapshot(
    val postNotificationsGranted: Boolean = false,
    val promotedNotificationsGranted: Boolean = false,
    val promotedSupported: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val rootAvailable: Boolean = false
)

data class SilentSetupResult(
    val rootGranted: Boolean,
    val postNotificationOk: Boolean,
    val promotedNotificationOk: Boolean,
    val notificationListenerOk: Boolean?,
    val batteryWhitelistOk: Boolean
)

class RootPermissionHelper(private val context: Context) {

    private val appContext = context.applicationContext
    private val pkg = appContext.packageName

    suspend fun inspectStatus(checkRoot: Boolean = false): PermissionStatusSnapshot =
        withContext(Dispatchers.IO) {
            val notifManager =
                appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val powerManager =
                appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

            val postNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

            val promotedSupported = Build.VERSION.SDK_INT >= 36
            val promotedGranted = if (promotedSupported) {
                runCatching { notifManager.canPostPromotedNotifications() }.getOrDefault(false)
            } else {
                true
            }

            PermissionStatusSnapshot(
                postNotificationsGranted = postNotifications,
                promotedNotificationsGranted = promotedGranted,
                promotedSupported = promotedSupported,
                accessibilityEnabled = isAccessibilityServiceEnabled(),
                notificationListenerEnabled = isNotificationListenerEnabled(),
                batteryOptimizationIgnored = powerManager.isIgnoringBatteryOptimizations(pkg),
                rootAvailable = if (checkRoot) RootSessionManager.probeRoot() else false
            )
        }

    fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(appContext, ScreenshotAccessibilityService::class.java)
            .flattenToString()
        val enabled = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component != null && component.flattenToString() == expected) {
                return true
            }
        }
        return false
    }

    fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(appContext, PickupNotificationListenerService::class.java)
            .flattenToString()
        val enabled = Settings.Secure.getString(
            appContext.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component != null && component.flattenToString() == expected) {
                return true
            }
        }
        return false
    }

    /**
     * Executes silent system permission provisioning over the persistent libsu root shell.
     * Strictly preserves existing notification listeners when appending ours.
     */
    suspend fun configurePermissionsSilently(
        includeNotificationListener: Boolean
    ): SilentSetupResult = withContext(Dispatchers.IO) {
        if (!RootSessionManager.probeRoot()) {
            return@withContext SilentSetupResult(
                rootGranted = false,
                postNotificationOk = false,
                promotedNotificationOk = false,
                notificationListenerOk = null,
                batteryWhitelistOk = false
            )
        }

        val notifRes = RootSessionManager.exec(
            "pm grant $pkg android.permission.POST_NOTIFICATIONS"
        )

        val promotedRes = RootSessionManager.exec(
            "appops set $pkg POST_PROMOTED_NOTIFICATIONS allow"
        )

        val listenerOk: Boolean? = if (includeNotificationListener) {
            grantNotificationListenerPreservingExisting()
        } else {
            null
        }

        val batteryRes = RootSessionManager.exec(
            "dumpsys deviceidle whitelist +$pkg"
        )

        SilentSetupResult(
            rootGranted = true,
            postNotificationOk = notifRes.isSuccess,
            promotedNotificationOk = promotedRes.isSuccess,
            notificationListenerOk = listenerOk,
            batteryWhitelistOk = batteryRes.isSuccess
        )
    }

    private suspend fun grantNotificationListenerPreservingExisting(): Boolean {
        val target = ComponentName(appContext, PickupNotificationListenerService::class.java)
            .flattenToString()
        val readRes = RootSessionManager.exec("settings get secure enabled_notification_listeners")
        val currentRaw = readRes.out.joinToString("").trim()
        val existingEntries = if (currentRaw.isBlank() || currentRaw == "null") {
            mutableListOf()
        } else {
            currentRaw.split(":")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()
        }

        if (existingEntries.none { it == target }) {
            existingEntries.add(target)
        }
        val merged = existingEntries.joinToString(":")
        val sanitized = merged.replace("'", "")
        val writeRes = RootSessionManager.exec(
            "settings put secure enabled_notification_listeners '$sanitized'"
        )
        return writeRes.isSuccess
    }
}
