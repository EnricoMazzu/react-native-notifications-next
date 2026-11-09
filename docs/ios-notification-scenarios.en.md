# iOS — Notification scenarios analysis

Analysis of the flow for each state of the app when an APNs notification is received.

---

## Involved architecture

| Component | Role |
|---|---|
| `UNUserNotificationCenter` | The only APNs channel for foreground/tap |
| `NotificationsNextEarlyDelegate` | Early delegate: captures the cold-start tap in `_initialNotification` |
| `NotificationsNext` (module) | Becomes the delegate in `initialize`; handles all regular events |
| `NotificationsNextTokenHolder` | Singleton: buffers the token and registration error when the module is not ready |
| `sharedInstance` | `__weak` ref to the active module; `nil` if not initialized or invalidated |
| `_initialNotification` | `NSDictionary` for the cold-start tap; read and cleared by `getInitialNotification` |

---

## Scenario 1 — App in foreground

```
APNs push arrives
  └─> UNUserNotificationCenter
        └─> willPresentNotification (self = module, it is the delegate)
              → payloadFromUserInfo(userInfo, identifier)
              → emitOnNotificationReceivedForeground:@{ @"notification": payload }
                    └─> JS onNotificationReceivedForeground ✅
              → completionHandler(UNNotificationPresentationOptionNone)
                    [no system banner — UI is managed by JS]
```

**Early delegate window** (push arrives between `startMonitorNotifications` and `initialize`):

```
willPresentNotification (on _earlyDelegate)
  → completionHandler(UNNotificationPresentationOptionNone)
     [banner suppressed, nothing to JS — accepted loss]
```

**Token while the module is not ready** (APNs registration responds before `initialize`):

```
AppDelegate.didRegisterForRemoteNotificationsWithDeviceToken
  sharedInstance == nil
  → NotificationsNextTokenHolder.shared.pendingToken = token

initialize() → drains the holder
  → emitOnRemoteNotificationsRegistered:@{ @"deviceToken": token } ✅
```

---

## Scenario 2 — App in background

### Receiving APNs

```
APNs push → iOS shows the notification in the notification center (OS handles display)
  willPresentNotification NOT called (app not in foreground)
  no background receive callback
  → onNotificationReceivedBackground never emitted on iOS
      (requires content-available:1 with didReceiveRemoteNotification:fetchCompletionHandler:
       not used by AppTarget)
```

### Tapping the notification

```
User taps:
  └─> didReceiveNotificationResponse (on the module, sharedInstance != nil)
        → payloadFromUserInfo(userInfo, identifier)
        → sharedInstance != nil
              → emitOnNotificationOpened:@{ @"notification": payload }
                    └─> JS onNotificationOpened ✅
        → completionHandler()
```

### Token / error during bridge restart

```
Bridge restart (dev reload / JS error):
  → invalidate() → sharedInstance = nil
  → iOS delivers the token (from cache or fresh)
        sharedInstance == nil → NotificationsNextTokenHolder.shared.pendingToken = token
  → bridge restarts → initialize() drains the holder
        → emitOnRemoteNotificationsRegistered ✅
```

---

## Scenario 3 — App killed (cold start)

### Tapping the notification

```
Timeline:

1. App launches (process started from killed)
2. AppDelegate.didFinishLaunchingWithOptions
      └─> NotificationsNext.startMonitorNotifications
            → _earlyDelegate = [NotificationsNextEarlyDelegate new]
            → UNUserNotificationCenter.delegate = _earlyDelegate

3. Bridge initialization (asynchronous, hundreds of ms)

4. iOS calls didReceiveNotificationResponse on the current delegate (_earlyDelegate)
      → _initialNotification = response.notification.request.content.userInfo ✅

5. Bridge ready → TurboModule.initialize()
      → sharedInstance = self
      → _earlyDelegate = nil
      → UNUserNotificationCenter.delegate = self
      → drains NotificationsNextTokenHolder (empty in this scenario)

6. AppTarget calls getInitialNotification()
      → _initialNotification → payloadFromUserInfo → resolve(payload) ✅
      → _initialNotification = nil  [consumed once]
```

### Theoretical race — bridge initializes before the tap callback

```
5. initialize() completes BEFORE step 4 (unlikely on real devices)
      → sharedInstance != nil, module is the delegate
4. iOS calls didReceiveNotificationResponse on the module
      → sharedInstance != nil → emitOnNotificationOpened fires
      → JS listener not yet registered → event lost ⚠️
      → _initialNotification NOT set → getInitialNotification() null ⚠️
```

In practice the bridge takes hundreds of ms to initialize; iOS delivers the tap callback much earlier. This scenario is theoretical and does not occur on real devices.

---

## Summary

| Scenario | Result | Note |
|---|---|---|
| Foreground | ✅ | `willPresentNotification` → `onNotificationReceivedForeground` → JS |
| Foreground (early delegate) | ⚠️ accepted loss | Banner suppressed, nothing to JS |
| Background → tap | ✅ | `didReceiveNotificationResponse` → `onNotificationOpened` → JS |
| Background → silent reception | — | Not applicable without `content-available:1` |
| Killed → tap | ✅ | `_earlyDelegate` captures in `_initialNotification`; `getInitialNotification` consumes it |
| Killed → tap (fast-bridge race) | ⚠️ theoretical | Practically impossible on real devices |
| Token / error with module ready | ✅ | Emit directly via `sharedInstance` |
| Token / error with module not ready | ✅ | `NotificationsNextTokenHolder` buffers; `initialize` drains |

## Invariants

- `_initialNotification` is written exclusively by the `_earlyDelegate` (cold-start) or by `didReceiveNotificationResponse` when `sharedInstance == nil` (bridge not ready). It is never written by AppDelegate hooks.
- `NotificationsNextTokenHolder` is written exclusively by AppDelegate hooks (`didRegisterForRemoteNotificationsWithDeviceToken`, `didFailToRegisterForRemoteNotificationsWithError`) when `sharedInstance == nil`. Never written elsewhere.
- Both holders are drained in `initialize()` as soon as the module is ready: token/error and cold-start notification are always delivered to JS.
- `getInitialNotification` consumes `_initialNotification` only once; subsequent calls return `nil`.

---

## `payloadFromUserInfo` mapping

`payloadFromUserInfo` is used in all scenarios (foreground, background tap, cold start) to build the `NotificationPayload` delivered to JS.

| `NotificationPayload` field | Source in APNs `userInfo` |
|---|---|
| `identifier` | `request.identifier` |
| `title` | `aps.alert.title` (or the string from `aps.alert`) |
| `body` | `aps.alert.body` |
| `sound` | `aps.sound` |
| `badge` | `aps.badge` |
| `payload` | all `userInfo` fields except `aps` |

Custom payload fields from APNs (top-level keys outside `aps`) end up directly in `payload`. It is not necessary to duplicate title/body in a separate field, unlike Android FCM in background/killed states.
