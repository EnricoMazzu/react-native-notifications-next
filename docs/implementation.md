# Implementation Notes — react-native-notifications-next

Decisioni architetturali, note di implementazione e cose da verificare durante lo sviluppo.

---

## Android

### Architettura

```
JS / TurboModule JS bridge
        │
        ▼
NotificationsNextModule.kt   ← TurboModule (estende NativeNotificationsNextSpec generata da Codegen)
        │                       registerRemoteNotifications, canali, isRegistered, emit wrappers
        │ registra/rimuove
        ▼
NotificationsNextEmitter.kt  ← Singleton statico (WeakReference al modulo)
        ▲                       bridge tra FCM service e TurboModule
        │ notifica eventi
        │
NotificationsNextFcmService.kt  ← FirebaseMessagingService
        │                          onNewToken → emitTokenRegistered
        │                          onMessageReceived → foreground o background path
        │
InitialNotificationHolder.kt  ← Singleton — cold start
                                  FcmService.onMessageReceived scrive qui se app in background
                                  getInitialNotification() legge e azzera una volta sola
```

### Flusso token FCM

1. JS chiama `registerRemoteNotifications()`
2. `FirebaseMessaging.getInstance().token` richiede il token
3. `onComplete`: successo → `NotificationsNextEmitter.emitTokenRegistered(token)` → `emitOnRemoteNotificationsRegistered`
4. `onComplete`: fallimento → `NotificationsNextEmitter.emitTokenRegistrationFailed(...)` → `emitOnRemoteNotificationsRegistrationFailed`
5. Token renewal futuro: `NotificationsNextFcmService.onNewToken` → stesso path

### Flusso notifica in foreground

1. FCM riceve `onMessageReceived`
2. `NotificationsNextEmitter.isModuleActive()` → `true` (modulo inizializzato, React attivo)
3. `emitForegroundNotification(...)` → `NotificationsNextModule.onForegroundNotification(...)` → `emitOnNotificationReceivedForeground`
4. **Nessuna notifica locale postata** — la notifica viene consegnata direttamente a JS

### Flusso notifica in background / killed

1. FCM riceve `onMessageReceived`
2. `NotificationsNextEmitter.isModuleActive()` → `false` (nessun modulo attivo)
3. Il payload viene scritto in `InitialNotificationHolder`
4. `emitBackgroundNotification(...)` → tentativo emissione (no-op se modulo non attivo)
5. Al prossimo cold start: `getInitialNotification()` legge `InitialNotificationHolder.getAndClear()`

> **Limitazione nota**: la detection foreground/background è basata sul fatto che il modulo sia stato inizializzato. Non distingue "app in foreground visibile" da "app in background con React attivo". Per il caso d'uso di AppHubFE (handler background no-op) questo è sufficiente. Se in futuro serve una detection precisa, usare `ProcessLifecycleOwner` dal lifecycle-process artifact.

### Canali Android (API 26+)

Tutti i metodi dei canali hanno guard su `Build.VERSION.SDK_INT < Build.VERSION_CODES.O` e ritornano valori neutri su API < 26 (false, array vuoto, no-op). Questo replica il comportamento del patch originale di react-native-notifications.

| Metodo | Comportamento su API < 26 |
|---|---|
| `setNotificationChannel` | no-op |
| `channelExists` | `false` |
| `channelBlocked` | `false` |
| `getChannels` | array vuoto |
| `deleteChannel` | no-op |

### `abandonPermissions` su Android

No-op. Il metodo è iOS-only nella spec (`@platform ios`) ma viene generato anche sulla classe base Android dal Codegen. L'implementazione è intenzionalmente vuota.

### TurboModule eager init — perché è necessario

I TurboModule si inizializzano **lazily**: `initialize()` viene chiamato solo quando JS accede al modulo per la prima volta. Il problema:

1. L'app è in background
2. L'utente tocca una notifica → `onNewIntent` arriva sull'Activity
3. Se JS non ha ancora acceduto al modulo, `ActivityEventListener` non è registrato
4. L'evento `onNotificationOpened` viene perso

