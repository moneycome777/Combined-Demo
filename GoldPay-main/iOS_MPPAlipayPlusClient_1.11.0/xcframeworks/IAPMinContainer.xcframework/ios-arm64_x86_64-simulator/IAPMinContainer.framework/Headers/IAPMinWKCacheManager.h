//
//  IAPMinWKCacheManager.h
//  IAPMinContainer
//
//  Created by yihan on 2023/10/12.
//  Copyright © 2023 Alipay. All rights reserved.
//

#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface IAPMinWKCacheManager : NSObject

+ (instancetype)sharedInstance;

- (BOOL)isIntegratedResourceModule;

- (void)preload:(NSArray<NSURL *> * _Nullable)urls;

- (void)saveCacheWithUrl:(NSURL * _Nonnull)url resource:(NSCachedURLResponse * _Nonnull)resource;

- (void)removeCacheWithUrl:(NSURL * _Nonnull)url;

- (void)cleanLocalCache;

- (NSCachedURLResponse *)fetchCachedResourceWithURL:(NSURL * _Nonnull)url;

@end

NS_ASSUME_NONNULL_END
