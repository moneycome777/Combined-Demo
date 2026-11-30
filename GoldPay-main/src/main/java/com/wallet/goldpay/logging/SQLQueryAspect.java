package com.wallet.goldpay.logging;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.List;

@Aspect
@Component
public class SQLQueryAspect {
    
    @Autowired
    private SQLQueryLogger sqlLogger;

    @Around("execution(* com.wallet.goldpay.repository.UserRepository.*(..))")
    public Object logSQLExecution(ProceedingJoinPoint joinPoint) throws Throwable {
        String methodName = joinPoint.getSignature().getName();
        Object result = joinPoint.proceed();
        
        // Log the result based on return type
        if (result instanceof List) {
            sqlLogger.logResult(((List<?>) result).size() + " row(s) selected");
        } else if (result instanceof Integer) {
            sqlLogger.logResult(result + " row(s) affected");
        } else if (result != null) {
            sqlLogger.logResult("Query executed successfully");
        } else {
            sqlLogger.logResult("No result");
        }
        
        return result;
    }
} 