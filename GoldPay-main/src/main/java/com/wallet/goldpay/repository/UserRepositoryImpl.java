package com.wallet.goldpay.repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import com.wallet.goldpay.logging.SQLQueryLogger;

@Repository
public class UserRepositoryImpl {
    
    @Autowired
    private SQLQueryLogger sqlLogger;
    
    public void logQueryResult(int count, String operation) {
        sqlLogger.logResult(count + " " + (count == 1 ? "row" : "rows") + " " + operation);
    }
} 