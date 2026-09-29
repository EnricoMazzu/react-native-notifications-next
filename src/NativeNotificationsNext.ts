import { TurboModuleRegistry, type TurboModule } from 'react-native';
import type { EventEmitter } from 'react-native/Libraries/Types/CodegenTypes';

// ---------------------------------------------------------------------------
// Tipi condivisi
// ---------------------------------------------------------------------------

/**
 * Campi comuni del payload notifica, normalizzati dalla libreria.
 * I dati custom FCM/APNs sono in `payload`.
 */
export type NotificationPayload = {
  identifier: string;
  title?: string;
  body?: string;
  sound?: string;
  badge?: number;
  /** Dati custom del payload FCM (Android) o APNs userInfo (iOS). */
  payload: { [key: string]: string };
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

export interface Spec extends TurboModule {
  // ── Events ────────────────────────────────────────────────────────────────

  /**
   * Emesso quando il token FCM (Android) o APNs (iOS) è disponibile o aggiornato.
   * Android: FirebaseMessaging.getToken() → DeviceEventManagerModule.
   * iOS:     AppDelegate.didRegisterForRemoteNotificationsWithDeviceToken.
   */
  readonly onRemoteNotificationsRegistered: EventEmitter<{
    deviceToken: string;
  }>;

  /**
   * Emesso quando la registrazione push fallisce.
   * Android: FirebaseMessaging.getToken() task non riuscito.
   * iOS:     AppDelegate.didFailToRegisterForRemoteNotificationsWithError.
   */
  readonly onRemoteNotificationsRegistrationFailed: EventEmitter<{
    code: number;
    domain: string;
    localizedDescription: string;
  }>;

  /**
   * Emesso quando arriva una notifica con l'app in foreground.
   * Android: FcmService.onMessageReceived → isAppVisible() == true.
   * iOS:     userNotificationCenter:willPresentNotification:.
   */
  readonly onNotificationReceivedForeground: EventEmitter<NotificationPayload>;

  /**
   * Emesso quando l'utente tocca una notifica (app in background o killed).
   * Android: PushNotification.notifyOpenedToJS() / onNewIntent().
   * iOS:     userNotificationCenter:didReceiveNotificationResponse:.
   */
  readonly onNotificationOpened: EventEmitter<NotificationPayload>;

  /**
   * Emesso quando arriva una notifica con l'app in background.
   * Registrato per conformità API — handler no-op nel progetto consumer.
   * Non viene mai invocato su iOS (nessun uso di content-available:1).
   * Android: postNotification() + notifyReceivedBackgroundToJS().
   */
  readonly onNotificationReceivedBackground: EventEmitter<NotificationPayload>;

  // ── Registrazione ─────────────────────────────────────────────────────────

  /**
   * Avvia la registrazione push.
   * Android: avvia il service FCM → FirebaseMessaging.getToken().
   * iOS:     UNUserNotificationCenter.requestAuthorizationWithOptions + registerForRemoteNotifications.
   */
  registerRemoteNotifications(): void;

  // ── Cold start ────────────────────────────────────────────────────────────

  /**
   * Restituisce la notifica che ha aperto l'app da killed, o null.
   * Il valore viene consumato e azzerato alla prima lettura.
   * Android: InitialNotificationHolder.
   * iOS:     RNNotificationsStore (da launchOptions).
   */
  getInitialNotification(): Promise<NotificationPayload | null>;

  // ── Stato registrazione ───────────────────────────────────────────────────

  /**
   * Verifica se le notifiche push sono abilitate per l'app.
   * Android: NotificationManagerCompat.areNotificationsEnabled().
   * iOS:     UNUserNotificationCenter.getNotificationSettings
   *          (true se alert, sound o badge abilitato).
   */
  isRegisteredForRemoteNotifications(): Promise<boolean>;

  // ── Canali Android (API 26+ / Android 8+) ─────────────────────────────────

  /**
   * Crea il canale se non esiste già (idempotente).
   * NotificationManager.createNotificationChannel().
   * No-op su API < 26.
   * @platform android
   */
  setNotificationChannel(channel: NotificationChannelSpec): void;

  /**
   * Verifica se un canale esiste.
   * NotificationManager.getNotificationChannel(id) != null.
   * Restituisce false su API < 26.
   * @platform android
   */
  channelExists(channelId: string): Promise<boolean>;

  /**
   * Verifica se un canale è bloccato dall'utente.
   * channel.getImportance() == IMPORTANCE_NONE.
   * Restituisce false su API < 26.
   * @platform android
   */
  channelBlocked(channelId: string): Promise<boolean>;

  /**
   * Restituisce la lista degli ID di tutti i canali registrati.
   * NotificationManager.getNotificationChannels() → getId().
   * Restituisce array vuoto su API < 26.
   * @platform android
   */
  getChannels(): Promise<ReadonlyArray<string>>;

  /**
   * Elimina un canale.
   * NotificationManager.deleteNotificationChannel(id).
   * No-op su API < 26.
   * @platform android
   */
  deleteChannel(channelId: string): void;

  // ── iOS only ──────────────────────────────────────────────────────────────

  /**
   * Invalida il token APNs corrente.
   * UIApplication.unregisterForRemoteNotifications().
   * Il permesso utente in Settings.app resta invariato.
   * @platform ios
   */
  abandonPermissions(): void;
}

export default TurboModuleRegistry.getEnforcing<Spec>('NotificationsNext');
