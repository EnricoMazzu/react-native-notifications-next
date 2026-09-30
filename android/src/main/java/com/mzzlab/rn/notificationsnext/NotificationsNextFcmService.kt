package com.mzzlab.rn.notificationsnext

import com.facebook.react.bridge.Arguments
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject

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
      // App in foreground — deliver directly to JS, no local notification
      NotificationsNextEmitter.emitForegroundNotification(id, title, body, customPayload)
    } else {
      // App in background — post local notification and store for cold-start check
      val payloadJson = buildPayloadJson(id, title, body, customPayload)
      val channelId = message.data["android.channelId"]
        ?: NotificationsNextModule.Companion.DEFAULT_CHANNEL_ID

      NotificationsNextModule.Companion.postNotification(
        context = applicationContext,
        id = id,
        title = title,
        body = body,
        channelId = channelId,
        payloadJson = payloadJson
      )

      // Also store for getInitialNotification() in case the app is killed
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

  private fun buildPayloadJson(
    id: String,
    title: String?,
    body: String?,
    data: Map<String, String>
  ): String = JSONObject().apply {
    put("identifier", id)
    title?.let { put("title", it) }
    body?.let { put("body", it) }
    put("payload", JSONObject(data))
  }.toString()
}
