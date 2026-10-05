package com.mzzlab.rn.notificationsnext

import android.content.Intent
import com.facebook.common.logging.FLog
import com.mzzlab.rn.notificationsnext.internal.NotificationMapper
import com.mzzlab.rn.notificationsnext.model.IntentType
import com.mzzlab.rn.notificationsnext.model.NotificationData

internal object NotificationIntentUtils {

  const val LOG_TAG = "NotificationIntentUtils"
  const val EXTRA_NOTIFICATION_DATA = "com.mzzlab.rn.notificationsnext"
  private const val EXTRA_FCM_MESSAGE_ID = "google.message_id"

  fun getIntentType(intent: Intent?): IntentType {
    if (intent == null) return IntentType.UNKNOWN

    if (intent.getBundleExtra(EXTRA_NOTIFICATION_DATA) != null) {
      return IntentType.DATA
    }

    if (intent.hasExtra(EXTRA_FCM_MESSAGE_ID)) {
      return IntentType.FCM_NOTIFICATION
    }

    return IntentType.UNKNOWN
  }

  fun isDataNotificationIntent(intent: Intent?): Boolean {
    return getIntentType(intent) == IntentType.DATA
  }

  fun getNotificationData(intent: Intent): NotificationData? {
    // TODO: Map FCM notification-intent extras into NotificationData, including app data fields.
    val notificationBundle = intent.getBundleExtra(EXTRA_NOTIFICATION_DATA) ?: return null
    return NotificationMapper.fromBundle(notificationBundle)
  }

  fun readNotificationFromIntent(intent: Intent): NotificationData? {
    val type = getIntentType(intent);
    return when(type) {
      IntentType.UNKNOWN -> null
      IntentType.DATA -> getNotificationData(intent)
      IntentType.FCM_NOTIFICATION -> getFcmNotificationData(intent)
    }

  }

  fun removeNotificationMarker(intent: Intent) {
    when (getIntentType(intent)) {
      IntentType.DATA -> intent.removeExtra(EXTRA_NOTIFICATION_DATA)
      IntentType.FCM_NOTIFICATION -> intent.removeExtra(EXTRA_FCM_MESSAGE_ID)
      IntentType.UNKNOWN -> Unit
    }
  }

  private fun getFcmNotificationData(intent: Intent): NotificationData? {
    val bundle = intent.extras ?: return null
    val keyset = bundle.keySet().orEmpty()
    val payload =  mutableMapOf<String, String>()
    keyset.forEach { key ->
      FLog.d(LOG_TAG, "getFcmNotificationData analyze key: $key")
      val value = bundle.get(key) as? String
      if(!value.isNullOrEmpty()){
        payload[key] = value
      }
    }
    return NotificationData(
      identifier = bundle.get(EXTRA_FCM_MESSAGE_ID).toString(),
      title = payload["title"],
      body = payload["body"],
      sound = null,
      payload = payload,
      channelId = payload["android.channelId"]
    )
  }
}
