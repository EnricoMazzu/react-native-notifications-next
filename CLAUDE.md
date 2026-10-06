# CLAUDE.md — react-native-notifications-next

Questo file fornisce contesto persistente per le sessioni AI sul progetto.

---

## Scopo del modulo

Sostituzione nativa di `react-native-notifications` (Wix) con pieno supporto alla **New Architecture** di React Native (TurboModules / Codegen).

Il modulo copre esclusivamente le API effettivamente utilizzate dall'app consumer (`FE`) — nessuna superficie extra.

---

## App consumer di riferimento

Il modulo è progettato per essere usato in `AppTarget`.

| Documento | Posizione in AppTarget |
|---|---|
| API utilizzate + comportamento OS | `docs/app/notifications/react-native-notifications-api-usage.md` |
| Spec TurboModule (copia di riferimento) | `docs/app/notifications/NativeRNNotifications.ts` |
| Architettura push generale | `docs/app/notifications/Push_Notifications.md` |
| Refactoring push-notifications-manager | `docs/app/refactoring/push-notifications-manager.md` |

> Il file `push-notifications-manager.ts` in AppTarget è il **punto di integrazione** — è lui che usa le API di questo modulo. Non richiede modifiche se si mantiene la facade JS compatibile.

---

## Stack

- React Native **0.86.2** (New Architecture, TurboModules)
- Kotlin 2.0.21 / Android minSdk **24**, compileSdk 36
- iOS: Objective-C++ (`.mm`) — podspec `NotificationsNext`
- Codegen: `NotificationsNextSpec`, sorgente in `src/`
- Build tool: `react-native-builder-bob`
- Package manager: Yarn 4 (Berry)

---

## File chiave

### JS / TypeScript

| File | Responsabilità |
|---|---|
| `src/NativeNotificationsNext.ts` | **Spec Codegen** — contratto ufficiale del modulo; non modificare senza aggiornare i nativi |
| `src/Notifications.ts` | **Facade JS pubblica** — drop-in rispetto a `react-native-notifications`; espone `Notifications.events()`, `Notifications.ios.*`, tipi pubblici |
| `src/index.tsx` | Entry point — re-esporta `Notifications`, tipi pubblici e il modulo nativo raw |

### iOS

| File | Responsabilità |
|---|---|
| `ios/NotificationsNext.mm` | Implementazione ObjC++ — eredita da `NativeNotificationsNextSpecBase`, implementa `UNUserNotificationCenterDelegate` |
| `ios/NotificationsNext.h` | Header pubblico — interfaccia TurboModule + hook statici per `AppDelegate` |
| `ios/NotificationsNextTokenHolder.h/.m` | Singleton — bufferizza token APNs / errore ricevuti prima dell'init del modulo, drenati in `initialize` |

### Android

| File | Responsabilità |
|---|---|
| `android/src/main/java/com/mzzlab/rn/notificationsnext/NotificationsNextModule.kt` | TurboModule principale — estende `NativeNotificationsNextSpec`, gestisce `onNewIntent` e `processIntent` |
| `android/.../NotificationsNextEmitter.kt` | Dispatcher eventi verso il TurboModule |
| `android/.../NotificationsNextFcmService.kt` | `FirebaseMessagingService` — riceve token e messaggi FCM |
| `android/.../NotificationsNextPackage.kt` | `BaseReactPackage` — registra il modulo nell'app consumer |
| `android/.../NotificationIntentUtils.kt` | Classifica intent in entrata (`FCM_NOTIFICATION` vs `DATA`) tramite `google.message_id` |
| `android/.../InitialNotificationHolder.kt` | Singleton — conserva la notifica di cold-start per `getInitialNotification()` |
| `android/.../internal/DefaultNotificationService.kt` | Logica foreground/background — usa `ProcessLifecycleOwner`; posta notifica locale in background; legge `ic_notification` e `colorAccent` |
| `android/.../internal/NotificationMapper.kt` | Converte `RemoteMessage` ↔ `NotificationData` ↔ `Bundle` |

### Config

| File | Responsabilità |
|---|---|
| `android/build.gradle` | Config Android — namespace `com.mzzlab.rn.notificationsnext`, Kotlin 2.0.21, minSdk 24, compileSdk 36 |
| `NotificationsNext.podspec` | Config iOS CocoaPods |
| `package.json` → `codegenConfig` | Configura Codegen: nome spec `NotificationsNextSpec`, sorgente `src/` |

### Documentazione interna

| File | Contenuto |
|---|---|
| `docs/android-notification-scenarios.md` | Flow dettagliato foreground / background / killed su Android; invarianti; tap FCM notification |
| `docs/ios-notification-scenarios.md` | Flow foreground / background / killed su iOS; race early delegate; drain `NotificationsNextTokenHolder` |

---

## API implementate

Derivate dall'analisi di `AppTarget` — vedere il documento di riferimento per il comportamento OS dettagliato di ciascuna.

