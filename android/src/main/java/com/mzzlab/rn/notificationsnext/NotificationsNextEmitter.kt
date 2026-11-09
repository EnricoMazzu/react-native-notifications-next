package com.mzzlab.rn.notificationsnext

import com.mzzlab.rn.notificationsnext.internal.NotificationsNextModuleHolder
import com.mzzlab.rn.notificationsnext.model.NotificationData

/**
 * Pure event dispatcher — forwards FCM events to the active TurboModule instance.
 * Lifecycle of the module reference is managed by NotificationsNextModuleHolder.
 */
object NotificationsNextEmitter {

  // ── Token ────────────────────────────────────────────────────────────────

  fun emitTokenRegistered(deviceToken: String) {
    NotificationsNextModuleHolder.get()?.onTokenReceived(deviceToken)
  }

  fun emitTokenRegistrationFailed(code: Int, domain: String, localizedDescription: String) {
    NotificationsNextModuleHolder.get()?.onTokenRegistrationFailed(code, domain, localizedDescription)
  }

  // ── Notifications ─────────────────────────────────────────────────────────

  fun emitForegroundNotification(notification: NotificationData) {
    NotificationsNextModuleHolder.get()?.onForegroundNotification(notification)
  }

  fun emitNotificationOpened(notification: NotificationData) {
    NotificationsNextModuleHolder.get()?.onNotificationOpened(notification)
  }

  fun emitBackgroundNotification(notification: NotificationData) {
    NotificationsNextModuleHolder.get()?.onBackgroundNotification(notification)
  }
}
