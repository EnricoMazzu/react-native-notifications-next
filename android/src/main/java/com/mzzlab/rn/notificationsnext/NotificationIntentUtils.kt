package com.mzzlab.rn.notificationsnext

import android.content.Intent
import com.mzzlab.rn.notificationsnext.internal.NotificationMapper
import com.mzzlab.rn.notificationsnext.model.IntentType
import com.mzzlab.rn.notificationsnext.model.NotificationData

internal object NotificationIntentUtils {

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
}
