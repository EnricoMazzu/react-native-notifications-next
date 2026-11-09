package com.mzzlab.rn.notificationsnext

import android.app.Notification
import android.content.Context
import com.mzzlab.rn.notificationsnext.model.NotificationData

interface NotificationDrawer {
    fun createNotification(context: Context, notification: NotificationData, channelId: String): Notification?
}