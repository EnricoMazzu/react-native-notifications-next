#import <NotificationsNextSpec/NotificationsNextSpec.h>
#import <UserNotifications/UserNotifications.h>

NS_ASSUME_NONNULL_BEGIN

/**
 * TurboModule iOS — New Architecture implementation.
 *
 * The consumer app's AppDelegate must call the static hook methods below
 * to forward APNs events to the module. See docs/implementation.md for setup.
 */
@interface NotificationsNext : NativeNotificationsNextSpecBase <NativeNotificationsNextSpec, UNUserNotificationCenterDelegate>

// ── Early setup ──────────────────────────────────────────────────────────

/**
 * Call from AppDelegate.application:didFinishLaunchingWithOptions: to register
 * an early UNUserNotificationCenterDelegate before the TurboModule is initialised.
 * This ensures cold-start notification taps are captured in _initialNotification
 * and available via getInitialNotification() once JS is ready.
 */
+ (void)startMonitorNotifications;

// ── AppDelegate hooks ─────────────────────────────────────────────────────

/**
 * Forward from AppDelegate.application:didRegisterForRemoteNotificationsWithDeviceToken:
 * Converts the raw NSData token to hex string and emits onRemoteNotificationsRegistered.
 */
+ (void)application:(UIApplication *)application
    didRegisterForRemoteNotificationsWithDeviceToken:(NSData *)deviceToken;

/**
 * Forward from AppDelegate.application:didFailToRegisterForRemoteNotificationsWithError:
 * Emits onRemoteNotificationsRegistrationFailed.
 */
+ (void)application:(UIApplication *)application
    didFailToRegisterForRemoteNotificationsWithError:(NSError *)error;

/**
 * Forward from AppDelegate.application:didReceiveRemoteNotification:fetchCompletionHandler:
 * Used for background remote notifications (content-available:1).
 * AppHubFE does not use this path — call completionHandler(UIBackgroundFetchResultNoData).
 */
+ (void)didReceiveRemoteNotification:(NSDictionary *)userInfo
               withCompletionHandler:(void (^)(UIBackgroundFetchResult))completionHandler;

/**
 * Call from AppDelegate.application:didFinishLaunchingWithOptions: when the app is
 * launched by a notification tap (UIApplicationLaunchOptionsRemoteNotificationKey present).
 * Stores the payload for getInitialNotification().
 */
+ (void)setInitialNotification:(NSDictionary *)userInfo;

@end

NS_ASSUME_NONNULL_END
