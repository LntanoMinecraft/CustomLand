package com.lntano.customland.core.notification

import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.graphics.toColorInt
import com.lntano.customland.data.db.PickupRecordEntity
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Isolated compatibility adapter for Xiaomi HyperOS Focus Notification / Super Island.
 * Only injects miui.focus.* extras when `notification_focus_protocol` > 0 and user enabled compat.
 */
object HyperOsFocusAdapter {

    fun getFocusProtocolVersion(context: Context): Int {
        return runCatching {
            Settings.System.getInt(
                context.contentResolver,
                "notification_focus_protocol",
                0
            )
        }.getOrDefault(0)
    }

    fun isHyperOsFocusSupported(context: Context): Boolean = getFocusProtocolVersion(context) > 0

    fun injectIfEligible(
        context: Context,
        builder: NotificationCompat.Builder,
        record: PickupRecordEntity,
        smallIconRes: Int,
        compatEnabled: Boolean
    ) {
        if (!compatEnabled || !isHyperOsFocusSupported(context)) return

        val picsBundle = Bundle().apply {
            putParcelable(
                "miui.focus.pic_icon_light",
                Icon.createWithResource(context, smallIconRes).setTint("#FFFFFF".toColorInt())
            )
            putParcelable(
                "miui.focus.pic_icon_dark",
                Icon.createWithResource(context, smallIconRes).setTint("#1F1F1F".toColorInt())
            )
        }

        builder.extras.putBundle("miui.focus.pics", picsBundle)
        builder.extras.putString("miui.focus.ticker", record.shortTitle)
        builder.extras.putString("miui.focus.param", buildIslandParamsJson(record))
    }

    private fun buildIslandParamsJson(record: PickupRecordEntity): String {
        val leftLabel = record.merchant.take(10)
        val rightCode = record.code.take(14)
        val ticker = "${record.merchant} ${record.code}".trim()

        return buildJsonObject {
            put(
                "param_v2",
                buildJsonObject {
                    put("protocol", 1)
                    put("enableFloat", true)
                    put("updatable", true)
                    put("reopen", "reopen")
                    put("ticker", ticker)
                    put("aodTitle", record.shortTitle)
                    put("aodPic", "miui.focus.pic_icon_light")
                    put(
                        "param_island",
                        buildJsonObject {
                            put("islandProperty", 1)
                            put("islandTimeout", 7200)
                            put(
                                "bigIslandArea",
                                buildJsonObject {
                                    put(
                                        "imageTextInfoLeft",
                                        buildJsonObject {
                                            put("type", 1)
                                            put(
                                                "textInfo",
                                                buildJsonObject {
                                                    put("title", leftLabel)
                                                }
                                            )
                                            put(
                                                "picInfo",
                                                buildJsonObject {
                                                    put("type", 1)
                                                    put("pic", "miui.focus.pic_icon_light")
                                                }
                                            )
                                        }
                                    )
                                    put(
                                        "imageTextInfoRight",
                                        buildJsonObject {
                                            put("type", 2)
                                            put(
                                                "textInfo",
                                                buildJsonObject {
                                                    put("title", rightCode)
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                            put(
                                "shareData",
                                buildJsonObject {
                                    put("title", record.code)
                                    put("content", record.merchant)
                                    put("shareContent", ticker)
                                    put("pic", "miui.focus.pic_icon_light")
                                }
                            )
                        }
                    )
                }
            )
        }.toString()
    }
}
