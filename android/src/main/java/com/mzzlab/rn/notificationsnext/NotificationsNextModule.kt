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
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject

class NotificationsNextModule(reactContext: ReactApplicationContext) :
  NativeNotificationsNextSpec(reactContext), ActivityEventListener {

  override fun getName() = NAME

  override fun initialize() {
    super.initialize()
    FLog.d(LOG_TAG, "initialize called")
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
    // App era in background → utente tappa la notifica → onNewIntent
    val json = intent.getStringExtra(PAYLOAD_KEY) ?: return
    emitNotificationOpenedFromJson(json)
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
    promise.resolve(InitialNotificationHolder.getAndClear())
  }

  override fun isRegisteredForRemoteNotifications(promise: Promise) {
    val enabled = NotificationManagerCompat.from(reactApplicationContext)
      .areNotificationsEnabled()
    promise.resolve(enabled)
  }

  // ── Channels (Android API 26+) ────────────────────────────────────────────

  override fun setNotificationChannel(channel: ReadableMap) {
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
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { promise.resolve(false); return }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    promise.resolve(nm?.getNotificationChannel(channelId) != null)
  }

  override fun channelBlocked(channelId: String, promise: Promise) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { promise.resolve(false); return }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    val ch = nm?.getNotificationChannel(channelId)
    promise.resolve(ch?.importance == NotificationManager.IMPORTANCE_NONE)
  }

  override fun getChannels(promise: Promise) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      promise.resolve(WritableNativeArray()); return
    }
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    val arr = WritableNativeArray()
    nm?.notificationChannels?.forEach { arr.pushString(it.id) }
    promise.resolve(arr)
  }


  override fun deleteNotificationChannel(channelId: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = reactApplicationContext.getSystemService(NotificationManager::class.java)
    nm?.deleteNotificationChannel(channelId)
  }

  // ── iOS-only stub ──────────────────────────────────────────────────────────

  override fun abandonPermissions() {
    // iOS only — no-op on Android
  }

  // ── Event emission (called by NotificationsNextEmitter) ───────────────────
  //
  // emitOnXxx() sono generati da Codegen su NativeNotificationsNextSpec.
  // Firme derivate dalla spec aggiornata — verificare dopo `yarn prepare`.

  fun onTokenReceived(deviceToken: String) {
    emitOnRemoteNotificationsRegistered(WritableNativeMap().apply {
      putString("deviceToken", deviceToken)
    })
  }

  fun onTokenRegistrationFailed(code: Int, domain: String, localizedDescription: String) {
    emitOnRemoteNotificationsRegistrationFailed(WritableNativeMap().apply {
      putInt("code", code)
      putString("domain", domain)
      putString("localizedDescription", localizedDescription)
    })
  }

  fun onForegroundNotification(
    identifier: String, title: String?, body: String?, payload: Map<String, String>
  ) {
    emitOnNotificationReceivedForeground(
      wrapNotificationEvent(buildNotificationMap(identifier, title, body, payload))
    )
  }

  fun onNotificationOpened(
    identifier: String, title: String?, body: String?, payload: Map<String, String>
  ) {
    emitOnNotificationOpened(
      wrapNotificationEvent(buildNotificationMap(identifier, title, body, payload))
    )
  }

  fun onBackgroundNotification(
    identifier: String, title: String?, body: String?, payload: Map<String, String>
  ) {
    emitOnNotificationReceivedBackground(
      wrapNotificationEvent(buildNotificationMap(identifier, title, body, payload))
    )
  }

  // ── Helpers ────────────────────────────────────────────────────────────────

  private fun processIntent(intent: Intent?) {
    val json = intent?.getStringExtra(PAYLOAD_KEY) ?: return
    try {
      val obj = JSONObject(json)
      val map = Arguments.createMap().apply {
        putString("identifier", obj.optString("identifier"))
        obj.optString("title").takeIf { it.isNotEmpty() }?.let { putString("title", it) }
        obj.optString("body").takeIf { it.isNotEmpty() }?.let { putString("body", it) }
        obj.optString("sound").takeIf { it.isNotEmpty() }?.let { putString("sound", it) }
        val payloadMap = Arguments.createMap()
        obj.optJSONObject("payload")?.keys()?.forEach { k ->
          payloadMap.putString(k, obj.optJSONObject("payload")!!.optString(k))
        }
        putMap("payload", payloadMap)
      }
      InitialNotificationHolder.set(map)
      // Prevent double-processing if the bridge restarts (dev mode, JS error recovery):
      // the Activity intent persists across bridge restarts, so without this removal
      // initialize() would re-populate the holder with a stale payload on each restart.
      intent.removeExtra(PAYLOAD_KEY)
    } catch (_: Exception) {}
  }

  private fun emitNotificationOpenedFromJson(json: String) {
    try {
      val obj = JSONObject(json)
      val customPayload = obj.optJSONObject("payload")?.let { p ->
        buildMap {
          p.keys().forEach { k -> put(k, p.optString(k)) }
          obj.optString("sound").takeIf { it.isNotEmpty() }?.let { put("sound", it) }
        }
      } ?: emptyMap()
      emitOnNotificationOpened(
        wrapNotificationEvent(
          buildNotificationMap(
            identifier = obj.optString("identifier"),
            title = obj.optString("title").takeIf { it.isNotEmpty() },
            body = obj.optString("body").takeIf { it.isNotEmpty() },
            data = customPayload
          )
        )
      )
    } catch (_: Exception) {}
  }

  private fun wrapNotificationEvent(notificationPayload: ReadableMap): ReadableMap =
    Arguments.createMap().apply { putMap("notification", notificationPayload) }

  private fun buildNotificationMap(
    identifier: String, title: String?, body: String?, data: Map<String, String>
  ): ReadableMap {
    val payloadMap = Arguments.createMap()
    data.forEach { (k, v) -> payloadMap.putString(k, v) }
    return Arguments.createMap().apply {
      putString("identifier", identifier)
      title?.let { putString("title", it) }
      body?.let { putString("body", it) }
      data["sound"]?.let { putString("sound", it) }
      putMap("payload", payloadMap)
    }
  }

  companion object {
    const val LOG_TAG = NativeNotificationsNextSpec.NAME

    const val NAME = NativeNotificationsNextSpec.NAME

    /** Intent extra key che trasporta il payload JSON della notifica. */
    const val PAYLOAD_KEY = "com.mzzlab.rn.notificationsnext"

  }
}