**Fix**: `needsEagerInit = true` in `NotificationsNextPackage` forza l'inizializzazione del modulo all'avvio del bridge, esattamente come accadeva con i NativeModule legacy (Old Architecture). Il trade-off è un lieve aumento dello startup time, accettabile per un modulo sempre in uso come le notifiche.

La patch originale di `react-native-notifications` affrontava il problema speculare con `hasActiveReactInstance()` in `JsIOHelper` — proteggendosi dall'emettere eventi quando il bridge non era ancora pronto. `needsEagerInit = true` risolve invece il caso in cui il bridge è pronto ma il modulo lazy non è ancora stato creato.

---

## Firme Codegen Android — da verificare

> Dopo il primo `yarn prepare` (o build Android), verificare le firme dei metodi `emitOnXxx` generati in `NativeNotificationsNextSpec` (in `android/build/generated/`).

**Nota sul tipo `EventEmitter`**: nella spec si usa `EventEmitter` da `react-native/Libraries/Types/CodegenTypes`, non quello di `react-native`. Il primo è un **type alias puro** (`type EventEmitter<T> = T`) senza constraint — è quello che Codegen legge. Il secondo è la classe `NativeEventEmitter` (con constraint `Record<string, readonly Object[]>`) — sbagliato per le spec.

Assunzioni correnti derivate dalla spec (`EventEmitter<{field: Type}>`):

| Metodo emitter | Firma assunta | Deriva da spec |
|---|---|---|
| `emitOnRemoteNotificationsRegistered` | `(deviceToken: String)` | `{deviceToken: string}` |
| `emitOnRemoteNotificationsRegistrationFailed` | `(code: Double, domain: String, localizedDescription: String)` | `{code: number; domain: string; localizedDescription: string}` |
| `emitOnNotificationReceivedForeground` | `(notification: ReadableMap)` | `{notification: NotificationPayload}` → campo oggetto → singola mappa |
| `emitOnNotificationOpened` | `(notification: ReadableMap)` | stessa di foreground |
| `emitOnNotificationReceivedBackground` | `(notification: ReadableMap)` | stessa di foreground |

Se le firme generate differiscono, l'aggiornamento è localizzato ai metodi `onTokenReceived`, `onForegroundNotification`, `onNotificationOpened`, `onBackgroundNotification` in `NotificationsNextModule.kt`.

---

## Setup richiesto dall'app consumer (Android)

> **Nessuna modifica a `MainActivity` richiesta.** Il modulo registra `ActivityEventListener` in autonomia tramite `reactApplicationContext.addActivityEventListener` — gestisce `onNewIntent` e il cold-start internamente.

Vedere anche `react-native-notifications-api-usage.md` in AppHubFE per il dettaglio completo.

1. **`google-services.json`** nella directory `android/app/`
2. **`build.gradle` (root)** — Google Services plugin:
   ```gradle
   classpath 'com.google.gms:google-services:4.4.2'
   ```
3. **`build.gradle` (app)** — apply plugin:
   ```gradle
   apply plugin: 'com.google.gms.google-services'
   ```
4. **`AndroidManifest.xml`** — il manifest del modulo dichiara già `NotificationsNextFcmService`. Il consumer non deve ridichiararlo, a meno che non voglia estenderlo (vedi sotto).
5. **FCM token personalizzato (opzionale)**: se il consumer ha bisogno di logica custom sul token (es. `deleteTokenBeforeRefresh` come in AppHubFE):
   - Estendere `NotificationsNextFcmService` o implementare la propria `FirebaseMessagingService`
   - Chiamare `NotificationsNextEmitter.emitTokenRegistered(token)` dopo aver ottenuto il nuovo token

### Icona notifica Android

`postNotification()` usa `android.R.drawable.ic_dialog_info` come placeholder per la small icon. In produzione il consumer deve fornire la propria icona. Il modo consigliato è estendere `NotificationsNextFcmService` e fare override del metodo (da aggiungere come punto di estensione in una versione futura), oppure fornire la risorsa `@drawable/ic_notification` nel progetto.

---

## iOS

### Architettura

