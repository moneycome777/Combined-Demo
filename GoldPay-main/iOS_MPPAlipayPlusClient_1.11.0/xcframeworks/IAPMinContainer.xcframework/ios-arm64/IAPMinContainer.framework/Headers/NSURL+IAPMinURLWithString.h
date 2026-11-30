//
//  NSURL+IAPMinURLWithString.h
//  IAPMinContainer
//
//  Created by qiao on 2024/9/12.
//  Copyright © 2024 Alipay. All rights reserved.
//

#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface NSURL (IAPMinURLWithString)

+ (NSURL *)IAPMinURLWithString:(NSString *)URLString;

+ (NSURL *)IAPMinURLWithString:(NSString *)URLString relativeToURL:(nullable NSURL *)baseURL;
@end

NS_ASSUME_NONNULL_END
