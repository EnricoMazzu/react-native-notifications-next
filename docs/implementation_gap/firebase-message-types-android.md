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
`customPayload` è vuoto (`message.data` è empty).
`onNotificationReceivedForeground` fires, ma **`notification.payload` sarà un oggetto vuoto**.
Funziona parzialmente.

> **Nota:** il rilevamento foreground/background usava in precedenza `NotificationsNextEmitter.isModuleActive()`
> (WeakReference al TurboModule), che restituisce `true` anche quando l'app è in background ma non killed,
> perché il React bridge rimane attivo. Corretto con `ProcessLifecycleOwner` — vedi sezione Fix.

### Background e Killed
Il Firebase SDK intercetta il messaggio **prima** che `onMessageReceived` venga invocato.
Mostra la notifica di sistema direttamente, senza passare per il servizio.

- Al tap l'app si apre con il launcher intent standard, **senza** l'extra `PAYLOAD_KEY`.
- `processIntent()` non trova nulla → `InitialNotificationHolder` resta null.
- `getInitialNotification()` restituisce `null`. **ROTTO.**
- `onNotificationOpened` non viene mai emesso. **ROTTO.**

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
`processIntent()` cerca `intent.getBundleExtra("com.mzzlab.rn.notificationsnext")` →
non trova niente.

- `getInitialNotification()` = `null`. **ROTTO.**
- `onNotificationOpened` non fires. **ROTTO.**

---

## Tabella riepilogativa

| Tipo messaggio     | App state          | Funziona?                        |
|--------------------|--------------------|----------------------------------|
| Data only          | Foreground         | ✓                                |
| Data only          | Background/Killed  | ✓                                |
| Notification only  | Foreground         | ✓ (payload vuoto)                |
| Notification only  | Background/Killed  | ✗ tap non tracciato              |
| Data + Notification| Foreground         | ✓                                |
| Data + Notification| Background/Killed  | ✗ tap non tracciato              |

---

## Impatto su AppHubFE

`push-notifications-manager.ts` legge `notification.payload.android_channel_id`,
il che implica che il backend manda campi custom nel campo `data`.

- Se il backend manda **data puri** → il modulo funziona già completamente.
- Se il backend manda **data + notification** → il path background/killed è rotto:
  al tap l'app si apre ma `getInitialNotification()` restituisce null e
  `onNotificationOpened` non viene mai emesso.

### Fix necessario per data + notification

Per supportare correttamente i messaggi data+notification in background/killed,
`processIntent()` deve leggere anche i singoli extra Firebase dall'intent
(non solo `PAYLOAD_KEY`), ricostruendo il payload dai campi individuali
che Firebase inserisce automaticamente.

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
