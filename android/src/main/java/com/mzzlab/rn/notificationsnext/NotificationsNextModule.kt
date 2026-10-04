package com.mzzlab.rn.notificationsnext

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.facebook.common.logging.FLog
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.WritableNativeArray
import com.facebook.react.bridge.WritableNativeMap
import com.facebook.react.bridge.WritableMap
import com.google.firebase.messaging.FirebaseMessaging
import com.mzzlab.rn.notificationsnext.internal.NotificationsNextModuleHolder
import com.mzzlab.rn.notificationsnext.model.NotificationData

class NotificationsNextModule(reactContext: ReactApplicationContext) :
  NativeNotificationsNextSpec(reactContext), ActivityEventListener {

  override fun getName() = NAME

  override fun initialize() {
    FLog.d(LOG_TAG, "initialize called")
    super.initialize()
    NotificationsNextModuleHolder.set(this)
    reactApplicationContext.addActivityEventListener(this)
    // Cold-start: app avviata da tap su notifica (process killed → tap → onCreate)
    processIntent(reactApplicationContext.currentActivity?.intent)
  }

  override fun invalidate() {
    FLog.d(LOG_TAG, "invalidate called")
    reactApplicationContext.removeActivityEventListener(this)
    NotificationsNextModuleHolder.set(null)
    super.invalidate()
  }

  // ── ActivityEventListener ──────────────────────────────────────────────────

  override fun onNewIntent(intent: Intent) {
    FLog.d(LOG_TAG, "onNewIntent called")
    // App era in background → utente tappa la notifica → onNewIntent
    // TODO: Handle FCM_NOTIFICATION intents and emit onNotificationOpened with their data.
    if (!NotificationIntentUtils.isDataNotificationIntent(intent)) {
      FLog.d(LOG_TAG, "Intent is not a valid type: skip")
      return
    }
    try {
      val notificationData = NotificationIntentUtils.getNotificationData(intent) ?: return
      onNotificationOpened(notificationData)
    } catch (ex: Exception) {
      FLog.e(LOG_TAG, "Failed to read notification from intent", ex)
    }
    // Azzerare il holder evita che getInitialNotification() restituisca questo payload
    InitialNotificationHolder.getAndClear()
  }

  override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
    // Non usato
  }

  // ── Commands ──────────────────────────────────────────────────────────────

  override fun registerRemoteNotifications() {
    FLog.d(LOG_TAG, "registerRemoteNotifications called")
    FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
      if (task.isSuccessful) {
        val token = task.result ?: return@addOnCompleteListener
        FLog.d(LOG_TAG, "registerRemoteNotifications called $token")
        onTokenReceived(token)
      } else {
        val ex = task.exception
        onTokenRegistrationFailed(
          code = -1,
          domain = "FirebaseMessaging",
          localizedDescription = ex?.localizedMessage ?: "Unknown error"
        )
      }
    }
  }

  override fun getInitialNotification(promise: Promise) {
    FLog.d(LOG_TAG, "getInitialNotification called")
    processIntent(reactApplicationContext.currentActivity?.intent)
    val notification = InitialNotificationHolder.getAndClear()
    promise.resolve(notification?.let { buildNotificationMap(it) })
  }

  override fun isRegisteredForRemoteNotifications(promise: Promise) {
    FLog.d(LOG_TAG, "isRegisteredForRemoteNotifications called")
    val enabled = NotificationManagerCompat.from(reactApplicationContext)
      .areNotificationsEnabled()
    promise.resolve(enabled)
  }

  // ── Channels (Android API 26+) ────────────────────────────────────────────

  override fun setNotificationChannel(channel: ReadableMap) {
    FLog.d(LOG_TAG, "setNotificationChannel called")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = reactApplicationContext
      .getSystemService(NotificationManager::class.java) ?: return
    val id = channel.getString("channelId") ?: return
    val name = channel.getString("name") ?: return
    val importance = channel.getInt("importance")
    val nc = NotificationChannel(id, name, importance)
    if (channel.hasKey("description")) {
      nc.description = channel.getString("description")
    }
    nm.createNotificationChannel(nc)
  }

  override fun channelExists(channelId: String, promise: Promise) {
    FLog.d(LOG_TAG, "channelExists called")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { promise.resolve(false); return }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    promise.resolve(nm?.getNotificationChannel(channelId) != null)
  }

  override fun channelBlocked(channelId: String, promise: Promise) {
    FLog.d(LOG_TAG, "channelBlocked called")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { promise.resolve(false); return }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    val ch = nm?.getNotificationChannel(channelId)
    promise.resolve(ch?.importance == NotificationManager.IMPORTANCE_NONE)
  }

  override fun getChannels(promise: Promise) {
    FLog.d(LOG_TAG, "getChannels called")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      promise.resolve(WritableNativeArray()); return
    }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    val arr = WritableNativeArray()
    nm?.notificationChannels?.forEach { arr.pushString(it.id) }
    promise.resolve(arr)
  }


  override fun deleteNotificationChannel(channelId: String) {
    FLog.d(LOG_TAG, "deleteNotificationChannel called")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    nm?.deleteNotificationChannel(channelId)
  }

  // ── iOS-only stub ──────────────────────────────────────────────────────────

  override fun abandonPermissions() {
    FLog.d(LOG_TAG, "abandonPermissions called")
    // iOS only — no-op on Android
  }

  // ── Event emission (called by NotificationsNextEmitter) ───────────────────
  //
  // emitOnXxx() sono generati da Codegen su NativeNotificationsNextSpec.
  // Firme derivate dalla spec aggiornata — verificare dopo `yarn prepare`.

  fun onTokenReceived(deviceToken: String) {
    FLog.d(LOG_TAG, "onTokenReceived called")
    emitOnRemoteNotificationsRegistered(WritableNativeMap().apply {
      putString("deviceToken", deviceToken)
    })
  }

  fun onTokenRegistrationFailed(code: Int, domain: String, localizedDescription: String) {
    FLog.d(LOG_TAG, "onTokenRegistrationFailed called")
    emitOnRemoteNotificationsRegistrationFailed(WritableNativeMap().apply {
      putInt("code", code)
      putString("domain", domain)
      putString("localizedDescription", localizedDescription)
    })
  }

  fun onForegroundNotification(notification: NotificationData) {
    FLog.d(LOG_TAG, "onForegroundNotification called")
    emitOnNotificationReceivedForeground(
      wrapNotificationEvent(buildNotificationMap(notification))
    )
  }

  fun onNotificationOpened(notification: NotificationData) {
    FLog.d(LOG_TAG, "onNotificationOpened called")
    emitOnNotificationOpened(
      wrapNotificationEvent(buildNotificationMap(notification))
    )
  }

  fun onBackgroundNotification(notification: NotificationData) {
    FLog.d(LOG_TAG, "onBackgroundNotification called")
    emitOnNotificationReceivedBackground(
      wrapNotificationEvent(buildNotificationMap(notification))
    )
  }

  // ── Helpers ────────────────────────────────────────────────────────────────

  private fun processIntent(intent: Intent?) {
    FLog.d(LOG_TAG, "processIntent called")
    val notificationIntent = intent ?: return
    // TODO: Handle FCM_NOTIFICATION intents so getInitialNotification supports Firebase cold starts.
    if (!NotificationIntentUtils.isDataNotificationIntent(notificationIntent)) return
    try {
      val notificationData = NotificationIntentUtils.getNotificationData(notificationIntent) ?: return
      InitialNotificationHolder.set(notificationData)
      // Prevent double-processing if the bridge restarts (dev mode, JS error recovery):
      // the Activity intent persists across bridge restarts, so without this removal
      // initialize() would re-populate the holder with a stale payload on each restart.
      notificationIntent.removeExtra(NotificationIntentUtils.EXTRA_NOTIFICATION_DATA)
    } catch (ex: Exception) {
      FLog.e(LOG_TAG, "processIntent exception",ex)
    }
  }

  private fun wrapNotificationEvent(notificationPayload: ReadableMap): ReadableMap {
    FLog.d(LOG_TAG, "wrapNotificationEvent called")
    return Arguments.createMap().apply { putMap("notification", notificationPayload) }
  }

  private fun buildNotificationMap(notification: NotificationData): WritableMap {
    FLog.d(LOG_TAG, "buildNotificationMap called")
    val payloadMap = Arguments.createMap()
    notification.payload.forEach { (key, value) -> payloadMap.putString(key, value) }
    return Arguments.createMap().apply {
      putString("identifier", notification.identifier)
      notification.title?.let { putString("title", it) }
      notification.body?.let { putString("body", it) }
      notification.payload["sound"]?.let { putString("sound", it) }
      putMap("payload", payloadMap)
    }
  }

  companion object {
    const val LOG_TAG = NativeNotificationsNextSpec.NAME

    const val NAME = NativeNotificationsNextSpec.NAME

  }
}
