#import "NotificationsNext.h"
#import <UIKit/UIKit.h>
#import <React/RCTUtils.h>

// Active module instance — weak so it doesn't prevent dealloc
static __weak NotificationsNext *sharedInstance = nil;

// Cold-start notification (set before JS bridge is ready)
static NSDictionary *_initialNotification = nil;

@implementation NotificationsNext

// ── TurboModule boilerplate ────────────────────────────────────────────────

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
    return std::make_shared<facebook::react::NativeNotificationsNextSpecJSI>(params);
}

+ (NSString *)moduleName
{
    return @"NotificationsNext";
}

// ── Lifecycle ──────────────────────────────────────────────────────────────

- (void)initialize
{
    sharedInstance = self;
    [UNUserNotificationCenter currentNotificationCenter].delegate = self;
}

- (void)invalidate
{
    if (sharedInstance == self) {
        sharedInstance = nil;
    }
}

// ── registerRemoteNotifications ────────────────────────────────────────────

- (void)registerRemoteNotifications
{
    UNAuthorizationOptions options =
        UNAuthorizationOptionAlert | UNAuthorizationOptionSound | UNAuthorizationOptionBadge;

    [[UNUserNotificationCenter currentNotificationCenter]
        requestAuthorizationWithOptions:options
        completionHandler:^(BOOL granted, NSError *error) {
            if (granted) {
                dispatch_async(dispatch_get_main_queue(), ^{
                    [[UIApplication sharedApplication] registerForRemoteNotifications];
                });
            } else if (error) {
                // Spec: EventEmitter<{code:[number]; domain:[string]; localizedDescription:[string]}>
                // Codegen generates: emitOnRemoteNotificationsRegistrationFailed:(double)code domain:(NSString*)domain localizedDescription:(NSString*)localizedDescription
                [self emitOnRemoteNotificationsRegistrationFailed:(double)error.code
                                                          domain:error.domain
                                            localizedDescription:error.localizedDescription];
            }
        }];
}

// ── getInitialNotification ─────────────────────────────────────────────────

- (void)getInitialNotification:(RCTPromiseResolveBlock)resolve
                        reject:(RCTPromiseRejectBlock)reject
{
    NSDictionary *notification = _initialNotification;
    _initialNotification = nil;
    if (notification) {
        resolve([NotificationsNext payloadFromUserInfo:notification identifier:@"initial"]);
    } else {
        resolve(nil);
    }
}

// ── isRegisteredForRemoteNotifications ─────────────────────────────────────

- (void)isRegisteredForRemoteNotifications:(RCTPromiseResolveBlock)resolve
                                    reject:(RCTPromiseRejectBlock)reject
{
    [[UNUserNotificationCenter currentNotificationCenter]
        getNotificationSettingsWithCompletionHandler:^(UNNotificationSettings *settings) {
            BOOL registered =
                settings.alertSetting  == UNNotificationSettingEnabled ||
                settings.soundSetting  == UNNotificationSettingEnabled ||
                settings.badgeSetting  == UNNotificationSettingEnabled;
            resolve(@(registered));
        }];
}

// ── abandonPermissions ─────────────────────────────────────────────────────

- (void)abandonPermissions
{
    dispatch_async(dispatch_get_main_queue(), ^{
        [[UIApplication sharedApplication] unregisterForRemoteNotifications];
    });
}

// ── Android-only stubs ─────────────────────────────────────────────────────
//
// NOTE: Codegen generates these for both platforms because the @platform android
// annotation is only a doc comment, not a Codegen directive.
// Signatures must match NativeNotificationsNextSpec after Codegen runs.

- (void)setNotificationChannel:(JS::NativeNotificationsNext::NotificationChannelSpec &)channel
{
    // Android only — no-op on iOS
}

- (void)channelExists:(NSString *)channelId
              resolve:(RCTPromiseResolveBlock)resolve
               reject:(RCTPromiseRejectBlock)reject
{
    resolve(@(NO));
}

- (void)channelBlocked:(NSString *)channelId
               resolve:(RCTPromiseResolveBlock)resolve
                reject:(RCTPromiseRejectBlock)reject
{
    resolve(@(NO));
}

- (void)getChannels:(RCTPromiseResolveBlock)resolve
             reject:(RCTPromiseRejectBlock)reject
{
    resolve(@[]);
}

- (void)deleteNotificationChannel:(NSString *)channelId
{
    // Android only — no-op on iOS
}

