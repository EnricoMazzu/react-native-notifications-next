# Gap Fixes Plan

Analisi e piano di implementazione per i gap identificati dopo la prima stesura del modulo.
Vedere `docs/implementation.md` per l'architettura generale.

---

## Gap 1 — Facade JS (blocca AppHubFE lato TS)

### Problema
`src/index.tsx` espone solo il TurboModule raw. `push-notifications-manager.ts` in AppHubFE usa l'API di `react-native-notifications`:
```ts
Notifications.events().registerNotificationReceivedForeground(cb)  // → EventSubscription
Notifications.events().registerRemoteNotificationsRegistered(cb)
Notifications.ios.abandonPermissions()
Notifications.registerRemoteNotifications()
// ... ecc.
```
Il TurboModule New Architecture espone eventi come `EventEmitter<T>`, non come `events().registerXxx()`.

### Soluzione
Creare `src/Notifications.ts` — facade TS pura che:
1. Chiama i metodi del TurboModule (`NativeNotificationsNext`)
2. Avvolge gli `EventEmitter` nel pattern `events().registerXxx(cb) → EventSubscription`
3. Espone `Notifications.ios.*` con `abandonPermissions()`
4. Ri-esporta i tipi `Notification`, `Registered`, `RegistrationError` compatibili con il codice esistente

Aggiornare `src/index.tsx` per esportare `Notifications` come default.

### File coinvolti
- `src/Notifications.ts` — nuovo
- `src/index.tsx` — aggiorna export

---

## Gap 2 — Android: notifica locale non postata in background

### Problema
In `NotificationsNextFcmService.onMessageReceived` (path background), viene chiamato solo `emitBackgroundNotification` — che è no-op perché il modulo non è attivo. **La notifica non appare nel cassetto delle notifiche.**

### Soluzione
Nel path background di `onMessageReceived`:
1. Determinare il `channelId` da usare (dal payload FCM `android.channelId`, o fallback `"default"`)
2. Se il canale `"default"` non esiste, crearlo con `IMPORTANCE_DEFAULT`
3. Costruire una `NotificationCompat.Builder` con titolo, corpo e un `PendingIntent`
4. Il `PendingIntent` apre il `launchIntent` dell'app con il payload serializzato come JSON nel extra `com.notificationsnext.payload`
5. Chiamare `NotificationManager.notify(notificationId, notification)`

### File coinvolti
- `NotificationsNextFcmService.kt` — aggiunge `postNotification()`
- `build.gradle` — verificare che `core-ktx` sia già presente (sì)

---

## Gap 3 — Android: `onNotificationOpened` da background tap

### Problema
Quando l'utente tocca la notifica con l'app in background, Android esegue il `PendingIntent` creato al Gap 2. L'app torna in foreground via `onNewIntent`. **Nessuno legge il payload dall'intent e nessun evento viene emesso.**

### Soluzione
1. Aggiungere `const val PAYLOAD_KEY = "com.notificationsnext.payload"` in `NotificationsNextModule` companion
2. Aggiungere metodo statico `fun handleIntent(intent: Intent?)` sul companion:
   - Legge il JSON da `intent.getStringExtra(PAYLOAD_KEY)`
   - Se presente, lo converte in `WritableMap` e chiama `NotificationsNextEmitter.emitNotificationOpened(...)`
3. **Documentare** che il consumer deve chiamare `handleIntent` da:
   - `MainActivity.onCreate(savedInstanceState)` — per cold start da notifica
   - `MainActivity.onNewIntent(intent)` — per background → foreground

### File coinvolti
- `NotificationsNextModule.kt` — aggiunge `PAYLOAD_KEY` e `handleIntent()`
- `docs/implementation.md` — aggiorna setup consumer Android

---

## Gap 4 — iOS: cold start tap su notifica (app killed)

### Problema
Se l'app è killed e l'utente tocca la notifica:
1. iOS chiama `userNotificationCenter:didReceiveNotificationResponse:` prima che la bridge JS sia pronta
2. In quel momento `sharedInstance == nil`
3. La chiamata a `[sharedInstance emitOnNotificationOpened:...]` è no-op (messaggio su nil)
4. L'evento viene perso — `getInitialNotification()` restituisce `nil`

### Soluzione
In `userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:`:
```objc
if (sharedInstance != nil) {
    // App era in background — emetti subito l'evento
    [sharedInstance emitOnNotificationOpened:...];
} else {
    // App era killed — salva come initial notification
    _initialNotification = response.notification.request.content.userInfo;
}
```

### File coinvolti
- `ios/NotificationsNext.mm` — modifica `didReceiveNotificationResponse`

---

## Riepilogo modifiche per file

| File | Gap | Tipo modifica |
|---|---|---|
| `src/Notifications.ts` | 1 | nuovo |
| `src/index.tsx` | 1 | aggiorna export |
| `NotificationsNextFcmService.kt` | 2 | aggiunge `postNotification()` |
| `NotificationsNextModule.kt` | 3 | aggiunge `PAYLOAD_KEY` + `handleIntent()` |
| `ios/NotificationsNext.mm` | 4 | fix `didReceiveNotificationResponse` |
| `docs/implementation.md` | 3 | aggiorna setup consumer Android |

---

## Note su thread safety (non un gap bloccante)

- **Android `registerRemoteNotifications`**: `FirebaseMessaging.getInstance().token.addOnCompleteListener` senza executor usa il main thread — sicuro.
- **Android `onMessageReceived`**: chiamato su background thread. Le emit di New Architecture TurboModules sono thread-safe per design — sicuro.
- **iOS**: tutti i callback APNs e UNUserNotificationCenter arrivano sul main thread — sicuro.

---

## Stato

- [x] Gap 1 — Facade JS (`src/Notifications.ts` + `src/index.tsx`)
- [x] Gap 2 — Android background notification posting (`NotificationsNextFcmService.kt` + `postNotification()` in companion)
- [x] Gap 3 — Android onNotificationOpened (`PAYLOAD_KEY` + `handleIntent()` in companion)
- [x] Gap 4 — iOS cold start tap (`didReceiveNotificationResponse` distingue background vs killed)

## Fix aggiuntive (emerse durante i gap)

- [x] `EventEmitter<T>` import spostato su `react-native` (API pubblica)
- [x] Tutte le dichiarazioni `EventEmitter<T>` aggiornate per soddisfare `Readonly<Record<string, readonly Object[]>>`
- [x] `payload: {[key:string]:string}` → `payload: Object` in `NotificationPayload`
- [x] Firme emit notification aggiornate: ora `emitOnXxx(notification: ReadableMap/NSDictionary)` anziché parametri individuali
