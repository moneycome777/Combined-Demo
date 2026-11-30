//
//  MPPAlipayPlusClientAutoDebitProtocol.h
//  MPPAlipayPlusClientAutoDebit
//
//  Created by assuner on 2022/7/25.
//

#import <MPPAlipayPlusClientAutoDebit/MPPSignContractOAuthServiceParams.h>
#import <MPPAlipayPlusClientAutoDebit/MPPSignContractOAuthServiceResult.h>

#ifndef MPPAlipayPlusClientAutoDebitProtocol_h
#define MPPAlipayPlusClientAutoDebitProtocol_h

NS_ASSUME_NONNULL_BEGIN
@protocol MPPAlipayPlusClientAutoDebitProtocol <NSObject>
- (void)showAuthPage:(MPPSignContractOAuthServiceParams *)params
             completionHandler:(void(^)(MPPSignContractOAuthServiceResult * _Nullable result, NSError * _Nullable error))completionHandler;
@end
NS_ASSUME_NONNULL_END
#endif /* MPPAlipayPlusClientAutoDebitProtocol_h */
