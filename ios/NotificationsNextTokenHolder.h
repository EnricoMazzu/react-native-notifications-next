#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/**
 * Buffers the APNs token (and registration error) that arrive via AppDelegate
 * static hooks when the TurboModule is not yet initialised or has been
 * invalidated (e.g. bridge restart). Drained in -[NotificationsNext initialize].
 */
@interface NotificationsNextTokenHolder : NSObject

@property (nonatomic, copy, nullable) NSString     *pendingToken;
@property (nonatomic, copy, nullable) NSDictionary *pendingError;

+ (instancetype)shared;

/// Returns the pending token and clears it.
- (nullable NSString *)takeToken;

/// Returns the pending error and clears it.
- (nullable NSDictionary *)takeError;

@end

NS_ASSUME_NONNULL_END
