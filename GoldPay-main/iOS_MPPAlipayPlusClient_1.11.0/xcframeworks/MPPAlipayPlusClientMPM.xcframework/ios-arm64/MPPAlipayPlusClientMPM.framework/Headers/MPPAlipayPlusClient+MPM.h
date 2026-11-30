/**
 *   Legal Disclaimer
 *   Source Code or Sample Code not belongs to Alipay technological assets, partners agree to take full responsibility for any activities or actions under its use.
 *   Partners are authorised to use for Approved Purposes.
 *   "Approved Purpose" means, subject to any restrictions set out in the Participation Documents, (i) in relation to a Partner, as is necessary in order to facilitate that Partner’s participation in Alipay+ Core; and (ii) in relation to Alipay+, as is necessary in order to facilitate the provision of the Services (including the exercise of rights and performance of obligations under Participation Documents, managing AML/Fraud Risk, resolving any Disputes or facilitating the provision of Partner Products by other Partners).
 *   You should check our NDA for detail Legal T&C.
 */
//
//  MPPAlipayPlusClient+MPM.h
//  MPPAlipayPlusClientMPM
//
//  Created by assuner on 2022/7/27.
//

#import <MPPAlipayPlusClient/MPPAlipayPlusClientAPI.h>
#import <MPPAlipayPlusClientMPM/MPPAlipayPlusClientMPMProtocol.h>
#import <MPPAlipayPlusClientMPM/MPPLaunchParams.h>
#import <MPPAlipayPlusClientMPM/MPPLaunchResult.h>
#import <MPPAlipayPlusClientMPM/MPPActionParams.h>
#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

@interface MPPAlipayPlusClient (MPM)
@property (nonatomic, strong) id<MPPAlipayPlusClientMPMProtocol> mpmService;

- (void)launch:(MPPLaunchParams *)params
       completionHandler:(void(^)(MPPLaunchResult  * _Nullable result, NSError * _Nullable  error))completionHandler;

- (void)handleAction:(MPPActionParams *)params;

- (void)handleAction:(MPPActionParams *)params
   completionHandler:(void(^)(MPPLaunchResult  * _Nullable result, NSError * _Nullable  error))completionHandler;

@end

NS_ASSUME_NONNULL_END
