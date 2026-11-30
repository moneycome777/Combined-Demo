//
//  MPPViewControllerUtils.h
//  MPPAlipayPlusClientMPM
//
//  Created by yihan on 2024/4/19.
//

#import <UIKit/UIKit.h>
#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface MPPViewControllerUtils : NSObject

+ (void)showNewVc:(UIViewController *)newVC oldVc:(UIViewController *)currentVc;

+ (UIViewController *)getCurrentViewController;

@end

NS_ASSUME_NONNULL_END

