# Android — Comportamento per tipo di messaggio Firebase

## Contesto

Firebase distingue tre tipi di messaggi push, con comportamenti molto diversi lato Android.
Questa analisi verifica come `NotificationsNextFcmService` si comporta in ciascun caso.

---

## 1. Data message (solo campo `data`, nessun campo `notification`)

`onMessageReceived` viene **sempre** invocato, anche con app in background o killed
(tramite FCM high-priority wakelock).

### Foreground
```kotlin
val title = message.notification?.title ?: message.data["title"]  // fallback a data["title"]
val body  = message.notification?.body  ?: message.data["body"]   // fallback a data["body"]
val customPayload = message.data.toMap()                           // pieno
```
`onNotificationReceivedForeground` fires con tutti i campi. **Funziona.**

### Background
`postNotification()` crea la notifica locale con i dati della notifica in un `Bundle` nell'extra `PAYLOAD_KEY`.
Al tap → `onNewIntent` legge `PAYLOAD_KEY` → `onNotificationOpened` fires. **Funziona.**

### Killed
Al tap → `onCreate` → `processIntent()` legge `PAYLOAD_KEY` →
`InitialNotificationHolder.set()` → `getInitialNotification()` lo restituisce. **Funziona.**

---

## 2. Notification message (solo campo `notification`, nessun `data`)

### Foreground
`onMessageReceived` viene chiamato. `message.notification.title` / `.body` presenti,
`customPayload` contiene i dati di `message.data` e, se presente, `sound`.
`onNotificationReceivedForeground` fires; senza dati applicativi il payload è vuoto, salvo l'eventuale `sound`.
Funziona parzialmente.

> **Nota:** il rilevamento foreground/background usava in precedenza `NotificationsNextEmitter.isModuleActive()`
> (WeakReference al TurboModule), che restituisce `true` anche quando l'app è in background ma non killed,
> perché il React bridge rimane attivo. Corretto con `ProcessLifecycleOwner` — vedi sezione Fix.

### Background e Killed
Il Firebase SDK intercetta il messaggio **prima** che `onMessageReceived` venga invocato.
Mostra la notifica di sistema direttamente, senza passare per il servizio.

- Al tap apre l'app con un intent che non contiene il `Bundle` `PAYLOAD_KEY` creato dal plugin.
- `NotificationIntentUtils.getIntentType()` riconosce il marker `google.message_id` come `FCM_NOTIFICATION`.
- `NotificationIntentUtils.readNotificationFromIntent()` ricostruisce `NotificationData` dagli extras stringa dell'intent.
- Background con Activity attiva: `onNewIntent()` emette `onNotificationOpened`.
- Cold start: `processIntent()` salva la notifica in `InitialNotificationHolder`; `getInitialNotification()` la restituisce.
- Firebase rimuove title/body riservati dagli extras: per includerli in `NotificationData`, duplicarli in `data`.

---

## 3. Data + Notification message (entrambi i campi presenti)

### Foreground
`onMessageReceived` viene chiamato → title/body da `notification`, payload da `data`.
**Funziona.**

### Background e Killed
Stesso comportamento del notification message — Firebase SDK bypassa `onMessageReceived`
e mostra la notifica autonomamente.

Al tap Firebase inserisce nell'intent i campi `data` come extra **individuali**
(es. `intent.getStringExtra("android_channel_id")`), non nel `Bundle` sotto `PAYLOAD_KEY` creato dal modulo.
La classificazione produce `FCM_NOTIFICATION`; `NotificationIntentUtils` raccoglie gli extras stringa nei campi `payload` e il tap viene consegnato via `onNotificationOpened` o `getInitialNotification()` secondo lo stato dell'app.

I campi `data` sono recuperabili dal tap. Title e body provenienti dal blocco `notification` non sono inclusi negli extras Firebase riservati: duplicarli in `data` se servono nel callback JS.

---

## Tabella riepilogativa

| Tipo messaggio     | App state          | Funziona?                        |
|--------------------|--------------------|----------------------------------|
| Data only          | Foreground         | ✓                                |
| Data only          | Background/Killed  | ✓                                |
| Notification only  | Foreground         | ✓ (payload vuoto)                |
| Notification only  | Background/Killed  | ✓ tap tracciato; title/body solo se duplicati in data |
| Data + Notification| Foreground         | ✓                                |
| Data + Notification| Background/Killed  | ✓ tap tracciato; data recuperato |

---

## Impatto su AppHubFE

`push-notifications-manager.ts` legge `notification.payload.android_channel_id`,
il che implica che il backend manda campi custom nel campo `data`.

- Se il backend manda **data puri** → il modulo funziona già completamente.
- Se il backend manda **data + notification** → Firebase mostra la notifica in background e il plugin
  ricostruisce il payload data al tap, emettendo `onNotificationOpened` o restituendolo da
  `getInitialNotification()` al cold start.

### Vincoli dei campi notification

Firebase non conserva nell'intent di apertura i propri campi riservati `gcm.n.*`, che includono title
e body della notifica. Se il consumer deve leggere questi valori tramite il plugin, il backend deve
duplicarli nei campi applicativi `data`. La visualizzazione della notification in background resta
gestita da Firebase.

Alternativamente, richiedere al backend di mandare esclusivamente **data messages**
(campo `notification` assente nel payload FCM), che garantisce il pieno controllo
lato client su tutti gli stati dell'app. Questa è la soluzione raccomandata per
applicazioni che richiedono tracking preciso delle notifiche aperte.

---

## Fix applicato — rilevamento foreground/background

**Problema:** `NotificationsNextEmitter.isModuleActive()` controlla se il `WeakReference`
al TurboModule è vivo. Il modulo viene invalidato solo quando l'istanza React Native è distrutta,
non quando l'app va in background. Con l'app in background (non killed), il bridge rimane attivo,
`isModuleActive()` restituisce `true` e i messaggi FCM venivano trattati come foreground — nessuna
notifica di sistema veniva mostrata all'utente.

**Fix:** `NotificationsNextFcmService` usa ora `ProcessLifecycleOwner` per determinare
se almeno una Activity è visibile:

```kotlin
val appInForeground = ProcessLifecycleOwner.get().lifecycle.currentState
    .isAtLeast(Lifecycle.State.STARTED)
```

`Lifecycle.State.STARTED` = almeno una Activity è in `onStart`/`onResume` (app visibile).
Sotto `STARTED` = app in background → path notifica di sistema.

**Dipendenza aggiunta** in `android/build.gradle`:
```groovy
implementation "androidx.lifecycle:lifecycle-process:2.8.7"
```
(`lifecycle-process` non è esposta transitivamente da `androidx.core:core-ktx` perché
quest'ultima la dichiara con `implementation`, non `api`.)
