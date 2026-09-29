package com.notificationsnext

import com.facebook.react.BaseReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.model.ReactModuleInfo
import com.facebook.react.module.model.ReactModuleInfoProvider
import java.util.HashMap

class NotificationsNextPackage : BaseReactPackage() {
  override fun getModule(name: String, reactContext: ReactApplicationContext): NativeModule? {
    return if (name == NotificationsNextModule.NAME) {
      NotificationsNextModule(reactContext)
    } else {
      null
    }
  }

  override fun getReactModuleInfoProvider() = ReactModuleInfoProvider {
    mapOf(
      NotificationsNextModule.NAME to ReactModuleInfo(
        name = NotificationsNextModule.NAME,
        className = NotificationsNextModule.NAME,
        canOverrideExistingModule = false,
        needsEagerInit = true,  // deve inizializzarsi con il bridge, non al primo accesso JS
        isCxxModule = false,
        isTurboModule = true
      )
    )
  }
}
