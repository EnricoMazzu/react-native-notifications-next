#import "NotificationsNext.h"
#import "NotificationsNextTokenHolder.h"
#import <UIKit/UIKit.h>
#import <React/RCTUtils.h>

// Active module instance — weak so it doesn't prevent dealloc
static __weak NotificationsNext *sharedInstance = nil;

// Cold-start notification (set before JS bridge is ready)
static NSDictionary *_initialNotification = nil;

// ── Early delegate ─────────────────────────────────────────────────────────
//
// Installed by +startMonitorNotifications before the TurboModule is initialised.
// Its only job is to capture cold-start taps in _initialNotification.
// Foreground notifications that arrive in this narrow window are suppressed (accepted loss).
// Once the real module calls -initialize it replaces this object as the delegate.

@interface NotificationsNextEarlyDelegate : NSObject <UNUserNotificationCenterDelegate>
@end

@implementation NotificationsNextEarlyDelegate

- (void)userNotificationCenter:(UNUserNotificationCenter *)center
       willPresentNotification:(UNNotification *)notification
         withCompletionHandler:(void (^)(UNNotificationPresentationOptions))completionHandler
{
    completionHandler(UNNotificationPresentationOptionNone);
}

- (void)userNotificationCenter:(UNUserNotificationCenter *)center
didReceiveNotificationResponse:(UNNotificationResponse *)response
         withCompletionHandler:(void (^)(void))completionHandler
{
    _initialNotification = response.notification.request.content.userInfo;
    completionHandler();
}

@end

static NotificationsNextEarlyDelegate *_earlyDelegate = nil;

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

+ (void)startMonitorNotifications
{
    if (!_earlyDelegate) {
        _earlyDelegate = [NotificationsNextEarlyDelegate new];
    }
    [UNUserNotificationCenter currentNotificationCenter].delegate = _earlyDelegate;
}

- (void)initialize
{
    sharedInstance = self;
    _earlyDelegate = nil;
    [UNUserNotificationCenter currentNotificationCenter].delegate = self;

    // Drain any token/error that arrived before the module was ready
    NotificationsNextTokenHolder *holder = [NotificationsNextTokenHolder shared];
    NSString *token = [holder takeToken];
    if (token) {
        [self emitOnRemoteNotificationsRegistered:@{@"deviceToken": token}];
    }
    NSDictionary *regError = [holder takeError];
    if (regError) {
        [self emitOnRemoteNotificationsRegistrationFailed:regError];
    }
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
                [self emitOnRemoteNotificationsRegistrationFailed:@{
                    @"code": @(error.code),
                    @"domain": error.domain,
                    @"localizedDescription": error.localizedDescription
                }];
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

- (void)deleteToken:(BOOL)refresh resolve:(nonnull RCTPromiseResolveBlock)resolve reject:(nonnull RCTPromiseRejectBlock)reject {
  NSDictionary *userInfo = @{
      NSLocalizedDescriptionKey: @"Not implemented",
      NSLocalizedFailureReasonErrorKey: @"Not Implemented",
  };

  NSError *error = [NSError errorWithDomain:@"com.mzzlab.rn.notificationsnext"
                                       code:100
                                   userInfo:userInfo];
  reject(@"NOT_IMPLEMENTED", @"Method not implemented", error);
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

    [self emitOnNotificationReceivedForeground:@{@"notification": payload}];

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
        [sharedInstance emitOnNotificationOpened:@{@"notification": payload}];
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
    if (sharedInstance) {
        [sharedInstance emitOnRemoteNotificationsRegistered:@{@"deviceToken": token}];
    } else {
        [NotificationsNextTokenHolder shared].pendingToken = token;
    }
}

+ (void)application:(UIApplication *)application
    didFailToRegisterForRemoteNotificationsWithError:(NSError *)error
{
    NSDictionary *payload = @{
        @"code":                 @(error.code),
        @"domain":               error.domain,
        @"localizedDescription": error.localizedDescription
    };
    if (sharedInstance) {
        [sharedInstance emitOnRemoteNotificationsRegistrationFailed:payload];
    } else {
        [NotificationsNextTokenHolder shared].pendingError = payload;
    }
}

+ (void)didReceiveRemoteNotification:(NSDictionary *)userInfo
               withCompletionHandler:(void (^)(UIBackgroundFetchResult))completionHandler
{
    // content-available:1 background fetch — not used by AppTarget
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
