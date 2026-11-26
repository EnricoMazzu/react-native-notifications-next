import NativeNotificationsNext from './NativeNotificationsNext';
import type {
  NotificationPayload,
  NotificationChannelSpec,
} from './NativeNotificationsNext';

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
      const sub = NativeNotificationsNext.onRemoteNotificationsRegistered(cb);
      return { remove: () => sub.remove() };
    },

    registerRemoteNotificationsRegistrationFailed(cb) {
      const sub =
        NativeNotificationsNext.onRemoteNotificationsRegistrationFailed(
          ({ code, domain, localizedDescription }) =>
            cb({ code, domain, localizedDescription })
        );
      return { remove: () => sub.remove() };
    },

    registerNotificationReceivedForeground(cb) {
      const sub = NativeNotificationsNext.onNotificationReceivedForeground(
        ({ notification }) => cb(notification)
      );
      return { remove: () => sub.remove() };
    },

    registerNotificationOpened(cb) {
      const sub = NativeNotificationsNext.onNotificationOpened(
        ({ notification }) => cb(notification)
      );
      return { remove: () => sub.remove() };
    },

    registerNotificationReceivedBackground(cb) {
      const sub = NativeNotificationsNext.onNotificationReceivedBackground(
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
// Android namespace
// ---------------------------------------------------------------------------

const android = {
  deleteToken(refresh: boolean): Promise<void> {
    return NativeNotificationsNext.deleteToken(refresh);
  },
};

// ---------------------------------------------------------------------------
// Notifications — oggetto principale, drop-in di react-native-notifications
// ---------------------------------------------------------------------------

export const Notifications = {
  events,

  ios,
  android,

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

  deleteNotificationChannel(channelId: string): void {
    NativeNotificationsNext.deleteNotificationChannel(channelId);
  },
};
