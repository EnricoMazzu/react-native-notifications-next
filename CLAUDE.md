# CLAUDE.md — react-native-notifications-next

> Author: EnricoMazzu

This file provides persistent context for AI sessions on this project.

---

## Module purpose

Native replacement for `react-native-notifications` (Wix) with full support for the **New Architecture** of React Native (TurboModules / Codegen).

The module covers exclusively the APIs actually used by the consumer app (`FE`) — no extra surface.

---

## Reference consumer app

The module is designed to be used in `AppTarget`.

| Document | Location in AppTarget |
|---|---|
| APIs used + OS behaviour | `docs/app/notifications/react-native-notifications-api-usage.md` |
| TurboModule spec (reference copy) | `docs/app/notifications/NativeRNNotifications.ts` |
| General push architecture | `docs/app/notifications/Push_Notifications.md` |
| push-notifications-manager refactoring | `docs/app/refactoring/push-notifications-manager.md` |

> `push-notifications-manager.ts` in AppTarget is the **integration point** — it consumes the APIs of this module. No changes are required if the JS facade remains compatible.

---

## Stack

- React Native **0.86.2** (New Architecture, TurboModules)
- Kotlin 2.0.21 / Android minSdk **24**, compileSdk 36
- iOS: Objective-C++ (`.mm`) — podspec `NotificationsNext`
- Codegen: `NotificationsNextSpec`, source in `src/`
- Build tool: `react-native-builder-bob`
- Package manager: Yarn 4 (Berry)

---

## Key files

### JS / TypeScript

| File | Responsibility |
|---|---|
| `src/NativeNotificationsNext.ts` | **Codegen spec** — official module contract; do not modify without updating native sides |
| `src/Notifications.ts` | **Public JS facade** — drop-in replacement for `react-native-notifications`; exposes `Notifications.events()`, `Notifications.ios.*`, public types |
| `src/index.tsx` | Entry point — re-exports `Notifications`, public types and the raw native module |

### iOS

| File | Responsibility |
|---|---|
| `ios/NotificationsNext.mm` | ObjC++ implementation — inherits from `NativeNotificationsNextSpecBase`, implements `UNUserNotificationCenterDelegate` |
| `ios/NotificationsNext.h` | Public header — TurboModule interface + static hooks for `AppDelegate` |
| `ios/NotificationsNextTokenHolder.h/.m` | Singleton — buffers APNs token / error received before module init, drained in `initialize` |

### Android

| File | Responsibility |
|---|---|
| `android/src/main/java/com/mzzlab/rn/notificationsnext/NotificationsNextModule.kt` | Main TurboModule — extends `NativeNotificationsNextSpec`, handles `onNewIntent` and `processIntent` |
| `android/.../NotificationsNextEmitter.kt` | Event dispatcher to the TurboModule |
| `android/.../NotificationsNextFcmService.kt` | `FirebaseMessagingService` — receives FCM tokens and messages |
| `android/.../NotificationsNextPackage.kt` | `BaseReactPackage` — registers the module in the consumer app |
| `android/.../NotificationIntentUtils.kt` | Classifies incoming intents (`FCM_NOTIFICATION` vs `DATA`) via `google.message_id` |
| `android/.../InitialNotificationHolder.kt` | Singleton — holds the cold-start notification for `getInitialNotification()` |
| `android/.../internal/DefaultNotificationService.kt` | Foreground/background logic — uses `ProcessLifecycleOwner`; posts local notification in background; reads `ic_notification` and `colorAccent` |
| `android/.../internal/NotificationMapper.kt` | Converts `RemoteMessage` ↔ `NotificationData` ↔ `Bundle` |

### Config

| File | Responsibility |
|---|---|
| `android/build.gradle` | Android config — namespace `com.mzzlab.rn.notificationsnext`, Kotlin 2.0.21, minSdk 24, compileSdk 36 |
| `NotificationsNext.podspec` | iOS CocoaPods config |
| `package.json` → `codegenConfig` | Configures Codegen: spec name `NotificationsNextSpec`, source `src/` |

### Internal documentation

| File | Content |
|---|---|
| `docs/android-notification-scenarios.md` | Detailed foreground / background / killed flow on Android; invariants; FCM notification tap |
| `docs/ios-notification-scenarios.md` | Foreground / background / killed flow on iOS; early delegate race; drain `NotificationsNextTokenHolder` |

---

## Implemented APIs

Derived from the analysis of `AppTarget` — see the reference document for detailed OS behaviour of each one.

### Common (Android + iOS)

