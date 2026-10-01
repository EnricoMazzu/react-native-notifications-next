package com.mzzlab.rn.notificationsnext.internal


import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.facebook.common.logging.FLog
import com.facebook.react.bridge.Arguments
import com.google.firebase.messaging.RemoteMessage
import com.mzzlab.rn.notificationsnext.InitialNotificationHolder
import com.mzzlab.rn.notificationsnext.NotificationService
import com.mzzlab.rn.notificationsnext.NotificationsNextEmitter
import com.mzzlab.rn.notificationsnext.NotificationsNextModule
import com.mzzlab.rn.notificationsnext.NotificationsNextModuleHolder
import org.json.JSONObject

class DefaultNotificationService: NotificationService {

  override fun processRemoteMessage(message: RemoteMessage, applicationContext: Context) {
    FLog.d(LOG_TAG, "processRemoteMessage start")
    val id = message.messageId ?: System.currentTimeMillis().toString()
    val title = message.notification?.title ?: message.data["title"]
    val body = message.notification?.body ?: message.data["body"]
    val sound = message.notification?.sound ?: message.data["sound"]
    val customPayload = buildMap {
      putAll(message.data)
      sound?.let { put("sound", it) }
    }

    val appInForeground = ProcessLifecycleOwner.get().lifecycle.currentState
      .isAtLeast(Lifecycle.State.STARTED) && NotificationsNextModuleHolder.isActive()

    if (appInForeground) {
      // App in foreground — deliver directly to JS, no local notification
      NotificationsNextEmitter.emitForegroundNotification(id, title, body, customPayload)
    } else {
      // App in background — post local notification and store for cold-start check
      val payloadJson = buildPayloadJson(id, title, body, sound, customPayload)
      val channelId = message.data["android.channelId"]
        ?: NotificationsNextModule.DEFAULT_CHANNEL_ID

      NotificationsNextModule.postNotification(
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
    sound: String?,
    data: Map<String, String>
  ): String = JSONObject().apply {
    put("identifier", id)
    title?.let { put("title", it) }
    body?.let { put("body", it) }
    sound?.let { put("sound", it) }
    put("payload", JSONObject(data))
  }.toString()

  companion object {
    const val LOG_TAG = "DefaultNotificationService"
  }

}