```
AppDelegate.swift (consumer)
        │  startMonitorNotifications()
        ▼
NotificationsNextEarlyDelegate   ← UNUserNotificationCenterDelegate leggero, attivo prima del bridge
        │  cold-start tap → _initialNotification
        │
        │  [bridge RN si avvia, TurboModule si inizializza]
        │
        ▼
NotificationsNext.mm   ← TurboModule ObjC++ (NativeNotificationsNextSpec + UNUserNotificationCenterDelegate)
        │  prende il posto dell'early delegate in -initialize
        │  emitOnXxx(...) — metodi generati da Codegen sul protocollo
        ▼
JS / React Native bridge
```

A differenza di Android (dove il FCM service gira in un processo separato), su iOS tutti gli eventi passano attraverso i callback del sistema consegnati al thread principale o all'AppDelegate. Il modulo usa un pattern `sharedInstance` statico per ricevere le chiamate statiche dall'AppDelegate.

`startMonitorNotifications()` installa `NotificationsNextEarlyDelegate` come delegate di `UNUserNotificationCenter` prima che il TurboModule (e JSI) siano pronti. Questo garantisce che i cold-start tap non vengano persi. Quando `NotificationsNext -initialize` viene chiamato, l'early delegate viene sostituito e rilasciato.

### Flusso token APNs

1. JS chiama `registerRemoteNotifications()`
2. `UNUserNotificationCenter.requestAuthorizationWithOptions` — chiede il permesso all'utente
3. Se concesso → `UIApplication.registerForRemoteNotifications` (main thread)
4. iOS consegna il token a `AppDelegate.didRegisterForRemoteNotificationsWithDeviceToken`
5. AppDelegate chiama `+[NotificationsNext application:didRegisterForRemoteNotificationsWithDeviceToken:]`
6. Il metodo statico converte `NSData → hex string` e chiama `emitOnRemoteNotificationsRegistered(token)`

### Flusso notifica in foreground

1. iOS consegna la notifica a `userNotificationCenter:willPresentNotification:withCompletionHandler:`
2. Il modulo chiama `emitOnNotificationReceivedForeground(...)` con il payload normalizzato
3. `completionHandler(UNNotificationPresentationOptionNone)` — nessun banner mostrato automaticamente, la decisione è a carico di JS

### Flusso tap notifica (background → foreground)

1. L'utente tocca la notifica nel centro notifiche
2. iOS chiama `userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:`
3. Il modulo chiama `emitOnNotificationOpened(...)` con il payload

### Cold start (app killed → tap notifica)

1. `AppDelegate.application:didFinishLaunchingWithOptions:` riceve `UIApplicationLaunchOptionsRemoteNotificationKey`
2. AppDelegate chiama `+[NotificationsNext setInitialNotification:userInfo]` **prima** che la bridge JS sia pronta
3. Quando JS è pronto e chiama `getInitialNotification()`, il modulo svuota e restituisce il payload salvato

### `isRegisteredForRemoteNotifications` — differenza rispetto a UIKit

Usa `UNNotificationSettings` invece del flag UIKit `isRegisteredForRemoteNotifications`. Restituisce `true` se **almeno uno** tra alert, sound e badge è abilitato. Questo è leggermente più permissivo: un'app con solo badge abilitato viene considerata registrata (allineato al comportamento della lib originale).

### Android-only stubs su iOS

Codegen genera i metodi `setNotificationChannel`, `channelExists`, `channelBlocked`, `getChannels`, `deleteChannel` anche per iOS (il `@platform android` nella spec è solo un commento doc, non una direttiva Codegen). Tutti sono implementati come no-op / return vuoto.

---

## Firme Codegen iOS — da verificare

> Dopo `pod install` + build, verificare le firme dei metodi `emitOnXxx` nel protocollo generato `NativeNotificationsNextSpec.h` (in `build/generated/ios/` o nel DerivedData).

Assunzioni correnti in `NotificationsNext.mm` — derivate dalla spec con Codegen `EventEmitter` (alias puro, no constraint):

Tutti i metodi `emitOnXxx` ricevono un singolo `NSDictionary *` che rispecchia la forma del tipo `EventEmitter<T>` nella spec:

