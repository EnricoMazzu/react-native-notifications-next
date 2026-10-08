# Android — Analisi scenari notifiche

Analisi del flusso per ogni stato dell'app al momento della ricezione di un messaggio FCM.
Sono coperti due tipi di messaggio:

- **Tipo A — data message**: solo campo `data`, nessuna sezione `notification`. Firebase chiama sempre `onMessageReceived`; il plugin gestisce display e routing in ogni stato dell'app.
- **Tipo B — notification + data**: campi `notification` e `data` entrambi popolati. Firebase gestisce il display in background e killed (bypassa `onMessageReceived`); il plugin interviene in foreground e al tap.

---

## Tipo A — data message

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

## Classificazione tipologia di message

`NotificationIntentUtils.getIntentType()` distingue `IntentType.DATA` (extra `PAYLOAD_KEY` dal plugin)
da `IntentType.FCM_NOTIFICATION` (marker `google.message_id`). Il tipo determina come `onNewIntent()`
e `processIntent()` leggono e instradano il tap — descritto in dettaglio nel Tipo B.

---

## Tipo B — notification + data

Un messaggio FCM con sia il campo `notification` che il campo `data` popolati.
Firebase gestisce il display in **background e killed** (non chiama `onMessageReceived`); il plugin interviene in foreground via `onMessageReceived` e al tap tramite intent.

### Scenario 1 — App in foreground

```
FCM notification+data message
  └─> Firebase chiama onMessageReceived (app in foreground)
        └─> FcmService.onMessageReceived
              └─> DefaultNotificationService.processRemoteMessage
                    appVisible = true
                    moduleActive = true

                    → NotificationMapper.fromRemoteMessage → NotificationData
                          title/body letti da RemoteMessage.getNotification()
                          payload da RemoteMessage.getData()
                    → emitOnNotificationReceivedForeground ✅
```

Il flusso è identico al Tipo A. Il mapper legge `getNotification()` per title/body, quindi sono
disponibili nel payload JS senza richiedere duplicazione nel campo `data`.

### Scenario 2 — App in background

#### Ricezione

```
Firebase mostra la notifica nel drawer senza chiamare onMessageReceived
  → plugin NON coinvolto nella ricezione
  → onNotificationReceivedBackground NON emesso
```

Il canale di visualizzazione usato è quello dichiarato in `default_notification_channel_id` (metadata
AndroidManifest). Non viene creata alcuna notifica locale dal plugin.

#### Tap sulla notifica

```
Utente tappa la notifica FCM:
  └─> Activity.onNewIntent(intent)
        → getIntentType → FCM_NOTIFICATION  (google.message_id presente negli extras)
        → readNotificationFromIntent → extras stringa da campo data + marker FCM
              ⚠ title e body della sezione notification NON sono negli extras
              → duplicarli in data nel payload FCM se servono nel payload JS
        → emitOnNotificationOpened ✅
        → InitialNotificationHolder.getAndClear() → vuoto ✅
```

### Scenario 3 — App killed (cold start)

#### Ricezione / visualizzazione

```
Firebase mostra la notifica (processo app non avviato)
  → plugin non coinvolto, nessun processo in vita
```

#### Tap (cold start)

```
Android lancia MainActivity con intent FCM
  → bridge starts, JS carica
      → AppTarget chiama getInitialNotification()
            └─> TurboModule.initialize()
                  → processIntent(currentActivity.intent)
                        getIntentType → FCM_NOTIFICATION
                        → readNotificationFromIntent → NotificationData
                        → InitialNotificationHolder.set(map)
                        → rimuove google.message_id  ← idempotente sui bridge restart
                  → getInitialNotification(promise)
                        → InitialNotificationHolder.getAndClear() → payload ✅
```

Il comportamento di cold start è identico al "Tap su notification FCM" descritto nel Tipo A: il marker
`google.message_id` distingue questo path da `IntentType.DATA` e viene rimosso dopo la prima lettura.

### Confronto Tipo A vs Tipo B

| Aspetto | Data-only (A) | Notification + data (B) |
|---|---|---|
| Foreground: `onMessageReceived` chiamato | ✅ | ✅ |
| Foreground: evento JS | `onNotificationReceivedForeground` | `onNotificationReceivedForeground` |
| Background: `onMessageReceived` chiamato | ✅ | ❌ (Firebase bypassa) |
| Background: display notifica | Plugin crea notifica locale | Firebase visualizza direttamente |
| Background: evento JS | `onNotificationReceivedBackground` | ❌ non emesso |
| Background/killed tap: intent type | `IntentType.DATA` + `PAYLOAD_KEY` | `IntentType.FCM_NOTIFICATION` + `google.message_id` |
| title/body nel payload JS | Devono stare in `data` (esplicito) | Disponibili via `getNotification()` in foreground; in tap FCM devono stare anche in `data` |
