package com.mzzlab.rn.notificationsnext.internal

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.facebook.common.logging.FLog
import com.mzzlab.rn.notificationsnext.NotificationDrawer
import com.mzzlab.rn.notificationsnext.NotificationIntentUtils
import com.mzzlab.rn.notificationsnext.internal.DefaultNotificationService.Companion.LOG_TAG
import com.mzzlab.rn.notificationsnext.model.NotificationData

class DefaultNotificationDrawer: NotificationDrawer {

    override fun createNotification(context: Context, notification: NotificationData, channelId: String): Notification? {
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(NotificationIntentUtils.EXTRA_NOTIFICATION_DATA, NotificationMapper.mapNotificationToBundle(notification))
            } ?: return null

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else
            PendingIntent.FLAG_UPDATE_CURRENT

        val pendingIntent = PendingIntent.getActivity(
            context,
            notification.identifier.hashCode(),
            launchIntent,
            flags
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            //.setSmallIcon(R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
        setUpIcon(builder, context)
        return builder.build()
    }

    private fun setUpIcon(notification: NotificationCompat.Builder, context: Context) {
        val iconResId: Int = getAppResourceId("notification_icon", "drawable", context)
        FLog.i(LOG_TAG, "setUpIcon")
        if (iconResId != 0) {
            notification.setSmallIcon(iconResId)
        } else {
            notification.setSmallIcon(context.applicationInfo.icon)
        }
        setUpIconColor(notification, context)
    }

    private fun setUpIconColor(notification: NotificationCompat.Builder, context: Context) {
        val colorResID: Int = getAppResourceId("colorAccent", "color", context)
        if (colorResID != 0) {
            val color: Int = context.resources.getColor(colorResID)
            notification.setColor(color)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                notification.setColorized(true)
            }
            notification.setStyle(NotificationCompat.DecoratedCustomViewStyle())
        }
    }

    private fun getAppResourceId(resName: String?, resType: String?, context: Context): Int {
        return context.resources.getIdentifier(resName, resType, context.packageName)
    }

}