package com.lntano.customland.core.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.lntano.customland.R
import com.lntano.customland.core.log.AppLogger
import com.lntano.customland.data.db.LogLevel
import com.lntano.customland.data.db.PickupRecordEntity
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure presentation layer for island / live-update / status notifications.
 * Strictly decoupled from database storage and never blocks the main thread.
 */
class IslandNotificationManager(context: Context) {

    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val idGenerator = AtomicInteger((System.currentTimeMillis() % 100_000).toInt() + 1000)

    fun ensureChannels() {
        val islandChannel = NotificationChannel(
            CHANNEL_ISLAND,
            appContext.getString(R.string.notif_channel_island_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = appContext.getString(R.string.notif_channel_island_desc)
            setShowBadge(true)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            appContext.getString(R.string.notif_channel_status_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = appContext.getString(R.string.notif_channel_status_desc)
            setSound(null, null)
            enableVibration(false)
        }

        notificationManager.createNotificationChannel(islandChannel)
        notificationManager.createNotificationChannel(statusChannel)
    }

    fun canPostPromotedNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < 36) return true
        return runCatching { notificationManager.canPostPromotedNotifications() }.getOrDefault(false)
    }

    fun postRecognizingNotification(): Int {
        ensureChannels()
        val id = idGenerator.incrementAndGet()
        val notification = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile_scan)
            .setContentTitle(appContext.getString(R.string.notif_recognizing))
            .setContentText(appContext.getString(R.string.notif_recognizing_detail))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
        runCatching { notificationManager.notify(id, notification) }
        return id
    }

    fun postPickupNotification(
        record: PickupRecordEntity,
        hyperOsCompatEnabled: Boolean,
        reuseNotificationId: Int? = null
    ): Int {
        ensureChannels()
        val notificationId = reuseNotificationId?.takeIf { it > 0 }
            ?: record.notificationId.takeIf { it > 0 }
            ?: idGenerator.incrementAndGet()

        val notification = LiveUpdateBuilder.buildPickupNotification(
            context = appContext,
            channelId = CHANNEL_ISLAND,
            record = record,
            notificationId = notificationId,
            hyperOsCompatEnabled = hyperOsCompatEnabled
        )
        runCatching {
            val resolvedIcon = com.lntano.customland.data.db.IconType.resolve(
                rawIconType = record.iconType,
                category = record.categoryEnum,
                merchant = record.merchant,
                detailInfo = record.detailInfo
            )
            notificationManager.notify(notificationId, notification)
            val hyperOsActive = hyperOsCompatEnabled && HyperOsFocusAdapter.isHyperOsFocusSupported(appContext)
            AppLogger.runtime(
                tag = "LiveUpdate",
                title = "已推送上岛通知",
                summary = "${record.merchant} · ${record.code} · icon=${resolvedIcon.name} · id=$notificationId${if (hyperOsActive) " · HyperOS" else ""}"
            )
        }.onFailure { err ->
            AppLogger.runtime(
                tag = "LiveUpdate",
                title = "通知发送失败",
                summary = err.message ?: err.javaClass.simpleName,
                level = LogLevel.ERROR
            )
        }
        return notificationId
    }

    fun postStatusNotice(title: String, detail: String) {
        ensureChannels()
        val notification = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile_scan)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setAutoCancel(true)
            .build()
        runCatching { notificationManager.notify(STATUS_NOTICE_ID, notification) }
    }

    fun cancel(notificationId: Int) {
        if (notificationId > 0) {
            notificationManager.cancel(notificationId)
        }
    }

    companion object {
        const val CHANNEL_ISLAND = "customland_island_live"
        const val CHANNEL_STATUS = "customland_extraction_status"
        private const val STATUS_NOTICE_ID = 9001
    }
}
