//
//  MPPAlipayPlusClient+AutoDebit.h
//  MPPAlipayPlusClientAutoDebit
//
//  Created by assuner on 2022/7/25.
//

#import <Foundation/Foundation.h>
#import <MPPAlipayPlusClient/MPPAlipayPlusClient.h>
#import <MPPAlipayPlusClientAutoDebit/MPPAlipayPlusClientAutoDebitProtocol.h>
#import <MPPAlipayPlusClientAutoDebit/MPPSignContractParams.h>
#import <MPPAlipayPlusClientAutoDebit/MPPSignContractResult.h>

NS_ASSUME_NONNULL_BEGIN

@interface MPPAlipayPlusClient (AutoDebit)
@property (nonatomic, strong) id<MPPAlipayPlusClientAutoDebitProtocol> autoDebitService;

- (void)signContract:(MPPSignContractParams *)params
   completionHandler:(void(^)(MPPSignContractResult * _Nullable result, NSError *_Nullable error))completionHandler;
@end

NS_ASSUME_NONNULL_END
