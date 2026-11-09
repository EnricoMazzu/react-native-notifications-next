# iOS — Analisi scenari notifiche

Analisi del flusso per ogni stato dell'app al momento della ricezione di una notifica APNs.

---

## Architettura coinvolta

| Componente | Ruolo |
|---|---|
| `UNUserNotificationCenter` | Unico canale APNs per foreground/tap |
| `NotificationsNextEarlyDelegate` | Delegate prima del modulo: cattura cold-start tap in `_initialNotification` |
| `NotificationsNext` (modulo) | Diventa delegate in `initialize`; gestisce tutti gli eventi a regime |
| `NotificationsNextTokenHolder` | Singleton: bufferizza token e errore di registrazione quando il modulo non è ancora pronto |
| `sharedInstance` | `__weak` ref al modulo attivo; `nil` se non inizializzato o invalidato |
| `_initialNotification` | `NSDictionary` del cold-start tap; letto e svuotato da `getInitialNotification` |

---

## Scenario 1 — App in foreground

```
APNs push arriva
  └─> UNUserNotificationCenter
        └─> willPresentNotification (su self = modulo, è il delegate)
              → payloadFromUserInfo(userInfo, identifier)
              → emitOnNotificationReceivedForeground:@{ @"notification": payload }
                    └─> JS onNotificationReceivedForeground ✅
              → completionHandler(UNNotificationPresentationOptionNone)
                    [nessun banner di sistema — la UI è gestita da JS]
```

**Finestra early delegate** (push arriva tra `startMonitorNotifications` e `initialize`):

```
willPresentNotification (su _earlyDelegate)
  → completionHandler(UNNotificationPresentationOptionNone)
     [banner soppresso, niente a JS — perdita accettata]
```

**Token con modulo non ancora pronto** (registrazione APNs risponde prima di `initialize`):

```
AppDelegate.didRegisterForRemoteNotificationsWithDeviceToken
  sharedInstance == nil
  → NotificationsNextTokenHolder.shared.pendingToken = token

initialize() → drena il holder
  → emitOnRemoteNotificationsRegistered:@{ @"deviceToken": token } ✅
```

---

## Scenario 2 — App in background

### Ricezione APNs

```
APNs push → iOS mostra notifica nel notification center (OS gestisce display)
  willPresentNotification NON chiamato (app non in foreground)
  nessun callback di ricezione background
  → onNotificationReceivedBackground mai emesso su iOS
      (richiede content-available:1 con didReceiveRemoteNotification:fetchCompletionHandler:
       non utilizzato da AppTarget)
```

### Tap sulla notifica

```
Utente tappa:
  └─> didReceiveNotificationResponse (su modulo, sharedInstance != nil)
        → payloadFromUserInfo(userInfo, identifier)
        → sharedInstance != nil
              → emitOnNotificationOpened:@{ @"notification": payload }
                    └─> JS onNotificationOpened ✅
        → completionHandler()
```

### Token / errore durante bridge restart

```
Bridge restart (dev reload / JS error):
  → invalidate() → sharedInstance = nil
  → iOS consegna il token (da cache o fresco)
        sharedInstance == nil → NotificationsNextTokenHolder.shared.pendingToken = token
  → bridge rinasce → initialize() drena il holder
        → emitOnRemoteNotificationsRegistered ✅
```

---

## Scenario 3 — App killed (cold start)

### Tap sulla notifica

```
Timeline:

1. App lancia (processo avviato da killed)
2. AppDelegate.didFinishLaunchingWithOptions
      └─> NotificationsNext.startMonitorNotifications
            → _earlyDelegate = [NotificationsNextEarlyDelegate new]
            → UNUserNotificationCenter.delegate = _earlyDelegate

3. Bridge initialization (asincrono, centinaia di ms)

4. iOS chiama didReceiveNotificationResponse sul delegate corrente (_earlyDelegate)
      → _initialNotification = response.notification.request.content.userInfo ✅

5. Bridge pronto → TurboModule.initialize()
      → sharedInstance = self
      → _earlyDelegate = nil
      → UNUserNotificationCenter.delegate = self
      → drena NotificationsNextTokenHolder (vuoto in questo scenario)

6. AppTarget chiama getInitialNotification()
      → _initialNotification → payloadFromUserInfo → resolve(payload) ✅
      → _initialNotification = nil  [consumato una sola volta]
```

### Race teorica — bridge si inizializza prima del tap callback

```
5. initialize() completa PRIMA del passo 4 (improbabile su device reale)
      → sharedInstance != nil, modulo è il delegate
4. iOS chiama didReceiveNotificationResponse sul modulo
      → sharedInstance != nil → emitOnNotificationOpened spara
      → listener JS non ancora registrati → evento perso ⚠️
      → _initialNotification NON impostato → getInitialNotification() null ⚠️
```

In pratica il bridge richiede centinaia di ms per inizializzarsi; iOS consegna il tap callback molto prima. Questo scenario è teorico e non si manifesta su device reali.

---

## Riepilogo

| Scenario | Risultato | Note |
|---|---|---|
| Foreground | ✅ | `willPresentNotification` → `onNotificationReceivedForeground` → JS |
| Foreground (early delegate) | ⚠️ perdita accettata | Banner soppresso, niente a JS |
| Background → tap | ✅ | `didReceiveNotificationResponse` → `onNotificationOpened` → JS |
| Background → ricezione silenziosa | — | Non applicabile senza `content-available:1` |
| Killed → tap | ✅ | `_earlyDelegate` cattura in `_initialNotification`; `getInitialNotification` consuma |
| Killed → tap (race bridge veloce) | ⚠️ teorico | Praticamente impossibile su device reale |
| Token / errore con modulo pronto | ✅ | Emit diretto via `sharedInstance` |
| Token / errore con modulo non pronto | ✅ | `NotificationsNextTokenHolder` bufferizza; `initialize` drena |

## Invarianti

- `_initialNotification` è scritto esclusivamente dall'`_earlyDelegate` (cold-start) o da `didReceiveNotificationResponse` quando `sharedInstance == nil` (bridge non pronto). Mai scritto dagli hook AppDelegate.
- `NotificationsNextTokenHolder` è scritto esclusivamente dagli hook AppDelegate (`didRegisterForRemoteNotificationsWithDeviceToken`, `didFailToRegisterForRemoteNotificationsWithError`) quando `sharedInstance == nil`. Mai scritto altrove.
- Entrambi i holder vengono drenati in `initialize()` appena il modulo è pronto: token/errore e notifica cold-start sono sempre consegnati a JS.
- `getInitialNotification` consuma `_initialNotification` una sola volta; chiamate successive ritornano `nil`.

---

## Mappatura `payloadFromUserInfo`

`payloadFromUserInfo` è usata in tutti gli scenari (foreground, tap background, cold start) per costruire il `NotificationPayload` consegnato a JS.

| Campo `NotificationPayload` | Sorgente in `userInfo` APNs |
|---|---|
| `identifier` | `request.identifier` |
| `title` | `aps.alert.title` (o stringa `aps.alert`) |
| `body` | `aps.alert.body` |
| `sound` | `aps.sound` |
| `badge` | `aps.badge` |
| `payload` | tutti i campi `userInfo` esclusi `aps` |

I campi custom del payload APNs (chiavi top-level fuori da `aps`) finiscono direttamente in `payload`. Non è necessario duplicare title/body in un campo separato, a differenza di Android FCM in background/killed.
