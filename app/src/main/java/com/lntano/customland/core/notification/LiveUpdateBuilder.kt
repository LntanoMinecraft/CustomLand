package com.lntano.customland.core.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import com.lntano.customland.R
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordCategory
import com.lntano.customland.ui.MainActivity

/**
 * Builds Android 16/17 native Promoted Live Update ongoing notifications,
 * optionally enhanced with HyperOS Focus parameters, with clean fallback on older Android versions.
 */
object LiveUpdateBuilder {

    fun buildPickupNotification(
        context: Context,
        channelId: String,
        record: PickupRecordEntity,
        notificationId: Int,
        hyperOsCompatEnabled: Boolean
    ): Notification {
        val smallIcon = iconResForCategory(record.categoryEnum)
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_RECORD_ID, record.id)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "${record.merchant} · ${record.code}".trim(' ', '·')
        val detail = record.detailInfo.ifBlank { record.shortTitle }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setWhen(record.createdAt)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(record.shortTitle.take(12))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)

        // Action 1: Copy pickup code (keeps ongoing notification alive)
        val copyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_COPY_CODE
            putExtra(NotificationActionReceiver.EXTRA_CODE, record.code)
        }
        val copyPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            copyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
            NotificationCompat.Action.Builder(
                0,
                context.getString(R.string.notif_action_copy),
                copyPendingIntent
            ).build()
        )

        // Action 2: Mark picked up (updates Room + cancels notification)
        val pickedIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_PICKED_UP
            putExtra(NotificationActionReceiver.EXTRA_RECORD_ID, record.id)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pickedPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            pickedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(
            NotificationCompat.Action.Builder(
                0,
                record.buttonText.ifBlank { context.getString(R.string.notif_action_picked_up) },
                pickedPendingIntent
            ).build()
        )

        // Action 3: Open source app (only shown when sourcePackage is resolved)
        if (!record.sourcePackage.isNullOrBlank()) {
            val openAppIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = NotificationActionReceiver.ACTION_OPEN_SOURCE_APP
                putExtra(NotificationActionReceiver.EXTRA_SOURCE_PACKAGE, record.sourcePackage)
            }
            val openAppPendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 3,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                NotificationCompat.Action.Builder(
                    0,
                    context.getString(R.string.notif_action_open_app),
                    openAppPendingIntent
                ).build()
            )
        }

        HyperOsFocusAdapter.injectIfEligible(
            context = context,
            builder = builder,
            record = record,
            smallIconRes = smallIcon,
            compatEnabled = hyperOsCompatEnabled
        )

        return builder.build()
    }

    @DrawableRes
    fun iconResForCategory(category: RecordCategory): Int = when (category) {
        RecordCategory.EXPRESS -> R.drawable.ic_notif_express
        RecordCategory.FOOD -> R.drawable.ic_notif_food
        RecordCategory.QUEUE, RecordCategory.TICKET -> R.drawable.ic_notif_ticket
        RecordCategory.OTHER -> R.drawable.ic_notif_tag
    }
}
