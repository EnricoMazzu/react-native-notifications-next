package com.mzzlab.rn.notificationsnext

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

  fun emitForegroundNotification(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    NotificationsNextModuleHolder.get()?.onForegroundNotification(identifier, title, body, payload)
  }

  fun emitNotificationOpened(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    NotificationsNextModuleHolder.get()?.onNotificationOpened(identifier, title, body, payload)
  }

  fun emitBackgroundNotification(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    NotificationsNextModuleHolder.get()?.onBackgroundNotification(identifier, title, body, payload)
  }
}
