package com.mzzlab.rn.notificationsnext.internal

import android.os.Bundle
import androidx.core.os.bundleOf
import com.google.firebase.messaging.RemoteMessage
import com.mzzlab.rn.notificationsnext.model.NotificationData
import kotlin.collections.component1
import kotlin.collections.component2

object NotificationMapper {

  @JvmStatic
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


  @JvmStatic
  fun mapNotificationToBundle(it: NotificationData) = bundleOf(
    "identifier" to it.identifier,
    "title" to  it.title,
    "body" to it.body,
    "sound" to it.sound,
    "channelId" to it.channelId,
    "payload" to Bundle().apply {
      it.payload.forEach { (key, value) -> putString(key, value) }
    }
  )

  @JvmStatic
  fun fromBundle(bundle: Bundle): NotificationData {
    val payloadBundle = bundle.getBundle("payload")
    val payload = payloadBundle?.keySet()?.associateWith { key ->
      payloadBundle.getString(key).orEmpty()
    } ?: emptyMap()

    return NotificationData(
      identifier = bundle.getString("identifier").orEmpty(),
      title = bundle.getString("title"),
      body = bundle.getString("body"),
      sound = bundle.getString("sound")
        ?: payload["sound"],
      payload = payload,
      channelId = bundle.getString("channelId") ?: payload["android.channelId"]
    )
  }
}