// ── UNUserNotificationCenterDelegate ──────────────────────────────────────

// App in foreground — notification arrives
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
       willPresentNotification:(UNNotification *)notification
         withCompletionHandler:(void (^)(UNNotificationPresentationOptions))completionHandler
{
    NSDictionary *userInfo = notification.request.content.userInfo;
    NSString *identifier   = notification.request.identifier;
    NSDictionary *payload  = [NotificationsNext payloadFromUserInfo:userInfo identifier:identifier];

    // Spec: EventEmitter<{notification: readonly [NotificationPayload]}>
    // Codegen generates: emitOnNotificationReceivedForeground:(NSDictionary *)notification
    [self emitOnNotificationReceivedForeground:payload];

    // Do not show banner/alert when app is in foreground — JS side decides
    completionHandler(UNNotificationPresentationOptionNone);
}

// User tapped notification (from background or locked screen)
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
didReceiveNotificationResponse:(UNNotificationResponse *)response
         withCompletionHandler:(void (^)(void))completionHandler
{
    NSDictionary *userInfo = response.notification.request.content.userInfo;
    NSString *identifier   = response.notification.request.identifier;
    NSDictionary *payload  = [NotificationsNext payloadFromUserInfo:userInfo identifier:identifier];

    if (sharedInstance != nil) {
        // App was in background — JS bridge ready, emit immediately
        [sharedInstance emitOnNotificationOpened:payload];
    } else {
        // App was killed — JS bridge not ready yet; store for getInitialNotification()
        _initialNotification = userInfo;
    }

    completionHandler();
}

// ── AppDelegate static hooks ───────────────────────────────────────────────

+ (void)application:(UIApplication *)application
    didRegisterForRemoteNotificationsWithDeviceToken:(NSData *)deviceToken
{
    NSString *token = [self hexStringFromData:deviceToken];
    [sharedInstance emitOnRemoteNotificationsRegistered:token];
}

+ (void)application:(UIApplication *)application
    didFailToRegisterForRemoteNotificationsWithError:(NSError *)error
{
    [sharedInstance emitOnRemoteNotificationsRegistrationFailed:(double)error.code
                                                         domain:error.domain
                                           localizedDescription:error.localizedDescription];
}

+ (void)didReceiveRemoteNotification:(NSDictionary *)userInfo
               withCompletionHandler:(void (^)(UIBackgroundFetchResult))completionHandler
{
    // content-available:1 background fetch — not used by AppHubFE
    completionHandler(UIBackgroundFetchResultNoData);
}

+ (void)setInitialNotification:(NSDictionary *)userInfo
{
    _initialNotification = userInfo;
}

// ── Helpers ────────────────────────────────────────────────────────────────

+ (NSString *)hexStringFromData:(NSData *)data
{
    const unsigned char *bytes = (const unsigned char *)[data bytes];
    NSMutableString *hex = [NSMutableString stringWithCapacity:data.length * 2];
    for (NSUInteger i = 0; i < data.length; i++) {
        [hex appendFormat:@"%02x", bytes[i]];
    }
    return [hex copy];
}

/**
 * Normalises an APNs userInfo dictionary into the NotificationPayload shape.
 * aps.alert can be a string (legacy) or a dict (modern).
 */
+ (NSDictionary *)payloadFromUserInfo:(NSDictionary *)userInfo identifier:(NSString *)identifier
{
    NSMutableDictionary *result = [NSMutableDictionary dictionary];
    result[@"identifier"] = identifier ?: @"";

    NSDictionary *aps = userInfo[@"aps"];
    id alert = aps[@"alert"];
    if ([alert isKindOfClass:[NSDictionary class]]) {
        NSDictionary *alertDict = alert;
        if (alertDict[@"title"]) result[@"title"] = alertDict[@"title"];
        if (alertDict[@"body"])  result[@"body"]  = alertDict[@"body"];
    } else if ([alert isKindOfClass:[NSString class]]) {
        result[@"body"] = alert;
    }
    if (aps[@"sound"]) result[@"sound"] = aps[@"sound"];
    if (aps[@"badge"]) result[@"badge"] = aps[@"badge"];

    // Custom data: userInfo minus aps
    NSMutableDictionary *custom = [NSMutableDictionary dictionaryWithDictionary:userInfo];
    [custom removeObjectForKey:@"aps"];
    result[@"payload"] = [custom copy];

    return [result copy];
}

@end