### Comuni (Android + iOS)

| Metodo | Note |
|---|---|
| `registerRemoteNotifications()` | Android: FCM token request. iOS: UNUserNotificationCenter + registerForRemoteNotifications |
| `getInitialNotification()` | Cold start — notifica che ha aperto l'app da killed |
| `isRegisteredForRemoteNotifications()` | Android: NotificationManagerCompat. iOS: UNNotificationSettings |

### Events (EventEmitter — New Architecture)

| Evento | Quando |
|---|---|
| `onRemoteNotificationsRegistered` | Token FCM/APNs disponibile |
| `onRemoteNotificationsRegistrationFailed` | Registrazione fallita |
| `onNotificationReceivedForeground` | Notifica ricevuta con app in foreground |
| `onNotificationOpened` | Utente tocca notifica (background/killed) |
| `onNotificationReceivedBackground` | Notifica ricevuta con app in background |

### Android only (API 26+)

| Metodo | OS API |
|---|---|
| `setNotificationChannel(channel)` | `NotificationManager.createNotificationChannel` |
| `channelExists(channelId)` | `NotificationManager.getNotificationChannel != null` |
| `channelBlocked(channelId)` | `channel.getImportance() == IMPORTANCE_NONE` |
| `getChannels()` | `NotificationManager.getNotificationChannels` |
| `deleteChannel(channelId)` | `NotificationManager.deleteNotificationChannel` |

### iOS only

| Metodo | OS API |
|---|---|
| `abandonPermissions()` | `UIApplication.unregisterForRemoteNotifications` |

---

## Codegen — come funziona

1. Codegen legge `src/NativeNotificationsNext.ts` (file `Native*.ts` in `jsSrcsDir`).
2. Genera la classe base Android `NativeNotificationsNextSpec` nel package `com.mzzlab.rn.notificationsnext` (in `android/build/`) e il protocollo iOS `NativeNotificationsNextSpec` (in `build/generated/ios/`).
3. `NotificationsNextModule.kt` deve estendere la classe base generata.
4. `NotificationsNext.mm` deve implementare il protocollo generato.
5. Qualsiasi modifica alla spec richiede rigenerazione (`yarn prepare` o build nativa).

---

## Setup nativo richiesto dall'app consumer

Per far funzionare il modulo nell'app consumer, vedere la sezione "Setup nativo richiesto dall'app" in `react-native-notifications-api-usage.md`. I hook richiesti sono:

- **iOS `AppDelegate.swift`**: `NotificationsNext.startMonitorNotifications()` (prima di `startReactNative`), `didRegisterForRemoteNotificationsWithDeviceToken`, `didFailToRegisterForRemoteNotificationsWithError`
- **Android `MainApplication.kt`**: `INotificationsFcmApplication` + `getFcmToken()`, `NotificationsNextPackage`, `ReactApplication`
- **`AndroidManifest.xml`**: dichiarazione del `FirebaseMessagingService`

Per i notification message mostrati direttamente da Firebase, l'app consumer deve inoltre dichiarare i metadata di default dentro `<application>`:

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

L'app consumer deve creare il canale con ID `rn-push-notification-channel-id-default-4-300` e fornire una risorsa icona piccola monocromatica `@drawable/ic_notification`. Le notifiche locali del plugin cercano questa drawable per nome e usano l'icona applicazione come fallback; per il colore cercano la risorsa `color/colorAccent`, se disponibile. La sample app contiene un esempio funzionante.

I tap sulle notification FCM sono riconosciuti tramite `google.message_id`: `onNewIntent()` emette `onNotificationOpened`, mentre `processIntent()` prepara il dato per `getInitialNotification()` al cold start. In questo percorso Firebase gestisce la visualizzazione della notifica. Gli extras di apertura contengono i campi applicativi `data` come stringhe; title/body della sezione `notification` non vengono inoltrati, quindi vanno duplicati in `data` se necessari nel payload JS.

---

## Facade JS

Implementata in `src/Notifications.ts`, espone il singleton `Notifications` come drop-in rispetto a `react-native-notifications`:

- **`Notifications.events()`** → `EventsAPI` con `registerRemoteNotificationsRegistered`, `registerRemoteNotificationsRegistrationFailed`, `registerNotificationReceivedForeground`, `registerNotificationReceivedBackground`, `registerNotificationOpened` — tutti wrappano l'EventEmitter Codegen e ritornano `{ remove() }`.
- **`Notifications.ios.abandonPermissions()`**
- Tutti i metodi della spec esposti direttamente (`registerRemoteNotifications`, `getInitialNotification`, `isRegisteredForRemoteNotifications`, metodi canali Android).

Tipi pubblici re-esportati: `Registered`, `RegistrationError`, `EventSubscription`, `NotificationPayload`, `NotificationChannelSpec`.

`push-notifications-manager.ts` in AppTarget non richiede modifiche grazie alla compatibilità della facade.
