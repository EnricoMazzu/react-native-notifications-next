package com.notificationsnext

import com.facebook.react.bridge.ReactApplicationContext

class NotificationsNextModule(reactContext: ReactApplicationContext) :
  NativeNotificationsNextSpec(reactContext) {

  override fun multiply(a: Double, b: Double): Double {
    return a * b
  }

  companion object {
    const val NAME = NativeNotificationsNextSpec.NAME
  }
}
