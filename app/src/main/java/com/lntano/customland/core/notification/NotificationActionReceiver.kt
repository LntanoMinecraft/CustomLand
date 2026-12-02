package com.lntano.customland.core.notification

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.lntano.customland.CustomLandApp
import com.lntano.customland.R
import com.lntano.customland.core.log.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles interactive notification buttons:
 * - Copy pickup code without dismissing the ongoing notification.
 * - Mark record PICKED_UP in Room and cancel the notification.
 * - Launch the original source package when available.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? CustomLandApp ?: return
        when (intent.action) {
            ACTION_COPY_CODE -> {
                val code = intent.getStringExtra(EXTRA_CODE).orEmpty()
                if (code.isNotBlank()) {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("pickup_code", code))
                    AppLogger.runtime(
                        tag = "LiveUpdate",
                        title = "通知按钮：复制取件码",
                        summary = "已复制 $code"
                    )
                    showToast(context, context.getString(R.string.notif_copied_toast, code))
                }
            }

            ACTION_MARK_PICKED_UP -> {
                val recordId = intent.getLongExtra(EXTRA_RECORD_ID, -1L)
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                val pendingResult = goAsync()
                app.applicationScope.launch(Dispatchers.IO) {
                    try {
                        if (recordId > 0L) {
                            app.pickupRepository.markPickedUp(recordId)
                        } else if (notificationId > 0) {
                            app.pickupRepository.getRecordByNotificationId(notificationId)?.let {
                                app.pickupRepository.markPickedUp(it.id)
                            }
                        }
                        if (notificationId > 0) {
                            app.notificationManager.cancel(notificationId)
                        }
                        AppLogger.runtime(
                            tag = "LiveUpdate",
                            title = "通知按钮：已取件",
                            summary = "recordId=$recordId · notifId=$notificationId"
                        )
                        showToast(context, context.getString(R.string.notif_marked_picked_toast))
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_OPEN_SOURCE_APP -> {
                val sourcePackage = intent.getStringExtra(EXTRA_SOURCE_PACKAGE).orEmpty()
                if (sourcePackage.isNotBlank()) {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(sourcePackage)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        AppLogger.runtime(
                            tag = "LiveUpdate",
                            title = "通知按钮：打开原应用",
                            summary = sourcePackage
                        )
                        runCatching { context.startActivity(launchIntent) }
                    } else {
                        showToast(context, context.getString(R.string.notif_open_app_failed))
                    }
                }
            }
        }
    }

    private fun showToast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_COPY_CODE = "com.lntano.customland.action.COPY_CODE"
        const val ACTION_MARK_PICKED_UP = "com.lntano.customland.action.MARK_PICKED_UP"
        const val ACTION_OPEN_SOURCE_APP = "com.lntano.customland.action.OPEN_SOURCE_APP"

        const val EXTRA_CODE = "extra_code"
        const val EXTRA_RECORD_ID = "extra_record_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_SOURCE_PACKAGE = "extra_source_package"
    }
}
