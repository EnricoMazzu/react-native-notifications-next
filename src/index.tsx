export { Notifications } from './Notifications';
export type {
  NotificationPayload,
  NotificationChannelSpec,
  Registered,
  RegistrationError,
  EventSubscription,
} from './Notifications';

// Raw TurboModule — per accesso diretto alla spec se necessario
export { default as NativeNotificationsNext } from './NativeNotificationsNext';
export type { Spec } from './NativeNotificationsNext';
