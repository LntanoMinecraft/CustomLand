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
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.data.db.LogLevel
import com.lntano.customland.service.PickupNotificationListenerService
import com.lntano.customland.service.ScreenshotAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class PermissionStatusSnapshot(
    val postNotificationsGranted: Boolean = false,
    val promotedNotificationsGranted: Boolean = false,
    val promotedSupported: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val rootAvailable: Boolean = false
) {
    val hasAnyMissingForRootMode: Boolean
        get() = !postNotificationsGranted ||
            (promotedSupported && !promotedNotificationsGranted) ||
            !notificationListenerEnabled ||
            !batteryOptimizationIgnored
}

data class SilentSetupResult(
    val rootGranted: Boolean,
    val postNotificationOk: Boolean,
    val promotedNotificationOk: Boolean,
    val notificationListenerOk: Boolean,
    val batteryWhitelistOk: Boolean
)

class RootPermissionHelper(private val context: Context) {

    private val appContext = context.applicationContext
    private val pkg = appContext.packageName
    private val autoGrantMutex = Mutex()

    suspend fun inspectStatus(
        checkRoot: Boolean = false,
        logSnapshot: Boolean = false
    ): PermissionStatusSnapshot = withContext(Dispatchers.IO) {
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

        val rootOk = if (checkRoot) RootSessionManager.probeRoot() else false

        val snapshot = PermissionStatusSnapshot(
            postNotificationsGranted = postNotifications,
            promotedNotificationsGranted = promotedGranted,
            promotedSupported = promotedSupported,
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            notificationListenerEnabled = isNotificationListenerEnabled(),
            batteryOptimizationIgnored = powerManager.isIgnoringBatteryOptimizations(pkg),
            rootAvailable = rootOk
        )

        if (logSnapshot) {
            AppLogger.permission(
                tag = "PermCheck",
                title = "权限状态自检",
                summary = "通知:${snapshot.postNotificationsGranted} · 推广:${snapshot.promotedNotificationsGranted} · 监听:${snapshot.notificationListenerEnabled} · 电池:${snapshot.batteryOptimizationIgnored}",
                detailPayload = buildString {
                    appendLine("POST_NOTIFICATIONS: ${snapshot.postNotificationsGranted}")
                    appendLine("POST_PROMOTED_NOTIFICATIONS (supported=${snapshot.promotedSupported}): ${snapshot.promotedNotificationsGranted}")
                    appendLine("ACCESSIBILITY_SERVICE: ${snapshot.accessibilityEnabled}")
                    appendLine("NOTIFICATION_LISTENER: ${snapshot.notificationListenerEnabled}")
                    appendLine("BATTERY_WHITELIST: ${snapshot.batteryOptimizationIgnored}")
                    if (checkRoot) appendLine("ROOT_AVAILABLE: ${snapshot.rootAvailable}")
                }
            )
        }
        snapshot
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
     * Auto-grants all required system permissions in Root mode whenever any item is missing.
     * Guarded by a mutex so cold-start and resume triggers never overlap.
     */
    suspend fun ensureRootPermissionsIfNeeded(reason: String): SilentSetupResult? =
        autoGrantMutex.withLock {
            val before = inspectStatus(checkRoot = false, logSnapshot = false)
            if (!before.hasAnyMissingForRootMode) {
                return@withLock null
            }
            AppLogger.permission(
                tag = "RootAutoGrant",
                title = "触发 Root 自动静默授权",
                summary = "来源：$reason · 检测到未授予权限，开始自动补齐"
            )
            configurePermissionsSilently()
        }

    /**
     * Executes silent system permission provisioning over the persistent libsu root shell.
     * Grants POST_NOTIFICATIONS, POST_PROMOTED_NOTIFICATIONS, appends NotificationListener
     * (strictly preserving existing listeners), and adds Doze battery whitelist.
     */
    suspend fun configurePermissionsSilently(): SilentSetupResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val hasRoot = RootSessionManager.probeRoot()
        if (!hasRoot) {
            AppLogger.permission(
                tag = "RootAutoGrant",
                title = "Root 探针失败",
                summary = "无法获取 uid=0 权限，跳过静默授权",
                level = LogLevel.WARN,
                durationMs = System.currentTimeMillis() - start
            )
            return@withContext SilentSetupResult(
                rootGranted = false,
                postNotificationOk = false,
                promotedNotificationOk = false,
                notificationListenerOk = false,
                batteryWhitelistOk = false
            )
        }

        val notifCmd = "pm grant $pkg android.permission.POST_NOTIFICATIONS"
        val notifRes = runAndLogRootCmd("授予通知权限", notifCmd)

        val promotedCmd = "appops set $pkg POST_PROMOTED_NOTIFICATIONS allow"
        val promotedRes = runAndLogRootCmd("授予推广实时通知权", promotedCmd)

        val listenerOk = grantNotificationListenerPreservingExisting()

        val batteryCmd = "dumpsys deviceidle whitelist +$pkg"
        val batteryRes = runAndLogRootCmd("加入电池优化白名单", batteryCmd)

        val elapsed = System.currentTimeMillis() - start
        val result = SilentSetupResult(
            rootGranted = true,
            postNotificationOk = notifRes,
            promotedNotificationOk = promotedRes,
            notificationListenerOk = listenerOk,
            batteryWhitelistOk = batteryRes
        )

        AppLogger.permission(
            tag = "RootAutoGrant",
            title = "Root 静默授权完成",
            summary = "通知:$notifRes · 推广:$promotedRes · 监听:$listenerOk · 电池:$batteryRes",
            level = if (notifRes && listenerOk && batteryRes) LogLevel.INFO else LogLevel.WARN,
            durationMs = elapsed
        )
        result
    }

    private suspend fun runAndLogRootCmd(title: String, command: String): Boolean {
        val res = RootSessionManager.exec(command)
        val stdout = res.out.joinToString("\n").trim()
        val stderr = res.err.joinToString("\n").trim()
        AppLogger.permission(
            tag = "RootShell",
            title = title,
            summary = "exit=${res.code} · $command",
            level = if (res.isSuccess) LogLevel.INFO else LogLevel.WARN,
            detailPayload = buildString {
                appendLine("Command: $command")
                appendLine("ExitCode: ${res.code}")
                if (stdout.isNotEmpty()) appendLine("STDOUT:\n$stdout")
                if (stderr.isNotEmpty()) appendLine("STDERR:\n$stderr")
            }
        )
        return res.isSuccess
    }

    private suspend fun grantNotificationListenerPreservingExisting(): Boolean {
        val target = ComponentName(appContext, PickupNotificationListenerService::class.java)
            .flattenToString()
        val readCmd = "settings get secure enabled_notification_listeners"
        val readRes = RootSessionManager.exec(readCmd)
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
        val writeCmd = "settings put secure enabled_notification_listeners '$sanitized'"
        return runAndLogRootCmd("追加通知监听权限", writeCmd)
    }
}
