package com.notificationsnext

import com.facebook.react.bridge.Arguments
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class NotificationsNextFcmService : FirebaseMessagingService() {

  override fun onNewToken(token: String) {
    NotificationsNextEmitter.emitTokenRegistered(token)
  }

  override fun onMessageReceived(message: RemoteMessage) {
    val id = message.messageId ?: System.currentTimeMillis().toString()
    val title = message.notification?.title ?: message.data["title"]
    val body = message.notification?.body ?: message.data["body"]
    val customPayload = message.data.toMap()

    if (NotificationsNextEmitter.isModuleActive()) {
      // App in foreground — deliver directly to JS without posting a notification
      NotificationsNextEmitter.emitForegroundNotification(id, title, body, customPayload)
    } else {
      // App in background — store for cold-start check and emit background event
      val holder = Arguments.createMap().apply {
        putString("identifier", id)
        title?.let { putString("title", it) }
        body?.let { putString("body", it) }
        val payloadMap = Arguments.createMap()
        customPayload.forEach { (k, v) -> payloadMap.putString(k, v) }
        putMap("payload", payloadMap)
      }
      InitialNotificationHolder.set(holder)
      NotificationsNextEmitter.emitBackgroundNotification(id, title, body, customPayload)
    }
  }
}
