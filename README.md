# react-native-notifications-next

Drop-in replacement for [`react-native-notifications`](https://github.com/wix/react-native-notifications) with full support for the **React Native New Architecture** (TurboModules / Codegen).

> **Requires React Native New Architecture.** Not compatible with the legacy bridge.

---

## Requirements

- React Native **New Architecture** (TurboModules / Codegen) — not compatible with the legacy bridge
- React Native >= 0.74
- Android minSdk 24, compileSdk 36
- iOS 13+
- [Firebase Cloud Messaging](https://firebase.google.com/docs/cloud-messaging) for Android push

---

## Installation

```sh
yarn add react-native-notifications-next
```

### iOS

```sh
bundle exec pod install
```

Enable **Push Notifications** in Xcode → Signing & Capabilities for your app target.

### Android

1. Add `google-services.json` to `android/app/`
2. Apply the Google Services plugin in your build files:

**`android/build.gradle`** (root)
```gradle
buildscript {
  dependencies {
    classpath 'com.google.gms:google-services:4.4.2'
  }
}
```

**`android/app/build.gradle`**
```gradle
apply plugin: 'com.google.gms.google-services'
```

3. Declare the POST_NOTIFICATIONS permission for Android 13+ in `AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

4. Add Firebase's default notification metadata inside the app's `<application>` element in `AndroidManifest.xml`:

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

Create the channel with ID `rn-push-notification-channel-id-default-4-300` in the app, and provide a small monochrome icon as `@drawable/ic_notification`. Plugin-generated local notifications look up this drawable by name and fall back to the app icon if it is missing. They use the app's `color/colorAccent` resource as notification color when available. The example app's manifest and resources show one working configuration.

> The FCM service (`NotificationsNextFcmService`) is automatically merged from the library's manifest — no need to re-declare it.

> **FCM notification messages:** in background, Firebase displays these notifications and the module handles taps from the Firebase intent, including cold-start retrieval. Firebase owns notification presentation in this path. For notification-only messages, title and body are not available in the tap intent; include them in the `data` payload as well if the JS `NotificationPayload` needs those fields. See [Firebase message types](#firebase-message-types-android) for details.

---

## Native setup

### Android

No changes to `MainApplication.kt` or `MainActivity.kt` are required. The module registers its own `ActivityEventListener` to handle taps on plugin-created notifications and Firebase-displayed notification messages. Firebase remains responsible for displaying its own notifications.

---

### iOS

Add the following hooks to `AppDelegate.swift`:

```swift
import NotificationsNext

@UIApplicationMain
class AppDelegate: UIResponder, UIApplicationDelegate {

  func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    // Register as UNUserNotificationCenterDelegate before the React Native bridge starts.
    // This ensures cold-start notification taps are captured for getInitialNotification().
    NotificationsNext.startMonitorNotifications()
    // ...
    return true
  }

  func application(
    _ application: UIApplication,
    didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
  ) {
    NotificationsNext.application(application,
      didRegisterForRemoteNotificationsWithDeviceToken: deviceToken)
  }

  func application(
    _ application: UIApplication,
    didFailToRegisterForRemoteNotificationsWithError error: Error
  ) {
    NotificationsNext.application(application,
      didFailToRegisterForRemoteNotificationsWithError: error)
  }

  func application(
    _ application: UIApplication,
    didReceiveRemoteNotification userInfo: [AnyHashable: Any],
    fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
  ) {
    NotificationsNext.didReceiveRemoteNotification(userInfo,
      withCompletionHandler: completionHandler)
  }
}
```

---

## Usage

```ts
import { Notifications } from 'react-native-notifications-next';
import type {
  NotificationPayload,
  Registered,
  RegistrationError,
  EventSubscription,
} from 'react-native-notifications-next';
```

### Register for push notifications

```ts
Notifications.registerRemoteNotifications();
```

On iOS this triggers the system permission dialog on first call. On Android it requests the FCM token.

### Listen to events

All `register*` methods return an `EventSubscription` with a `remove()` method.

```ts
const subs: EventSubscription[] = [];

subs.push(
  Notifications.events().registerRemoteNotificationsRegistered(
    (event: Registered) => {
      console.log('Token:', event.deviceToken);
    }
  )
);

subs.push(
  Notifications.events().registerRemoteNotificationsRegistrationFailed(
    (error: RegistrationError) => {
      console.error('Registration failed:', error.localizedDescription);
    }
  )
);

subs.push(
  Notifications.events().registerNotificationReceivedForeground(
    (notification: NotificationPayload) => {
      console.log('Foreground notification:', notification);
    }
  )
);

subs.push(
  Notifications.events().registerNotificationOpened(
    (notification: NotificationPayload) => {
      console.log('Notification opened:', notification);
    }
  )
);

subs.push(
  Notifications.events().registerNotificationReceivedBackground(
    (notification: NotificationPayload) => {
      // no-op — handler registered for API compatibility
    }
  )
);

// Teardown
subs.forEach(s => s.remove());
```

### Cold-start notification

```ts
const notification = await Notifications.getInitialNotification();
if (notification) {
  // App was opened by tapping a notification from a killed state
  console.log('Initial notification:', notification);
}
```

The initial notification is consumed on the first read. Android removes the identifying extra from the Activity intent after a successful read, so subsequent calls return `null`.

### Check registration state

```ts
const isEnabled = await Notifications.isRegisteredForRemoteNotifications();
```

On Android this checks `NotificationManagerCompat.areNotificationsEnabled()`.  
On iOS it checks `UNNotificationSettings` (true if alert, sound or badge is enabled).

---

## Android notification channels (API 26+)

All channel methods are no-ops below Android 8 (API 26).

```ts
import type { NotificationChannelSpec } from 'react-native-notifications-next';

// Create or update a channel
const channel: NotificationChannelSpec = {
  channelId: 'my_channel',
  name: 'My Channel',
  importance: 5, // IMPORTANCE_HIGH — required for heads-up notifications
  description: 'Important alerts',
};
Notifications.setNotificationChannel(channel);

// Query
const exists  = await Notifications.channelExists('my_channel');
const blocked = await Notifications.channelBlocked('my_channel');
const ids     = await Notifications.getChannels(); // string[]

// Delete
Notifications.deleteNotificationChannel('my_channel');
```

### Importance levels

| Value | Constant | Behaviour |
|-------|----------|-----------|
| 5 | `IMPORTANCE_HIGH` | Heads-up banner + sound |
| 4 | `IMPORTANCE_DEFAULT` | Sound, no heads-up |
| 3 | `IMPORTANCE_LOW` | No sound |
| 2 | `IMPORTANCE_MIN` | Silent, collapsed |
| 1 | `IMPORTANCE_NONE` | Channel blocked by user |

---

## iOS only

```ts
// Invalidate the APNs token (does NOT revoke the user's permission in Settings.app)
Notifications.ios.abandonPermissions();
```

---

## NotificationPayload shape

```ts
type NotificationPayload = {
  identifier: string;
  title?: string;
  body?: string;
  sound?: string;  // iOS only — not populated on Android
  badge?: number;  // iOS only — not populated on Android
  payload: Object; // Custom data from FCM data field / APNs userInfo
};
```

> **Android note:** `sound` is populated when present in the FCM `notification` object or in `data.sound`.
> `badge` is not a native Android FCM field and will always be `undefined` on Android.

---

## Firebase message types (Android)

The module handles **data-only messages** (`notification` field absent in the FCM payload); this is recommended when the app needs full control over notification display. Notification taps for **notification** and **data+notification** messages are also handled: Firebase displays them in background, and the plugin maps the app `data` extras on tap. Firebase's notification title/body are not available to the plugin from the tap intent unless they are duplicated in `data`.

| Message type | App state | Behaviour |
|---|---|---|
| Data only | Foreground | `onNotificationReceivedForeground` fires |
| Data only | Background / Killed | System notification shown; tap fires `onNotificationOpened` / `getInitialNotification()` |
| Notification / Data+Notification | Foreground | `onNotificationReceivedForeground` fires |
| Notification / Data+Notification | Background / Killed | Firebase SDK handles display; tap emits `onNotificationOpened` or is returned by `getInitialNotification()` on cold start |

---

## License

MIT
