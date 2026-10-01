# react-native-notifications-next

Drop-in replacement for [`react-native-notifications`](https://github.com/wix/react-native-notifications) with full support for the **React Native New Architecture** (TurboModules / Codegen).

> **Requires React Native New Architecture.** Not compatible with the legacy bridge.

---

## Installation

```sh
yarn add react-native-notifications-next
```

### iOS

```sh
bundle exec pod install
```

### Android

Add your `google-services.json` to `android/app/` and ensure the Google Services plugin is applied in your build files.

---

## Native setup

### Android

**`MainApplication.kt`** — implement `INotificationsFcmApplication` to provide the FCM token:

```kotlin
class MainApplication : Application(), ReactApplication, INotificationsFcmApplication {
  override fun getFcmToken(context: Context) = MyFcmToken.create(context)
  // ...
}
```

**`AndroidManifest.xml`** — declare the FCM service and the POST_NOTIFICATIONS permission (Android 13+):

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<application>
  <service
    android:name="com.notificationsnext.NotificationsNextFcmService"
    android:exported="false">
    <intent-filter>
      <action android:name="com.google.firebase.MESSAGING_EVENT" />
    </intent-filter>
  </service>
</application>
```

---

### iOS

**`AppDelegate.swift`** — forward the four APNs lifecycle hooks:

```swift
import NotificationsNext

@UIApplicationMain
class AppDelegate: UIResponder, UIApplicationDelegate {

  func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    // Must be called before the React Native bridge starts
    NotificationsNext.startMonitorNotifications()

    // Cold-start: app opened from a killed state by tapping a notification
    if let userInfo = launchOptions?[.remoteNotification] as? [AnyHashable: Any] {
      NotificationsNextModule.setInitialNotification(userInfo)
    }
    // ...
    return true
  }

  func application(
    _ application: UIApplication,
    didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
  ) {
    NotificationsNextModule.application(application,
      didRegisterForRemoteNotificationsWithDeviceToken: deviceToken)
  }

  func application(
    _ application: UIApplication,
    didFailToRegisterForRemoteNotificationsWithError error: Error
  ) {
    NotificationsNextModule.application(application,
      didFailToRegisterForRemoteNotificationsWithError: error)
  }

  func application(
    _ application: UIApplication,
    didReceiveRemoteNotification userInfo: [AnyHashable: Any],
    fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
  ) {
    NotificationsNextModule.didReceiveRemoteNotification(userInfo,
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

The value is consumed on the first read and subsequent calls return `null`.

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

The module works correctly with **data-only messages** (`notification` field absent in the FCM payload). This is the recommended approach for full control over notification display across all app states.

| Message type | App state | Behaviour |
|---|---|---|
| Data only | Foreground | `onNotificationReceivedForeground` fires |
| Data only | Background / Killed | System notification shown; tap fires `onNotificationOpened` / `getInitialNotification()` |
| Notification / Data+Notification | Foreground | `onNotificationReceivedForeground` fires |
| Notification / Data+Notification | Background / Killed | Firebase SDK handles display directly — `onNotificationOpened` and `getInitialNotification()` will not work |

---

## License

MIT
