package com.mzzlab.rn.notificationsnext

import com.mzzlab.rn.notificationsnext.model.NotificationData
import java.util.Collections
import java.util.HashMap

/**
 * Holds the notification that cold-started the app (tapped from killed state).
 * NotificationsNextModule writes here after reading the launch intent; getInitialNotification() clears it.
 */
object InitialNotificationHolder {

  @Volatile private var notification: NotificationData? = null

  fun set(notification: NotificationData) {
    val immutablePayload = Collections.unmodifiableMap(HashMap(notification.payload))
    this.notification = notification.copy(payload = immutablePayload)
  }

  fun getAndClear(): NotificationData? {
    val current = notification
    notification = null
    return current
  }
}
