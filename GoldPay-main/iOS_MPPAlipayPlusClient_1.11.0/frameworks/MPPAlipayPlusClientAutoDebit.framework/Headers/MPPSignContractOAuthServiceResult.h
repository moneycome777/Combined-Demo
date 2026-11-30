//
//  MPPSignContractOAuthServiceResult.h
//  MPPAlipayPlusClientAutoDebit
//
//  Created by assuner on 2022/7/25.
//

#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface MPPSignContractOAuthServiceResult : NSObject
@property (nonatomic, copy) NSString *authCode;
@property (nonatomic, copy, nullable) NSString *authState;
@property (nonatomic, copy) NSString *authRedirectUrl;
@end

NS_ASSUME_NONNULL_END
