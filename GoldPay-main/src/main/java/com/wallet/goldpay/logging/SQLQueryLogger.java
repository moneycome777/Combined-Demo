package com.wallet.goldpay.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Component
public class SQLQueryLogger {
    private static final Logger logger = LoggerFactory.getLogger(SQLQueryLogger.class);
    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private StringBuilder currentQuery = new StringBuilder();
    private boolean isCollectingParameters = false;
    private LocalDateTime queryStartTime;

    public void logQuery(String sql) {
        queryStartTime = LocalDateTime.now();
        currentQuery = new StringBuilder();
        currentQuery.append("[").append(formatter.format(queryStartTime)).append("] ");
        currentQuery.append("SQL: ").append(sql).append("\n");
        isCollectingParameters = true;
    }

    public void logParameter(String paramName, Object value) {
        if (isCollectingParameters) {
            currentQuery.append("[").append(formatter.format(LocalDateTime.now())).append("] ");
            currentQuery.append("PARAM: ").append(paramName).append(" = ").append(value).append("\n");
        }
    }

    public void logResult(String result) {
        if (isCollectingParameters) {
            LocalDateTime endTime = LocalDateTime.now();
            currentQuery.append("[").append(formatter.format(endTime)).append("] ");
            currentQuery.append("RESULT: ").append(result).append("\n");
            if (queryStartTime != null) {
                long executionTimeMs = java.time.Duration.between(queryStartTime, endTime).toMillis();
                currentQuery.append("[").append(formatter.format(endTime)).append("] ");
                currentQuery.append("EXECUTION TIME: ").append(executionTimeMs).append("ms\n");
            }
            logger.debug("{}", currentQuery.toString());
            isCollectingParameters = false;
            queryStartTime = null;
        }
    }
} 