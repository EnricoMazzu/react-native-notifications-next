
#ifdef RCT_NEW_ARCH_ENABLED
#import "RNNotificationsNextSpec.h"

@interface NotificationsNext : NSObject <NativeNotificationsNextSpec>
#else
#import <React/RCTBridgeModule.h>

@interface NotificationsNext : NSObject <RCTBridgeModule>
#endif

@end
