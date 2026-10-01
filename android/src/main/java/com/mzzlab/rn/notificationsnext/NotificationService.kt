package com.mzzlab.rn.notificationsnext

import android.content.Context
import com.google.firebase.messaging.RemoteMessage

interface NotificationService {

  fun processRemoteMessage(message: RemoteMessage, applicationContext: Context)

}
