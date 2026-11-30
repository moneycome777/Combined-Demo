package com.wallet.goldpay.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseInitializer implements ApplicationListener<ContextRefreshedEvent> {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        try {
            // Create the logging table if it doesn't exist
            jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS APP_LOG (
                    ID BIGINT AUTO_INCREMENT PRIMARY KEY,
                    TIMESTAMP TIMESTAMP NOT NULL,
                    LEVEL VARCHAR(10) NOT NULL,
                    LOGGER VARCHAR(255) NOT NULL,
                    MESSAGE TEXT,
                    EXCEPTION TEXT,
                    THREAD VARCHAR(255),
                    IP_ADDRESS VARCHAR(45),
                    REQUEST_METHOD VARCHAR(10),
                    REQUEST_URI VARCHAR(255),
                    REQUEST_PARAMS TEXT
                )
            """);
            System.out.println("APP_LOG table created successfully");
        } catch (Exception e) {
            System.err.println("Error creating APP_LOG table: " + e.getMessage());
            e.printStackTrace();
        }
    }
} 