package com.wallet.goldpay.config;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.stream.Collectors;

public class DatabaseAppender extends AppenderBase<ILoggingEvent> implements ApplicationContextAware {
    
    private static ApplicationContext applicationContext;
    private static volatile boolean initialized = false;
    private static volatile boolean tableCreated = false;

    @Override
    public void setApplicationContext(ApplicationContext context) {
        applicationContext = context;
        initialized = true;
        createTableIfNotExists();
    }

    private void createTableIfNotExists() {
        if (!initialized || applicationContext == null) {
            return;
        }

        try {
            JdbcTemplate jdbcTemplate = applicationContext.getBean(JdbcTemplate.class);
            if (jdbcTemplate == null) {
                System.err.println("JdbcTemplate bean not found");
                return;
            }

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
            tableCreated = true;
            System.out.println("APP_LOG table created successfully");
        } catch (Exception e) {
            System.err.println("Error creating APP_LOG table: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (!initialized || applicationContext == null) {
            System.err.println("ApplicationContext is not initialized yet");
            return;
        }

        if (!tableCreated) {
            createTableIfNotExists();
        }

        try {
            JdbcTemplate jdbcTemplate = applicationContext.getBean(JdbcTemplate.class);
            if (jdbcTemplate == null) {
                System.err.println("JdbcTemplate bean not found");
                return;
            }

            String requestMethod = null;
            String requestUri = null;
            String requestParams = null;
            String ipAddress = null;

            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                requestMethod = request.getMethod();
                requestUri = request.getRequestURI();
                
                // Get all request parameters
                Map<String, String[]> parameterMap = request.getParameterMap();
                if (!parameterMap.isEmpty()) {
                    requestParams = parameterMap.entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + String.join(",", entry.getValue()))
                        .collect(Collectors.joining("&"));
                }
                
                // Try to get real IP address from various headers
                ipAddress = request.getHeader("X-Forwarded-For");
                if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
                    ipAddress = request.getHeader("Proxy-Client-IP");
                }
                if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
                    ipAddress = request.getHeader("WL-Proxy-Client-IP");
                }
                if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
                    ipAddress = request.getHeader("HTTP_CLIENT_IP");
                }
                if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
                    ipAddress = request.getHeader("HTTP_X_FORWARDED_FOR");
                }
                if (ipAddress == null || ipAddress.isEmpty() || "unknown".equalsIgnoreCase(ipAddress)) {
                    ipAddress = request.getRemoteAddr();
                }
            }

            // Log the event details to console for debugging
            System.out.println("Logging event: " + event.getLoggerName() + " - " + event.getFormattedMessage());

            jdbcTemplate.update(
                "INSERT INTO APP_LOG (TIMESTAMP, LEVEL, LOGGER, MESSAGE, EXCEPTION, THREAD, IP_ADDRESS, REQUEST_METHOD, REQUEST_URI, REQUEST_PARAMS) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new java.sql.Timestamp(event.getTimeStamp()),
                event.getLevel().toString(),
                event.getLoggerName(),
                event.getFormattedMessage(),
                event.getThrowableProxy() != null ? event.getThrowableProxy().getMessage() : null,
                event.getThreadName(),
                ipAddress,
                requestMethod,
                requestUri,
                requestParams
            );
        } catch (Exception e) {
            // Log the error but don't throw it to prevent infinite loop
            System.err.println("Error writing to database log: " + e.getMessage());
            e.printStackTrace();
        }
    }
} 