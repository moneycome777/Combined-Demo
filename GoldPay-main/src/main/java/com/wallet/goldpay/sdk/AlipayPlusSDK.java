package com.wallet.goldpay.sdk;

import sdk.code.service.impl.CodeIdentificationServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

public class AlipayPlusSDK {
    private static final Logger logger = LoggerFactory.getLogger(AlipayPlusSDK.class);
    private final CodeIdentificationServiceImpl service;

    @Autowired
    public AlipayPlusSDK(String apiKey, String apiSecret, String environment, CodeIdentificationServiceImpl service) {
        this.service = service;
        logger.info("AlipayPlusSDK initialized with service");
    }

    public CodeIdentificationServiceImpl getService() {
        return service;
    }
} 