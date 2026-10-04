package com.mzzlab.rn.notificationsnext.model

import android.os.Bundle

data class NotificationData(
  val identifier: String,
  val title: String? = null,
  val body: String? = null,
  val sound: String? = null,
  val payload: Map<String, String> = emptyMap(),
  val channelId: String? = null
)
