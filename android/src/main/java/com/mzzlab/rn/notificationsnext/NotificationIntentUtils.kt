package com.mzzlab.rn.notificationsnext

import android.content.Intent
import android.os.Bundle

internal object NotificationIntentUtils {

  const val EXTRA_NOTIFICATION_DATA = "com.mzzlab.rn.notificationsnext"

  fun isNotificationIntent(intent: Intent?): Boolean {
    return intent?.getBundleExtra(EXTRA_NOTIFICATION_DATA) != null
  }

  fun getNotificationData(intent: Intent): NotificationData? {
    val notificationBundle = intent.getBundleExtra(EXTRA_NOTIFICATION_DATA) ?: return null
    return NotificationData.fromBundle(notificationBundle)
  }
}