package com.mzzlab.rn.notificationsnext.internal

import com.google.firebase.messaging.RemoteMessage
import com.mzzlab.rn.notificationsnext.NotificationData

internal object RemoteMessageMapper {

  fun map(message: RemoteMessage, fallbackIdentifier: String): NotificationData {
    val sound = message.notification?.sound ?: message.data["sound"]
    val payload = buildMap {
      putAll(message.data)
      sound?.let { put("sound", it) }
    }

    return NotificationData(
      identifier = message.messageId ?: fallbackIdentifier,
      title = message.notification?.title ?: message.data["title"],
      body = message.notification?.body ?: message.data["body"],
      sound = sound,
      payload = payload,
      channelId = message.data["android.channelId"]
    )
  }
}