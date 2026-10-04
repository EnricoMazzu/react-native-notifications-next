package com.mzzlab.rn.notificationsnext.internal

import com.mzzlab.rn.notificationsnext.NotificationsNextModule
import java.lang.ref.WeakReference

/**
 * Manages the lifecycle of the active TurboModule instance.
 * The module registers itself on initialize() and clears on invalidate().
 * Kept separate from the emitter so event dispatch has no lifecycle concerns.
 */
object NotificationsNextModuleHolder {

  @Volatile private var ref: WeakReference<NotificationsNextModule>? = null

  fun set(module: NotificationsNextModule?) {
    ref = if (module != null) WeakReference(module) else null
  }

  fun get(): NotificationsNextModule? = ref?.get()

  fun isActive(): Boolean = get() != null
}