| Method | Notes |
|---|---|
| `registerRemoteNotifications()` | Android: FCM token request. iOS: UNUserNotificationCenter + registerForRemoteNotifications |
| `getInitialNotification()` | Cold start — notification that opened the app from killed state |
| `isRegisteredForRemoteNotifications()` | Android: NotificationManagerCompat. iOS: UNNotificationSettings |

### Events (EventEmitter — New Architecture)

| Event | When |
|---|---|
| `onRemoteNotificationsRegistered` | FCM/APNs token available |
| `onRemoteNotificationsRegistrationFailed` | Registration failed |
| `onNotificationReceivedForeground` | Notification received while app is in foreground |
| `onNotificationOpened` | User taps a notification (background/killed) |
| `onNotificationReceivedBackground` | Notification received while app is in background |

### Android only (API 26+)

| Method | OS API |
|---|---|
| `setNotificationChannel(channel)` | `NotificationManager.createNotificationChannel` |
| `channelExists(channelId)` | `NotificationManager.getNotificationChannel != null` |
| `channelBlocked(channelId)` | `channel.getImportance() == IMPORTANCE_NONE` |
| `getChannels()` | `NotificationManager.getNotificationChannels` |
| `deleteChannel(channelId)` | `NotificationManager.deleteNotificationChannel` |

### iOS only

| Method | OS API |
|---|---|
| `abandonPermissions()` | `UIApplication.unregisterForRemoteNotifications` |

---

## Codegen — how it works

1. Codegen reads `src/NativeNotificationsNext.ts` (files matching `Native*.ts` in `jsSrcsDir`).
2. It generates the Android base class `NativeNotificationsNextSpec` in package `com.mzzlab.rn.notificationsnext` (under `android/build/`) and the iOS protocol `NativeNotificationsNextSpec` (under `build/generated/ios/`).
3. `NotificationsNextModule.kt` must extend the generated base class.
4. `NotificationsNext.mm` must implement the generated protocol.
5. Any change to the spec requires regeneration (`yarn prepare` or native build).

---

## Native setup required by the consumer app

To use the module in the consumer app, see the "Native app setup" section in `react-native-notifications-api-usage.md`. The required hooks are:

- **iOS `AppDelegate.swift`**: `NotificationsNext.startMonitorNotifications()` (before `startReactNative`), `didRegisterForRemoteNotificationsWithDeviceToken`, `didFailToRegisterForRemoteNotificationsWithError`
- **Android `MainApplication.kt`**: `INotificationsFcmApplication` + `getFcmToken()`, `NotificationsNextPackage`, `ReactApplication`
- **`AndroidManifest.xml`**: `FirebaseMessagingService` declaration

For notification messages displayed directly by Firebase, the consumer app must also declare the default metadata inside `<application>`:

```xml
<meta-data
	android:name="com.google.firebase.messaging.default_notification_channel_id"
	android:value="rn-push-notification-channel-id-default-4-300" />
<meta-data
	android:name="com.google.firebase.messaging.default_notification_icon"
	android:resource="@drawable/ic_notification" />
<meta-data
	android:name="com.google.firebase.messaging.default_notification_color"
	android:resource="@android:color/white" />
```

The consumer app must create the channel with ID `rn-push-notification-channel-id-default-4-300` and provide a monochrome small icon resource `@drawable/ic_notification`. Local notifications from the plugin look for this drawable by name and fall back to the application icon; for color they look for the `color/colorAccent` resource if available. The sample app contains a working example.

FCM notification taps are recognised via `google.message_id`: `onNewIntent()` emits `onNotificationOpened`, while `processIntent()` prepares the data for `getInitialNotification()` on cold start. In this path Firebase handles notification display. The opening extras contain the application `data` fields as strings; title/body from the `notification` section are not forwarded, so they must be duplicated in `data` if needed in the JS payload.

---

## JS Facade

Implemented in `src/Notifications.ts`, exposes the `Notifications` singleton as a drop-in replacement for `react-native-notifications`:

- **`Notifications.events()`** → `EventsAPI` with `registerRemoteNotificationsRegistered`, `registerRemoteNotificationsRegistrationFailed`, `registerNotificationReceivedForeground`, `registerNotificationReceivedBackground`, `registerNotificationOpened` — all wrap the Codegen EventEmitter and return `{ remove() }`.
- **`Notifications.ios.abandonPermissions()`**
- All spec methods exposed directly (`registerRemoteNotifications`, `getInitialNotification`, `isRegisteredForRemoteNotifications`, Android channel methods).

Re-exported public types: `Registered`, `RegistrationError`, `EventSubscription`, `NotificationPayload`, `NotificationChannelSpec`.

`push-notifications-manager.ts` in AppTarget requires no changes thanks to facade compatibility.
