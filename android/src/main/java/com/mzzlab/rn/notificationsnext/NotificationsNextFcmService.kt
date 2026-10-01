package com.mzzlab.rn.notificationsnext

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mzzlab.rn.notificationsnext.internal.DefaultNotificationService

class NotificationsNextFcmService : FirebaseMessagingService() {

  val notificationService: NotificationService by lazy { DefaultNotificationService() }

  override fun onNewToken(token: String) {
    NotificationsNextEmitter.emitTokenRegistered(token)
  }

  override fun onMessageReceived(message: RemoteMessage) {
    val notificationService = getNotificationService()
    notificationService.processRemoteMessage(message, applicationContext)
  }

  private fun getNotificationService(): NotificationService {
    return notificationService
  }

}
