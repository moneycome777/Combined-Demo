package com.wallet.goldpay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ImportResource;
import org.springframework.context.annotation.PropertySource;
import org.springframework.beans.factory.annotation.Autowired;
import sdk.code.service.impl.CodeIdentificationServiceImpl;
import sdk.code.model.result.CodeIdentificationInitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javax.annotation.PostConstruct;
import org.springframework.scheduling.annotation.EnableAsync;
import java.io.File;

@SpringBootApplication
@EnableAsync
@PropertySource("classpath:ac-sdk.properties")
@ImportResource({
    "classpath:/META-INF/config/component-server-sdk.xml",
    "classpath:/META-INF/config/component-server-sdk-service.xml",
    "classpath:/META-INF/config/component-server-sdk-config.xml"
})
public class GoldpayApplication {
    private static final Logger logger = LoggerFactory.getLogger(GoldpayApplication.class);

    @Autowired
    private CodeIdentificationServiceImpl codeIdentificationService;

    public static void main(String[] args) {
        // Create logs directory if it doesn't exist
        createLogsDirectory();
        SpringApplication.run(GoldpayApplication.class, args);
    }

    private static void createLogsDirectory() {
        File logsDir = new File("./logs/ac-sdk");
        if (!logsDir.exists()) {
            boolean created = logsDir.mkdirs();
            if (created) {
                logger.info("Created logs directory: {}", logsDir.getAbsolutePath());
            } else {
                logger.warn("Failed to create logs directory: {}", logsDir.getAbsolutePath());
            }
        }
    }

    @PostConstruct
    public void initialize() {
        try {
            logger.info("Initializing CodeIdentificationService at startup...");
            CodeIdentificationInitResult result = codeIdentificationService.init();
            if (result != null && "S".equals(result.getResult().getResultStatus())) {
                logger.info("CodeIdentificationService initialized successfully at startup");
            } else {
                String errorMessage = result != null ? result.getResult().getResultMessage() : "Unknown error";
                logger.error("CodeIdentificationService initialization failed at startup: {}", errorMessage);
                throw new RuntimeException("Failed to initialize CodeIdentificationService at startup: " + errorMessage);
            }
        } catch (Exception e) {
            logger.error("Failed to initialize CodeIdentificationService at startup: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to initialize CodeIdentificationService at startup: " + e.getMessage(), e);
        }
    }
}
