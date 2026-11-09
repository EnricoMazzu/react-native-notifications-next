package com.mzzlab.rn.notificationsnext.internal


import android.app.Notification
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
import com.mzzlab.rn.notificationsnext.NotificationDrawer
import com.mzzlab.rn.notificationsnext.NotificationIntentUtils
import com.mzzlab.rn.notificationsnext.NotificationService
import com.mzzlab.rn.notificationsnext.NotificationsNextEmitter
import com.mzzlab.rn.notificationsnext.model.NotificationData

class DefaultNotificationService: NotificationService {

  private val notificationDrawer: NotificationDrawer by lazy {
    DefaultNotificationDrawer()
  }

  override fun processRemoteMessage(message: RemoteMessage, applicationContext: Context) {
    FLog.d(LOG_TAG, "processRemoteMessage start")
    val notification = NotificationMapper.map(
      message = message,
      fallbackIdentifier = System.currentTimeMillis().toString()
    )

    val appVisible = ProcessLifecycleOwner.get().lifecycle.currentState
      .isAtLeast(Lifecycle.State.STARTED)
    val moduleActive = NotificationsNextModuleHolder.isActive()

    FLog.d(LOG_TAG, "processRemoteMessage appVisible:$appVisible ; moduleActive:$moduleActive")

    if (appVisible) {
      // App is visible — deliver directly to JS, no local notification.
      // If module is not yet initialized (startup race), drop silently: the app is on screen
      // and posting a heads-up banner would be wrong.
      if (moduleActive) {
        NotificationsNextEmitter.emitForegroundNotification(notification)
      }
    } else {
      // App in background or killed — post local notification so the system shows a banner.
      postNotification(
        context = applicationContext,
        notification = notification
      )

      // Do NOT write to InitialNotificationHolder here:
      // - killed app: this process is isolated, the set would be lost when the process dies
      // - background app: writing here would cause getInitialNotification() to return a false
      //   positive if the bridge restarts before the user taps the notification
      // The holder is populated by processIntent() during module initialization or when
      // getInitialNotification() reads the Activity intent after the user taps to open the app.

      if (moduleActive) {
        NotificationsNextEmitter.emitBackgroundNotification(notification)
      }
    }

  }

  /**
   * Crea e posta una notifica locale con un PendingIntent che trasporta i dati in un Bundle.
   * Usato dal FcmService nel path background.
   * L'icona piccola usa `android.R.drawable.ic_dialog_info` come placeholder —
   * il consumer app dovrebbe estendere il servizio per usare la propria risorsa.
   */
  fun postNotification(
    context: Context,
    notification: NotificationData
  ) {
    val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return
    val channelId = notification.channelId ?: DEFAULT_CHANNEL_ID
    createChannelIfMissing(notificationManager, channelId)
    val platformNotification: Notification? = notificationDrawer.createNotification(context, notification, channelId)
    platformNotification?.let {
      notificationManager.notify(notification.identifier.hashCode(), it)
    } ?.run {
      FLog.w(LOG_TAG, "Invalid platformNotification: drawer return null")
    }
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

  companion object {
    const val LOG_TAG = "DefaultNotificationService"

    /** Default channel creato automaticamente se nessun channelId è specificato nel payload FCM. */
    const val DEFAULT_CHANNEL_ID = "notificationsnext_default"


  }

}
