package com.wallet.goldpay.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import com.wallet.goldpay.sdk.AlipayPlusSDK;
import sdk.code.service.impl.CodeIdentificationServiceImpl;

@Configuration
public class SDKConfig {
    
    @Value("${sdk.api.key}")
    private String apiKey;
    
    @Value("${sdk.api.secret}")
    private String apiSecret;
    
    @Value("${sdk.environment}")
    private String environment;
    
    @Bean
    public AlipayPlusSDK alipayPlusSDK(CodeIdentificationServiceImpl codeIdentificationService) {
        return new AlipayPlusSDK(apiKey, apiSecret, environment, codeIdentificationService);
    }
}
