//
//  MPPSignContractParams.h
//  MPPAlipayPlusClientAutoDebit
//
//  Created by assuner on 2022/7/25.
//

#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface MPPSignContractParams : NSObject
@property (nonatomic, copy) NSString *authUrl;
@property (nonatomic, assign) BOOL needCallback;
@end

NS_ASSUME_NONNULL_END
