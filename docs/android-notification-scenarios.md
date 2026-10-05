# Android — Analisi scenari notifiche

Analisi del flusso per ogni stato dell'app al momento della ricezione di un FCM data message.

## Architettura coinvolta

| Componente | Ruolo |
|---|---|
| `NotificationsNextFcmService` | Riceve messaggi FCM (`FirebaseMessagingService`) |
| `NotificationMapper` | Converte `RemoteMessage` in `NotificationData` e `NotificationData` in/da `Bundle` |
| `DefaultNotificationService` | Decide il path (foreground / background), dispatcha gli eventi e crea la notifica locale |
| `NotificationIntentUtils` | Classifica gli intent e legge i dati delle notifiche generate dal plugin |
| `NotificationData` | Modello condiviso nel package `model` |
| `InitialNotificationHolder` | Singleton: payload della notifica che ha avviato l'app (scritto **solo** da `processIntent`) |
| `NotificationsNextModuleHolder` | Weak ref al TurboModule attivo |
| `NotificationsNextEmitter` | Dispatcher → chiama i metodi del modulo |
| `NotificationsNextModule` | TurboModule; si inizializza lazy (primo accesso JS) |

---

## Scenario 1 — App in foreground

```
FCM data message
  └─> FcmService.onMessageReceived
        └─> DefaultNotificationService.processRemoteMessage
              appVisible   = isAtLeast(STARTED)  ← true
              moduleActive = isActive()

              if (appVisible)
                if (moduleActive) → emitForegroundNotification
                                        └─> emitOnNotificationReceivedForeground({ notification: {...} })
                                              └─> JS callback ✅
                else              → drop silenzioso (nessuna local notification) ✅
```

**Race di startup**: se FCM arriva prima che JS abbia chiamato qualsiasi metodo, `moduleActive = false`. La notifica viene droppata silenziosamente: l'app è visibile sullo schermo, postare un heads-up banner nel drawer sarebbe sbagliato. In pratica non accade perché AppTarget chiama `getInitialNotification()` allo startup, inizializzando il modulo.

---

## Scenario 2 — App in background (bridge vivo)

### Ricezione FCM

```
FCM data message
  └─> processRemoteMessage
        appVisible   = false  (lifecycle: CREATED)
        moduleActive = true   (bridge vivo, modulo già init)

        → postNotification(...)
              PendingIntent con FLAG_ACTIVITY_SINGLE_TOP + PAYLOAD_KEY nell'intent
              notifica visibile nel drawer ✅
        → InitialNotificationHolder: NON scritto
              (scritto solo da processIntent, non qui)
        → emitBackgroundNotification(...)
              → emitOnNotificationReceivedBackground({ notification: {...} })
              → JS (AppTarget: no-op) ✅
```

### Tap sulla notifica

```
Utente tappa la notifica:
  └─> Activity.onNewIntent(intent con PAYLOAD_KEY)
        └─> NotificationsNextModule.onNewIntent(intent)
              → NotificationIntentUtils.getNotificationData(intent)
              → onNotificationOpened(notificationData)
                    └─> emitOnNotificationOpened({ notification: {...} })
                          └─> JS callback ✅
              → InitialNotificationHolder.getAndClear()
                    holder era vuoto → nessun effetto ✅
```

### Apri app via icona (no tap)

```
Utente apre l'app normalmente (non via tap su notifica):
  → bridge già vivo, initialize() NON viene chiamato di nuovo
  → JS chiama getInitialNotification()
        → InitialNotificationHolder.getAndClear() → null ✅
```

---

## Scenario 3 — App killed (cold start)

### Ricezione FCM mentre app è killed

```
Firebase avvia processo isolato per FcmService
  └─> processRemoteMessage
        appVisible   = false
        moduleActive = false  (modulo non esiste in questo processo)

        → postNotification(...)   [notifica nel drawer ✅]
        → InitialNotificationHolder: NON scritto
              (in questo processo isolato sarebbe perso comunque)
        → emitBackgroundNotification: moduleActive=false → skip
processo FcmService termina
```