| Metodo emitter | Argomento NSDictionary | Deriva da spec |
|---|---|---|
| `emitOnRemoteNotificationsRegistered:` | `@{@"deviceToken": (NSString *)}` | `{deviceToken: string}` |
| `emitOnRemoteNotificationsRegistrationFailed:` | `@{@"code": (NSNumber *), @"domain": (NSString *), @"localizedDescription": (NSString *)}` | `{code: number; domain: string; localizedDescription: string}` |
| `emitOnNotificationReceivedForeground:` | `@{@"notification": (NSDictionary *)}` | `{notification: NotificationPayload}` |
| `emitOnNotificationOpened:` | `@{@"notification": (NSDictionary *)}` | stessa di foreground |
| `emitOnNotificationReceivedBackground:` | `@{@"notification": (NSDictionary *)}` | stessa di foreground (non emesso su iOS) |

La firma di `setNotificationChannel:` usa il tipo generato `JS::NativeNotificationsNext::NotificationChannelSpec &`. Se Codegen genera un tipo diverso, aggiornare solo quella firma nello stub.

---

## Setup richiesto dall'app consumer (iOS)

1. **`AppDelegate.swift`** — aggiungere i cinque hook:

```swift
func application(_ application: UIApplication,
                 didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
    // Installa il delegate UNUserNotificationCenter prima che React Native sia pronto,
    // in modo che i cold-start tap vengano catturati.
    NotificationsNext.startMonitorNotifications()
    // ... resto del setup
    return true
}

// Token APNs
func application(_ application: UIApplication,
                 didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
    NotificationsNext.application(application,
        didRegisterForRemoteNotificationsWithDeviceToken: deviceToken)
}

func application(_ application: UIApplication,
                 didFailToRegisterForRemoteNotificationsWithError error: Error) {
    NotificationsNext.application(application,
        didFailToRegisterForRemoteNotificationsWithError: error)
}

// Background remote notification (content-available:1)
func application(_ application: UIApplication,
                 didReceiveRemoteNotification userInfo: [AnyHashable: Any],
                 fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
    NotificationsNext.didReceiveRemoteNotification(userInfo,
        withCompletionHandler: completionHandler)
}
```

> `startMonitorNotifications()` sostituisce il pattern `setInitialNotification(launchOptions[.remoteNotification])` precedentemente documentato. Il cold-start viene catturato dall'early delegate tramite `didReceiveNotificationResponse` e non richiede lettura manuale dei `launchOptions`.

2. **`Info.plist`** — nessuna chiave extra richiesta; i permessi push vengono richiesti a runtime via `UNUserNotificationCenter`.
3. **Capability Xcode** — abilitare `Push Notifications` nelle Signing & Capabilities del target.

---

## Stato compilazione

### Logicamente completo ✅

Tutta la logica è implementata su entrambe le piattaforme: token, canali, cold-start, tap da background, foreground notification, facade JS.

### Blocchi prima della compilazione

| Blocco | Piattaforma | Come sbloccare |
|---|---|---|
| `NativeNotificationsNextSpec` non esiste | Android + iOS | `yarn install` + `yarn prepare` (Codegen) |
| `JS::NativeNotificationsNext::NotificationChannelSpec` non definito | iOS | `pod install` + build Xcode (Codegen genera il tipo C++) |
| Firme `emitOnXxx(...)` da verificare | Android + iOS | vedere sezioni "Firme Codegen" sopra — aggiustare se Codegen genera firme diverse |

### Icona notifica Android (limitazione nota)

La small icon di `postNotification()` usa `android.R.drawable.ic_dialog_info` come placeholder. Il consumer deve fornire la propria icona (vedere sezione Setup Android sopra).

### Cosa NON richiede setup nel consumer

- **Android `MainActivity`** — nessuna modifica richiesta. Il modulo gestisce `onNewIntent` e il cold-start tramite `ActivityEventListener` registrato in autonomia.
- **iOS `AppDelegate.swift`** — richiede i 4 hook statici documentati nella sezione Setup iOS. Stesso pattern della libreria originale.
