package com.mzzlab.rn.notificationsnext

import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.WritableMap

/**
 * Holds the notification that cold-started the app (tapped from killed state).
 * The FcmService writes here; getInitialNotification() reads and clears it once.
 */
object InitialNotificationHolder {

  @Volatile private var notification: WritableMap? = null

  fun set(payload: WritableMap) {
    notification = payload
  }

  fun getAndClear(): ReadableMap? {
    val n = notification
    notification = null
    return n
  }
}
