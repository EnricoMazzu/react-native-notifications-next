package com.mzzlab.rn.notificationsnext

import android.os.Bundle

data class NotificationData(
  val identifier: String,
  val title: String? = null,
  val body: String? = null,
  val sound: String? = null,
  val payload: Map<String, String> = emptyMap(),
  val channelId: String? = null
) {
  fun toBundle(): Bundle = Bundle().apply {
    putString("identifier", identifier)
    putString("title", title)
    putString("body", body)
    putString("sound", sound)
    putString("channelId", channelId)
    putBundle("payload", Bundle().apply {
      payload.forEach { (key, value) -> putString(key, value) }
    })
  }

  companion object {
    fun fromBundle(bundle: Bundle): NotificationData {
      val payloadBundle = bundle.getBundle("payload")
      val payload = payloadBundle?.keySet()?.associateWith { key ->
        payloadBundle.getString(key).orEmpty()
      } ?: emptyMap()

      return NotificationData(
        identifier = bundle.getString("identifier").orEmpty(),
        title = bundle.getString("title"),
        body = bundle.getString("body"),
        sound = bundle.getString("sound")
          ?: payload["sound"],
        payload = payload,
        channelId = bundle.getString("channelId") ?: payload["android.channelId"]
      )
    }
  }
}