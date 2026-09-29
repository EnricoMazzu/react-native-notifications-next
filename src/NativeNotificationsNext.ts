import { TurboModuleRegistry } from 'react-native';
import type { TurboModule, EventEmitter } from 'react-native';

// ---------------------------------------------------------------------------
// Tipi condivisi
// ---------------------------------------------------------------------------

/**
 * Campi comuni del payload notifica, normalizzati dalla libreria.
 * `payload` contiene i dati custom FCM (Android) o APNs userInfo (iOS).
 * Codegen non supporta index signatures ({[key:string]:string}) — si usa Object.
 */
export type NotificationPayload = {
  identifier: string;
  title?: string;
  body?: string;
  sound?: string;
  badge?: number;
  payload: Object;
};

/** Parametri per la creazione di un canale Android. */
export type NotificationChannelSpec = {
  channelId: string;
  name: string;
  /** 1=MIN … 5=HIGH. Il progetto usa sempre 5 (IMPORTANCE_HIGH). */
  importance: number;
  description?: string;
};

// ---------------------------------------------------------------------------
// Spec
// ---------------------------------------------------------------------------
//
// EventEmitter<T> richiede T extends Readonly<Record<string, readonly Object[]>>.
// Ogni valore deve essere una tuple readonly — non il tipo scalare diretto.
// Per i payload scalari si usa {campo: readonly [Tipo]}.
// Per NotificationPayload si usa {notification: readonly [NotificationPayload]}
// in modo da riusare il tipo senza duplicare i campi.

export interface Spec extends TurboModule {
  // ── Events ────────────────────────────────────────────────────────────────

  /**
   * Emesso quando il token FCM (Android) o APNs (iOS) è disponibile o aggiornato.
   * Android: FirebaseMessaging.getToken() → emitter.
   * iOS:     AppDelegate.didRegisterForRemoteNotificationsWithDeviceToken.
   */
  readonly onRemoteNotificationsRegistered: EventEmitter<{
    deviceToken: readonly [string];
  }>;

  /**
   * Emesso quando la registrazione push fallisce.
   * Android: FirebaseMessaging.getToken() task non riuscito.
   * iOS:     AppDelegate.didFailToRegisterForRemoteNotificationsWithError.
   */
  readonly onRemoteNotificationsRegistrationFailed: EventEmitter<{
    code: readonly [number];
    domain: readonly [string];
    localizedDescription: readonly [string];
  }>;

  /**
   * Emesso quando arriva una notifica con l'app in foreground.
   * Android: FcmService.onMessageReceived → isModuleActive() == true.
   * iOS:     userNotificationCenter:willPresentNotification:.
   */
  readonly onNotificationReceivedForeground: EventEmitter<{
    notification: readonly [NotificationPayload];
  }>;

  /**
   * Emesso quando l'utente tocca una notifica (app in background o killed).
   * Android: onNewIntent / handleIntent().
   * iOS:     userNotificationCenter:didReceiveNotificationResponse:.
   */
  readonly onNotificationOpened: EventEmitter<{
    notification: readonly [NotificationPayload];
  }>;

  /**
   * Emesso quando arriva una notifica con l'app in background.
   * Handler no-op nel progetto consumer — registrato per conformità API.
   * Non invocato su iOS (nessun uso di content-available:1).
   * Android: onMessageReceived → background path.
   */
  readonly onNotificationReceivedBackground: EventEmitter<{
    notification: readonly [NotificationPayload];
  }>;

  // ── Registrazione ─────────────────────────────────────────────────────────

  /**
   * Avvia la registrazione push.
   * Android: FirebaseMessaging.getToken().
   * iOS:     UNUserNotificationCenter.requestAuthorizationWithOptions + registerForRemoteNotifications.
   */
  registerRemoteNotifications(): void;

  // ── Cold start ────────────────────────────────────────────────────────────

  /**
   * Restituisce la notifica che ha aperto l'app da killed, o null.
   * Il valore viene consumato e azzerato alla prima lettura.
   * Android: InitialNotificationHolder.
   * iOS:     _initialNotification (da launchOptions / didReceiveNotificationResponse cold start).
   */
  getInitialNotification(): Promise<NotificationPayload | null>;

  // ── Stato registrazione ───────────────────────────────────────────────────

  /**
   * Verifica se le notifiche push sono abilitate per l'app.
   * Android: NotificationManagerCompat.areNotificationsEnabled().
   * iOS:     UNNotificationSettings — true se alert, sound o badge abilitato.
   */
  isRegisteredForRemoteNotifications(): Promise<boolean>;

  // ── Canali Android (API 26+ / Android 8+) ─────────────────────────────────

  /** Crea il canale se non esiste (idempotente). No-op su API < 26. @platform android */
  setNotificationChannel(channel: NotificationChannelSpec): void;

  /** true se il canale esiste. false su API < 26. @platform android */
  channelExists(channelId: string): Promise<boolean>;

  /** true se il canale è bloccato dall'utente (IMPORTANCE_NONE). false su API < 26. @platform android */
  channelBlocked(channelId: string): Promise<boolean>;

  /** Lista degli ID di tutti i canali. Array vuoto su API < 26. @platform android */
  getChannels(): Promise<ReadonlyArray<string>>;

  /** Elimina il canale. No-op su API < 26. @platform android */
  deleteChannel(channelId: string): void;

  // ── iOS only ──────────────────────────────────────────────────────────────

  /**
   * Invalida il token APNs corrente.
   * UIApplication.unregisterForRemoteNotifications().
   * Il permesso in Settings.app resta invariato.
   * @platform ios
   */
  abandonPermissions(): void;
}

export default TurboModuleRegistry.getEnforcing<Spec>('NotificationsNext');
