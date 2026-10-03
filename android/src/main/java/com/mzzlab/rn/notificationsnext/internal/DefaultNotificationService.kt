package com.mzzlab.rn.notificationsnext.internal


import android.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.facebook.common.logging.FLog
import com.google.firebase.messaging.RemoteMessage
import com.mzzlab.rn.notificationsnext.NotificationService
import com.mzzlab.rn.notificationsnext.NotificationsNextEmitter
import com.mzzlab.rn.notificationsnext.NotificationsNextModule
import com.mzzlab.rn.notificationsnext.NotificationsNextModule.Companion.PAYLOAD_KEY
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

    val appVisible = ProcessLifecycleOwner.get().lifecycle.currentState
      .isAtLeast(Lifecycle.State.STARTED)
    val moduleActive = NotificationsNextModuleHolder.isActive()

    if (appVisible) {
      // App is visible — deliver directly to JS, no local notification.
      // If module is not yet initialized (startup race), drop silently: the app is on screen
      // and posting a heads-up banner would be wrong.
      if (moduleActive) {
        NotificationsNextEmitter.emitForegroundNotification(id, title, body, customPayload)
      }
    } else {
      // App in background or killed — post local notification so the system shows a banner.
      val payloadJson = buildPayloadJson(id, title, body, sound, customPayload)
      val channelId = message.data["android.channelId"]
        ?: DEFAULT_CHANNEL_ID

      postNotification(
        context = applicationContext,
        id = id,
        title = title,
        body = body,
        channelId = channelId,
        payloadJson = payloadJson
      )

      // Do NOT write to InitialNotificationHolder here:
      // - killed app: this process is isolated, the set would be lost when the process dies
      // - background app: writing here would cause getInitialNotification() to return a false
      //   positive if the bridge restarts before the user taps the notification
      // The holder is populated exclusively by processIntent() in initialize(), which reads
      // the PAYLOAD_KEY from the Activity intent when the user actually taps to open the app.

      if (moduleActive) {
        NotificationsNextEmitter.emitBackgroundNotification(id, title, body, customPayload)
      }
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

    /** Default channel creato automaticamente se nessun channelId è specificato nel payload FCM. */
    const val DEFAULT_CHANNEL_ID = "notificationsnext_default"

    /**
     * Crea e posta una notifica locale con un PendingIntent che trasporta il payload JSON.
     * Usato dal FcmService nel path background.
     * L'icona piccola usa `android.R.drawable.ic_dialog_info` come placeholder —
     * il consumer app dovrebbe estendere il servizio per usare la propria risorsa.
     */
    fun postNotification(
      context: Context,
      id: String,
      title: String?,
      body: String?,
      channelId: String,
      payloadJson: String
    ) {
      val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return
      createChannelIfMissing(notificationManager, channelId)

      val launchIntent = context.packageManager
        .getLaunchIntentForPackage(context.packageName)
        ?.apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
          putExtra(PAYLOAD_KEY, payloadJson)
        } ?: return

      val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      else
        PendingIntent.FLAG_UPDATE_CURRENT

      val pi = PendingIntent.getActivity(context, id.hashCode(), launchIntent, flags)

      val notification = NotificationCompat.Builder(context, channelId)
        .setContentTitle(title)
        .setContentText(body)
        .setSmallIcon(R.drawable.ic_dialog_info)
        .setContentIntent(pi)
        .setAutoCancel(true)
        .build()

      notificationManager.notify(id.hashCode(), notification)
    }

    private fun createChannelIfMissing(
      notificationManager: NotificationManager,
      channelId: String
    ) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        notificationManager.getNotificationChannel(channelId) == null
      ) {
        notificationManager.createNotificationChannel(
          NotificationChannel(channelId, channelId, NotificationManager.IMPORTANCE_HIGH)
        )
      }
    }
  }

}
