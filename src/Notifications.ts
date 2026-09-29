import NativeNotificationsNext from './NativeNotificationsNext';
import type { NotificationPayload, NotificationChannelSpec } from './NativeNotificationsNext';

// ---------------------------------------------------------------------------
// Tipi pubblici — compatibili con push-notifications-manager.ts in AppHubFE
// ---------------------------------------------------------------------------

export type { NotificationPayload, NotificationChannelSpec };

export type Registered = { deviceToken: string };

export type RegistrationError = {
  code: number;
  domain: string;
  localizedDescription: string;
};

/** Minimal EventSubscription — compatibile con il tipo di react-native-notifications. */
export type EventSubscription = { remove: () => void };

// ---------------------------------------------------------------------------
// Events facade
// ---------------------------------------------------------------------------

type EventsAPI = {
  registerRemoteNotificationsRegistered(
    cb: (event: Registered) => void
  ): EventSubscription;

  registerRemoteNotificationsRegistrationFailed(
    cb: (event: RegistrationError) => void
  ): EventSubscription;

  registerNotificationReceivedForeground(
    cb: (notification: NotificationPayload) => void
  ): EventSubscription;

  registerNotificationOpened(
    cb: (notification: NotificationPayload) => void
  ): EventSubscription;

  registerNotificationReceivedBackground(
    cb: (notification: NotificationPayload) => void
  ): EventSubscription;
};

function events(): EventsAPI {
  return {
    registerRemoteNotificationsRegistered(cb) {
      const sub = NativeNotificationsNext.onRemoteNotificationsRegistered.addListener(
        ({ deviceToken }) => cb({ deviceToken })
      );
      return { remove: () => sub.remove() };
    },

    registerRemoteNotificationsRegistrationFailed(cb) {
      const sub = NativeNotificationsNext.onRemoteNotificationsRegistrationFailed.addListener(
        ({ code, domain, localizedDescription }) => cb({ code, domain, localizedDescription })
      );
      return { remove: () => sub.remove() };
    },

    registerNotificationReceivedForeground(cb) {
      const sub = NativeNotificationsNext.onNotificationReceivedForeground.addListener(
        ({ notification }) => cb(notification)
      );
      return { remove: () => sub.remove() };
    },

    registerNotificationOpened(cb) {
      const sub = NativeNotificationsNext.onNotificationOpened.addListener(
        ({ notification }) => cb(notification)
      );
      return { remove: () => sub.remove() };
    },

    registerNotificationReceivedBackground(cb) {
      const sub = NativeNotificationsNext.onNotificationReceivedBackground.addListener(
        ({ notification }) => cb(notification)
      );
      return { remove: () => sub.remove() };
    },
  };
}

// ---------------------------------------------------------------------------
// iOS namespace
// ---------------------------------------------------------------------------

const ios = {
  abandonPermissions(): void {
    NativeNotificationsNext.abandonPermissions();
  },
};

// ---------------------------------------------------------------------------
// Notifications — oggetto principale, drop-in di react-native-notifications
// ---------------------------------------------------------------------------

export const Notifications = {
  events,

  ios,

  registerRemoteNotifications(): void {
    NativeNotificationsNext.registerRemoteNotifications();
  },

  getInitialNotification(): Promise<NotificationPayload | null> {
    return NativeNotificationsNext.getInitialNotification();
  },

  isRegisteredForRemoteNotifications(): Promise<boolean> {
    return NativeNotificationsNext.isRegisteredForRemoteNotifications();
  },

  setNotificationChannel(channel: NotificationChannelSpec): void {
    NativeNotificationsNext.setNotificationChannel(channel);
  },

  channelExists(channelId: string): Promise<boolean> {
    return NativeNotificationsNext.channelExists(channelId);
  },

  channelBlocked(channelId: string): Promise<boolean> {
    return NativeNotificationsNext.channelBlocked(channelId);
  },

  getChannels(): Promise<ReadonlyArray<string>> {
    return NativeNotificationsNext.getChannels();
  },

  deleteChannel(channelId: string): void {
    NativeNotificationsNext.deleteChannel(channelId);
  },
};
