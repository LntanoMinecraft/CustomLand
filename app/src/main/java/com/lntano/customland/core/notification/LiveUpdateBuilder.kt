package com.lntano.customland.core.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import com.lntano.customland.R
import com.lntano.customland.data.db.IconType
import com.lntano.customland.data.db.PickupRecordEntity
import com.lntano.customland.data.db.RecordCategory
import com.lntano.customland.ui.MainActivity
import kotlin.math.max
import kotlin.math.min

/**
 * Builds Android 16/17 native Promoted Live Update ongoing notifications,
 * optionally enhanced with HyperOS Focus parameters, with clean fallback on older Android versions.
 */
object LiveUpdateBuilder {

    private const val LARGE_ICON_SIZE_PX = 192
    private const val LARGE_ICON_PADDING_PX = 12f

    fun buildPickupNotification(
        context: Context,
        channelId: String,
        record: PickupRecordEntity,
        notificationId: Int,
        hyperOsCompatEnabled: Boolean
    ): Notification {
        val smallIcon = iconResForCategory(record.categoryEnum)
        val resolvedIconType = IconType.resolve(
            rawIconType = record.iconType,
            category = record.categoryEnum,
            merchant = record.merchant,
            detailInfo = record.detailInfo
        )
        val largeIconBitmap = decodeLargeIconBitmap(context, resolvedIconType.drawableRes)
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
        val detail = record.detailInfo.ifBlank { record.code }
        val capsuleText = formatCapsuleCriticalText(record.code)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setWhen(record.createdAt)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(capsuleText)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)

        if (largeIconBitmap != null) {
            builder.setLargeIcon(largeIconBitmap)
        }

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

        HyperOsFocusAdapter.injectIfEligible(
            context = context,
            builder = builder,
            record = record,
            smallIconRes = smallIcon,
            compatEnabled = hyperOsCompatEnabled
        )

        return builder.build()
    }

    /**
     * Formats the pure voucher code for Android 16/17 Live Update collapsed status bar capsules
     * (max ~96dp width). Never prepends Chinese prefixes or spaces; compresses hyphens first
     * if > 9 chars and keeps the trailing 8 core characters if still overlong.
     */
    fun formatCapsuleCriticalText(rawCode: String): String {
        val compact = rawCode.replace(Regex("\\s+"), "")
        if (compact.length <= 9) return compact
        val noHyphens = compact.replace(Regex("[-—–_]"), "")
        return if (noHyphens.length <= 9) noHyphens else noHyphens.takeLast(8)
    }

    /**
     * Decodes a 3D category PNG via BitmapFactory with safe downsampling and centers it inside
     * a 192x192 transparent square bitmap so non-square icons never clip in notification largeIcon slots.
     */
    private fun decodeLargeIconBitmap(context: Context, @DrawableRes resId: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / (sampleSize * 2) >= LARGE_ICON_SIZE_PX) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeResource(context.resources, resId, decodeOpts)
                ?: return null

            val canvasBitmap = Bitmap.createBitmap(
                LARGE_ICON_SIZE_PX,
                LARGE_ICON_SIZE_PX,
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(canvasBitmap)
            val innerSize = LARGE_ICON_SIZE_PX - LARGE_ICON_PADDING_PX * 2f
            val scale = min(innerSize / raw.width.toFloat(), innerSize / raw.height.toFloat())
            val drawW = raw.width * scale
            val drawH = raw.height * scale
            val left = (LARGE_ICON_SIZE_PX - drawW) / 2f
            val top = (LARGE_ICON_SIZE_PX - drawH) / 2f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(raw, null, RectF(left, top, left + drawW, top + drawH), paint)
            if (!raw.isRecycled) {
                raw.recycle()
            }
            canvasBitmap
        }.getOrNull()
    }

    @DrawableRes
    fun iconResForCategory(category: RecordCategory): Int = when (category) {
        RecordCategory.EXPRESS -> R.drawable.ic_notif_express
        RecordCategory.FOOD -> R.drawable.ic_notif_food
        RecordCategory.QUEUE, RecordCategory.TICKET -> R.drawable.ic_notif_ticket
        RecordCategory.OTHER -> R.drawable.ic_notif_tag
    }
}
