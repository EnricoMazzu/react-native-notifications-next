package com.mzzlab.rn.notificationsnext

import java.lang.ref.WeakReference

/**
 * Static bridge between the FCM service (no React context) and the TurboModule.
 * The module registers itself on initialize() and clears on invalidate().
 */
object NotificationsNextEmitter {

  @Volatile private var moduleRef: WeakReference<NotificationsNextModule>? = null

  fun setModule(module: NotificationsNextModule?) {
    moduleRef = if (module != null) WeakReference(module) else null
  }

  private fun module(): NotificationsNextModule? = moduleRef?.get()

  // ── Token ────────────────────────────────────────────────────────────────

  fun emitTokenRegistered(deviceToken: String) {
    module()?.onTokenReceived(deviceToken)
  }

  fun emitTokenRegistrationFailed(code: Int, domain: String, localizedDescription: String) {
    module()?.onTokenRegistrationFailed(code, domain, localizedDescription)
  }

  // ── Notifications ─────────────────────────────────────────────────────────

  fun emitForegroundNotification(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    module()?.onForegroundNotification(identifier, title, body, payload)
  }

  fun emitNotificationOpened(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    module()?.onNotificationOpened(identifier, title, body, payload)
  }

  fun emitBackgroundNotification(identifier: String, title: String?, body: String?, payload: Map<String, String>) {
    module()?.onBackgroundNotification(identifier, title, body, payload)
  }

  // ── App visibility ────────────────────────────────────────────────────────

  /** True when React host is active (used by FcmService to choose foreground vs background path). */
  fun isModuleActive(): Boolean = module() != null
}
