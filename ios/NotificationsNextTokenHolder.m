#import "NotificationsNextTokenHolder.h"

@implementation NotificationsNextTokenHolder

+ (instancetype)shared {
    static NotificationsNextTokenHolder *instance;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ instance = [NotificationsNextTokenHolder new]; });
    return instance;
}

- (nullable NSString *)takeToken {
    NSString *t = self.pendingToken;
    self.pendingToken = nil;
    return t;
}

- (nullable NSDictionary *)takeError {
    NSDictionary *e = self.pendingError;
    self.pendingError = nil;
    return e;
}

@end