### Tap sulla notifica

```
Android lancia MainActivity con l'intent del PendingIntent (contiene PAYLOAD_KEY)
  → bridge starts, JS carica
      → AppTarget chiama getInitialNotification()
        └─> TurboModule.initialize()
              [lazy: Activity già viva → currentActivity != null ✅]
              → processIntent(currentActivity.intent)
                    legge PAYLOAD_KEY → converte il Bundle → InitialNotificationHolder.set(map)
                    intent.removeExtra(PAYLOAD_KEY)   ← invalida dopo la lettura
              → getInitialNotification(promise)
                    → InitialNotificationHolder.getAndClear() → payload ✅
```

### Bridge restart dopo cold start (dev mode / JS error)

```
initialize() viene chiamato di nuovo:
  → processIntent(currentActivity.intent)
        PAYLOAD_KEY non presente (rimosso alla prima lettura) → return immediato ✅
  → getInitialNotification() → null ✅  (nessun falso positivo)
```

### App chiusa con Back, processo React Native ancora vivo

Se Back termina l'Activity ma il processo/modulo React Native viene riutilizzato, il tap avvia una nuova
Activity con `PAYLOAD_KEY` nel launch intent. Non essendoci un'Activity precedente, il tap non passa da
`onNewIntent()`. `getInitialNotification()` rilegge quindi l'intent dell'Activity corrente tramite
`processIntent()` e restituisce il payload; il tap viene esposto come notifica iniziale, non come evento
`onNotificationOpened`.

---

## Riepilogo

| Scenario | Risultato | Note |
|---|---|---|
| Foreground, modulo attivo | ✅ | `onNotificationReceivedForeground` → JS |
| Foreground, modulo non ancora init | ✅ | Drop silenzioso, nessun heads-up spurio |
| Background → tap | ✅ | `onNewIntent` → `onNotificationOpened` → JS |
| Background → apri via icona | ✅ | `getInitialNotification()` null |
| Killed → tap | ✅ | `processIntent` legge da intent in `initialize()` |
| Killed → tap + bridge restart | ✅ | `removeExtra` blocca doppia lettura |

## Invarianti

- `InitialNotificationHolder` viene scritto da `processIntent()` durante `initialize()` o quando `getInitialNotification()` legge l'intent dell'Activity corrente.
- `DefaultNotificationService` non ha dipendenze da `InitialNotificationHolder`.
- `processIntent` rimuove `PAYLOAD_KEY` dall'intent dopo la prima lettura: l'operazione è idempotente rispetto ai bridge restart.
- `emitBackgroundNotification` viene chiamato solo se `moduleActive = true`: nessuna chiamata a vuoto su istanze null.

## Tap su notification FCM

`NotificationIntentUtils.getIntentType()` distingue `DATA` (extra `Bundle` creato dal plugin) da
`FCM_NOTIFICATION` (marker `google.message_id`). Per una notification mostrata da Firebase, al tap
`NotificationIntentUtils.readNotificationFromIntent()` raccoglie gli extras stringa nell'oggetto
`NotificationData`. `onNewIntent()` emette `onNotificationOpened`; all'avvio a freddo `processIntent()`
salva il dato in `InitialNotificationHolder`, che viene restituito da `getInitialNotification()`.

Firebase gestisce la visualizzazione in background; il plugin non costruisce una notifica locale per
questo tipo di messaggio. Firebase rimuove dall'intent i propri campi riservati della notifica, inclusi
title e body. Per averli nell'evento JS di apertura, il backend deve includere gli stessi valori anche
nei campi applicativi `data`. I campi `data` stringa vengono invece riportati nel `payload`.

**Consumo cold-start:** dopo aver salvato la notifica nell'holder, `processIntent()` rimuove il marker
identificativo (`PAYLOAD_KEY` per le notifiche del plugin, `google.message_id` per FCM). L'intent non
viene quindi interpretato una seconda volta e le letture successive restituiscono `null`.
