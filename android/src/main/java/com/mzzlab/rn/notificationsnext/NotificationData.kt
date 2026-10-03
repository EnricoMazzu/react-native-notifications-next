package com.mzzlab.rn.notificationsnext

import org.json.JSONObject

data class NotificationData(
  val identifier: String,
  val title: String? = null,
  val body: String? = null,
  val sound: String? = null,
  val payload: Map<String, String> = emptyMap(),
  val channelId: String? = null
) {
  fun toIntentJson(): String = JSONObject().apply {
    put("identifier", identifier)
    title?.let { put("title", it) }
    body?.let { put("body", it) }
    sound?.let { put("sound", it) }
    put("payload", JSONObject(payload))
  }.toString()

  companion object {
    fun fromIntentJson(json: String): NotificationData {
      val jsonObject = JSONObject(json)
      val payload = jsonObject.optJSONObject("payload")?.let { payloadObject ->
        buildMap {
          payloadObject.keys().forEach { key ->
            put(key, payloadObject.optString(key))
          }
        }
      } ?: emptyMap()

      return NotificationData(
        identifier = jsonObject.optString("identifier"),
        title = jsonObject.optString("title").takeIf { it.isNotEmpty() },
        body = jsonObject.optString("body").takeIf { it.isNotEmpty() },
        sound = jsonObject.optString("sound").takeIf { it.isNotEmpty() }
          ?: payload["sound"],
        payload = payload,
        channelId = payload["android.channelId"]
      )
    }
  }
}